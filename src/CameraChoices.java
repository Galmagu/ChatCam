package studio.chatcam.local;
import java.util.List;
final class CameraChoices {
 static boolean playSound(boolean required,boolean silentRequested){
  return required||!silentRequested;
 }
 static int nearest(List<Integer> stops,float ratio){
  int target=Math.round(ratio*100);
  int pos=java.util.Collections.binarySearch(stops,target);
  if(pos>=0)return pos;
  int right=-pos-1;
  if(right==0)return 0;
  if(right>=stops.size())return stops.size()-1;
  return stops.get(right)-target<target-stops.get(right-1)?right:right-1;
 }
 static double previewScore(int width,int height,double aspect,int fps,long minimumNs){
  return (fps==60&&minimumNs>17000000?100000:0)+10000*Math.abs((double)width/height-aspect)+Math.abs(width-1440);
 }
}
