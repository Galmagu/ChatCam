package studio.chatcam.local;
public class HdrTest {
 static void check(boolean flag){if(!flag)throw new AssertionError();}
 public static void main(String[] args){
  Hdr h=Hdr.parse("HDR1 ISO125 셔터1/250\nHDR2 ISO400 셔터1/60\nHDR3 ISO800 셔터1/15\nHDR4 ISO1600 셔터1/8\n암부합성 80 광원보호 90");
  h.validate(49854,149993768,25,3200);
  Bracket b=new Bracket(8333700,118,49854,149993768,25,3200);
  h.set(b);check(b.iso[0]==400&&b.iso[1]==125&&b.times[3]==125000000&&b.iso[3]==1600);
  Hdr edit=Hdr.parse(h+" HDR4 ISO1200 셔터1/8, 암부합성 0");
  check(edit.iso[3]==1200&&edit.iso[2]==800&&edit.lights==90&&edit.mix(0xff000000,0xffffffff,256,3)==0xff000000);
  for(String bad:new String[]{"HDR3 ISO9000 셔터1/15","HDR4 ISO1500 셔터1/6","암부합성 101","HDR1 ISO100 셔터1/0","HDR4 ISO25 셔터1/60","광원보호 30 이상"}){
   try{Hdr.parse(bad).validate(49854,149993768,25,3200);throw new AssertionError(bad);}catch(IllegalArgumentException expected){}
  }
  System.out.println("HDR commands PASS");
 }
}
