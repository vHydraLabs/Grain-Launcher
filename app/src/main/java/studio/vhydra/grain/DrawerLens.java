package studio.vhydra.grain;

import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.view.View;

/** Filters only the scrolled contents. Title, caret and search text are separate foreground views. */
final class DrawerLens {
    static final String SOURCE = """
        uniform shader icons;
        uniform float4 box;
        uniform float radius, density, bend, headerBottom, frost, searchFrost;

        half4 blurAt(float2 p,float sigma) {
            if (sigma<.15) return icons.eval(p);
            // Separable binomial weights [1,4,6,4,1] evaluated in a single local pass.
            half4 sum=half4(0);
            for(int y=-2;y<=2;y++) {
                float wy=y==0?6.0:(y==-1 || y==1?4.0:1.0);
                for(int x=-2;x<=2;x++) {
                    float wx=x==0?6.0:(x==-1 || x==1?4.0:1.0);
                    sum+=icons.eval(p+float2(x,y)*sigma)*half(wx*wy/256.0);
                }
            }
            return sum;
        }

        half4 main(float2 p) {
            if (headerBottom>0.0 && p.y<headerBottom+12.0*density) {
                float fade=1.0-smoothstep(headerBottom-6.0*density,headerBottom+12.0*density,p.y);
                return blurAt(p,frost*fade);
            }
            float2 halfSize=(box.zw-box.xy)*.5;
            float2 delta=p-(box.xy+halfSize);
            float r=min(radius,min(halfSize.x,halfSize.y));
            float2 q=abs(delta)-halfSize+r;
            float d=length(max(q,0.0))+min(max(q.x,q.y),0.0)-r;
            if(d>=0.0) return icons.eval(p);
            if(searchFrost>0.0) return blurAt(p,searchFrost*smoothstep(0.0,2.0*density,-d));
            float2 v=delta-clamp(delta,-halfSize+r,halfSize-r);
            float2 normal=v/max(length(v),.001);
            float t=clamp(-d/max(1.0,9.0*density),0.0,1.0);
            float bevel=4.0*t*(1.0-t);
            return icons.eval(p-(bevel*normal*10.0*density+delta*.13*smoothstep(0.0,1.0,t))*bend);
        }
        """;

    private final RuntimeShader shader;
    private int left=-1,top=-1,width=-1,height=-1,headerBottom=-1;

    DrawerLens(GrainActivity activity) {
        float density=activity.getResources().getDisplayMetrics().density;
        float frost=activity.blurDp()*density*.36f;
        boolean material=activity.mode()==UiMode.MATERIAL;
        float bend=material?0:activity.prefs().level(HomeStore.Level.REFRACTION)/100f;
        RuntimeShader effect=null;
        if (bend>0 || frost>0) {
            try { effect=new RuntimeShader(SOURCE); } catch (IllegalArgumentException unavailable) {}
        }
        shader=effect;
        if (shader==null) return;
        shader.setFloatUniform("density",density);
        shader.setFloatUniform("bend",bend);
        shader.setFloatUniform("frost",frost);
        shader.setFloatUniform("searchFrost",material?frost:0f);
    }

    void layout(View icons,Glass field,View header) {
        if (shader==null || field.getWidth()==0 || icons.getWidth()==0) return;
        int x=field.getLeft()-icons.getLeft(),y=field.getTop()-icons.getTop();
        int w=field.getWidth(),h=field.getHeight();
        int bottom=header.getVisibility()==View.VISIBLE?header.getBottom()-icons.getTop():0;
        if (left==x && top==y && width==w && height==h && headerBottom==bottom) return;
        left=x; top=y; width=w; height=h; headerBottom=bottom;
        shader.setFloatUniform("box",(float)x,(float)y,(float)(x+w),(float)(y+h));
        shader.setFloatUniform("radius",field.radiusPx());
        shader.setFloatUniform("headerBottom",(float)bottom);
        icons.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader,"icons"));
    }
}
