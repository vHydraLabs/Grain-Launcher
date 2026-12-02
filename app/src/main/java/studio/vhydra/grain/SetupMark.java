package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Engraved impressions of the seed from the launcher icon, drawn in its original coordinates. */
final class SetupMark extends View {
    static final int PAPER=0xffe6f3c8;
    private final Engraving engraving=new Engraving();
    private final boolean animate;
    private ValueAnimator reveal;
    private float phase=1;

    SetupMark(Context context,boolean animate) {
        super(context);
        this.animate=animate && ValueAnimator.areAnimatorsEnabled();
        if (this.animate) phase=0;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!animate || phase==1) return;
        reveal=ValueAnimator.ofFloat(0,1);
        reveal.setDuration(560);
        reveal.setInterpolator(new PathInterpolator(.19f,.7f,.22f,1f));
        reveal.addUpdateListener(v->{phase=(float)v.getAnimatedValue();invalidate();});
        reveal.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (reveal!=null) { reveal.cancel(); reveal=null; phase=1; }
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        engraving.draw(canvas,getWidth(),getHeight(),phase);
    }

    static final class Engraving {
        private final Path seed=new Path(),vein=new Path(),edge=new Path();
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final PathMeasure rim;

        Engraving() {
            seed.moveTo(35,64); seed.cubicTo(32,47,45,34,72,33);
            seed.cubicTo(75,54,64,74,43,75); seed.quadTo(35,75,35,64); seed.close();
            vein.moveTo(41,69); vein.quadTo(51,52,65,41);
            rim=new PathMeasure(seed,true);
            ink.setStrokeJoin(Paint.Join.ROUND); ink.setStrokeCap(Paint.Cap.ROUND);
        }

        void draw(Canvas canvas,int width,int height,float phase) {
            float unit=Math.min(width/52f,height/50f);
            if (unit<=0) return;
            canvas.save();
            canvas.translate(width*.5f,height*.51f);
            canvas.scale(unit,unit);
            canvas.translate(-54,-54);
            for (int i=10;i>=1;i--) {
                float offset=i*(.46f+phase*.26f);
                canvas.save();
                canvas.translate(-offset,offset*.60f);
                ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(.22f);
                ink.setColor(PAPER); ink.setAlpha(40+(10-i)*9);
                canvas.drawPath(seed,ink);
                canvas.restore();
            }
            ink.setStyle(Paint.Style.FILL); ink.setColor(PAPER);
            canvas.drawPath(seed,ink);
            ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(.68f); ink.setColor(0xff637050);
            canvas.drawPath(vein,ink);
            if (phase<1) {
                float length=rim.getLength();
                edge.rewind();
                rim.getSegment(phase*length,Math.min(length,(phase+.18f)*length),edge,true);
                ink.setStrokeWidth(.66f); ink.setColor(0xfffafff0); canvas.drawPath(edge,ink);
            }
            canvas.restore();
        }
    }
}
