package studio.chatcam.local;

final class Looks {
 static final String[] names={"Natural","Vivid","Film"};
 // Every target is calculated from the ungraded scene. Slider changes never multiply an old result.
 static int[] target(Scene s,int style,int strength){
  float light=s.median/255f;
  float range=(s.high-s.low)/255f;
  float night=Math.max(0,1-light*3);
  float back=(float)Math.min(1,Math.min(s.white/3,s.dark/25));
  float flat=Math.max(0,1-range);
  float[] f={s.warm*1.25f,s.tint*1.15f,14+flat*10,7+flat*15-night*10-back*6,
   s.highlights*1.25f-back*12,s.shadows*1.12f+back*9,-5+night*8,15-night*11,0,0};
  if(style==1){
   f[0]+=4;f[2]+=24;f[3]+=14-night*8;f[4]-=9;f[5]+=12;
   f[6]-=8;f[7]+=21-night*14;f[9]=12;
  }else if(style==2){
   f[0]+=23;f[1]+=6;f[2]=-18;f[3]=-12+flat*8;
   f[4]-=22;f[5]+=7;f[6]=25;f[7]=5;f[8]=19;f[9]=30;
  }
  int[] out=new int[10];
  for(int i=0;i<10;i++)out[i]=Scene.clip(Math.round(f[i]*strength/100f),i<7?-100:0,100);
  return out;
 }
 static int[] ease(int[] current,int[] target){
  int[] next=current.clone();
  for(int i=0;i<next.length;i++){
   int diff=target[i]-current[i];
   if(Math.abs(diff)>1)next[i]+=Math.round(diff*.55f);
  }
  return next;
 }
 static float zoom(float start,float drag,double range,float width){
  return (float)(start*Math.exp(-drag*range/width));
 }
}
