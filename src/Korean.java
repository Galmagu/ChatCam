package studio.chatcam.local;

import java.util.*;
import java.util.regex.*;

final class Korean {
 static final String[] keys={"색온도|온기|따뜻|따스|차갑|차가|시원|푸르|노랗|노란|누렇|파랗|푸른|웜톤|쿨톤",
  "틴트|마젠타|초록기","채도|쨍|생생|색감|색깔|흑백","대비|명암|콘트라스트|컨트라스트",
  "하이라이트|빛퍼짐|눈이부|밝은부분|밝은곳|날아간|빛번|번짐|번지|번져|눈부","그림자|어두운부분|어두운곳|암부",
  "블랙|검정|검은색","선명|또렷|또렷이|뚜렷|샤픈|샤프","그레인|입자|노이즈","비네팅|가장자리",
  "밝|어둡|어두워|어두운|노출|환하|화사|빛이강","줌|확대|축소|가까이|멀리|배율|[0-9]배"};
 static final Pattern num=Pattern.compile("([+-]?[0-9]{1,4}(?:[.][0-9]{1,3})?)");
 static boolean has(String s,String words){return Pattern.compile(words).matcher(s).find();}
 static int clip(int x,int min,int max){return Math.max(min,Math.min(max,x));}
 int[] values;
 int exposure,zoom,last,sign;
 boolean found,limited;
 Korean(String text,int[] initial,int ev,float step,int min,int max,int z,List<Integer> ratios,int prev,int direction){
  values=initial.clone();exposure=ev;zoom=z;last=prev;sign=direction;
  String normalized=text.toLowerCase(Locale.ROOT).replaceAll("\\s+","").replace("ev","노출")
    .replace("뿌옇","대비올려").replace("뿌연","대비올려")
    .replace("누런기","노란기").replace("노랗게나와","색온도낮춰").replace("너무노래","색온도낮춰")
    .replace("불빛이퍼져","하이라이트낮춰").replace("빛이퍼져","하이라이트낮춰")
    .replace("가까이당겨","확대").replace("당겨줘","확대").replace("멀게","축소")
    .replace("흐리게","채도낮춰").replace("색을더진하게","채도올려").replace("노란끼","노란기");
  for(String s:normalized.split("[,，/;]|그리고|그다음|한뒤|면서|(?<=고)(?=.)")){
   if(s.endsWith("말고")||s.isEmpty()||has(s,"그대로|유지|하지마|지마|않게|건드리지|빼지|말아"))continue;
   if(has(s,"필름|시네마|빈티지")&&!has(s,"그레인|입자")){
    values=new int[]{20,5,-20,-10,-18,12,15,0,24,20};found=true;last=-1;continue;
   }
   int k=-1;
   for(int n:new int[]{4,5,6,7,8,9,1,2,3,0,11,10})if(has(s,keys[n])){k=n;break;}
   boolean follow=k<0;
   if(follow){
    if(last<0||!has(s,"더|덜|다시한번|조금만|반대로"))continue;
    k=last;
   }
   int dir=follow?sign:1;
   if(has(s,"줄|낮|내려|내리|빼|약하|적게|감소|어둡게|어둡고|축소|멀리|줌아웃"))dir=-1;
   else if(has(s,"올|높|늘|강하|추가|증가|밝게|키워"))dir=1;
   else if((k==4&&has(s,"번|눈부|눈이부|퍼짐|날아"))||(k==10&&has(s,"너무밝|밝아|밝네|빛이강|어둡게"))||
    (k==0&&has(s,"너무따뜻|너무노|누렇"))||has(s,"초록기|너무쨍|너무진"))dir=-1;
   if(k==0&&has(s,"차갑|차가|시원|푸르|쿨톤|파랗|푸른"))dir*=-1;
   if(has(s,"덜|반대로"))dir*=-1;
   int size=has(s,"아주조금|살짝|조금|약간|미세")?8:has(s,"많이|확실|아주|엄청|크게|팍")?40:20;
   Matcher m=num.matcher(s);boolean numeric=m.find();
   float value=numeric?Float.parseFloat(m.group()):0;
   boolean delta=has(s,"올|내려|내리|낮|줄|높|증가|감소|만큼|더|추가|빼")&&!has(s,"으로|설정|맞춰");
   if(k<10){
    int target=numeric?(delta?values[k]+dir*Math.round(Math.abs(value)):Math.round(value)):values[k]+dir*size;
    if(has(s,"없애|제거|끄기|꺼줘|원래대로"))target=0;
    if(s.contains("흑백"))target=-100;
    values[k]=clip(target,k>=7?0:-100,100);limited|=target!=values[k];
   }else if(k==10){
    float unit=step>0?step:1;
    int target=numeric?(delta?exposure+dir*Math.round(Math.abs(value)/unit):Math.round(value/unit)):
        exposure+dir*Math.max(1,Math.round(size*.025f/unit));
    exposure=clip(target,min,max);limited|=target!=exposure;
   }else{
    float target=numeric?value*100:ratios.get(zoom)*(float)Math.pow(1.35,dir*size/20f);
    limited|=target<ratios.get(0)||target>ratios.get(ratios.size()-1);
    for(int i=0;i<ratios.size();i++)if(Math.abs(ratios.get(i)-target)<Math.abs(ratios.get(zoom)-target))zoom=i;
   }
   last=k;sign=dir;found=true;
  }
 }
}
