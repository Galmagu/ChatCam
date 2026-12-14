package studio.chatcam.local;

import java.util.regex.*;
import java.util.Locale;

final class Hdr {
 // User order: highlights, anchor, shadows, deep shadows.
 final int[] iso={125,400,250,200}, speed={250,60,15,8};
 int shadows=75,lights=75;
 static final Pattern token=Pattern.compile("HDR([1-4])ISO([0-9]{1,6})셔터1/([0-9]{1,6})초?|(암부합성|광원보호)([0-9]{1,3})%?");
 static String normalize(String s){return s.toUpperCase(Locale.ROOT).replaceAll("[\\s,，;]+","");}
 static Hdr parse(String text){
  String s=normalize(text);
  Matcher m=token.matcher(s);
  Hdr h=new Hdr();int end=0;
  while(m.find()){
   if(m.start()!=end)throw new IllegalArgumentException("예시  HDR4 ISO800 셔터1/8");
   end=m.end();
   if(m.group(1)!=null){
    int i=Integer.parseInt(m.group(1))-1;
    h.iso[i]=Integer.parseInt(m.group(2));h.speed[i]=Integer.parseInt(m.group(3));
    if(h.speed[i]==0||h.iso[i]==0)throw new IllegalArgumentException("ISO와 셔터 분모는 양수로 입력하세요");
   }else{
    int n=Integer.parseInt(m.group(5));
    if(n>100)throw new IllegalArgumentException("합성 강도 범위 0~100");
    if(m.group(4).equals("암부합성"))h.shadows=n;else h.lights=n;
   }
  }
  if(end==0||end!=s.length())throw new IllegalArgumentException("예시  HDR4 ISO800 셔터1/8");
  return h;
 }
 long ns(int i){return Math.round(1e9/speed[i]);}
 void validate(long min,long max,int low,int high){
  double last=0;
  for(int i=0;i<4;i++){
   if(ns(i)<min||ns(i)>max||iso[i]<low||iso[i]>high)
    throw new IllegalArgumentException("HDR"+(i+1)+" 범위 초과 · ISO "+low+"~"+high+" · 셔터 1/"+(long)Math.ceil(1e9/max)+"~1/"+(long)(1e9/min));
   double value=ns(i)*(double)iso[i];
   if(value<last)throw new IllegalArgumentException("HDR1부터 4까지 노출이 증가하도록 설정하세요");
   last=value;
  }
 }
 void set(Bracket b){
  for(int i=0;i<4;i++){
   int j=i<2?1-i:i;
   b.iso[j]=iso[i];b.times[j]=ns(i);
  }
 }
 int mix(int before,int after,int weight,int k){
  int amount=k==1?lights:shadows;
  return Fusion.blend(before,after,Math.min(256,weight*amount/100));
 }
 public String toString(){
  StringBuilder s=new StringBuilder();
  for(int i=0;i<4;i++)s.append("HDR").append(i+1).append(" ISO").append(iso[i]).append(" 셔터1/").append(speed[i]).append("\n");
  return s+"암부합성 "+shadows+", 광원보호 "+lights;
 }
}
