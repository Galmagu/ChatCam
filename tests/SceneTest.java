package studio.chatcam.local;
import java.util.*;
public class SceneTest {
 static int count;
 static void test(boolean condition,String label){
  if(!condition)throw new AssertionError(label);
  count++;
 }
 static int[] solid(int n){int[] p=new int[128*96];Arrays.fill(p,n|0xff000000);return p;}
 static Scene read(int[] p){return new Scene(p,128,96);}
 static int ev(Scene s){return s.exposure(Scene.AUTO,0,.25f,-8,8);}
 public static void main(String[] args){
  Scene mid=read(solid(0x808080)),dark=read(solid(0x191919)),light=read(solid(0xffffff));
  test(mid.median==128&&ev(mid)==0,"middle gray");
  test(Arrays.equals(mid.correct(Scene.AUTO,new int[10]),new int[10]),"neutral grade");
  test(ev(dark)>0&&dark.shadows>0,"shadow lift");
  test(ev(light)<0&&light.highlights<0,"white correction");
  test(dark.exposure(Scene.GLARE,0,.25f,-8,8)==0,"no brightening for glare");
  test(light.exposure(Scene.AUTO,-4,.25f,-8,8)==-4,"cap");
  test(light.exposure(Scene.AUTO,0,0,-8,8)==0,"locked exposure");
  test(light.exposure(Scene.AUTO,0,.25f,-1,1)==-1,"device limit");
  test(read(solid(0x968578)).warm<0,"warm cast");
  test(read(solid(0x788596)).warm>0,"cool cast");
  test(!read(solid(0xf01010)).cast,"saturated color");
  int[] rgb=solid(0x111111);
  for(int y=30;y<66;y++)for(int x=34;x<94;x++)
   rgb[y*128+x]=(x<37||x>=91||y<33||y>=63)?0xffcccccc:0xffffffff;
  Scene back=read(rgb);
  test(back.halo>0&&back.white>2&&back.dark>15&&ev(back)<0,"backlight");
  for(int[] h:back.hist)test(Arrays.stream(h).sum()==rgb.length,"histogram");
  int[] before={20,-5,5,5,20,0,0,30,10,0};
  test(Arrays.equals(mid.correct(Scene.GLARE,before),before),"no glare preserves highlights");
  int[] after=back.correct(Scene.GLARE,before);
  test(after[4]<0&&before[4]==20,"undo snapshot");
  for(int i=0;i<10;i++)if(i!=4)test(before[i]==after[i],"glare preserves manual settings");
  test(Scene.match("조명번짐줄여줘")==Scene.GLARE,"glare");
  test(Scene.match("자동보정해줘")==Scene.AUTO,"auto");
  test(Scene.match("그림자살려줘")==Scene.SHADOW,"shadow");
  test(Scene.match("화이트밸런스맞춰줘")==Scene.COLOR,"cast");
  test(Scene.match("화면분석해줘")==Scene.INFO,"info");
  test(Scene.match("채도20올려줘")==0,"numeric");
  test(Scene.match("자동보정하지마")==0,"negative");
  test(Scene.match("번짐줄이고채도올려줘")==0,"compound");
  System.out.println(count+" scene checks passed");
 }
}
