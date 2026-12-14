package studio.chatcam.local;
final class Capture {
 static double score(int w,int h,int goal){
  double pixels=(double)w*h;
  return Math.abs(pixels-goal)+Math.abs((double)w/h-4.0/3)*goal*.1;
 }
}
