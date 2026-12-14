package studio.chatcam.local;
import java.util.*;
public class FusionTest {
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);}
 static int gray(int n){return 0xff000000|n*65793;}
 public static void main(String[] args){
  int w=800,h=600;
  int[] a=new int[w*h],b=a.clone();
  check(Fusion.align(a,b,w,h)==null,"flat");
  Random r=new Random(6);
  for(int i=0;i<600;i++){
   int x=r.nextInt(w-64),y=r.nextInt(h-64),v=r.nextInt(200)+24;
   for(int j=y;j<y+48;j++)Arrays.fill(a,j*w+x,j*w+x+58,gray(v));
  }
  for(int dy:new int[]{-11,0,9})for(int dx:new int[]{-13,0,15}){
   Arrays.fill(b,0);
   for(int y=20;y<h-20;y++)for(int x=20;x<w-20;x++)b[(y+dy)*w+x+dx]=gray((a[y*w+x]&255)/2);
   int[] shift=Fusion.align(a,b,w,h);
   check(Arrays.equals(shift,new int[]{dx,dy}),dx+","+dy+" "+Arrays.toString(shift));
  }
  check(Fusion.y(Fusion.pixel(gray(255),gray(148),1,1))<200,"sign");
  check(Fusion.y(Fusion.pixel(gray(38),gray(72),1,2))>50,"shadow");
  check(Fusion.pixel(gray(40),gray(230),1,2)==gray(40),"motion");
  check(Fusion.pixel(gray(40),gray(230),2,2)==gray(40),"night motion");
  check(Fusion.y(Fusion.pixel(gray(40),gray(48),2,2))==44,"average");
  Bracket plan=new Bracket(8333700,118,1000,200000000L,49,3200);
  check(plan.times[3]==125000003L&&plan.iso[0]==59,"S25 sample "+Arrays.toString(plan.times));
  Bracket limited=new Bracket(8333700,118,1000,40000000L,49,120);
  check(limited.times[3]==40000000L&&limited.iso[3]==120,"limits");
  check(Fusion.y(Fusion.shadow(gray(10),gray(25),gray(80)))>60,"deep shadows");
  check(Fusion.shadow(gray(10),gray(25),gray(235))==gray(25),"moving light");
  boolean[] mask=new boolean[16];int[] first=new int[128*128],next=first.clone();
  Arrays.fill(first,gray(90));Arrays.fill(next,gray(45));
  check(Fusion.motion(first,next,128,128,new int[2],mask,1)==0,"static");
  for(int j=32;j<64;j++)Arrays.fill(next,j*128+32,j*128+64,gray(200));
  check(Fusion.motion(first,next,128,128,new int[2],mask,1)==1&&mask[5]&&!mask[15],"moving tile");
  Bracket high=new Bracket(16666667,1292,49854,149993768,25,3200);
  check(Arrays.equals(high.iso,new int[]{400,125,250,200}),"spot metering");
  int maxJump=0;
  for(int y=0;y<128;y++)for(int x=1;x<128;x++){
   int d=Fusion.confidence(mask,4,x,y)-Fusion.confidence(mask,4,x-1,y);
   maxJump=Math.max(maxJump,Math.abs(d));
  }
  check(maxJump==8,"mask transition "+maxJump);
  for(int i=0;i<256;i++){
   int c=Fusion.shadow(gray(i),gray(i),gray(175));
   check(Fusion.y(Fusion.shadow(gray(i),c,gray(210)))<=i+56,"lift cap");
  }
  System.out.println("PASS Fusion max confidence step="+maxJump+" ISO="+Arrays.toString(high.iso));
 }
}
