package studio.chatcam.local;
import java.util.*;
public class Commands {
 static Korean run(String s,Korean prev){
  return new Korean(s,prev==null?new int[10]:prev.values,0,.25f,-8,8,0,Arrays.asList(100,150,200,250,300),prev==null?-1:prev.last,prev==null?1:prev.sign);
 }
 static void check(String s,int i,int n){
  Korean k=run(s,null);
  int actual=i==10?k.exposure:i==11?k.zoom:k.values[i];
  if(!k.found||actual!=n)throw new AssertionError(s+" -> "+actual);
 }
 public static void main(String[] args){
  String both="채도는 조금 낮추고 그림자는 많이 올려줘";
  check(both,2,-8);check(both,5,40);
  check("조명 번짐 줄여줘",4,-20);
  check("색온도 -25로 맞춰줘",0,-25);
  check("채도 20 올려줘",2,20);
  check("흑백으로",2,-100);check("2.5배로 확대",11,3);
  check("노출 -0.5로",10,-2);check("너무 어두워",10,2);
  check("채도는 그대로 두고 노출 좀 낮춰",10,-2);
  check("밝게 하지 말고 차갑게",0,-20);
  check("따뜻하게 하고 선명도 45로",7,45);
  check("그레인 없애줘",8,0);
  check("조금 어둡게",10,-1);
  check("그림자 밝게",5,20);
  check("하이라이트 -200",4,-100);
  check("대비는 낮추고 2배로",11,2);
  if(run("조금 더",run("채도 낮춰",null)).values[2]!=-28)throw new AssertionError();
  if(run("사진 설명해줘",null).found||run("노출 건드리지 마",null).found)throw new AssertionError();
  check("불빛이 퍼져",4,-20);
  check("당겨줘",11,1);
  check("너무 노래",0,-20);
  check("누런기 빼줘",0,-20);
  check("눈이 부셔",4,-20);
  System.out.println("25 checks passed");
 }
}
