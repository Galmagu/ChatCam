package studio.chatcam.local;

final class ReferenceLook {
 static int[] sample(Scene scene){
  return new int[]{scene.cast?1:0,scene.warm,scene.tint,scene.chroma,scene.low,scene.median,scene.upper};
 }

 static int[] match(int[] source,Scene reference){
  int[] target=sample(reference);
  int[] grade=new int[Grade.names.length];
  if(source[0]==1&&target[0]==1){
   grade[0]=bounded((source[1]-target[1])/.7,45);
   grade[1]=bounded((source[2]-target[2])/.525,35);
  }
  // Photo content affects the measurements, so keep large corrections in check.
  grade[2]=bounded(100.0*(target[3]-source[3])/Math.max(18,source[3]),45);
  int span=source[6]-source[4];
  int targetSpan=target[6]-target[4];
  grade[3]=bounded(125.0*(targetSpan-span)/Math.max(48,span),35);
  // Estimate roll-off relative to the median, independent of overall exposure.
  double gain=1+grade[3]*.008;
  grade[4]=bounded(((target[6]-target[5])-(source[6]-source[5])*gain)*1.5,30);
  grade[5]=bounded(((source[5]-source[4])*gain-(target[5]-target[4]))*1.5,30);
  return grade;
 }

 private static int bounded(double value,int limit){
  return Scene.clip((int)Math.round(value),-limit,limit);
 }
}
