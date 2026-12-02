package studio.vhydra.grain;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.util.List;
import static studio.vhydra.grain.GrainActivity.*;

/** A small Home and drawer. A practice swipe moves both scenes directly with the finger. */
final class SetupPreview extends FrameLayout {
    private final GrainActivity a;
    private final boolean interactive;
    private LinearLayout home,drawer;
    private View drawerTitle,search;
    private boolean open,tracking;
    private float downY,downX,fraction;
    private ValueAnimator motion;

    SetupPreview(GrainActivity activity,boolean interactive) {
        super(activity); a=activity; this.interactive=interactive;
        setClipToOutline(true);
        if (interactive) {
            setFocusable(true);
            setClickable(true);
        } else setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        refresh();
    }

    void refresh() {
        cancelMotion(); removeAllViews();
        var mode=a.mode();
        var background=a.rounded(UiMode.blend(0xff131917,a.palette().accent(),.10f,130),22);
        background.setStroke(a.dp(1),0x387e8884); setBackground(background);
        List<AppCatalog.Entry> apps=a.setupApps();
        home=a.column(); a.pad(home,14,12);
        home.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        home.setGravity(mode==UiMode.HYPER?Gravity.CENTER_HORIZONTAL:Gravity.START);
        TextClock clock=new TextClock(a);
        clock.setTextColor(WHITE); clock.setTextSize(42); clock.setIncludeFontPadding(false);
        clock.setTypeface(a.getResources().getFont(mode==UiMode.MATERIAL?R.font.inter_semibold:R.font.inter_regular));
        clock.setFormat12Hour("h:mm"); clock.setFormat24Hour("HH:mm");
        clock.setTransformationMethod(new ClockAccent()); clock.setLetterSpacing(-.04f); home.addView(clock);
        TextClock date=new TextClock(a); date.setTextColor(MUTED); date.setTextSize(13);
        var locale=a.getResources().getConfiguration().getLocales().get(0);
        String day=android.text.format.DateFormat.getBestDateTimePattern(locale,"EEEMMMd");
        date.setFormat12Hour(day); date.setFormat24Hour(day); home.addView(date);
        a.gap(home,12);
        var dock=new Glass(a,Math.min(a.prefs().dockRadius(),26)).wallpaperLens();
        dock.setGravity(Gravity.CENTER); a.pad(dock,6,4);
        dock.addView(iconRow(apps,0),MATCH,WRAP); home.addView(dock,MATCH,WRAP);
        addView(home,new LayoutParams(MATCH,WRAP,Gravity.CENTER_VERTICAL));
        if (interactive) {
            drawer=a.column(); a.pad(drawer,14,12);
            drawer.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            drawerTitle=a.text(a.getString(R.string.apps),21,WHITE,"sans-serif-medium"); drawer.addView(drawerTitle);
            a.gap(drawer,5); drawer.addView(iconRow(apps,0),MATCH,WRAP);
            if (apps.size()>4) drawer.addView(iconRow(apps,4),MATCH,WRAP);
            a.gap(drawer,6);
            var bar=new Glass(a,16).wallpaperLens(); a.pad(bar,10,6);
            bar.setGravity(Gravity.CENTER_VERTICAL); bar.addView(new Glyph(a,Glyph.Shape.SEARCH,MUTED),a.dp(15),a.dp(15));
            var hint=a.text(a.getString(R.string.search),13,MUTED,"sans-serif"); hint.setPadding(a.dp(7),0,0,0);
            bar.addView(hint); drawer.addView(bar,MATCH,WRAP); search=bar;
            addView(drawer,new LayoutParams(MATCH,WRAP,Gravity.CENTER_VERTICAL));
            rest();
        }
    }

    private LinearLayout iconRow(List<AppCatalog.Entry> apps,int offset) {
        var row=new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL);
        int count=Math.max(1,Math.min(4,apps.size()-offset));
        for (int i=0;i<count;i++) {
            var holder=new FrameLayout(a);
            var icon=new ImageView(a);
            if (apps.isEmpty()) { icon.setImageResource(R.mipmap.grain); IconShape.apply(icon,a.prefs().shape()); }
            else a.setIcon(apps.get(offset+i),icon);
            holder.addView(icon,new LayoutParams(a.dp(33),a.dp(33),Gravity.CENTER));
            row.addView(holder,new LinearLayout.LayoutParams(0,a.dp(40),1));
        }
        return row;
    }

    private void rest() {
        fraction=0;
        home.setVisibility(open?INVISIBLE:VISIBLE); drawer.setVisibility(open?VISIBLE:INVISIBLE);
        for (View v:new View[]{home,drawer}) { v.setAlpha(1); v.setTranslationY(0); }
        setContentDescription(a.getString(open?R.string.practice_close:R.string.practice_open));
    }

    private void drawFraction(float value) {
        fraction=value;
        View from=open?drawer:home, to=open?home:drawer;
        from.setVisibility(VISIBLE); to.setVisibility(VISIBLE);
        float travel=Math.min(a.dp(64),getHeight()*.46f);
        from.setTranslationY(-travel*value); from.setAlpha(1-value);
        to.setTranslationY(travel*(1-value)); to.setAlpha(value);
    }
    private void cancelMotion() {
        if (motion!=null) { motion.removeAllListeners(); motion.cancel(); motion=null; }
    }
    private void settle(boolean change) {
        cancelMotion();
        if (!ValueAnimator.areAnimatorsEnabled()) { if (change) open=!open; rest(); return; }
        motion=ValueAnimator.ofFloat(fraction,change?1:0);
        motion.setDuration(Math.round(190*Math.abs((change?1:0)-fraction)));
        motion.setInterpolator(new DecelerateInterpolator());
        motion.addUpdateListener(anim->drawFraction((float)anim.getAnimatedValue()));
        motion.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                motion=null; if (change) open=!open; rest();
            }
        });
        motion.start();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!interactive) return super.onTouchEvent(e);
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (motion!=null) motion.end();
                downY=e.getY(); downX=e.getX();
                int y=(int)downY-drawer.getTop();
                tracking=!open || y<=drawerTitle.getBottom()+a.dp(6) || y>=search.getTop()-a.dp(4);
                if (tracking) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            case MotionEvent.ACTION_MOVE -> {
                if (tracking) drawFraction(Math.min(1,Math.max(0,(downY-e.getY())/a.dp(68))));
                return true;
            }
            case MotionEvent.ACTION_UP -> {
                getParent().requestDisallowInterceptTouchEvent(false);
                float dx=e.getX()-downX,dy=downY-e.getY();
                if (Math.hypot(dx,dy)<=ViewConfiguration.get(a).getScaledTouchSlop()) performClick();
                else if (tracking) settle(LauncherLayout.upwardSwipe(dx,dy,a.dp(22)));
                tracking=false; return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                getParent().requestDisallowInterceptTouchEvent(false);
                if (tracking) settle(false); tracking=false; return true;
            }
        }
        return true;
    }

    @Override public boolean performClick() {
        if (!interactive) return super.performClick();
        super.performClick();
        settle(true);
        return true;
    }

    @Override protected void onDetachedFromWindow() { cancelMotion(); super.onDetachedFromWindow(); }
}
