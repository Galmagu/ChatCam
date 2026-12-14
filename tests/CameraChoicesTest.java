package studio.chatcam.local;
import java.util.*;
public class CameraChoicesTest {
 public static void main(String[] args){
  List<Integer> list=Arrays.asList(60,100,200,300);
  if(CameraChoices.nearest(list,.5f)!=0||CameraChoices.nearest(list,1)!=1||
     CameraChoices.nearest(list,2.9f)!=3||CameraChoices.nearest(list,5)!=3)throw new AssertionError();
  if(!CameraChoices.playSound(true,true)||!CameraChoices.playSound(true,false)||
     !CameraChoices.playSound(false,false)||CameraChoices.playSound(false,true))throw new AssertionError();
  double a=4./3;
  if(CameraChoices.previewScore(1440,1080,a,60,33333333)<CameraChoices.previewScore(1280,720,a,60,16666667))throw new AssertionError();
  if(CameraChoices.previewScore(1440,1080,a,30,33333333)>CameraChoices.previewScore(1280,720,a,30,16666667))throw new AssertionError();
  System.out.println("camera settings tests passed");
 }
}
