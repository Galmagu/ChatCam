package studio.chatcam.local;

final class Grade {
 static final String[] names={"색온도","틴트","채도","대비","하이라이트","그림자","블랙 레벨","선명도","그레인","비네팅"};
 static int clip(int n){return n<0?0:Math.min(n,255);}
 static int lum(int c){return (54*(c>>16&255)+183*(c>>8&255)+19*(c&255))>>8;}
 static void apply(int[] pixels,int w,int h,int[] a){
  int[] curve=new int[256];
  for(int i=0;i<256;i++){
   float t=i/255f,lo=Math.max(0,1-2*t),hi=Math.max(0,2*t-1);
   curve[i]=Math.round((i-128)*a[3]*.008f+hi*a[4]*.65f+
     lo*(1-lo*.75f)*a[5]*1.3f+lo*lo*a[6]*.45f);
  }
  int[] prev=new int[w];int seed=713;
  for(int y=0;y<h;y++){
   float dy=(2*y+1f)/h-1;
   int left=0;
   for(int x=0;x<w;x++){
    int i=y*w+x,c=pixels[i],l=lum(c),d=curve[l];
    if(a[7]>0&&x>0&&x<w-1&&y>0&&y<h-1)
     d+=(4*l-left-prev[x]-lum(pixels[i+1])-lum(pixels[i+w]))*a[7]/400;
    prev[x]=l;left=l;
    if(a[8]>0){seed=1664525*seed+1013904223;d+=(seed>>24)*a[8]/400;}
    float dx=(2*x+1f)/w-1,r=(dx*dx+dy*dy)*.5f;
    d-=Math.round(l*r*r*a[9]*.009f);
    int red=(c>>16&255)+a[0]*35/100+a[1]/8;
    int green=(c>>8&255)-a[1]/4;
    int blue=(c&255)-a[0]*35/100+a[1]/8;
    int mid=(red*54+green*183+blue*19)>>8;
    pixels[i]=0xff000000|clip(red+d+(red-mid)*a[2]/100)<<16|
      clip(green+d+(green-mid)*a[2]/100)<<8|clip(blue+d+(blue-mid)*a[2]/100);
   }
  }
 }
 static void preview(int[] out,byte[] data,int w,int h,int angle,boolean front,int step){
  int ow=h/step,oh=w/step;

  for(int y=0;y<ow;y++)for(int x=0;x<oh;x++){
   int sx=x*step,sy=y*step,uv=w*h+(sy/2)*w+(sx&~1);
   int v=(data[uv]&255)-128,u=(data[uv+1]&255)-128;
   int l=Math.max(0,(data[sy*w+sx]&255)-16)*298;
   int col=angle==90?ow-1-y:y,row=angle==90?x:oh-1-x;
   if(front)col=ow-1-col;
   out[row*ow+col]=0xff000000|clip((l+409*v+128)>>8)<<16|
     clip((l-100*u-208*v+128)>>8)<<8|clip((l+516*u+128)>>8);
  }

 }
}
