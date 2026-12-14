package studio.chatcam.local;
import android.graphics.*;
import android.view.View;
import java.util.Arrays;

final class Preview {
 static final String PROGRAM =
 "uniform shader src;\n" +
 "uniform float4 rect;\n" +
 "uniform float4 tone;\n" +
 "uniform float4 light;\n" +
 "uniform float2 fx;\n" +
 "float lum(float3 c){return dot(c,float3(54,183,19)/256.0);}\n" +
 "half4 main(float2 p){\n" +
 " half4 raw=src.eval(p);\n" +
 " if(raw.a<0.01)return raw;\n" +
 " float3 c=float3(raw.rgb);\n" +
 " float y=lum(c);\n" +
 " float lo=max(0.0,1.0-2.0*y),hi=max(0.0,2.0*y-1.0);\n" +
 " float d=(y-128.0/255.0)*tone.w*0.8+\n" +
 " (hi*light.x*65.0+lo*(1.0-lo*0.75)*light.y*130.0+lo*lo*light.z*45.0)/255.0;\n" +
 " float2 uv=(p-rect.xy)/rect.zw;\n" +
 " if(light.w>0.0 && min(min(uv.x,uv.y),min(1.0-uv.x,1.0-uv.y))>0.003){\n" +
 "  float3 n=float3(src.eval(p+float2(1,0)).rgb)+float3(src.eval(p-float2(1,0)).rgb)\n" +
 "          +float3(src.eval(p+float2(0,1)).rgb)+float3(src.eval(p-float2(0,1)).rgb);\n" +
 "  d+=(4.0*y-lum(n))*light.w*0.25;\n" +
 " }\n" +
 " if(fx.x>0.0){\n" +
 "  float noise=fract(52.982*fract(dot(floor(p),float2(0.06711,0.005837))));\n" +
 "  d+=(noise-0.5)*fx.x*0.25;\n" +
 " }\n" +
 " float2 q=uv*2.0-1.0;\n" +
 " float r=dot(q,q)*0.5;\n" +
 " d-=y*r*r*fx.y*0.9;\n" +
 " c+=(tone.x*float3(35,0,-35)+tone.y*float3(12.5,-25,12.5))/255.0;\n" +
 " c+=(c-lum(c))*tone.z+d;\n" +
 " return half4(half3(clamp(c,0.0,1.0)),1.0);\n" +
 "}\n";
 private final RuntimeShader shader=new RuntimeShader(PROGRAM);
 private final RectF area=new RectF();
 private int[] previous;
 void draw(View layer,RectF rect,int[] a){
  if(rect.isEmpty())return;
  if(area.equals(rect)&&Arrays.equals(previous,a))return;
  area.set(rect);previous=a.clone();
  if(Arrays.equals(a,new int[10])){layer.setRenderEffect(null);return;}
  shader.setFloatUniform("rect",rect.left,rect.top,rect.width(),rect.height());
  shader.setFloatUniform("tone",a[0]*.01f,a[1]*.01f,a[2]*.01f,a[3]*.01f);
  shader.setFloatUniform("light",a[4]*.01f,a[5]*.01f,a[6]*.01f,a[7]*.01f);
  shader.setFloatUniform("fx",a[8]*.01f,a[9]*.01f);
  layer.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader,"src"));
 }
}
