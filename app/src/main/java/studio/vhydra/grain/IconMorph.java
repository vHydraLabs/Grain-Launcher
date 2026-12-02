package studio.vhydra.grain;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

/** Draws in the host overlay so padding and the dock never clip the expanding surface. */
final class IconMorph extends View {
    private final ViewGroup host;
    private final MorphPath.Box origin,screen;
    private final ImageView icon;
    private final int artWidth,artHeight;
    private float anchorAlpha;
    private boolean hidingAnchor;
    private final RenderNode artwork=new RenderNode("Grain opening icon");
    private java.util.function.Consumer<MorphPath.Box> handoff;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Motion.Style style;
    private final Motion.Profile profile;
    private final float iconRadius, endIconSize;
    private final int fill;
    private float progress;
    private boolean launchPass;
    private ValueAnimator animator;

    static IconMorph create(GrainActivity a, ViewGroup host, View anchor, Motion.Style style) {
        if (!(anchor instanceof ImageView icon) || icon.getDrawable()==null || icon.getWidth()<=0 ||
                icon.getHeight()<=0 || host.getWidth()<=0 || host.getHeight()<=0) return null;
        Matrix position=new Matrix();
        icon.transformMatrixToGlobal(position);
        host.transformMatrixToLocal(position);
        RectF rect=new RectF(0,0,icon.getWidth(),icon.getHeight()); position.mapRect(rect);
        Outline outline=new Outline();
        if (icon.getOutlineProvider()!=null) icon.getOutlineProvider().getOutline(icon,outline);
        float radius=icon.getClipToOutline()?Math.max(0,outline.getRadius()):0;
        return new IconMorph(a,host,new MorphPath.Box(rect.left,rect.top,rect.right,rect.bottom),icon,radius,style);
    }

    private IconMorph(GrainActivity a,ViewGroup host,MorphPath.Box origin,ImageView icon,float radius,Motion.Style style) {
        super(a);
        this.host=host; this.origin=origin; this.icon=icon; this.style=style;
        int w=icon.getWidth(),h=icon.getHeight();
        artWidth=w; artHeight=h;
        artwork.setPosition(0,0,w,h);
        Canvas recording=artwork.beginRecording(w,h);
        try {
            if (radius>0) {
                Path clip=new Path(); clip.addRoundRect(0,0,w,h,radius,radius,Path.Direction.CW);
                recording.clipPath(clip);
            }
            icon.draw(recording);
        } finally { artwork.endRecording(); }
        profile=Motion.profile(style,a.prefs());
        iconRadius=radius>0?radius:Math.min(origin.width(),origin.height())*.25f;
        endIconSize=a.dp(78);
        screen=new MorphPath.Box(0,0,host.getWidth(),host.getHeight());
        fill=a.palette().panel(255,.20f)|0xff000000;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        layout(0,0,host.getWidth(),host.getHeight());
    }

    void playOpening(int duration,java.util.function.Consumer<MorphPath.Box> launch) {
        handoff=launch; launchPass=true;
        play(false,duration,this::invalidate);
    }
    private void sendHandoff(MorphPath.Box rect) {
        var callback=handoff;
        if (callback!=null) {
            handoff=null;
            host.post(()->callback.accept(rect));
        }
    }
    void play(boolean reverse,int duration,Runnable finished) {
        progress=reverse?1:0;
        host.getOverlay().add(this);
        anchorAlpha=icon.getTransitionAlpha();
        hidingAnchor=true;
        icon.setTransitionAlpha(0f);
        float end=reverse?0:launchPass?MorphPath.handoff(style):1;
        animator=ValueAnimator.ofFloat(progress,end);
        if (launchPass) duration=Math.max(1,Math.round(duration*end));
        animator.setDuration(duration); animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a->{progress=(float)a.getAnimatedValue(); invalidate();});
        animator.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator animation) {
                animator=null;
                if (reverse) remove();
                finished.run();
            }
        });
        animator.start();
    }
    void remove() {
        handoff=null;
        if (animator!=null) { animator.removeAllListeners(); animator.cancel(); animator=null; }
        host.getOverlay().remove(this);
        if (hidingAnchor) {
            hidingAnchor=false;
            icon.setTransitionAlpha(anchorAlpha);
        }
        artwork.discardDisplayList();
    }
    @Override protected void onDraw(Canvas c) {
        var box=MorphPath.frame(origin,screen,style,profile,progress);
        float radius=iconRadius*(1-progress);
        paint.setColor(fill);
        paint.setAlpha(Math.round(255*Math.min(1,progress*6)));
        c.drawRoundRect(box.left(),box.top(),box.right(),box.bottom(),radius,radius,paint);
        float w=MorphPath.mix(origin.width(),endIconSize,progress);
        float h=MorphPath.mix(origin.height(),endIconSize,progress);
        float scaleX=w/artWidth,scaleY=h/artHeight;
        if (style==Motion.Style.IOS27) {
            float growW=box.width()/origin.width(),growH=box.height()/origin.height();
            float ratio=(float)Math.sqrt(growW/growH);
            float stretch=1+(ratio-1)*.42f*(1-progress);
            scaleX*=stretch; scaleY/=stretch;
        }
        c.save();
        c.translate(box.cx(),box.cy()); c.scale(scaleX,scaleY);
        c.translate(-artWidth*.5f,-artHeight*.5f);
        if (c.isHardwareAccelerated()) c.drawRenderNode(artwork); else icon.draw(c);
        c.restore();
        if (launchPass && progress>=MorphPath.handoff(style)) sendHandoff(box);
    }
}
