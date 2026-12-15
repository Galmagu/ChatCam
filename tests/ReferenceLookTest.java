package studio.chatcam.local;

import java.util.Arrays;

final class ReferenceLookTest {
 static void check(boolean condition,String message){
  if(!condition)throw new AssertionError(message);
 }

 static Scene strip(int blueToRed,int contrast){
  int[] pixels=new int[100];
  for(int i=0;i<pixels.length;i++){
   int y=128+(i-50)*contrast/100;
   pixels[i]=0xff000000|(y+blueToRed)<<16|y<<8|(y-blueToRed);
  }
  return new Scene(pixels,10,10);
 }

 public static void main(String[] args){
  Scene neutral=strip(0,90);
  int[] base=ReferenceLook.sample(neutral);
  check(Arrays.equals(new int[10],ReferenceLook.match(base,neutral)),"same scene is neutral");
  int[] warm=ReferenceLook.match(base,strip(8,90));
  check(warm[0]>0&&warm[1]==0&&warm[2]>0,"warm reference increases temperature and chroma");
  check(ReferenceLook.match(base,strip(-8,90))[0]<0,"cool reference reduces temperature");
  check(ReferenceLook.match(base,strip(0,160))[3]>0,"wider tonal range raises contrast");
  int[] flat=ReferenceLook.match(ReferenceLook.sample(strip(0,0)),neutral);
  check(flat[3]==35&&flat[7]==0&&flat[8]==0&&flat[9]==0,"flat sample stays bounded");
  System.out.println("Reference photo look tests passed");
 }
}
