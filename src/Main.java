package studio.chatcam.local;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import android.hardware.Camera;
import android.content.*;
import android.provider.MediaStore.Images.Media;
import android.net.Uri;
import java.io.*;
import java.util.*;

@SuppressWarnings("deprecation")
public class Main extends Activity implements TextureView.SurfaceTextureListener {
 Camera cam;
 CameraEngine engine;
 boolean legacy;
 float requestedZoom=1;
 boolean ready(){return cam!=null||(engine!=null&&engine.ready);}
 void switchTo(int next){
  close();requestedZoom=1;id=next;history.clear();analyzer.clearMode();lastTarget=-1;Arrays.fill(grade,0);ev=zoom=0;requestedZoom=1;refresh();open();
 }
 void toggleRaw(){
  if(options.getBoolean("raw",false)){
   options.edit().putBoolean("raw",false).apply();logs.dropRaw();note("원문 기록 중지 · 저장된 원문 삭제");return;
  }
  new AlertDialog.Builder(this).setTitle("명령 원문 기록")
   .setMessage("앞으로 입력한 문장이 기기 로그와 복사본에 포함됩니다. 개인정보는 입력하지 마세요. 끄면 기기 로그의 원문이 삭제됩니다.")
   .setPositiveButton("기록 켜기",(d,i)->options.edit().putBoolean("raw",true).apply()).setNegativeButton("취소",null).show();
 }
 Diagnostics logs;
 Analyzer analyzer;
 final Runnable zoomLog=()->{if(ready())logs.event("zoom "+this.dial.ratio+"x");};
 TextureView view;
 TextView status;
 EditText input;
 ZoomDial dial;
 class ZoomDial extends View {
  Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
  boolean expanded,moved;
  float down,base,ratio=1;
  List<Integer> stops=Collections.singletonList(100);
  Runnable fold=()->expand(false);
  ZoomDial(){super(Main.this);setContentDescription("줌 배율 · 좌우로 밀어서 조절");setClickable(true);}
  void expand(boolean on){
   expanded=on;
   FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)getLayoutParams();
   lp.width=on?-1:dp(84);lp.height=on?dp(76):dp(44);
   setLayoutParams(lp);invalidate();
  }
  void sync(Camera.Parameters p){
   if(p.isZoomSupported())stops=p.getZoomRatios();
   else stops=Collections.singletonList(100);
   ratio=stops.get(Math.min(zoom,stops.size()-1))/100f;
   setVisibility(stops.size()>1?VISIBLE:GONE);invalidate();
  }
  double range(){return Math.log(stops.get(stops.size()-1)/(double)stops.get(0));}
  float widthPx(){return Math.max(dp(120),getWidth()*.82f);}
  protected void onDraw(Canvas canvas){
   float cx=getWidth()/2f;
   pen.setColor(0xd5111c1e);
   canvas.drawRoundRect(0,0,getWidth(),getHeight(),dp(22),dp(22),pen);
   pen.setTextAlign(Paint.Align.CENTER);pen.setTextSize(dp(15));pen.setFakeBoldText(true);
   pen.setColor(0xff94f5d3);
   canvas.drawText(String.format(Locale.US,"%.1f×",ratio),cx,dp(expanded?21:27),pen);
   if(!expanded||range()<=0)return;
   pen.setTextSize(dp(11));pen.setFakeBoldText(false);pen.setStrokeWidth(dp(1));
   for(int i=0;i<=40;i++){
    double t=i/40.0;
    float x=cx+(float)(t-Math.log(ratio*100/stops.get(0))/range())*widthPx();
    pen.setColor(i%10==0?Color.WHITE:0x88ffffff);
    canvas.drawLine(x,dp(32),x,dp(i%10==0?48:41),pen);
    if(i%10==0)canvas.drawText(String.format(Locale.US,"%.1f",stops.get(0)/100.0*Math.exp(t*range())),x,dp(65),pen);
   }
   pen.setStrokeWidth(dp(3));pen.setColor(0xff94f5d3);canvas.drawLine(cx,dp(27),cx,dp(51),pen);
  }
  public boolean onTouchEvent(MotionEvent e){
   if(!ready()||busy||comparing)return true;
   switch(e.getActionMasked()){
    case MotionEvent.ACTION_DOWN:
     removeCallbacks(fold);down=e.getRawX();base=ratio;moved=false;expand(true);break;
    case MotionEvent.ACTION_MOVE:
     float dx=e.getRawX()-down;
     if(!moved&&Math.abs(dx)<dp(3))break;
     float target=Looks.zoom(100*base,dx,range(),widthPx());
     int next=0;
     for(int i=1;i<stops.size();i++)
      if(Math.abs(stops.get(i)-target)<Math.abs(stops.get(next)-target))next=i;
     if(next!=zoom){if(!moved)remember();moved=true;zoom=next;requestZoom();}
     break;
    case MotionEvent.ACTION_UP:
    case MotionEvent.ACTION_CANCEL:
     postDelayed(fold,moved?850:2400);break;
   }
   return true;
  }
 }
 int[] grade=new int[10];
 int selected,generation;
 ImageView graded;
 FrameLayout cameraLayer;
 Preview gpu;
 final int[] neutral=new int[10];
 void render(){
  logs.mode=!ready()?"idle":comparing||Arrays.equals(grade,neutral)?"direct":gpu==null?"CPU":"GPU";
  if(gpu!=null)gpu.draw(cameraLayer,bounds,comparing?neutral:grade);
 }
 boolean zoomPending;
 void requestZoom(){
  if(zoomPending)return;
  zoomPending=true;
  view.postOnAnimation(()->{
   zoomPending=false;
   if(ready()&&!busy&&!comparing)adjust(0,0,0,0);
  });
 }
 LinearLayout tools,chat;
 SeekBar slider;
 Button choice;
 final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
 protected void onDestroy(){if(analyzer!=null)analyzer.destroy();worker.shutdown();super.onDestroy();}
 boolean processing;
 long last;
 void refresh(){
  if(choice!=null&&tools.getVisibility()==View.VISIBLE){
   choice.setText(Grade.names[selected]+"  "+(grade[selected]>0?"+":"")+grade[selected]+" ▾");
   slider.setMax(selected<7?200:100);
   slider.setProgress(grade[selected]+(selected<7?100:0));
  }
  render();
  if(comparing||Arrays.equals(grade,neutral))graded.setVisibility(View.INVISIBLE);
 }
 void bindPreview(Camera.Size size,boolean front){
  final int w=size.width,h=size.height,angle=rotation,step=w>=1000?2:1;
  final int epoch=++generation;
  int[] pixels=new int[(w/step)*(h/step)];
  Bitmap[] frames=new Bitmap[3];
  int[] index={0};
  for(int i=0;i<3;i++)cam.addCallbackBuffer(new byte[w*h*3/2]);
  cam.setPreviewCallbackWithBuffer((data,source)->{
   if(data==null||source!=cam||epoch!=generation)return;
   long now=SystemClock.elapsedRealtime();
   if(processing||comparing||now-last<60||Arrays.equals(grade,new int[10])){
    source.addCallbackBuffer(data);return;
   }
   processing=true;last=now;
   int[] a=grade.clone();
   worker.execute(()->{
    Grade.preview(pixels,data,w,h,angle,front,step);
    Grade.apply(pixels,h/step,w/step,a);
    int slot=index[0]++%3;
    if(frames[slot]==null)frames[slot]=Bitmap.createBitmap(h/step,w/step,Bitmap.Config.ARGB_8888);
    Bitmap img=frames[slot];img.setPixels(pixels,0,h/step,0,0,h/step,w/step);
    runOnUiThread(()->{
     processing=false;
     if(source!=cam||generation!=epoch)return;
     source.addCallbackBuffer(data);
     if(!comparing&&Arrays.equals(a,grade)){
      graded.setImageBitmap(img);graded.setVisibility(View.VISIBLE);
     }
    });
   });
  });
 }
 void presets(){
  SharedPreferences prefs=getSharedPreferences("looks",0);
  ArrayList<String> items=new ArrayList<>(prefs.getAll().keySet());
  Collections.sort(items);items.add(0,"＋  현재 색감 저장");items.add(1,"사진에서 색감 가져오기");
  new AlertDialog.Builder(this).setTitle("내 프리셋").setItems(items.toArray(new String[0]),(dialog,index)->{
   if(index==0){
    savePreset(grade.clone());
   }else if(index==1){
    pickReference();
   }else{
    String key=items.get(index);
    new AlertDialog.Builder(this).setTitle(key).setPositiveButton("적용",(d,i)->{
     String[] values=prefs.getString(key,"").replaceAll("[^0-9,-]","").split(",");
     if(values.length!=10)return;
     logs.event("preset apply");analyzer.stopLive();remember();for(int j=0;j<10;j++)grade[j]=Integer.parseInt(values[j]);adjust(0,0,0,0);
    }).setNeutralButton("삭제",(d,i)->{logs.event("preset delete");prefs.edit().remove(key).apply();}).setNegativeButton("취소",null).show();
   }
  }).show();
 }
 void savePreset(int[] values){
  SharedPreferences prefs=getSharedPreferences("looks",0);
  EditText name=new EditText(this);name.setHint("프리셋 이름");name.setSingleLine();
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("색감 저장").setView(name)
   .setPositiveButton("저장",null).setNegativeButton("취소",null).show();
  dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String key=name.getText().toString().trim();
   if(key.isEmpty()||prefs.contains(key)){name.setError("새 이름을 입력해 주세요");return;}
   logs.event("preset save");prefs.edit().putString(key,Arrays.toString(values)).apply();
   dialog.dismiss();note("저장했어요");
  });
 }
 static final int PICK_REFERENCE=27;
 int[] referenceSource;
 boolean readingReference;
 void pickReference(){
  if(readingReference)return;
  if(!analyzer.available()){note("화면 분석 후 다시 선택해 주세요");return;}
  referenceSource=ReferenceLook.sample(analyzer.scene);
  Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
  try{startActivityForResult(pick,PICK_REFERENCE);}
  catch(ActivityNotFoundException e){referenceSource=null;note("사진 선택 화면을 열 수 없어요");}
 }
 @Override protected void onSaveInstanceState(Bundle state){
  super.onSaveInstanceState(state);
  state.putIntArray("referenceSource",referenceSource);
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=PICK_REFERENCE)return;
  int[] source=referenceSource;referenceSource=null;
  if(result!=RESULT_OK||data==null||data.getData()==null||source==null)return;
  Uri uri=data.getData();
  readingReference=true;
  worker.execute(()->{
   Bitmap photo=null;
   int[] values=null;
   try{
    photo=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,input)->{
     int width=info.getSize().getWidth(),height=info.getSize().getHeight();
     float scale=Math.min(1f,256f/Math.max(width,height));
     decoder.setTargetSize(Math.max(1,Math.round(width*scale)),Math.max(1,Math.round(height*scale)));
     decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
     decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
    });
    int width=photo.getWidth(),height=photo.getHeight();
    int[] pixels=new int[width*height];photo.getPixels(pixels,0,width,0,0,width,height);
    values=ReferenceLook.match(source,new Scene(pixels,width,height));
   }catch(IOException|RuntimeException e){
    logs.event("reference photo decode failed");
   }finally{if(photo!=null)photo.recycle();}
   int[] match=values;
   runOnUiThread(()->{
    readingReference=false;
    if(isDestroyed()||isFinishing())return;
    if(match==null){note("사진을 읽을 수 없어요");return;}
    showReference(match);
   });
  });
 }
 void showReference(int[] values){
  StringBuilder summary=new StringBuilder();
  for(int i=0;i<6;i++)summary.append(String.format(Locale.KOREA,"%s %+d\n",Grade.names[i],values[i]));
  new AlertDialog.Builder(this).setTitle("사진에서 추정한 색감").setMessage(summary.toString().trim())
   .setPositiveButton("적용",(d,i)->{
    if(busy||comparing){note("촬영이 끝난 뒤 다시 적용해 주세요");return;}
    analyzer.stopLive();remember();grade=values;lastTarget=-1;refresh();adjust(0,0,0,0);
    logs.event("reference look apply");
   }).setNeutralButton("프리셋 저장",(d,i)->savePreset(values))
   .setNegativeButton("취소",null).show();
 }
 boolean pendingGrade;
 void updateSlider(){
  if(pendingGrade)return;
  pendingGrade=true;
  view.postOnAnimation(()->{pendingGrade=false;refresh();});
 }
 void editor(LinearLayout root){
  tools=new LinearLayout(this);tools.setOrientation(1);root.addView(tools,-1,-2);
  LinearLayout line=row(tools);
  button(line,"항목",()->new AlertDialog.Builder(this).setTitle("보정 항목").setItems(Grade.names,(d,i)->{selected=i;refresh();}).show());
  choice=(Button)line.getChildAt(0);
  ((LinearLayout.LayoutParams)choice.getLayoutParams()).weight=2;
  button(line,"프리셋",this::presets);
  slider=new SeekBar(this);slider.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff94f5d3));
  tools.addView(slider,-1,dp(38));
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar s){analyzer.stopLive();remember();}
   public void onStopTrackingTouch(SeekBar s){logs.event("slider "+Grade.names[selected]+"="+grade[selected]);adjust(0,0,0,0);}
   public void onProgressChanged(SeekBar s,int value,boolean user){
    if(user){grade[selected]=value-(selected<7?100:0);updateSlider();}
   }
  });
  tools.setVisibility(View.GONE);refresh();
 }
 int id,ev,zoom,rotation;
 boolean active,busy;
 volatile int saveTicket;
 int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
 LinearLayout row(LinearLayout parent){
  LinearLayout r=new LinearLayout(this);
  r.setGravity(17);parent.addView(r,-1,-2);return r;
 }
 void button(LinearLayout r,String title,Runnable action){
  Button b=new Button(this);
  b.setText(title);b.setPadding(0,0,0,0);b.setTextSize(14);b.setTextColor(0xff94f5d3);
  b.setBackgroundColor(0);
  b.setOnClickListener(v->{logs.event("tap "+b.getText());action.run();});
  r.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
 }
 ArrayDeque<int[]> history=new ArrayDeque<>();
 boolean comparing;
 View ring;
 float zoomStart,span;
 RectF bounds=new RectF();
 android.graphics.drawable.GradientDrawable shape(int color,int stroke){
  android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
  d.setColor(color);d.setCornerRadius(dp(48));d.setStroke(dp(2),stroke);return d;
 }
 void remember(){
  if(history.size()>=32)history.removeLast();
  int[] snapshot=Arrays.copyOf(grade,26);analyzer.snapshot(snapshot);snapshot[10]=ev;snapshot[11]=zoom;history.push(snapshot);
 }
 void undo(){
  if(busy||comparing||!ready())return;
  if(history.isEmpty()){note("이전 설정이 없어요");return;}
  analyzer.stopLive();int[] old=history.pop();grade=Arrays.copyOf(old,10);ev=old[10];zoom=old[11];analyzer.restore(old);adjust(0,0,0,0);
 }
 void focus(float x,float y){
  if(!ready()||busy||!bounds.contains(x,y))return;
  ring.animate().cancel();ring.setX(x-dp(24));ring.setY(y-dp(24));ring.setAlpha(1);
  ring.animate().alpha(0).setStartDelay(550).setDuration(350).start();
  try{
   if(engine!=null){engine.focus((x-bounds.left)/bounds.width(),(y-bounds.top)/bounds.height());return;}
   cam.cancelAutoFocus();
   Camera.Parameters p=cam.getParameters();
   float u=(x-bounds.left)/bounds.width() * 2000-1000;
   float v=(y-bounds.top)/bounds.height() * 2000-1000;
   Camera.CameraInfo ci=new Camera.CameraInfo();Camera.getCameraInfo(id,ci);
   if(ci.facing==1)u=-u;
   int a=clamp((int)(rotation==90?v:-v),-880,880);
   int b=clamp((int)(rotation==90?-u:u),-880,880);
   List<Camera.Area> box=Collections.singletonList(new Camera.Area(new Rect(a-120,b-120,a+120,b+120),900));
   if(p.getMaxNumFocusAreas()>0)p.setFocusAreas(box);
   if(p.getMaxNumMeteringAreas()>0)p.setMeteringAreas(box);
   if(p.getSupportedFocusModes().contains("auto"))p.setFocusMode("auto");
   else if(p.getMaxNumFocusAreas()==0){note("이 렌즈는 고정 초점이에요");return;}
   cam.setParameters(p);
   logs.event("focus");cam.autoFocus((ok,c)->{logs.event("focus "+ok);if(!ok&&c==cam)note("초점을 다시 잡아 주세요");});
  }catch(Exception ex){logs.error("focus",ex);note("이 렌즈는 터치 초점을 지원하지 않아요");}
 }
 void gestures(){
  ScaleGestureDetector scale=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
   public boolean onScaleBegin(ScaleGestureDetector d){
    if(!ready()||busy||comparing)return false;
    if(dial.stops.size()<2)return false;
    zoomStart=dial.stops.get(zoom);span=Math.max(1,d.getCurrentSpan());remember();return true;
   }
   public boolean onScale(ScaleGestureDetector d){
    if(!ready()||busy)return false;
    List<Integer> ratios=dial.stops;
    float target=zoomStart*d.getCurrentSpan()/span;
    int next=0;
    for(int i=1;i<ratios.size();i++)if(Math.abs(ratios.get(i)-target)<Math.abs(ratios.get(next)-target))next=i;
    if(next!=zoom){zoom=next;requestZoom();}return true;
   }
  });
  GestureDetector tap=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
   public boolean onDown(MotionEvent e){return true;}
   public boolean onSingleTapUp(MotionEvent e){focus(e.getX(),e.getY());return true;}
  });
  view.setOnTouchListener((v,e)->{scale.onTouchEvent(e);tap.onTouchEvent(e);return true;});
 }
 public void onCreate(Bundle b){
  super.onCreate(b);logs=Diagnostics.get(this);options=getSharedPreferences("capture",0);
  if(b!=null)referenceSource=b.getIntArray("referenceSource");
  LinearLayout root=new LinearLayout(this);root.setOrientation(1);
  root.setBackgroundColor(0xff091214);
  root.setOnApplyWindowInsetsListener((v,i)->{
   v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
  status=new TextView(this);status.setTextColor(0xff94f5d3);status.setGravity(17);
  status.setText("CHATCAM     /     01");LinearLayout bar=row(root);
  status.setMaxLines(2);status.setTextSize(12);
  bar.addView(status,new LinearLayout.LayoutParams(0,dp(44),1));
  Button settingsButton=new Button(this);settingsButton.setText("설정");settingsButton.setPadding(0,0,0,0);
  settingsButton.setBackgroundColor(0xff163132);settingsButton.setTextColor(0xff94f5d3);
  settingsButton.setOnClickListener(v->settings());bar.addView(settingsButton,dp(54),dp(48));
  Button logButton=new Button(this);logButton.setText("로그");logButton.setPadding(0,0,0,0);
  logButton.setBackgroundColor(0xff102828);logButton.setTextColor(0xff94f5d3);
  logButton.setOnClickListener(v->logs.show(this));bar.addView(logButton,dp(60),dp(48));
  FrameLayout frame=new FrameLayout(this);
  root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
  view=new TextureView(this);view.setSurfaceTextureListener(this);
  cameraLayer=new FrameLayout(this);
  frame.addView(cameraLayer,-1,-1);
  if(Build.VERSION.SDK_INT>=33){
   try{gpu=new Preview();}catch(RuntimeException ex){logs.error("shader",ex);android.util.Log.w("ChatCam","CPU fallback",ex);}
  }
  cameraLayer.addView(view,new FrameLayout.LayoutParams(-1,-1,17));
  view.addOnLayoutChangeListener((v,l,t,r,bottom,a,c,d,e)->fit());
  graded=new ImageView(this);graded.setScaleType(ImageView.ScaleType.FIT_XY);
  frame.addView(graded,new FrameLayout.LayoutParams(-1,-1,17));
  ring=new View(this);ring.setAlpha(0);ring.setBackground(shape(0,0xff94f5d3));frame.addView(ring,dp(48),dp(48));
  chat=new LinearLayout(this);chat.setBackground(shape(0xdb10191a,0x304effce));chat.setPadding(dp(16),0,0,0);
  FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,dp(50),80);lp.setMargins(dp(12),0,dp(12),dp(8));frame.addView(chat,lp);
  input=new EditText(this);input.setSingleLine();input.setBackground(null);input.setHintTextColor(0xffbfcece);input.setHint("네온사인 + Natural");input.setTextSize(16);
  input.setImeOptions(6);input.setOnEditorActionListener((v,i,k)->{command();return true;});
  chat.addView(input,new LinearLayout.LayoutParams(0,-2,3));button(chat,"적용",this::command);
  dial=new ZoomDial();
  FrameLayout.LayoutParams zoomBox=new FrameLayout.LayoutParams(dp(84),dp(44),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
  zoomBox.setMargins(dp(14),0,dp(14),dp(66));frame.addView(dial,zoomBox);
  analyzer=new Analyzer(this,frame);
  editor(root);
  LinearLayout a=row(root);
  button(a,"보정",()->{
   boolean show=tools.getVisibility()!=View.VISIBLE;
   tools.setVisibility(show?View.VISIBLE:View.GONE);chat.setVisibility(show?View.GONE:View.VISIBLE);
   ((FrameLayout.LayoutParams)dial.getLayoutParams()).bottomMargin=dp(show?8:66);
   dial.requestLayout();refresh();
   ((Button)a.getChildAt(0)).setText(show?"채팅":"보정");
  });
  button(a,"실행 취소",this::undo);
  button(a,"원본 꾹",()->{});
  a.getChildAt(2).setOnTouchListener((v,e)->{
   if(e.getActionMasked()==0&&ready()&&!busy){
    logs.event("compare start");comparing=true;render();graded.setVisibility(View.INVISIBLE);status.setText("원본 색감   ·   노출 유지");
   }else if(e.getActionMasked()==1||e.getActionMasked()==3){
    logs.event("compare end");comparing=false;refresh();adjust(0,0,0,0);
   }return true;
  });
  button(a,"초기화",this::reset);
  LinearLayout z=row(root);z.setPadding(0,dp(6),0,dp(10));
  button(z,"−",()->adjust(0,0,0,-1));button(z,"＋",()->adjust(0,0,0,1));
  FrameLayout shutter=new FrameLayout(this);shutter.setBackground(shape(0,Color.WHITE));
  View dot=new View(this);dot.setBackground(shape(Color.WHITE,0));shutter.addView(dot,new FrameLayout.LayoutParams(dp(64),dp(64),17));
  shutter.setContentDescription("촬영");shutter.setOnClickListener(v->{if(!comparing)shoot();});
  z.addView(shutter,dp(76),dp(76));
  button(z,"카메라 전환",()->{
   if(engine!=null&&!busy&&!comparing){switchTo(engine.front?0:1);return;}
   if(!busy&&!comparing&&Camera.getNumberOfCameras()>0){close();id=(id+1)%Camera.getNumberOfCameras();history.clear();analyzer.clearMode();lastTarget=-1;Arrays.fill(grade,0);ev=zoom=0;refresh();open();}
  });
  ((LinearLayout.LayoutParams)z.getChildAt(3).getLayoutParams()).weight=2;
  gestures();
  setContentView(root);
  if(checkSelfPermission("android.permission.CAMERA")!=0)requestPermissions(new String[]{"android.permission.CAMERA"},1);
 }
 void note(String s){Toast.makeText(this,s,0).show();}
 int lastTarget=-1,lastDirection=1;
 String hdrKey(){return "hdr."+id;}
 void hdrCommand(String raw){
  String s=Hdr.normalize(raw),key=hdrKey(),old=options.getString(key,"");
  SharedPreferences presets=getSharedPreferences("hdrProfiles"+id,0);
  if(s.equals("HDR초기화")||s.equals("HDR자동")){
   options.edit().remove(key).apply();logs.event("HDR auto");note("네온 HDR 자동 복원");return;
  }
  if(s.equals("HDR")||s.equals("HDR확인")){
   String status=options.getBoolean("fusion",true)?"네온사인 모드 전용":"다중 합성 꺼짐";
   new AlertDialog.Builder(this).setTitle(status).setMessage((old.isEmpty()?"자동":old)+"\n\nHDR저장 이름 · HDR불러오기 이름\nHDR초기화 · HDR1 광원 / 2 기준 / 3·4 배경\n저장 목록  "+presets.getAll().keySet()).setPositiveButton("닫기",null).show();return;
  }
  try{
   if(s.startsWith("HDR저장")){
    String name=s.substring("HDR저장".length());
    if(name.isEmpty()||old.isEmpty())throw new IllegalArgumentException("수동 설정 후 HDR저장 이름 입력");
    if(presets.contains(name))throw new IllegalArgumentException("이미 있는 이름입니다");
    presets.edit().putString(name,old).apply();note("HDR 저장 완료");return;
   }
   if(engine==null||!engine.manual)throw new IllegalArgumentException("수동 노출 지원 Camera2 렌즈가 필요합니다");
   String text=old+" "+raw;
   if(s.startsWith("HDR불러오기")){
    text=presets.getString(s.substring("HDR불러오기".length()),null);
    if(text==null)throw new IllegalArgumentException("HDR 저장 이름을 확인하세요");
   }
   Hdr h=Hdr.parse(text);engine.validateHdr(h);
   if(analyzer.subject!=1&&!analyzer.available())throw new IllegalArgumentException("장면 분석 후 다시 적용하세요");
   options.edit().putString(key,h.toString()).putBoolean("fusion",true).apply();
   if(analyzer.subject!=1)analyzer.select(1,0,100,null);
   logs.event("HDR custom "+h.toString().replace('\n',' '));
   new AlertDialog.Builder(this).setTitle("네온 HDR 수동 적용").setMessage(h+"\n\n촬영 시 적용 · EV는 미리보기에만 반영\nHDR초기화로 자동 복원").setPositiveButton("확인",null).show();
  }catch(IllegalArgumentException e){input.setText(raw);input.setSelection(raw.length());note(e.getMessage());}
 }
 void command(){
  String original=input.getText().toString();String s=original.replace(" ","");
  if(busy||comparing||!ready())return;
  if(options.getBoolean("raw",false)){
   String clean=original.replaceAll("[\\p{Cntrl}\\p{Cf}\\p{Zl}\\p{Zp}]"," ");
   logs.event("RAW "+clean.substring(0,Math.min(120,clean.length())));
  }
  logs.event("command submit");input.setText("");
  ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(input.getWindowToken(),0);
  if(Hdr.normalize(s).matches(".*(HDR|암부합성|광원보호).*")){hdrCommand(original);return;}
  if(s.matches(".*(해상도|프레임|fps|FPS|촬영설정).*")){settings();return;}
  if(s.matches(".*(취소|되돌|이전|아까처럼).*")){undo();return;}
  if(s.contains("프리셋")){if(!analyzer.command(s))presets();return;}
  if(s.matches(".*(초기화|리셋|전체초기).*|원래대로|원래|초기")){reset();return;}
  if(analyzer.command(s))return;
  int autoMode=Scene.match(s);
  if(autoMode!=0){analyzer.apply(autoMode);return;}
  Camera.Parameters p=engine==null?cam.getParameters():null;
  float unit=engine!=null?engine.step:p.getExposureCompensationStep();
  Korean result=new Korean(s,grade,ev,unit,
     engine!=null?engine.exposure.getLower():p.getMinExposureCompensation(),engine!=null?engine.exposure.getUpper():p.getMaxExposureCompensation(),zoom,dial.stops,lastTarget,lastDirection);
  if(!result.found){logs.event("command unmatched");input.setText(original);input.setSelection(original.length());note("인식 실패 · 채도 낮춰 / 2배 확대 / 색온도 30");return;}
  StringJoiner msg=new StringJoiner("  ·  ");
  for(int i=0;i<10;i++)if(grade[i]!=result.values[i])msg.add(Grade.names[i]+" "+result.values[i]);
  if(ev!=result.exposure)msg.add(String.format(Locale.US,"EV %+.1f",result.exposure*unit));
  if(zoom!=result.zoom)msg.add(String.format(Locale.US,"%.2f×",dial.stops.get(result.zoom)/100f));
  logs.event("command "+msg+" limited="+result.limited);lastTarget=result.last;lastDirection=result.sign;
  if(msg.length()==0){note(result.limited?"조절 범위 끝이에요":"이미 같은 설정이에요");return;}
  analyzer.stopLive();remember();grade=result.values;if(ev!=result.exposure)analyzer.manualExposure();ev=result.exposure;zoom=result.zoom;
  if(lastTarget>=0&&lastTarget<10)selected=lastTarget;
  adjust(0,0,0,0);note(msg.toString());
 }
 void reset(){if(busy||comparing||!ready())return;remember();analyzer.clearMode();lastTarget=-1;Arrays.fill(grade,0);ev=0;zoom=engine==null?0:engine.nearest(1);refresh();adjust(0,0,0,0);}
 int clamp(int x,int low,int high){return Math.max(low,Math.min(high,x));}
 void adjust(int e,int w,int c,int z){
  if(!ready()||busy)return;
  if(comparing)return;
  if((e|w|c|z)!=0)remember();
  if(engine!=null){engine.apply(z);return;}
  try{
   Camera.Parameters p=cam.getParameters();
   int oldEv=p.getExposureCompensation(),oldZoom=p.isZoomSupported()?p.getZoom():0;
   ev=clamp(ev+e*Math.max(1,Math.round(.5f/Math.max(.1f,p.getExposureCompensationStep()))),p.getMinExposureCompensation(),p.getMaxExposureCompensation());
   if(p.getMaxExposureCompensation()>0)p.setExposureCompensation(ev);
   float ratio=1;
   if(p.isZoomSupported()){
    zoom=clamp(zoom+z*Math.max(1,p.getMaxZoom()/20),0,p.getMaxZoom());
    p.setZoom(zoom);ratio=p.getZoomRatios().get(zoom)/100f;
   }
   if(oldEv!=ev||oldZoom!=zoom)cam.setParameters(p);
   dial.sync(p);
   if(oldZoom!=zoom){view.removeCallbacks(zoomLog);view.postDelayed(zoomLog,220);}
   if(oldZoom==zoom||oldEv!=ev)logs.event("EV="+(ev*p.getExposureCompensationStep())+" grade="+Arrays.toString(grade));
   grade[0]=clamp(grade[0]+20*w,-100,100);grade[2]=clamp(grade[2]+20*c,-100,100);
   refresh();
   status.setText(String.format(Locale.US,"%.1f×  EV %+.1f  온기 %+d  채도 %+d",ratio,ev*p.getExposureCompensationStep(),grade[0],grade[2]));
  }catch(Exception ex){logs.error("adjust",ex);note("카메라 설정을 확인해 주세요");}
 }
 double aspect=0.75;
 void fit(){
  float a=view.getWidth()/(float)Math.max(1,view.getHeight());
  if(a<=0||view.getHeight()==0)return;
  Matrix m=new Matrix();m.setScale((float)Math.min(1,aspect/a),(float)Math.min(1,a/aspect),view.getWidth()/2f,view.getHeight()/2f);
  m.postTranslate(0,-Math.max(0,(float)(view.getHeight()-view.getWidth()/aspect)/2));bounds.set(0,0,view.getWidth(),view.getHeight());m.mapRect(bounds);if(engine!=null&&engine.front)m.postScale(-1,1,view.getWidth()/2f,0);view.setTransform(m);graded.setPivotX(0);graded.setPivotY(0);graded.setScaleX(bounds.width()/view.getWidth());graded.setScaleY(bounds.height()/view.getHeight());graded.setTranslationX(bounds.left);graded.setTranslationY(bounds.top);render();
 }
 SharedPreferences options;
 boolean fallback;
 String sizeKey(){return "size"+id;}
 String rateKey(){return "fps"+id;}
 static String dims(Camera.Size s){return s.width+"x"+s.height;}
 static int area(Camera.Size s){return s.width*s.height;}
 static String label(Camera.Size s){return String.format(Locale.US,"%s  ·  %.1f MP",dims(s),area(s)/1e6);}
 static int[] fps(Camera.Parameters p,int target){
  int[] best=null;
  for(int[] r:p.getSupportedPreviewFpsRange())if(r[1]==target*1000&&(best==null||r[0]>best[0]))best=r;
  return best;
 }
 void choose(String key,String value){
  if(!ready()||busy)return;
  if(engine!=null)requestedZoom=dial.ratio;
  logs.event("request "+key+"="+value);
  options.edit().putString(key,value).apply();close();open();
 }
 void settings(){
  if(busy){note("저장 후 다시 시도해 주세요");return;}
  if(engine!=null){engine.settings();return;}
  if(cam==null){open();return;}
  Camera.Parameters p=cam.getParameters();
  int[] range=new int[2];p.getPreviewFpsRange(range);
  String[] menu={"사진  ·  "+label(p.getPictureSize()),"미리보기  ·  "+range[0]/1000+"–"+range[1]/1000+" FPS","카메라 선택  ·  "+id,"명령 원문 기록 · "+(options.getBoolean("raw",false)?"켬":"끔"),"Camera2 재시도"};
  new AlertDialog.Builder(this).setTitle("촬영 설정").setItems(menu,(d,n)->{
   if(n==3){toggleRaw();return;}
   if(n==4){legacy=false;close();open();return;}
   ArrayList<String> titles=new ArrayList<>(),values=new ArrayList<>();
   String key=n==0?sizeKey():rateKey();
   if(n==0){
    titles.add("자동  ·  12 MP 우선");values.add("");
    List<Camera.Size> sizes=new ArrayList<>(p.getSupportedPictureSizes());
    sizes.sort((a,b)->Integer.compare(area(b),area(a)));
    for(Camera.Size size:sizes)if(area(size)<=16000000){
     titles.add(label(size));values.add(dims(size));
    }
   }else if(n==1){
    titles.add("자동");values.add("0");
    for(int rate:new int[]{30,60}){
     int[] r=fps(p,rate);
     if(r!=null){titles.add((r[0]==r[1]?"":"최대 ")+rate+" FPS");values.add(""+rate);}
    }
   }else{
    for(int i=0;i<Camera.getNumberOfCameras();i++){
     Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(i,info);
     titles.add((info.facing==0?"후면":"전면")+"  ·  "+i);
    }
   }
   new AlertDialog.Builder(this).setTitle(n==0?"사진 크기 · 최대 16 MP":n==1?"지원 미리보기 속도":"선택 가능한 카메라")
    .setItems(titles.toArray(new String[0]),(dlg,k)->{
     if(n!=2)choose(key,values.get(k));
     else if(id!=k&&!busy){close();id=k;history.clear();analyzer.clearMode();ev=zoom=0;open();}
    }).show();
  }).show();
 }
 void inventory(){
  try{
   android.hardware.camera2.CameraManager manager=getSystemService(android.hardware.camera2.CameraManager.class);
   for(String name:manager.getCameraIdList()){
    android.hardware.camera2.CameraCharacteristics c=manager.getCameraCharacteristics(name);
    android.hardware.camera2.params.StreamConfigurationMap map=c.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
    android.util.Size max=null;
    if(map!=null&&map.getOutputSizes(ImageFormat.JPEG)!=null)
     for(android.util.Size s:map.getOutputSizes(ImageFormat.JPEG))
      if(max==null||s.getWidth()*s.getHeight()>max.getWidth()*max.getHeight())max=s;
    logs.event("camera2 id="+name+" facing="+c.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING)+
      " focalMM="+Arrays.toString(c.get(android.hardware.camera2.CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))+
      " physical="+c.getPhysicalCameraIds()+" jpegMax="+max+" fps="+Arrays.toString(c.get(android.hardware.camera2.CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)));
   }
  }catch(Exception ex){logs.error("inventory",ex);}
 }
 void open(){
  if(!active||!view.isAvailable()||engine!=null||cam!=null||checkSelfPermission("android.permission.CAMERA")!=0)return;
  if(!legacy&&gpu!=null&&Build.VERSION.SDK_INT>=33){
   engine=new CameraEngine(this);engine.start();return;
  }
  try{
   Camera.CameraInfo info=new Camera.CameraInfo();Camera.getCameraInfo(id,info);
   rotation=info.orientation;
   cam=Camera.open(id);
   cam.setDisplayOrientation(info.facing==1?(360-rotation)%360:rotation);
   Camera.Parameters p=cam.getParameters();
   String requested=options.getString(sizeKey(),"");
   int rate=Integer.parseInt(options.getString(rateKey(),"0"));
   List<Camera.Size> available=p.getSupportedPictureSizes();
   Camera.Size chosen=null;
   StringJoiner sizes=new StringJoiner(",");
   double best=Double.MAX_VALUE;
   for(Camera.Size size:available){
    sizes.add(dims(size));
    if(area(size)>16000000)continue;
    double score=dims(size).equals(requested)?-1:Capture.score(size.width,size.height,fallback?2800000:12000000);
    if(score<best){chosen=size;best=score;}
   }
   if(chosen==null)throw new IllegalStateException("JPEG size");
   final Camera.Size pic=chosen;
   Camera.Size pre=Collections.min(p.getSupportedPreviewSizes(),Comparator.comparingDouble(s->Math.abs(s.width-1440)+10000*Math.abs(s.width/(double)s.height-pic.width/(double)pic.height)));
   int[] target=fps(p,rate);
   if(rate>0&&target!=null)p.setPreviewFpsRange(target[0],target[1]);
   p.setPreviewFormat(ImageFormat.NV21);p.setPreviewSize(pre.width,pre.height);p.setPictureSize(pic.width,pic.height);
   p.setJpegQuality(96);
   if(p.getSupportedFocusModes().contains("continuous-picture"))p.setFocusMode("continuous-picture");
   logs.event("supported jpeg="+sizes+" fps="+Arrays.deepToString(p.getSupportedPreviewFpsRange().toArray())+" focalMM="+p.getFocalLength());
   cam.setErrorCallback((code,c)->logs.event("camera error "+code));
   cam.setParameters(p);p=cam.getParameters();pre=p.getPreviewSize();
   int[] actual=new int[2];p.getPreviewFpsRange(actual);
   aspect=pre.height/(double)pre.width;fit();
   logs.event("open "+id+" "+(info.facing==1?"front":"back")+" preview="+dims(pre)+" jpeg="+dims(p.getPictureSize())+" fps="+Arrays.toString(actual)+" pipeline="+(gpu==null?"CPU":"GPU"));
   cam.setPreviewTexture(view.getSurfaceTexture());if(gpu==null)bindPreview(pre,info.facing==1);cam.startPreview();adjust(0,0,0,0);
   if(!scanned){scanned=true;worker.execute(this::inventory);}
   if(fallback||!dims(pic).equals(dims(p.getPictureSize()))||(rate>0&&actual[1]!=rate*1000))note("지원되는 설정으로 변경했어요 · "+label(p.getPictureSize()));
   if(fallback)options.edit().putString(sizeKey(),dims(p.getPictureSize())).apply();
  }catch(Exception e){
   logs.error("open",e);boolean retry=cam!=null&&!fallback;close();
   if(retry){options.edit().remove(sizeKey()).remove(rateKey()).apply();fallback=true;try{open();}finally{fallback=false;}return;}
   status.setText("카메라 권한과 사용 상태 확인");
  }
 }
 boolean scanned;
 void shoot(){
  if(busy)return;saveTicket++;
  if(engine!=null){engine.shoot();return;}
  if(cam==null){open();return;}
  if(busy)return;
  long started=SystemClock.elapsedRealtime();logs.event("shutter "+dial.ratio+"x "+Arrays.toString(grade));busy=true;int[] paint=grade.clone();int angle=rotation;
  try{cam.takePicture(null,null,(data,source)->{
   if(source!=cam)return;
   logs.event("JPEG received "+(SystemClock.elapsedRealtime()-started)+"ms");try{cam.startPreview();}catch(Exception ex){logs.error("restart",ex);close();}
   new Thread(()->save(data,paint,angle,started)).start();
  });}catch(Exception e){logs.error("shoot",e);busy=false;note("촬영 실패");}
 }
 void save(byte[] bytes,int[] paint,int angle,long started){
  save(bytes,paint,angle,started,null,0,saveTicket,null);
 }
 boolean neon(Bitmap src,byte[][] frames,int[] a,int[] b,int w,int h,Hdr hdr){
  int cols=(w+31)/32,used=0;
  boolean[] mask=new boolean[cols*((h+31)/32)];
  int[] rows=new int[w*32];
  for(int k=1;k<frames.length;k++){
   Bitmap tmp=BitmapFactory.decodeByteArray(frames[k],0,frames[k].length);
   frames[k]=null;
   if(tmp==null)continue;
   try{
    if(tmp.getWidth()!=w||tmp.getHeight()!=h)continue;
    tmp.getPixels(b,0,w,0,0,w,h);
   }finally{tmp.recycle();}
   int[] shift=Fusion.align(a,b,w,h);
   logs.event("HDR shift "+k+" "+Arrays.toString(shift));
   if(shift==null)continue;
   int dx=shift[0],dy=shift[1];
   Arrays.fill(mask,false);
   int rejected=Fusion.motion(a,b,w,h,shift,mask,k);
   logs.event("HDR motion tiles="+rejected+"/"+mask.length);
   used++;
   for(int y0=0;y0<h;y0+=32){
    int end=Math.min(h,y0+32);
    src.getPixels(rows,0,w,0,y0,w,end-y0);
    for(int y=y0;y<end;y++)for(int x=0;x<w;x++){
     int pos=(y-y0)*w+x,i=y*w+x;
     int weight=Fusion.confidence(mask,cols,x,y);
     if(weight==0)continue;
     int before=rows[pos];
     if(x+dx<=0||x+dx>=w-1||y+dy<=0||y+dy>=h-1)continue;
     int j=i+dy*w+dx;
     if(k==1)rows[pos]=Fusion.pixel(a[i],b[j],1,1);
     else if(Fusion.y(a[i])<140)rows[pos]=Fusion.shadow(a[i],rows[pos],Fusion.smooth(b,j,w));
     if(hdr!=null)rows[pos]=hdr.mix(before,rows[pos],weight,k);
     else if(weight<256)rows[pos]=Fusion.blend(before,rows[pos],weight);
    }
    src.setPixels(rows,0,w,0,y0,w,end-y0);
   }
  }
  logs.event("HDR aligned="+used+"/"+(frames.length-1));
  return used>0;
 }
 boolean fuse(Bitmap src,byte[][] frames,int mode,Hdr hdr){
  int w=src.getWidth(),h=src.getHeight();
  int[] a=new int[w*h],b=new int[w*h];
  src.getPixels(a,0,w,0,0,w,h);
  if(mode==1){
   try{return neon(src,frames,a,b,w,h,hdr);}
   catch(RuntimeException|OutOfMemoryError e){src.setPixels(a,0,w,0,0,w,h);throw e;}
  }
  int[][] shifts=new int[3][];
  // Both alignments use the untouched anchor.
  for(int i=1;i<=2;i++){
   Bitmap tmp=BitmapFactory.decodeByteArray(frames[i],0,frames[i].length);
   if(tmp==null)return false;
   try{
    if(tmp.getWidth()!=w||tmp.getHeight()!=h)return false;
    tmp.getPixels(b,0,w,0,0,w,h);
   }finally{tmp.recycle();}
   shifts[i]=Fusion.align(a,b,w,h);
   logs.event("fusion shift "+i+" "+Arrays.toString(shifts[i]));
   if(shifts[i]==null)return false;
   if(i==2)Fusion.merge(a,b,w,h,shifts[i],mode,i);
  }
  Bitmap tmp=BitmapFactory.decodeByteArray(frames[1],0,frames[1].length);
  if(tmp==null)return false;
  try{tmp.getPixels(b,0,w,0,0,w,h);}finally{tmp.recycle();}
  Fusion.merge(a,b,w,h,shifts[1],mode,1);
  src.setPixels(a,0,w,0,0,w,h);
  return true;
 }
 void save(byte[] bytes,int[] paint,int angle,long started,byte[][] frames,int mode,int ticket,Hdr hdr){
  Uri uri=null;ContentResolver resolver=getContentResolver();
  try{
   BitmapFactory.Options opt=new BitmapFactory.Options();opt.inMutable=true;
   Bitmap src=BitmapFactory.decodeByteArray(bytes,0,bytes.length,opt);
   logs.event("decoded "+src.getWidth()+"x"+src.getHeight()+" bytes="+bytes.length);
   boolean fused=false;
   if(frames!=null){
    try{fused=fuse(src,frames,mode,hdr);}
    catch(Exception|OutOfMemoryError e){logs.error("fusion",e);}
    finally{Arrays.fill(frames,null);}
    logs.event("fusion mode="+mode+" merged="+fused);
   }
   final String result=fused?(mode==2?"야경 3장 합성":"HDR 합성"):mode!=0?"기준 사진":"사진";
   Matrix m=new Matrix();m.setRotate(src.getWidth()>src.getHeight()?angle:0);
   RectF rect=new RectF(0,0,src.getWidth(),src.getHeight());m.mapRect(rect);m.postTranslate(-rect.left,-rect.top);
   Bitmap dst=src;
   if(!m.isIdentity()){
    dst=Bitmap.createBitmap(Math.round(rect.width()),Math.round(rect.height()),Bitmap.Config.ARGB_8888);
    new Canvas(dst).drawBitmap(src,m,null);src.recycle();
   }
   if(!Arrays.equals(paint,new int[10])){
    int w=dst.getWidth(),h=dst.getHeight();
    int[] pixels=new int[w*h];dst.getPixels(pixels,0,w,0,0,w,h);
    Grade.apply(pixels,w,h,paint);dst.setPixels(pixels,0,w,0,0,w,h);
   }
   ContentValues v=new ContentValues();v.put(Media.DISPLAY_NAME,"ChatCam_"+System.currentTimeMillis()+".jpg");
   v.put(Media.MIME_TYPE,"image/jpeg");v.put(Media.RELATIVE_PATH,"Pictures/ChatCam");v.put(Media.IS_PENDING,1);
   uri=resolver.insert(Media.EXTERNAL_CONTENT_URI,v);
   try(OutputStream out=resolver.openOutputStream(uri)){
    if(!dst.compress(Bitmap.CompressFormat.JPEG,94,out))throw new IOException();
   }
   logs.event("output "+dst.getWidth()+"x"+dst.getHeight());dst.recycle();v.clear();v.put(Media.IS_PENDING,0);resolver.update(uri,v,null,null);
   logs.event("saved total="+(SystemClock.elapsedRealtime()-started)+"ms");runOnUiThread(()->note(result+" 저장 완료"));
  }catch(Exception|OutOfMemoryError e){logs.error("save",e);
   runOnUiThread(()->note("저장 실패"));if(uri!=null)resolver.delete(uri,null,null);
  }finally{runOnUiThread(()->{if(ticket==saveTicket)busy=false;});}
 }
 void close(){if(analyzer!=null)analyzer.reset();if(engine!=null){requestedZoom=engine.ready?dial.ratio:1;engine.close();engine=null;logs.event("Camera2 close");}view.removeCallbacks(zoomLog);logs.mode="idle";if(cam!=null)logs.event("close");generation++;graded.setVisibility(View.INVISIBLE);comparing=false;if(cam!=null){cam.release();cam=null;}busy=false;}
 public void onRequestPermissionsResult(int r,String[] p,int[] g){if(g.length>0&&g[0]==0)open();else status.setText("앱 설정에서 카메라 권한을 허용해 주세요");}
 protected void onResume(){super.onResume();logs.resume();active=true;open();}
 protected void onPause(){active=false;close();logs.pause();super.onPause();}
 public void onSurfaceTextureAvailable(SurfaceTexture s,int w,int h){open();}
 public boolean onSurfaceTextureDestroyed(SurfaceTexture s){close();return true;}
 public void onSurfaceTextureSizeChanged(SurfaceTexture s,int w,int h){}
 public void onSurfaceTextureUpdated(SurfaceTexture s){logs.frame();if(analyzer!=null)analyzer.frame();}
}
