package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

final class MotionPreview extends FrameLayout {
    private final GrainActivity activity;
    private final ImageView origin;
    private IconMorph morph;
    private final Runnable clear=this::clear;
    MotionPreview(GrainActivity a) {
        super(a);
        activity=a;
        setBackground(a.rounded(a.palette().panel(255,.24f)|0xff000000,20)); setClipToOutline(true);
        origin=new ImageView(a); origin.setImageResource(R.mipmap.grain);
        var lp=new LayoutParams(a.dp(32),a.dp(32),Gravity.BOTTOM|Gravity.START);
        lp.setMargins(a.dp(14),0,0,a.dp(10)); addView(origin,lp);
        setContentDescription(a.getString(R.string.preview)); setFocusable(true);
    }
    void play(Motion.Style style) { play(style,activity.prefs().openingTime()); }
    void play(Motion.Style style,int percent) {
        clear();
        int ms=Motion.openingMs(style,activity.prefs(),percent);
        if (ms==0 || !ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow()) return;
        morph=IconMorph.create(activity,this,origin,style);
        if (morph!=null) morph.play(false,ms,()->postDelayed(clear,300));
    }
    private void clear() {
        removeCallbacks(clear);
        if (morph!=null) {morph.remove();morph=null;}
    }
    @Override protected void onDetachedFromWindow() { clear(); super.onDetachedFromWindow(); }
}
