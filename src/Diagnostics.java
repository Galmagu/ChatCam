package studio.chatcam.local;

import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.*;
import android.view.*;
import java.util.*;
import java.text.SimpleDateFormat;

final class Diagnostics {
 private static Diagnostics instance;
 static synchronized Diagnostics get(Context c){
  if(instance==null)instance=new Diagnostics(c.getApplicationContext());
  return instance;
 }
 final Context ctx;
 final SharedPreferences prefs;
 final Handler ui=new Handler(Looper.getMainLooper());
 final ArrayDeque<String> lines=new ArrayDeque<>();
 final SimpleDateFormat stamp=new SimpleDateFormat("MM-dd HH:mm:ss.SSS",Locale.US);
 final String version;
 volatile boolean enabled;
 boolean active;
 int frames;
 long lastFrame,gap,start,cpu;
 String latest="",mode="idle";
 final Runnable flush=()->persist(false);
 private Diagnostics(Context c){
  ctx=c;prefs=c.getSharedPreferences("diagnostics",0);
  enabled=prefs.getBoolean("enabled",true);
  String v="?";
  try{v=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;}catch(Exception ignored){}
  version=v;
  if(version.equals(prefs.getString("logVersion","")))
   for(String l:prefs.getString("tail","").split("\n"))if(!l.isEmpty())lines.add(l);
  Thread.UncaughtExceptionHandler prior=Thread.getDefaultUncaughtExceptionHandler();
  if(prior!=null)Thread.setDefaultUncaughtExceptionHandler((t,e)->{
   try{if(enabled){error("CRASH",e);persist(true);}}finally{prior.uncaughtException(t,e);}
  });
  event("launch "+version);
 }
 synchronized void event(String s){
  if(!enabled)return;
  lines.add(stamp.format(new Date())+" "+s);
  while(lines.size()>200)lines.removeFirst();
  if(!ui.hasCallbacks(flush))ui.postDelayed(flush,1200);
 }
 void error(String op,Throwable t){
  StringBuilder b=new StringBuilder(op).append(" ").append(t.getClass().getSimpleName());
  int n=0;
  for(StackTraceElement e:t.getStackTrace()){
   if(!e.getClassName().startsWith("studio.chatcam.local."))continue;
   b.append(" ").append(e.getClassName().substring("studio.chatcam.local.".length())).append(".").append(e.getMethodName()).append("#").append(e.getLineNumber());
   if(++n==4)break;
  }
  event(b.toString());
 }
 synchronized void persist(boolean force){
  SharedPreferences.Editor ed=prefs.edit().putString("logVersion",version).putString("tail",String.join("\n",lines));
  if(force)ed.commit();else ed.apply();
 }
 void frame(){
  if(!enabled||!active)return;
  long now=SystemClock.elapsedRealtime();
  if(lastFrame>0)gap=Math.max(gap,now-lastFrame);
  lastFrame=now;frames++;
 }
 void baseline(){
  start=SystemClock.elapsedRealtime();cpu=android.os.Process.getElapsedCpuTime();
  frames=0;gap=lastFrame=0;
 }
 void resume(){
  active=true;baseline();event("resume");ui.removeCallbacks(tick);
  if(enabled)ui.postDelayed(tick,3000);
 }
 void pause(){
  active=false;ui.removeCallbacks(tick);event("pause");ui.removeCallbacks(flush);persist(false);
 }
 final Runnable tick=new Runnable(){
  public void run(){
   if(!enabled||!active)return;
   try{
    long ms=Math.max(1,SystemClock.elapsedRealtime()-start);
    Runtime r=Runtime.getRuntime();
    Intent b=ctx.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    String temp=b!=null&&b.hasExtra("temperature")?String.format(Locale.US,"%.1f°C",b.getIntExtra("temperature",0)/10f):"?";
    int battery=ctx.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    int heat=ctx.getSystemService(PowerManager.class).getCurrentThermalStatus();
    latest=String.format(Locale.US,"%s %.1ffps gap=%dms cpu=%.0f%% heap=%dMB native=%dMB bat=%d%% %s thermal=%d",
     mode,frames*1000.0/ms,gap,100.0*(android.os.Process.getElapsedCpuTime()-cpu)/ms,
     (r.totalMemory()-r.freeMemory())>>20,Debug.getNativeHeapAllocatedSize()>>20,battery,temp,heat);
    event(latest);
   }catch(RuntimeException e){error("monitor",e);}
   baseline();ui.postDelayed(this,3000);
  }
 };
 synchronized String report(){
  return "ChatCam "+version+" · "+Build.MANUFACTURER+" "+Build.MODEL+" · Android "+Build.VERSION.RELEASE+" API "+Build.VERSION.SDK_INT+
    "\n3s preview updates / max interval · process CPU (100%=1 core) · battery °C · thermal 0–6\n"+
    "grade: temp tint sat contrast highlights shadows black sharp grain vignette\n"+String.join("\n",lines);
 }
 void show(Activity a){
  String snapshot=report();
  TextView text=new TextView(a);text.setText(snapshot);text.setTextSize(12);text.setTextIsSelectable(true);
  int p=(int)(16*a.getResources().getDisplayMetrics().density);text.setPadding(p,p,p,p);
  ScrollView sc=new ScrollView(a);sc.addView(text);
  AlertDialog dialog=new AlertDialog.Builder(a).setTitle(enabled?"개발 로그 · 기록 중":"개발 로그 · 정지")
   .setView(sc).setPositiveButton("전체 복사",(d,i)->{
    a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ChatCam",snapshot));
    Toast.makeText(a,"로그를 복사했어요",0).show();
   }).setNegativeButton(enabled?"기록 끄기":"기록 켜기",(d,i)->{
    enabled=!enabled;prefs.edit().putBoolean("enabled",enabled).apply();
    ui.removeCallbacks(tick);if(enabled&&active)resume();
   }).setNeutralButton("삭제",(d,i)->new AlertDialog.Builder(a).setMessage("저장된 개발 로그를 지울까요?")
    .setPositiveButton("삭제",(x,y)->clear()).setNegativeButton("취소",null).show()).show();
  sc.post(()->sc.fullScroll(View.FOCUS_DOWN));
 }
 synchronized void dropRaw(){lines.removeIf(s->s.contains(" RAW "));persist(false);}
 synchronized void clear(){lines.clear();latest="";persist(false);}
}
