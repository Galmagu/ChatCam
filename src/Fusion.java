package studio.chatcam.local;

// Sparse comparison of local luminance order survives changes in exposure.
final class Fusion {
 static int y(int c){return ((c>>16&255)*3+(c>>8&255)*6+(c&255))/10;}
 static int peak(int c){return Math.max(c>>16&255,Math.max(c>>8&255,c&255));}
 static int[] align(int[] a,int[] b,int w,int h){
  int radius=Math.min(96,Math.min(w,h)/20),edge=radius+18;
  int stride=Math.max(5,Math.min(w,h)/48),dx=0,dy=0;
  double score=1;
  for(int step=8;step>0;step/=2){
   int span=step==8?radius:step*2,ox=dx,oy=dy;
   score=2;
   int d=step*2;
   for(int j=-span/step*step;j<=span;j+=step)for(int i=-span/step*step;i<=span;i+=step){
    int x=ox+i,z=oy+j;
    if(Math.abs(x)>radius||Math.abs(z)>radius)continue;
    int err=0,n=0;
    for(int r=edge;r<h-edge;r+=stride)for(int k=edge;k<w-edge;k+=stride){
     int p=r*w+k,q=p+z*w+x;
     int da=y(a[p+d])-y(a[p-d]),db=y(b[q+d])-y(b[q-d]);
     if(Math.abs(da)>5&&Math.abs(db)>3){n++;if((da^db)<0)err++;}
     da=y(a[p+w*d])-y(a[p-w*d]);db=y(b[q+w*d])-y(b[q-w*d]);
     if(Math.abs(da)>5&&Math.abs(db)>3){n++;if((da^db)<0)err++;}
    }
    double cost=(err+8.)/(n+16)+.00005*(Math.abs(x)+Math.abs(z));
    if(n>=24&&cost<score){score=cost;dx=x;dy=z;}
   }
   if(score>.38)return null;
  }
  return new int[]{dx,dy};
 }
 static int blend(int a,int b,int weight){
  int inv=256-weight;
  return 0xff000000|(((a&0xff00ff)*inv+(b&0xff00ff)*weight)>>>8&0xff00ff)|
    (((a&0xff00)*inv+(b&0xff00)*weight)>>>8&0xff00);
 }
 static int pixel(int a,int b,int mode,int index){
  int l=y(a),v=y(b),p=peak(a),q=peak(b);
  if(mode==2){
   int diff=Math.max(Math.abs(l-v),Math.max(Math.abs((a&255)-(b&255)),Math.abs((a>>16&255)-(b>>16&255))));
   return blend(a,b,Math.min(index==2?128:85,Math.max(0,32-diff)*8));
  }
  if(index==1){
   if(p<=165||q>=p||v>l+8)return a;
   int weight=Math.min(182,(p-165)*2);
   weight=Math.min(weight,Math.max(0,q-35)*4);
   weight=Math.min(weight,Math.max(0,l+8-v)*8);
   return blend(a,b,Math.min(weight,16384/(p-q)));
  }
  if(l>=116||p>=160||v<=l||q>=220||v>2*l+24)return a;
  return blend(a,b,Math.min(158,Math.min((116-l)*2,(160-p)*3)));
 }
 static void merge(int[] a,int[] b,int w,int h,int[] shift,int mode,int index){
  int dx=shift[0],dy=shift[1];
  for(int r=Math.max(0,-dy);r<h-Math.max(0,dy);r++)
   for(int x=Math.max(0,-dx);x<w-Math.max(0,dx);x++){
    int i=r*w+x;
    a[i]=pixel(a[i],b[i+dy*w+dx],mode,index);
   }
 }
 // Reject tiles with reversed edges or changes inconsistent with exposure.
 static int motion(int[] a,int[] b,int w,int h,int[] shift,boolean[] mask,int index){
  int cols=(w+31)/32,dx=shift[0],dy=shift[1],rejected=0;
  for(int y0=0;y0<h;y0+=32)for(int x0=0;x0<w;x0+=32){
   int n=0,bad=0,edges=0,rev=0;
   for(int y=y0+2;y<y0+32&&y<h-4;y+=4)for(int x=x0+2;x<x0+32&&x<w-4;x+=4){
    if(x+dx<0||x+dx>=w-4||y+dy<0||y+dy>=h-4)continue;
    int i=y*w+x,j=i+dy*w+dx,l=y(a[i]),v=y(b[j]);n++;
    if(index==1?v>l+22||v*4+44<l:v+18<l||v>l*5+80)bad++;
    int u=y(a[i+4])-l,t=y(b[j+4])-v;
    if(Math.abs(u)>10&&Math.abs(t)>10){edges++;if((u^t)<0)rev++;}
    u=y(a[i+4*w])-l;t=y(b[j+4*w])-v;
    if(Math.abs(u)>10&&Math.abs(t)>10){edges++;if((u^t)<0)rev++;}
   }
   if(bad*6>n||rev>=3&&rev*4>edges){
    rejected++;
    for(int r=Math.max(0,y0/32-1);r<=Math.min((h-1)/32,y0/32+1);r++)
     for(int c=Math.max(0,x0/32-1);c<=Math.min(cols-1,x0/32+1);c++)mask[r*cols+c]=true;
   }
  }
  return rejected;
 }
 // Interpolate confidence at tile centers, including partial edge tiles.
 static int confidence(boolean[] mask,int cols,int x,int y){
  int u=Math.max(0,x-16),v=Math.max(0,y-16);
  int left=u/32,right=Math.min(cols-1,left+1);
  int top=v/32*cols,bottom=Math.min(mask.length-cols,top+cols);
  int fx=u%32,fy=v%32;
  int t=(mask[top+left]?0:32-fx)+(mask[top+right]?0:fx);
  int b=(mask[bottom+left]?0:32-fx)+(mask[bottom+right]?0:fx);
  return (t*(32-fy)+b*fy)/4;
 }
 static int shadow(int a,int current,int b){
  int l=y(a),v=y(b),delta=v-y(current);
  if(delta<=0||l>=140)return current;
  // Taper near clipping and implausible motion. Limit total lift across frames.
  int weight=Math.min(192,Math.min((140-l)*2,(255-peak(b))*5));
  weight=Math.min(weight,Math.max(0,5*l+110-v)*6);
  weight=Math.min(weight,Math.max(0,l+56-y(current))*256/delta);
  return blend(current,b,weight);
 }
 static int smooth(int[] b,int j,int w){
  int c=b[j],l=y(c);
  if(Math.abs(y(b[j-1])-l)+Math.abs(y(b[j+1])-l)+Math.abs(y(b[j-w])-l)+Math.abs(y(b[j+w])-l)>32)return c;
  return blend(c,blend(blend(b[j-1],b[j+1],128),blend(b[j-w],b[j+w],128),128),128);
 }
}
