package studio.chatcam.local;
import java.util.*;
public class LooksTest{
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Scene gray(int v){int[] p=new int[128*96];Arrays.fill(p,0xff000000|v*65793);return new Scene(p,128,96);}
 public static void main(String[] args){
  Scene night=gray(29),day=gray(150),mid=gray(115);
  check(Looks.zoom(1,-100,2,300)>1&&Looks.zoom(1,100,2,300)<1);
  check(Math.abs(Looks.zoom(Looks.zoom(3,72,2,300),-72,2,300)-3)<.001);
  check(new Scene(day,mid).median>115&&new Scene(day,mid).median<150);
  int[] n=Looks.target(mid,0,100),v=Looks.target(mid,1,100),f=Looks.target(mid,2,100);
  check(v[2]>n[2]&&v[3]>n[3]&&v[7]>n[7]&&f[8]>0&&f[2]<0);
  check(Looks.target(night,1,100)[5]>v[5]);
  for(int style=0;style<3;style++){
   for(Scene s:new Scene[]{night,day,mid,gray(0),gray(255)}){
    check(Arrays.equals(Looks.target(s,style,0),new int[10]));
    for(int strength=0;strength<=200;strength++){
     int[] result=Looks.target(s,style,strength);
     for(int i=0;i<10;i++)check(result[i]<101&&result[i]>=(i<7?-100:0));
     check(Arrays.equals(result,Looks.target(s,style,strength)));
    }
   }
  }
  int[] current=Looks.target(night,1,200);
  for(int i=0;i<15;i++)current=Looks.ease(current,v);
  for(int i=0;i<10;i++)check(Math.abs(current[i]-v[i])<=1);
  int[] p={0xff925e48,0xff999999,0xff669955,0xff35577e};
  int[] orig=p.clone();Grade.apply(p,2,2,Looks.target(mid,1,0));check(Arrays.equals(p,orig));
  Grade.apply(p,2,2,v);check(!Arrays.equals(p,orig));
  System.out.println("PASS: reversed drag, smoothing, style, zero, strength 0..200, convergence, bounds and pixels");
 }
}
