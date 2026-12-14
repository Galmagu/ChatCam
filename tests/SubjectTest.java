package studio.chatcam.local;
import java.util.*;
public class SubjectTest {
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
 static Scene frame(int bg,int light){
  int[] p=new int[128*96];Arrays.fill(p,0xff000000|bg);
  if(light!=0)Arrays.fill(p,0,1200,0xff000000|light);
  return new Scene(p,128,96);
 }
 static void cmd(String text,int mode,int style,int amount){
  int[] r=Subject.parse(text,0,1,100);
  check(Arrays.equals(r,new int[]{mode,style,amount}),text+" "+Arrays.toString(r));
 }
 public static void main(String[] args){
  cmd("술병 라벨이 잘 보이게 해주고 일본 필름 사진처럼 만들어줘",5,2,100);
  cmd("밤에 간판 글씨가 잘 보이게 찍고 싶어",1,1,100);
  cmd("네온사인은 선명하게 찍고 주변 배경은 너무 어둡지 않게 해줘",1,1,100);
  cmd("네온사인 + Natural 80%",1,0,80);
  cmd("야경 필름 120%",2,2,120);
  cmd("역광 인물",3,1,100);cmd("음식 비비드",4,1,100);
  cmd("풍경 내추럴",6,0,100);cmd("움직이는 고양이",7,1,100);
  cmd("일반 모드",0,1,100);
  check(Subject.parse("노출 -0.7, 하이라이트 -30",0,1,100)==null,"manual");
  check(Subject.parse("필름 그레인 줄여줘",0,1,100)==null,"grain");
  check(Subject.parse("네온으로 하지마",0,1,100)==null,"negative");
  Scene dim=frame(0x181818,0),red=frame(0x181818,0xff0022),day=frame(0xbababa,0),bar=frame(0x181818,0xffffff);
  check(Subject.evBias(red,1)<Subject.evBias(dim,1),"red channel clipping");
  check(Subject.evBias(bar,5)<Subject.evBias(dim,5),"bottle glare");
  int[] custom={8,4,10,20,0,0,0,0,30,10};
  check(Arrays.equals(custom,Subject.grade(bar,0,3,100,custom)),"custom");
  for(int m=0;m<8;m++)for(int l=0;l<4;l++){
   for(Scene s:new Scene[]{dim,red,day,bar}){
    int ev=Subject.ev(s,m,100,-1,.25f,-4,4);
    int offset=ev+1;
    check(Subject.ev(s,m,100,ev-offset,.25f,-4,4)==ev,"drift");
    check(Subject.ev(s,m,0,-1,.25f,-4,4)==-1,"neutral");
    check(Arrays.equals(new int[10],Subject.grade(s,m,l,0,custom)),"zero");
    for(int x=0;x<=200;x+=10){
     int[] v=Subject.grade(s,m,l,x,custom);
     for(int i=0;i<10;i++)check(v[i]<101&&v[i]>=(i<7?-100:0),"range");
    }
   }
  }
  for(int m:new int[]{1,5})System.out.println(Subject.names[m]+" bar EV "+Subject.ev(bar,m,100,0,1f/3,-6,6)/3f+" "+Arrays.toString(Subject.grade(bar,m,m==1?0:2,100,custom)));
  System.out.println("PASS 8 modes x 4 styles and 4 synthetic scenes");
 }
}
