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
  System.out.println("PASS Fusion");
 }
}
