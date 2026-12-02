package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;

/** A translucent rounded surface. Local light follows the pointer without moving its hit targets. */
class Glass extends LinearLayout {
    private static final String MATERIAL = """
            uniform float2 extent;
            uniform float2 finger;
            uniform float2 drag;
            uniform float corner;
            uniform float pressure;
            uniform float density;
            uniform float glint;
            uniform float4 tint;
            half4 main(float2 p) {
                float2 halfSize = extent * 0.5;
                float r = min(corner, min(halfSize.x, halfSize.y));
                float2 delta = p - halfSize;
                float2 q = abs(delta) - halfSize + r;
                float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                float coverage = clamp(0.5-d, 0.0, 1.0);
                float2 n = sign(delta)*max(q, 0.0);
                if (dot(n,n)>0.0001) n=normalize(n);
                else n=q.x>q.y?float2(sign(delta.x),0):float2(0,sign(delta.y));
                float depth=max(-d,0.0);
                float rim=1.0-smoothstep(0.0,1.0,depth);
                float2 lightDir=normalize(float2(-0.6,-0.8)+drag/max(80.0*density,1.0));
                float fingerLight=pressure*exp(-length(p-finger)/(40.0*density));
                float glancing=pow(max(dot(n,lightDir),0.0),4.0);
                float opposite=pow(max(dot(-n,lightDir),0.0),8.0);
                float spec=clamp(glint*rim*(.23+.72*glancing+.34*opposite+.48*fingerLight),0.0,1.0);
                float fill=.20*tint.a;
                float a=(fill+spec*(1.0-fill))*coverage;
                float3 rgb=(tint.rgb*fill*(1.0-spec)+float3(spec))*coverage;
                return half4(half3(rgb),half(a));
            }
            """;
    private final android.graphics.Matrix touchMatrix=new android.graphics.Matrix();
    private final android.graphics.RadialGradient halo;
    private final float density;
    private final UiMode mode;
    private float radius;
    private boolean weatherLens,headingBackdrop;
    private android.view.ViewTreeObserver dialogTree;
    private final android.view.ViewTreeObserver.OnPreDrawListener dialogGeometry = () -> {
        ((GrainActivity)getContext()).weatherLenses().update(false);
        return true;
    };
    Glass wallpaperLens() { weatherLens=true; return this; }
    Glass headingBackdrop() { headingBackdrop=true; radius=0; invalidateOutline(); return wallpaperLens(); }
    float radiusPx() { return radius; }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (weatherLens) {
            GrainActivity activity = (GrainActivity)getContext();
            activity.weatherLenses().add(this);
            if (getRootView() != activity.viewport().getRootView()) {
                dialogTree = getViewTreeObserver();
                dialogTree.addOnPreDrawListener(dialogGeometry);
            }
        }
    }
    private final Paint lip=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RuntimeShader shader;
    private final GradientDrawable fallback;
    private ValueAnimator light;
    private float touchX, touchY, originX, originY, dragX, dragY, pressure;

    Glass(Context context, int radiusDp) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        mode=((GrainActivity)context).mode();
        halo=mode==UiMode.HYPER?new android.graphics.RadialGradient(0,0,85*density,0xffffffff,0x00ffffff,android.graphics.Shader.TileMode.CLAMP):null;
        radius = mode.panelRadius(radiusDp) * density;
        RuntimeShader material;
        try { material = mode==UiMode.GLASS ? new RuntimeShader(MATERIAL) : null; }
        catch (IllegalArgumentException unsupportedShader) { material = null; }
        shader = material;
        setWillNotDraw(false);
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(android.view.View v,android.graphics.Outline out) {
                float r=Math.min(radius,Math.min(v.getWidth(),v.getHeight())*.5f);
                out.setRoundRect(0,0,v.getWidth(),v.getHeight(),r);
            }
        });
        setClipToOutline(true);
        fallback = new GradientDrawable();
        lip.setStyle(Paint.Style.STROKE);
        fallback.setCornerRadius(radius);
        if (shader != null) {
            surface.setShader(shader);
            shader.setFloatUniform("corner", radius);
            shader.setFloatUniform("density", density);
        }
        tune();
    }

    void radiusDp(int value) {
        radius=mode.panelRadius(value)*density;
        if (shader!=null) shader.setFloatUniform("corner", radius);
        fallback.setCornerRadius(radius);
        invalidateOutline(); invalidate();
    }
    void tune() {
        HomeStore prefs = ((GrainActivity)getContext()).prefs();
        int color = ((GrainActivity)getContext()).palette().argb;
        if (mode!=UiMode.GLASS) {
            int fill=mode.surface(color,getContext().getColor(android.R.color.system_neutral1_800));
            if (mode==UiMode.HYPER) {
                int ambient=((GrainActivity)getContext()).ambientColor();
                int alpha=Math.round((color>>>24)*(android.graphics.Color.luminance(ambient)>.5?.80f:.62f));
                fill=UiMode.blend(fill,ambient,.22f,alpha);
                fallback.setOrientation(GradientDrawable.Orientation.TL_BR);
                fallback.setColors(new int[]{UiMode.blend(fill,0xffffffff,.14f,alpha),UiMode.blend(fill,color,.03f,alpha)});
                fallback.setStroke(1,(Math.round(prefs.level(HomeStore.Level.SHINE)*.9f)<<24)|0xffffff);
            } else fallback.setColor(fill);
            invalidate();
            return;
        }
        fallback.setColor((color & 0x00ffffff) | (Math.round((color>>>24)*.20f)<<24));
        invalidate();
        if (shader==null) return;
        shader.setFloatUniform("tint", ((color>>>16)&255)/255f, ((color>>>8)&255)/255f, (color&255)/255f, (color>>>24)/255f);
        shader.setFloatUniform("glint", prefs.level(HomeStore.Level.SHINE)/60f);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (shader != null) shader.setFloatUniform("extent", (float) w, (float) h);
        if (w>0 && h>0) lip.setShader(new android.graphics.LinearGradient(0,h,w,0,
                new int[]{0xdaffffff,0x18ffffff,0x94ffffff,0x0cffffff,0xdcffffff},null,android.graphics.Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (headingBackdrop) return;
        if (shader == null || !canvas.isHardwareAccelerated()) {
            fallback.setBounds(0,0,getWidth(),getHeight());
            fallback.draw(canvas);
            if (mode==UiMode.HYPER && pressure>.001f) {
                lip.setAlpha(Math.round(pressure*145)); lip.setStrokeWidth(density);
                touchMatrix.setTranslate(touchX,touchY); halo.setLocalMatrix(touchMatrix); lip.setShader(halo);
                canvas.drawRoundRect(.5f,.5f,getWidth()-.5f,getHeight()-.5f,radius,radius,lip);
            }
            if (mode!=UiMode.GLASS) return;
            float inset=.5f;
            lip.setStrokeWidth(2*inset);
            lip.setAlpha(Math.round(2.55f*((GrainActivity)getContext()).prefs().level(HomeStore.Level.SHINE)));
            canvas.drawRoundRect(inset,inset,getWidth()-inset,getHeight()-inset,Math.max(0,radius-inset),Math.max(0,radius-inset),lip);
            return;
        }
        shader.setFloatUniform("finger", touchX, touchY);
        shader.setFloatUniform("pressure", pressure);
        shader.setFloatUniform("drag", dragX, dragY);
        canvas.drawRect(0, 0, getWidth(), getHeight(), surface);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (headingBackdrop || mode==UiMode.MATERIAL) return super.dispatchTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                originX = touchX = e.getX(); originY = touchY = e.getY();
                dragX = dragY = 0;
                illuminate(1f, 90);
            }
            case MotionEvent.ACTION_MOVE -> {
                touchX = e.getX(); touchY = e.getY();
                float limit = 4 * density;
                dragX = Math.max(-limit, Math.min(limit, (touchX - originX) * 0.15f));
                dragY = Math.max(-limit, Math.min(limit, (touchY - originY) * 0.15f));
                invalidate();
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> illuminate(0f, 240);
        }
        return super.dispatchTouchEvent(e);
    }

    private void illuminate(float target, int duration) {
        if (light != null) light.cancel();
        light = ValueAnimator.ofFloat(pressure, target);
        light.setDuration(duration);
        light.setInterpolator(new DecelerateInterpolator());
        light.addUpdateListener(a -> { pressure = (float) a.getAnimatedValue(); invalidate(); });
        light.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (light != null) light.cancel();
        if (dialogTree != null && dialogTree.isAlive()) dialogTree.removeOnPreDrawListener(dialogGeometry);
        dialogTree = null;
        if (weatherLens) ((GrainActivity)getContext()).weatherLenses().remove(this);
        super.onDetachedFromWindow();
    }
}
