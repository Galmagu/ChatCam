package studio.chatcam.local;

import android.app.AlertDialog;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import android.media.*;
import android.os.*;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.*;
import static android.hardware.camera2.CaptureRequest.*;
import static android.hardware.camera2.CameraCharacteristics.*;

final class CameraEngine {
 final Main app;
 final Handler ui=new Handler(Looper.getMainLooper());
 final CameraManager mgr;
 final String key;
 CameraCharacteristics info;
 CameraDevice device;
 CameraCaptureSession session;
 ImageReader reader;
 Surface surface;
 CaptureRequest.Builder live;
 Size preview,jpeg;
 List<Size> sizes;
 Range<Integer> exposure,rate;
 float step;
 boolean front,ready,closed,hasAF;
 int lastZoom=-1,lastEv=-999;
 long lastMeter;
 String physical="";
 int[] pending;
 long started;
 MediaActionSound sound;
 final Runnable deadline=()->fail("timeout",null);
 long lastNs,maxFrame;
 int lastIso;
 Bracket plan;
 Hdr custom;
 void validateHdr(Hdr h){
  Range<Long> t=info.get(SENSOR_INFO_EXPOSURE_TIME_RANGE);
  Range<Integer> s=info.get(SENSOR_INFO_SENSITIVITY_RANGE);
  h.validate(t.getLower(),Math.min(maxFrame,t.getUpper()),s.getLower(),s.getUpper());
 }
 Range<Integer> slow,originalRate;
 boolean manual;
 void capabilities(){
  for(int c:info.get(REQUEST_AVAILABLE_CAPABILITIES))
   if(c==REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)manual=true;
  Long max=info.get(SENSOR_INFO_MAX_FRAME_DURATION);
  maxFrame=max==null?0:max;
  manual&=info.get(SENSOR_INFO_EXPOSURE_TIME_RANGE)!=null&&info.get(SENSOR_INFO_SENSITIVITY_RANGE)!=null&&maxFrame>0;
  for(Range<Integer> r:info.get(CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES))
   if(r.getUpper()<=30&&(slow==null||r.getLower()<slow.getLower()||
     r.getLower().equals(slow.getLower())&&r.getUpper()>slow.getUpper()))slow=r;
  app.logs.event("manual="+manual+" ns="+info.get(SENSOR_INFO_EXPOSURE_TIME_RANGE)+" ISO="+info.get(SENSOR_INFO_SENSITIVITY_RANGE)+" maxFrame="+maxFrame+" slow="+slow);
 }
 void prepare(){
  custom=null;plan=null;originalRate=live.get(CONTROL_AE_TARGET_FPS_RANGE);
  if(mode!=1)return;
  String stored=app.options.getString(app.hdrKey(),"");
  if(manual&&!stored.isEmpty())try{
   Hdr h=Hdr.parse(stored);validateHdr(h);custom=h;
  }catch(IllegalArgumentException e){app.note(e.getMessage());}
  if(manual&&(custom!=null||lastNs>0&&lastIso>0)){
   Range<Long> t=info.get(SENSOR_INFO_EXPOSURE_TIME_RANGE);
   Range<Integer> s=info.get(SENSOR_INFO_SENSITIVITY_RANGE);
   plan=new Bracket(Math.max(1,lastNs),Math.max(1,lastIso),t.getLower(),Math.min(maxFrame,t.getUpper()),s.getLower(),s.getUpper());
   if(custom!=null){custom.set(plan);app.logs.event("HDR manual shadows="+custom.shadows+" lights="+custom.lights);}
   app.logs.event("HDR target ns="+Arrays.toString(plan.times)+" ISO="+Arrays.toString(plan.iso));
  }
  if(slow!=null)try{
   live.set(CONTROL_AE_TARGET_FPS_RANGE,slow);
   session.setRepeatingRequest(live.build(),meter,ui);
  }catch(Exception e){live.set(CONTROL_AE_TARGET_FPS_RANGE,originalRate);app.logs.error("slow preview",e);}
 }
 boolean metered;
 CameraEngine(Main a){app=a;mgr=a.getSystemService(CameraManager.class);key=String.valueOf(a.id);}
 boolean required(){
  try{return MediaActionSound.mustPlayShutterSound();}catch(RuntimeException e){return true;}
 }
 Range<Integer> range(int target){
  Range<Integer> result=null;
  for(Range<Integer> r:info.get(CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES))
   if(r.getUpper()==target&&(result==null||r.getLower()>result.getLower()))result=r;
  return result;
 }
 static int area(Size s){return s.getWidth()*s.getHeight();}
 static String label(Size s){return String.format(Locale.US,"%s · %.1f MP",s,area(s)/1e6);}
 void start(){
  try{
   ui.postDelayed(deadline,6000);
   info=mgr.getCameraCharacteristics(key);
   capabilities();
   front=info.get(LENS_FACING)==LENS_FACING_FRONT;
   app.rotation=info.get(SENSOR_ORIENTATION);
   exposure=info.get(CONTROL_AE_COMPENSATION_RANGE);
   step=info.get(CONTROL_AE_COMPENSATION_STEP).floatValue();
   if(!Float.isFinite(step))step=0;
   for(int mode:info.get(CONTROL_AF_AVAILABLE_MODES))if(mode==CONTROL_AF_MODE_CONTINUOUS_PICTURE)hasAF=true;
   StreamConfigurationMap map=info.get(SCALER_STREAM_CONFIGURATION_MAP);
   sizes=new ArrayList<>(Arrays.asList(map.getOutputSizes(ImageFormat.JPEG)));
   sizes.removeIf(s->area(s)>16000000);
   sizes.sort((a,b)->Integer.compare(area(b),area(a)));
   String wanted=app.options.getString(app.sizeKey(),"");
   jpeg=Collections.min(sizes,Comparator.comparingDouble(s->s.toString().equals(wanted)?-1:Capture.score(s.getWidth(),s.getHeight(),12000000)));
   int fps=Integer.parseInt(app.options.getString(app.rateKey(),"0"));
   rate=range(fps);
   double ratio=(double)jpeg.getWidth()/jpeg.getHeight();
   List<Size> candidates=new ArrayList<>(Arrays.asList(map.getOutputSizes(SurfaceTexture.class)));
   candidates.removeIf(s->area(s)>2073600);
   preview=Collections.min(candidates,Comparator.comparingDouble(s->{
    long ns=map.getOutputMinFrameDuration(SurfaceTexture.class,s);
    return CameraChoices.previewScore(s.getWidth(),s.getHeight(),ratio,fps,ns);
   }));
   Range<Float> zoomRange=info.get(CONTROL_ZOOM_RATIO_RANGE);
   float lo=zoomRange==null?1:zoomRange.getLower(),hi=zoomRange==null?1:zoomRange.getUpper();
   ArrayList<Integer> stops=new ArrayList<>();
   for(int n=(int)Math.ceil(lo*100-0.0001);n<=Math.min(10000,Math.floor(hi*100+0.0001));n++)stops.add(n);
   if(stops.isEmpty())stops.add(100);
   app.dial.stops=stops;app.zoom=nearest(app.requestedZoom);app.requestedZoom=1;
   sound=new MediaActionSound();sound.load(MediaActionSound.SHUTTER_CLICK);
   app.logs.event("Camera2 open "+key+" preview="+preview+" jpeg="+jpeg+" fps="+rate+" zoom="+lo+".."+hi+" shutterRequired="+required());
   for(String pid:info.getPhysicalCameraIds()){
    try{CameraCharacteristics p=mgr.getCameraCharacteristics(pid);
     app.logs.event("physical "+pid+" focal="+Arrays.toString(p.get(LENS_INFO_AVAILABLE_FOCAL_LENGTHS))+" sensor="+p.get(SENSOR_INFO_PHYSICAL_SIZE));
    }catch(Exception ignored){}
   }
   app.logs.event("Camera2 FPS ranges "+Arrays.toString(info.get(CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)));
   mgr.openCamera(key,new CameraDevice.StateCallback(){
    public void onOpened(CameraDevice d){if(closed){d.close();return;}device=d;configure();}
    public void onDisconnected(CameraDevice d){d.close();fail("disconnect",null);}
    public void onError(CameraDevice d,int code){d.close();fail("device "+code,null);}
   },ui);
  }catch(Exception e){fail("open",e);}
 }
 int nearest(float value){
  List<Integer> l=app.dial.stops;
  return CameraChoices.nearest(l,value);
 }
 void configure(){
  try{
   SurfaceTexture st=app.view.getSurfaceTexture();
   st.setDefaultBufferSize(preview.getWidth(),preview.getHeight());
   app.aspect=(double)preview.getHeight()/preview.getWidth();app.fit();
   surface=new Surface(st);
   reader=ImageReader.newInstance(jpeg.getWidth(),jpeg.getHeight(),ImageFormat.JPEG,2);
   reader.setOnImageAvailableListener(this::receive,ui);
   live=device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
   live.addTarget(surface);
   CameraCaptureSession.StateCallback cb=new CameraCaptureSession.StateCallback(){
    public void onConfigured(CameraCaptureSession s){
     if(closed){s.close();return;}session=s;ready=true;
     app.adjust(0,0,0,0);
    }
    public void onConfigureFailed(CameraCaptureSession s){fail("session",null);}
   };
   SessionConfiguration config=new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
    Arrays.asList(new OutputConfiguration(surface),new OutputConfiguration(reader.getSurface())),app.getMainExecutor(),cb);
   if(rate!=null){live.set(CONTROL_AE_TARGET_FPS_RANGE,rate);config.setSessionParameters(live.build());}
   device.createCaptureSession(config);
  }catch(Exception e){fail("configure",e);}
 }
 void common(CaptureRequest.Builder b){
  b.set(CONTROL_AE_EXPOSURE_COMPENSATION,app.ev);
  if(info.get(CONTROL_ZOOM_RATIO_RANGE)!=null)b.set(CONTROL_ZOOM_RATIO,app.dial.ratio);
  if(hasAF)b.set(CONTROL_AF_MODE,CONTROL_AF_MODE_CONTINUOUS_PICTURE);
 }
 final CameraCaptureSession.CaptureCallback meter=new CameraCaptureSession.CaptureCallback(){
  public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest r,TotalCaptureResult v){
   if(closed)return;
   if(!metered){metered=true;ui.removeCallbacks(deadline);}
   long now=SystemClock.elapsedRealtime();
   if(now-lastMeter<600)return;lastMeter=now;
   Integer iso=v.get(CaptureResult.SENSOR_SENSITIVITY);
   Long ns=v.get(CaptureResult.SENSOR_EXPOSURE_TIME);
   if(ns!=null&&iso!=null&&pending==null){lastNs=ns;lastIso=iso;}
   String lens=v.get(CaptureResult.LOGICAL_MULTI_CAMERA_ACTIVE_PHYSICAL_ID);
   if(lens!=null&&!lens.equals(physical)){physical=lens;app.logs.event("active lens="+lens+" focal="+v.get(CaptureResult.LENS_FOCAL_LENGTH));}
   if(pending==null&&!app.comparing&&iso!=null&&ns!=null&&ns>0)app.status.setText((app.analyzer.subject==1&&app.options.contains(app.hdrKey())&&app.options.getBoolean("fusion",true)?"M ":"")+String.format(Locale.US,"%.2f×   EV %+.1f\nISO %d   1/%ds",app.dial.ratio,app.ev*step,iso,Math.max(1,Math.round(1e9/ns))));
  }
 };
 void apply(int delta){
  if(!ready)return;
  app.ev=exposure.clamp(app.ev);
  Main.ZoomDial dial=app.dial;
  app.zoom=app.clamp(app.zoom,0,dial.stops.size()-1);
  if(delta!=0)app.zoom=nearest(dial.stops.get(app.zoom)/100f*(float)Math.pow(1.2,delta));
  dial.ratio=dial.stops.get(app.zoom)/100f;
  dial.setVisibility(dial.stops.size()>1?0:8);dial.invalidate();
  app.refresh();
  if(lastZoom==app.zoom&&lastEv==app.ev){app.logs.event("grade="+Arrays.toString(app.grade));return;}
  try{
   common(live);
   session.setRepeatingRequest(live.build(),meter,ui);
   if(lastZoom!=app.zoom){app.view.removeCallbacks(app.zoomLog);app.view.postDelayed(app.zoomLog,220);}
   if(lastEv!=app.ev)app.logs.event("EV="+app.ev*step);
   lastZoom=app.zoom;lastEv=app.ev;
  }catch(Exception e){fail("repeat",e);}
 }
 void focus(float x,float y){
  if(!ready)return;
  try{
   Rect ar=info.get(SENSOR_INFO_ACTIVE_ARRAY_SIZE);
   if(front)x=1-x;
   float u=app.rotation==90?y:1-y,v=app.rotation==90?1-x:x;
   int w=ar.width(),h=ar.height(),radius=Math.min(w,h)/16;
   int cx=ar.left+app.clamp((int)(w*u),radius,w-radius);
   int cy=ar.top+app.clamp((int)(h*v),radius,h-radius);
   MeteringRectangle[] box={new MeteringRectangle(cx-radius,cy-radius,2*radius,2*radius,950)};
   if(info.get(CONTROL_MAX_REGIONS_AE)>0)live.set(CONTROL_AE_REGIONS,box);
   if(info.get(CONTROL_MAX_REGIONS_AF)>0)live.set(CONTROL_AF_REGIONS,box);
   session.setRepeatingRequest(live.build(),meter,ui);
   if(hasAF){
    live.set(CONTROL_AF_TRIGGER,CONTROL_AF_TRIGGER_START);
    session.capture(live.build(),null,ui);
    live.set(CONTROL_AF_TRIGGER,CONTROL_AF_TRIGGER_IDLE);
    ui.removeCallbacks(unlock);ui.postDelayed(unlock,2200);
   }
   app.logs.event("metering tap");
  }catch(Exception e){app.logs.error("focus",e);}
 }
 final Runnable unlock=this::releaseFocus;
 void releaseFocus(){
  if(!ready)return;
  try{live.set(CONTROL_AF_TRIGGER,CONTROL_AF_TRIGGER_CANCEL);session.capture(live.build(),null,ui);}
  catch(Exception e){app.logs.error("AF",e);}
  finally{live.set(CONTROL_AF_TRIGGER,CONTROL_AF_TRIGGER_IDLE);}
 };
 int mode,index,base,angle,ticket;
 int[] targets;
 byte[][] frames;
 CaptureRequest settling;
 int count;
 final Runnable settled=()->{if(settling!=null)capture();};
 void shoot(){
  if(!ready||app.busy)return;
  app.busy=true;pending=app.grade.clone();started=SystemClock.elapsedRealtime();
  angle=app.rotation;ticket=app.saveTicket;
  Scene sc=app.analyzer.scene;
  mode=app.analyzer.subject;
  if(mode!=1&&mode!=2&&!(mode==5&&sc!=null&&Subject.glare(sc)>.20))mode=0;
  if(!app.options.getBoolean("fusion",true))mode=0;
  base=app.ev;index=0;
  int low=base,high=base;
  if(mode==1||mode==5){
   if(step>0){
    low=exposure.clamp(base-Math.round(1.7f/step));
    high=exposure.clamp(base+Math.round(1.5f/step));
   }
   if((low>=base||high<=base)&&!(mode==1&&manual&&lastNs>0&&lastIso>0))mode=0;
  }
  prepare();
  targets=plan==null?new int[]{base,low,high}:new int[]{base,base,base,base};
  frames=new byte[targets.length][];
  app.logs.event("shutter "+app.dial.ratio+"x "+Arrays.toString(pending)+" fusion="+mode+" steps="+Arrays.toString(targets));
  if(mode!=0){ui.removeCallbacks(unlock);app.note(frames.length+"장 촬영 · 잠시 움직이지 마세요");}
  capture();
 }
 void bracket(){
  try{
   live.set(CONTROL_AE_EXPOSURE_COMPENSATION,targets[index]);
   count=0;settling=live.build();
   session.setRepeatingRequest(settling,new CameraCaptureSession.CaptureCallback(){
    public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest r,TotalCaptureResult v){
     if(closed||settling!=r)return;
     Integer state=v.get(CaptureResult.CONTROL_AE_STATE);
     if(++count>=4&&state!=null&&(state==CONTROL_AE_STATE_CONVERGED||state==CONTROL_AE_STATE_FLASH_REQUIRED))capture();
    }
   },ui);
   ui.postDelayed(settled,700);
  }catch(Exception e){app.logs.error("bracket",e);failed();}
 }
 void capture(){
  settling=null;ui.removeCallbacks(settled);
  if(closed||pending==null)return;
  if(mode!=0)app.status.setText((mode==2?"야경":"HDR")+" "+(index+1)+"/"+frames.length+"\n잠시 고정해 주세요");
  try{
   CaptureRequest.Builder b=device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
   common(b);b.addTarget(reader.getSurface());b.set(JPEG_ORIENTATION,0);b.set(JPEG_QUALITY,(byte)96);
   b.set(CONTROL_AE_EXPOSURE_COMPENSATION,targets[index]);
   if(plan!=null){
    b.set(CONTROL_AE_MODE,CONTROL_AE_MODE_OFF);
    b.set(SENSOR_EXPOSURE_TIME,plan.times[index]);
    b.set(SENSOR_SENSITIVITY,plan.iso[index]);
    b.set(SENSOR_FRAME_DURATION,Math.min(maxFrame,Math.max(33333334L,plan.times[index]+3000000L)));
   }else if(mode==1&&slow!=null)b.set(CONTROL_AE_TARGET_FPS_RANGE,slow);
   else if(mode!=0&&rate!=null)b.set(CONTROL_AE_TARGET_FPS_RANGE,rate);
   if(info.getAvailableCaptureRequestKeys().contains(CONTROL_ENABLE_ZSL))b.set(CONTROL_ENABLE_ZSL,mode==0);
   final int shot=index,token=ticket;
   session.capture(b.build(),new CameraCaptureSession.CaptureCallback(){
    public void onCaptureStarted(CameraCaptureSession s,CaptureRequest r,long timestamp,long frame){
     if(!closed&&CameraChoices.playSound(required(),app.options.getBoolean("quiet",false)))sound.play(MediaActionSound.SHUTTER_CLICK);
    }
    public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest r,TotalCaptureResult v){
     app.logs.event("still "+shot+" EV="+v.get(CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION)+" steps of "+step+" ISO="+v.get(CaptureResult.SENSOR_SENSITIVITY)+" ns="+v.get(CaptureResult.SENSOR_EXPOSURE_TIME));
    }
    public void onCaptureFailed(CameraCaptureSession s,CaptureRequest r,CaptureFailure f){
     if(!closed&&ticket==token&&pending!=null&&shot==index)failed();
    }
   },ui);
   ui.postDelayed(shotTimeout,6000);
  }catch(Exception e){app.logs.error("capture",e);failed();}
 }
 final Runnable shotTimeout=this::timeout;
 void timeout(){
  if(pending==null)return;
  app.logs.event("JPEG timeout");
  finish(false);
  app.close();ui.postDelayed(app::open,350);
 }
 void finish(boolean complete){
  ui.removeCallbacks(shotTimeout);ui.removeCallbacks(settled);settling=null;
  if(pending==null)return;
  int[] grade=pending;pending=null;
  byte[][] data=frames;frames=null;
  int m=mode,rotation=angle,id=ticket;long begin=started;
  if(data[0]!=null){
   if(m!=0&&!closed)app.status.setText("저장 중");
   Hdr profile=custom;
   app.worker.execute(()->app.save(data[0],grade,rotation,begin,complete&&m!=0&&data.length>1?data:null,m,id,profile));
  }else{app.busy=false;app.note("촬영 실패");}
  if(!closed&&m!=0){
   try{live.set(CONTROL_AE_TARGET_FPS_RANGE,originalRate);app.logs.event("restore fps="+originalRate);live.set(CONTROL_AE_EXPOSURE_COMPENSATION,base);session.setRepeatingRequest(live.build(),meter,ui);releaseFocus();}
   catch(Exception e){fail("restore",e);}
  }
 }
 void failed(){
  if(plan!=null&&pending!=null&&index==0&&!closed){
   ui.removeCallbacks(shotTimeout);plan=null;
   app.logs.event("manual rejected, single AE retry");
   targets=new int[]{base};frames=new byte[1][];
   capture();return;
  }
  finish(false);
 }
 void receive(ImageReader source){
  if(closed)return;
  try(Image image=source.acquireNextImage()){
   if(image==null||pending==null)return;
   ui.removeCallbacks(shotTimeout);
   ByteBuffer buffer=image.getPlanes()[0].getBuffer();
   byte[] data=new byte[buffer.remaining()];buffer.get(data);
   frames[index]=data;
   app.logs.event("JPEG "+index+" received "+(SystemClock.elapsedRealtime()-started)+"ms");
  }catch(Exception|OutOfMemoryError e){app.logs.error("reader",e);failed();return;}
  if(mode==0||index==frames.length-1)finish(true);
  else{index++;if(mode==2||plan!=null)capture();else bracket();}
 }
 void fail(String reason,Exception error){
  if(closed)return;
  if(error!=null)app.logs.error(reason,error);
  app.logs.event("Camera2 fallback "+reason);app.close();
  if(rate!=null&&rate.getUpper()>30){app.options.edit().putString(app.rateKey(),"0").apply();app.note("고속 미리보기 실패 · 자동으로 재시도");}
  else{app.legacy=true;app.id=front?1:0;app.zoom=0;app.note("호환 카메라로 전환합니다");}
  ui.postDelayed(app::open,350);
 }
 void close(){
  closed=true;ready=false;finish(false);ui.removeCallbacks(deadline);ui.removeCallbacks(unlock);ui.removeCallbacks(shotTimeout);
  if(session!=null)session.close();
  if(device!=null)device.close();
  if(reader!=null)reader.close();
  if(surface!=null)surface.release();
  if(sound!=null)sound.release();
 }
 void settings(){
  if(!ready||app.busy)return;
  boolean locked=required(),quiet=app.options.getBoolean("quiet",false);
  String[] items={"사진 · "+label(jpeg),"미리보기 · "+(rate==null?"자동":rate+" FPS"),
   "카메라 · "+key,"배율 선택","셔터음 · "+(locked?"기기에서 필수":quiet?"끔":"켬"),
   "명령 원문 기록 · "+(app.options.getBoolean("raw",false)?"켬":"끔"),"호환 모드로 전환","네온·야경·강한 술병 반사 다중 합성 · "+(app.options.getBoolean("fusion",true)?"켬":"끔")};
  new AlertDialog.Builder(app).setTitle("Camera2 설정").setItems(items,(d,n)->{
   if(closed)return;
   if(n==7){boolean on=!app.options.getBoolean("fusion",true);app.options.edit().putBoolean("fusion",on).apply();app.note(on?"다중 합성 켬":"한 장 촬영");return;}
   if(n==5){app.toggleRaw();return;}
   if(n==6){app.legacy=true;app.close();app.id=front?1:0;app.zoom=0;app.open();return;}
   if(n==4){
    if(required()){app.note("이 기기에서는 촬영음이 필요해요");return;}
    app.options.edit().putBoolean("quiet",!quiet).apply();app.note(quiet?"셔터음 켬":"셔터음 끔");return;
   }
   ArrayList<String> labels=new ArrayList<>(),values=new ArrayList<>();
   if(n==0){
    labels.add("자동 · 12 MP 우선");values.add("");
    for(Size size:sizes){labels.add(label(size));values.add(size.toString());}
   }else if(n==1){
    labels.add("자동");values.add("0");
    for(int f:new int[]{30,60})if(range(f)!=null){labels.add(f+" FPS 목표");values.add(""+f);}
   }else if(n==2){
    try{for(String name:mgr.getCameraIdList()){
     if(!name.matches("[0-9]{1,6}"))continue;
     CameraCharacteristics c=mgr.getCameraCharacteristics(name);
     labels.add((c.get(LENS_FACING)==LENS_FACING_FRONT?"전면 ":"후면 ")+name+" · "+Arrays.toString(c.get(LENS_INFO_AVAILABLE_FOCAL_LENGTHS))+" mm");values.add(name);
    }}catch(Exception e){app.logs.error("lenses",e);return;}
   }else{
    TreeSet<Integer> stops=new TreeSet<>();stops.add(app.dial.stops.get(0));
    for(int v:new int[]{60,100,200,300})if(app.dial.stops.contains(v))stops.add(v);
    for(int v:stops){labels.add(v/100f+"×");values.add(""+v);}
   }
   new AlertDialog.Builder(app).setTitle(items[n]).setItems(labels.toArray(new String[0]),(dlg,i)->{
    if(closed||app.busy)return;
    if(n<2)app.choose(n==0?app.sizeKey():app.rateKey(),values.get(i));
    else if(n==2)app.switchTo(Integer.parseInt(values.get(i)));
    else{app.remember();app.zoom=nearest(Integer.parseInt(values.get(i))/100f);app.adjust(0,0,0,0);}
   }).show();
  }).show();
 }
}
