package studio.chatcam.local;
public class Sizes {
 public static void main(String[] args){
  int[][] sizes={{1920,1440},{4000,3000},{4032,3024},{4608,3456}};
  for(int goal:new int[]{12000000,2800000}){
   int width=0;double best=Double.MAX_VALUE;
   for(int[] s:sizes){
    double n=Capture.score(s[0],s[1],goal);
    if(n<best){width=s[0];best=n;}
   }
   if(width!=(goal==12000000?4000:1920))throw new AssertionError();
  }
  System.out.println("Normal and fallback JPEG selection passed");
 }
}
