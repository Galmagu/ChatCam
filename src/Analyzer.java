package studio.chatcam.local;

import android.app.AlertDialog;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Analyzer {
 final Main a;
 final Handler ui=new Handler(Looper.getMainLooper());
 final HandlerThread thread=new HandlerThread("ChatCam-Scene");
 final Handler queue;
 final TextView badge;
 final Bitmap buffer=Bitmap.createBitmap(128,96,Bitmap.Config.ARGB_8888);
 final int[] pixels=new int[128*96];
 Scene scene;
 boolean working,texture;
 int epoch;
 long next,at,lastReport;
 Analyzer(Main app,FrameLayout frame){
  a=app;thread.start();queue=new Handler(thread.getLooper());
  LinearLayout row=new LinearLayout(a);
  row.setGravity(Gravity.CENTER_VERTICAL);
  row.setBackground(a.shape(0xdb0b191c,0x4494f5d3));
  FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(-2,a.dp(44),Gravity.TOP|Gravity.START);
  box.setMargins(a.dp(12),a.dp(12),0,0);
  frame.addView(row,box);
  TextView button=new TextView(a);button.setText("자동 보정");button.setGravity(17);
  button.setTextColor(0xff092222);button.setTextSize(14);button.setTypeface(Typeface.DEFAULT_BOLD);
  button.setBackground(a.shape(0xff94f5d3,0));row.addView(button,a.dp(90),-1);
  button.setOnClickListener(v->apply(Scene.AUTO));
  badge=new TextView(a);badge.setText("분석 중");badge.setTextSize(13);badge.setGravity(17);
  badge.setTextColor(Color.WHITE);badge.setPadding(a.dp(12),0,a.dp(14),0);
  row.addView(badge,-2,-1);badge.setOnClickListener(v->apply(Scene.INFO));
 }
 void reset(){
  epoch++;scene=null;next=0;texture=false;badge.setText("분석 중");
 }
 void destroy(){reset();thread.quitSafely();}
 void frame(){
  long now=SystemClock.elapsedRealtime();
  if(working||now<next||!a.ready()||a.busy||a.comparing||!a.active)return;
  working=true;next=now+500;
  int token=epoch,zoom=a.zoom,ev=a.ev;
  Surface source=a.engine==null?null:a.engine.surface;
  if(source!=null&&!texture){
   queue.post(()->{
    try{PixelCopy.request(source,buffer,code->{
     if(code==PixelCopy.SUCCESS)process(token,zoom,ev,now,128,96);
     else retry(token,"pixelCopy="+code);
    },queue);}catch(RuntimeException e){retry(token,e.getClass().getSimpleName());}
   });
  }else{
   // Defer TextureView access until after the drawing callback.
   ui.post(()->{
    if(token!=epoch||!a.view.isAvailable()){working=false;return;}
    try{
     Bitmap b=a.view.getBitmap(buffer);
     if(b==null){working=false;return;}
     RectF r=a.bounds;
     int w=Math.max(1,a.view.getWidth()),h=Math.max(1,a.view.getHeight());
     int left=Math.max(0,(int)Math.ceil(128*r.left/w));
     int top=Math.max(0,(int)Math.ceil(96*r.top/h));
     int width=Math.min(128,(int)(128*r.right/w))-left;
     int height=Math.min(96,(int)(96*r.bottom/h))-top;
     if(width<4||height<4){working=false;return;}
     b.getPixels(pixels,0,width,left,top,width,height);
     queue.post(()->finish(new Scene(pixels,width,height),token,zoom,ev,now));
    }catch(RuntimeException e){working=false;a.logs.error("sample",e);}
   });
  }
 }
 void retry(int token,String cause){
  ui.post(()->{working=false;if(token==epoch){texture=true;a.logs.event("analysis texture fallback "+cause);}});
 }
 void process(int token,int zoom,int ev,long now,int w,int h){
  buffer.getPixels(pixels,0,w,0,0,w,h);
  finish(new Scene(pixels,w,h),token,zoom,ev,now);
 }
 int sampledZoom,sampledEv;
 void finish(Scene result,int token,int zoom,int ev,long now){
  ui.post(()->{
   working=false;
   if(token!=epoch||!a.ready()||zoom!=a.zoom||ev!=a.ev)return;
   scene=result;at=now;sampledZoom=zoom;sampledEv=ev;
   String text=result.summary()+"  ›";
   if(!text.contentEquals(badge.getText()))badge.setText(text);
   if(now-lastReport>=6000){
    lastReport=now;a.logs.event("scene "+result.report().replace('\n',' ')+" sampleMs="+(SystemClock.elapsedRealtime()-now));
   }
  });
 }
 void apply(int mode){
  if(!a.ready()||a.busy||a.comparing){a.note("미리보기가 준비되면 다시 눌러 주세요");return;}
  Scene s=scene;
  if(s==null||SystemClock.elapsedRealtime()-at>1500||sampledZoom!=a.zoom||sampledEv!=a.ev){
   next=0;a.note("분석 중이에요. 잠시 후 다시 눌러 주세요");return;
  }
  if(mode==Scene.INFO){detail(s);return;}
  float step;int min,max;
  if(a.engine!=null){step=a.engine.step;min=a.engine.exposure.getLower();max=a.engine.exposure.getUpper();}
  else{
   android.hardware.Camera.Parameters p=a.cam.getParameters();
   step=p.getExposureCompensationStep();min=p.getMinExposureCompensation();max=p.getMaxExposureCompensation();
  }
  int[] values=s.correct(mode,a.grade);
  int ev=s.exposure(mode,a.ev,step,min,max);
  StringJoiner changes=new StringJoiner(" · ");
  if(ev!=a.ev)changes.add(String.format(Locale.US,"EV %+.1f",ev*step));
  for(int i=0;i<10;i++)if(values[i]!=a.grade[i])changes.add(Grade.names[i]+" "+values[i]);
  a.logs.event("auto mode="+mode+" "+s.report().replace('\n',' ')+" result="+changes);
  if(changes.length()==0){
   a.note(mode==Scene.COLOR&&!s.cast?"색 기준이 될 회색 영역이 부족해요":"현재 장면에서 더 조정할 값이 없어요");return;
  }
  a.remember();a.lastTarget=mode==Scene.GLARE?4:mode==Scene.SHADOW?5:-1;a.lastDirection=mode==Scene.GLARE?-1:1;a.grade=values;a.ev=ev;a.adjust(0,0,0,0);a.note(changes.toString());
 }
 void detail(Scene s){
  LinearLayout body=new LinearLayout(a);body.setOrientation(1);int pad=a.dp(20);body.setPadding(pad,pad,pad,0);
  TextView desc=new TextView(a);desc.setText(s.report()+"\n\n밝기  /  R  G  B     ·     보정 전 화면");body.addView(desc);
  body.addView(new View(a){
   final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
   protected void onDraw(Canvas c){
    int[] colors={Color.WHITE,0xdfff6666,0xdf66ee99,0xdf6699ff};
    line.setStrokeWidth(a.dp(1));
    int peak=1;for(int[] h:s.hist)for(int v:h)peak=Math.max(peak,v);
    for(int k=0;k<4;k++){
     line.setColor(colors[k]);Path path=new Path();
     for(int i=0;i<256;i++){
      float x=i*getWidth()/255f,y=(getHeight()-8)*(1-(float)Math.sqrt((double)s.hist[k][i]/peak))+4;
      if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
     }
     line.setStyle(Paint.Style.STROKE);c.drawPath(path,line);
    }
   }
  },-1,a.dp(125));
  new AlertDialog.Builder(a).setTitle("장면 분석").setView(body).setPositiveButton("닫기",null).show();
 }
}
