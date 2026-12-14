package studio.chatcam.local;
final class Bracket {
 final long[] times=new long[4];
 final int[] iso=new int[4];
 Bracket(long ns,int sensitivity,long min,long max,int floor,int ceiling){
  // Match preview brightness for the anchor, then add light via time.
  long anchor=Math.min(16666667L,Math.round(ns*(double)sensitivity/floor));
  double gain=Math.max(floor,Math.min(ceiling,ns*(double)sensitivity/anchor));
  double[] factors={1,.24,4,7.5};
  for(int i=0;i<4;i++){
   times[i]=Math.max(min,Math.min(max,Math.round(anchor*factors[i])));
   iso[i]=(int)Math.max(floor,Math.min(ceiling,Math.round(gain*anchor*factors[i]/times[i])));
  }
 }
}
