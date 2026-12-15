package studio.chatcam.local;

import java.util.Locale;

final class Scene {
 static final int AUTO=1,GLARE=2,COLOR=3,SHADOW=4,INFO=5;
 final int[][] hist=new int[4][256];
 final int median,low,high,warm,tint,highlights,shadows;
 final int upper,chroma;
 final double dark,white,halo,delta;
 final boolean cast;
 static int clip(int n,int a,int b){return Math.max(a,Math.min(b,n));}
 int percentile(int count){
  for(int i=0;i<256;i++)if((count-=hist[0][i])<=0)return i;
  return 255;
 }
 Scene(int[] rgb,int w,int h){
  int n=w*h,d=0,c=0,edge=0,neutral=0,rb=0,green=0,midtones=0,color=0;
  for(int i=0;i<n;i++){
   int p=rgb[i],y=Grade.lum(p),r=p>>16&255,g=p>>8&255,b=p&255;
   hist[0][y]++;hist[1][r]++;hist[2][g]++;hist[3][b]++;
   if(y<=35)d++;
   if(y>=247)c++;
   if(y>50&&y<220){
    int spread=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
    midtones++;color+=spread;
    if(spread<=40){neutral++;rb+=b-r;green+=2*g-r-b;}
   }
   // Bright shoulders around near-white cores are a proxy for glare.
   if(y>=155&&y<247&&i%w>=2&&i%w<w-2&&i>=2*w&&i<n-2*w){
    if(Grade.lum(rgb[i-2])>=247||Grade.lum(rgb[i+2])>=247||
       Grade.lum(rgb[i-2*w])>=247||Grade.lum(rgb[i+2*w])>=247)edge++;
   }
  }
  median=percentile((n+1)/2);low=percentile(Math.max(1,n/10));high=percentile(n*99/100);
  upper=percentile(Math.max(1,n*9/10));chroma=midtones==0?0:Math.round((float)color/midtones);
  dark=d*100./n;white=c*100./n;halo=edge*100./n;
  cast=neutral>n/8;
  warm=cast?clip(Math.round((float)rb/neutral),-28,28):0;
  tint=cast?clip(Math.round(.7f*green/neutral),-20,20):0;
  highlights=-clip((int)Math.round(white*3+halo*5+Math.max(0,high-225)*.5),0,68);
  shadows=clip((int)Math.round(dark*.65+Math.max(0,48-low)*.35),0,50);
  delta=white>2?-Math.min(1,0.25+white*.035):
    median>175?-.33:median<85&&white<.3&&high<238?Math.min(.67,(105-median)/100.):0;
 }
 // Exponential moving average, with faster response to scene cuts.
 Scene(Scene old,Scene now){
  double k=Math.abs(now.median-old.median)>55?.8:.35;
  for(int i=0;i<4;i++)hist[i]=now.hist[i];
  median=mix(old.median,now.median,k);low=mix(old.low,now.low,k);high=mix(old.high,now.high,k);
  upper=mix(old.upper,now.upper,k);chroma=mix(old.chroma,now.chroma,k);
  dark=old.dark+(now.dark-old.dark)*k;white=old.white+(now.white-old.white)*k;
  halo=old.halo+(now.halo-old.halo)*k;delta=old.delta+(now.delta-old.delta)*k;
  cast=now.cast;warm=mix(old.warm,now.warm,k);tint=mix(old.tint,now.tint,k);
  highlights=mix(old.highlights,now.highlights,k);shadows=mix(old.shadows,now.shadows,k);
 }
 static int mix(int from,int to,double k){
  return Math.abs(from-to)<2?to:(int)Math.round(from+(to-from)*k);
 }
 String summary(){
  return white>2&&dark>15?"역광 추정":white>2?"밝은 영역 주의":halo>.6?"빛 번짐 추정":
   median<85?"어두움":median>175?"밝음":warm<-10?"따뜻한 색조":warm>10?"차가운 색조":"균형";
 }
 String report(){
  return String.format(Locale.US,"%s · 밝기 %d/255\n암부 %.1f%%   과노출 후보 %.1f%%\n번짐 후보 %.1f%%   색온도 보정 %+d",summary(),median,dark,white,halo,warm);
 }
 static int match(String s){
  if(s.matches(".*(하지마|지마|말고|그대로|유지|[0-9]).*"))return 0;
  if(s.matches("(화면|장면|사진|지금화면)?분석(해줘|해봐|결과)?|히스토그램"))return INFO;
  if(s.matches(".*(자동보정|알아서보정|자동으로맞춰|알아서맞춰|자동으로보정|자연스럽게보정|알아서예쁘게|자동조절).*"))return AUTO;
  if(s.matches(".*(번짐|번져|번지|빛퍼짐|눈부|불빛이퍼져|과노출).*")&&!s.matches(".*(올려|늘려|더강하게|그림자|채도).*"))return GLARE;
  if(s.matches(".*(화이트밸런스|색온도맞춰|색온도자동|색감맞춰|색감자동).*"))return COLOR;
  if(s.matches(".*(암부살|그림자살|어두운부분살|그림자자동).*"))return SHADOW;
  return 0;
 }
 int[] correct(int mode,int[] base){
  int[] a=base.clone();
  if((mode==AUTO||mode==COLOR)&&cast){a[0]=warm;a[1]=tint;}
  if((mode==AUTO||mode==GLARE)&&highlights<0)a[4]=Math.min(a[4],highlights);
  if((mode==AUTO||mode==SHADOW)&&shadows>0)a[5]=Math.max(a[5],shadows);
  return a;
 }
 int exposure(int mode,int current,float step,int min,int max){
  if(step<=0||!Float.isFinite(step)||mode==SHADOW||mode==COLOR)return current;
  double change=mode==GLARE?Math.min(0,delta):delta;
  if(change==0)return current;
  int count=Math.max(1,(int)Math.round(Math.abs(change)/step));
  int target=current+(change<0?-count:count);
  int bound=Math.max(1,Math.round(1f/step));
  if(change<0)target=Math.min(current,Math.max(-bound,target));
  else target=Math.max(current,Math.min(bound,target));
  return clip(target,min,max);
 }
}
