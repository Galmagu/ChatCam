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
  box.width=-1;box.rightMargin=a.dp(138);frame.addView(row,box);
  TextView button=new TextView(a);button.setText("자동 보정");button.setGravity(17);
  button.setTextColor(0xff092222);button.setTextSize(14);button.setTypeface(Typeface.DEFAULT_BOLD);
  button.setBackground(a.shape(0xff94f5d3,0));row.addView(button,a.dp(90),-1);
  button.setOnClickListener(v->apply(Scene.AUTO));
  badge=new TextView(a);badge.setText("분석 중");badge.setTextSize(13);badge.setGravity(17);
  badge.setTextColor(Color.WHITE);badge.setPadding(2,0,2,0);badge.setSingleLine(true);badge.setTextSize(12);
  controls(frame);row.addView(badge,new LinearLayout.LayoutParams(0,-1,1));badge.setOnClickListener(v->apply(Scene.INFO));
 }
 TextView menu;
 LinearLayout panel;
 TextView[] tabs=new TextView[3];
 TextView liveButton,percent;
 SeekBar amount;
 int style,strength;
 boolean live,tracking;
 long firstFrame;
 int skipped;
 TextView item(String title){
  TextView v=new TextView(a);v.setText(title);v.setTextSize(13);v.setGravity(17);
  v.setTextColor(Color.WHITE);v.setSingleLine(true);return v;
 }
 void controls(FrameLayout frame){
  style=Scene.clip(a.options.getInt("look",1),0,2);
  strength=Scene.clip(a.options.getInt("strength",100),0,200);
  menu=item("");menu.setBackground(a.shape(0xeb112626,0x7794f5d3));
  FrameLayout.LayoutParams side=new FrameLayout.LayoutParams(a.dp(120),a.dp(44),Gravity.END|Gravity.TOP);
  side.setMargins(0,a.dp(12),a.dp(12),0);frame.addView(menu,side);
  panel=new LinearLayout(a);panel.setOrientation(1);
  panel.setBackground(a.shape(0xf0102022,0x5594f5d3));panel.getBackground().mutate();
  ((android.graphics.drawable.GradientDrawable)panel.getBackground()).setCornerRadius(a.dp(18));
  panel.setPadding(a.dp(10),a.dp(6),a.dp(10),a.dp(6));panel.setClickable(true);
  FrameLayout.LayoutParams box=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
  box.setMargins(a.dp(12),a.dp(62),a.dp(12),0);frame.addView(panel,box);
  LinearLayout styles=a.row(panel);
  for(int i=0;i<3;i++){
   final int index=i;tabs[i]=item(Looks.names[i]);
   styles.addView(tabs[i],new LinearLayout.LayoutParams(0,a.dp(40),1));
   tabs[i].setOnClickListener(v->{
    if(!available())return;
    style=index;saveOptions();updateLabels();apply(Scene.AUTO);
   });
  }
  LinearLayout slider=a.row(panel);
  amount=new SeekBar(a);amount.setMax(200);amount.setProgress(strength);
  amount.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff94f5d3));
  slider.addView(amount,new LinearLayout.LayoutParams(0,a.dp(44),1));
  percent=item("");slider.addView(percent,a.dp(56),a.dp(44));
  amount.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar bar){tracking=true;if(available())a.remember();}
   public void onProgressChanged(SeekBar bar,int n,boolean user){
    if(!user)return;
    strength=n;updateLabels();
    if(available())preview(false);
   }
   public void onStopTrackingTouch(SeekBar bar){tracking=false;saveOptions();a.logs.event("strength "+strength);}
  });
  LinearLayout footer=a.row(panel);
  liveButton=item("");footer.addView(liveButton,new LinearLayout.LayoutParams(0,a.dp(42),1));
  liveButton.setOnClickListener(v->setLive(!live));
  a.button(footer,"닫기",()->panel.setVisibility(View.GONE));
  panel.setVisibility(View.GONE);
  menu.setOnClickListener(v->panel.setVisibility(panel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
  updateLabels();
 }
 void saveOptions(){a.options.edit().putInt("look",style).putInt("strength",strength).apply();}
 void updateLabels(){
  for(int i=0;i<3;i++){
   tabs[i].setBackground(a.shape(i==style?0xff94f5d3:0,0));
   tabs[i].setTextColor(i==style?0xff082024:Color.WHITE);
  }
  percent.setText(strength+"%");
  liveButton.setText(live?"연속 보정 ON":"연속 보정 OFF");
  liveButton.setTextColor(live?0xff94f5d3:Color.WHITE);
  menu.setText((live?"● ":"")+Looks.names[style]+" "+strength+"% ▾");
  menu.setTextColor(live?0xff94f5d3:Color.WHITE);
 }
 void stopLive(){
  if(live){live=false;updateLabels();a.logs.event("live off");}
 }
 void setLive(boolean on){
  if(!on){stopLive();return;}
  if(!available()){a.note("분석이 끝나면 다시 눌러 주세요");return;}
  if(!live){a.remember();live=true;a.logs.event("live on");}
  updateLabels();preview(false);
 }
 boolean available(){
  return a.active&&a.ready()&&!a.busy&&!a.comparing&&scene!=null&&
   sampledZoom==a.zoom&&sampledEv==a.ev&&SystemClock.elapsedRealtime()-at<1600;
 }
 void preview(boolean gradual){
  int[] target=Looks.target(scene,style,strength);
  if(gradual)target=Looks.ease(a.grade,target);
  if(!Arrays.equals(a.grade,target)){
   a.grade=target;a.lastTarget=-1;a.refresh();
  }
 }
 boolean command(String s){
  if(s.matches("연속(자동)?보정(켜|켜줘|시작|on|ON)")){setLive(true);return true;}
  if(s.matches("연속(자동)?보정(꺼|꺼줘|중지|off|OFF)")){setLive(false);return true;}
  int n=s.matches("(?i)(natural|내추럴|내츄럴)(로|보정|모드)?")?0:
   s.matches("(?i)(vivid|비비드)(로|보정|모드)?")?1:s.matches("(?i)(film|필름)(으로|보정|모드)?")?2:-1;
  if(n<0)return false;
  style=n;updateLabels();saveOptions();apply(Scene.AUTO);return true;
 }
 void reset(){
  firstFrame=0;skipped=0;tracking=false;
  epoch++;scene=null;next=0;texture=false;badge.setText("분석 중");
 }
 void destroy(){reset();thread.quitSafely();}
 void frame(){
  long now=SystemClock.elapsedRealtime();
  if(working||now<next||!a.ready()||a.busy||a.comparing||!a.active)return;
  if(firstFrame==0)firstFrame=now;
  if(now-firstFrame<450)return;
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
 void finish(Scene sample,int token,int zoom,int ev,long now){
  ui.post(()->{
   working=false;
   if(token!=epoch||!a.ready()||zoom!=a.zoom||ev!=a.ev)return;
   Scene result=sample;
   if(result.high<=1&&skipped++<2){next=now+200;return;}
   if(result.high>1)skipped=0;
   if(scene!=null&&now-at<1600&&sampledZoom==zoom&&sampledEv==ev)result=new Scene(scene,result);
   scene=result;at=now;sampledZoom=zoom;sampledEv=ev;
   if(live&&!tracking&&available())preview(true);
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
  if(mode==Scene.AUTO){
   int[] target=Looks.target(scene,style,strength);
   if(!Arrays.equals(a.grade,target))a.remember();
   preview(false);
   String msg=Looks.names[style]+" "+strength+"% · "+scene.summary();
   a.logs.event("auto "+msg+" "+Arrays.toString(target));a.note(msg);return;
  }
  stopLive();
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
