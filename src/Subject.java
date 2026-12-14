package studio.chatcam.local;

import java.util.*;
import java.util.regex.*;

final class Subject {
 static final String[] names={"일반","네온사인","야경","인물","음식","술병","풍경","움직임"};
 static final String[] tips={"선택한 스타일만 적용","간판의 색과 야간 배경 균형","암부 노이즈와 조명 번짐 완화","역광에서 그림자 밝히기","따뜻한 색과 질감 강조","라벨 선명도와 유리 반사 균형","밝은 하늘과 지상의 대비 조절","밝기보다 짧은 노출을 유도"};
 static final Pattern percent=Pattern.compile("([0-9]{1,3})%");
 static int[] parse(String raw,int current,int look,int amount){
  String s=raw.toLowerCase(Locale.ROOT).replaceAll("\\s+","");
  if(s.matches(".*(하지마|말고|빼고|켜지마|취소).*"))return null;
  int m=-1,l=-1;
  if(s.matches(".*(술병|위스키|사케|양주|와인병|맥주병|병라벨|술라벨|위스키라벨).*"))m=5;
  else if(s.matches(".*(네온|간판|전광판|야간광고).*"))m=1;
  else if(s.matches(".*(움직이|움직임|달리는|뛰는|스포츠모드|동작모드).*"))m=7;
  else if(s.matches(".*(인물|셀카|사람얼굴|얼굴이|얼굴을|역광사진).*"))m=3;
  else if(s.matches(".*(음식|요리|먹음직|맛있게|디저트).*"))m=4;
  else if(s.matches(".*(야경|야간모드|밤거리|밤풍경|밤하늘|저조도).*"))m=2;
  else if(s.matches(".*(풍경|하늘|경치|노을).*"))m=6;
  else if(s.matches("일반(으로|촬영|모드|모드로)?.*"))m=0;
  if(s.matches(".*(필름|film).*")&&!s.matches(".*(그레인|입자).*"))l=2;
  else if(s.matches(".*(비비드|vivid).*"))l=1;
  else if(s.matches(".*(내추럴|내츄럴|natural).*"))l=0;
  Matcher match=percent.matcher(s);
  boolean has=match.find();
  if(m<0&&l<0&&!(has&&s.contains("강도")))return null;
  if(s.matches(".*(노출|채도|선명도|색온도|틴트|그림자|하이라이트|줌|비네팅|대비)[은는을를]?[-+0-9].*"))return null;
  return new int[]{m<0?current:m,l<0?look:l,has?Math.min(200,Integer.parseInt(match.group(1))):amount};
 }
 // A saturated neon channel can clip while perceived luminance remains low.
 static double glare(Scene s){
  int peak=0,total=0;
  for(int i=0;i<256;i++)total+=s.hist[0][i];
  for(int k=1;k<4;k++){
   int n=0;for(int j=250;j<256;j++)n+=s.hist[k][j];
   peak=Math.max(peak,n);
  }
  return Math.min(1,(s.white+.75*s.halo+45.0*peak/Math.max(1,total))/6.);
 }
 static double darkness(Scene s){return Math.min(1,s.dark/60+Math.max(0,100-s.median)/220.);}
 static double evBias(Scene s,int mode){
  double g=glare(s),d=darkness(s);
  switch(mode){
   case 1:return -.25-.85*g;
   case 2:return .2*d-.6*g;
   case 3:return .5*d-.25*g;
   case 4:return .22+.13*d-.55*g;
   case 5:return .12*d-.65*g;
   case 6:return -.45*g;
   case 7:return -.35-.25*d;
   default:return 0;
  }
 }
 static int ev(Scene s,int mode,int amount,int baseline,float step,int min,int max){
  if(!Float.isFinite(step)||step<=0)return baseline;
  return Scene.clip(baseline+(int)Math.round(evBias(s,mode)*Math.min(100,amount)/100./step),min,max);
 }
 static int[] grade(Scene s,int mode,int look,int amount,int[] custom){
  if(mode==0&&look<3)return Looks.target(s,look,amount);
  int[] a=look==3?custom.clone():Looks.target(s,look,100);
  double g=glare(s),d=darkness(s);
  if(mode!=0){
   // Blend style with scene goals so a night scene doesn't get maximum shadow lift.
   a[4]=(int)Math.round(a[4]*.48);
   a[5]=(int)Math.round(a[5]*.42);
   a[7]=(int)Math.round(a[7]*.55);
   switch(mode){
    case 1:
     a[2]=Math.min(16,a[2]);a[3]=a[3]/3-6;a[4]-=18+36*g;
     a[5]+=12+25*d;a[6]=a[6]/3+4;a[7]+=12;a[9]/=3;break;
    case 2:
     a[2]*=.65;a[3]/=2;a[4]-=8+26*g;a[5]+=8+18*d;
     a[7]*=.5;a[8]/=4;a[9]/=2;break;
    case 3:
     a[0]+=4;a[2]*=.55;a[3]/=3;a[4]-=20*g;a[5]+=10+30*d;
     a[6]+=5;a[7]/=2;break;
    case 4:
     a[0]+=10;a[2]+=6;a[3]+=3;a[4]-=22*g;a[5]+=6+14*d;a[7]+=13;break;
    case 5:
     a[2]*=.68;a[3]=a[3]/2+6;a[4]-=12+35*g;a[5]+=9+22*d;
     a[6]/=2;a[7]+=21;a[8]/=2;a[9]/=2;break;
    case 6:
     a[2]+=4;a[3]+=6;a[4]-=10+32*g;a[5]+=5+25*d;a[7]+=16;break;
    case 7:
     a[4]-=12*g;a[5]+=12+19*d;a[7]+=16-8*d;a[8]=0;break;
   }
  }
  for(int i=0;i<10;i++){
   int limit=mode==0?100:i==5?72:i==7?55:100;
   a[i]=Scene.clip(Math.round(a[i]*amount/100f),i<7?-100:0,limit);
  }
  if(mode==1){
   // Preserve dark tones when HDR and a film look are stacked.
   a[3]=Math.max(-6,a[3]);a[4]=Math.max(-52,a[4]);
   a[5]=Math.min(32,a[5]);a[6]=Math.min(5,a[6]);a[8]=Math.min(9,a[8]);
  }
  return a;
 }
}
