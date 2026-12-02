package studio.vhydra.grain;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import java.util.function.Consumer;

/** A non-interactive window below the launcher lets SurfaceFlinger blur only the wallpaper under the active panel. */
final class DockBlur implements AutoCloseable {
    private final GrainActivity activity;
    private final Glass dock;
    private final Consumer<Boolean> blurChanged = enabled -> schedule();
    private final View.OnLayoutChangeListener layoutChanged = (v,l,t,r,b,ol,ot,or,ob) -> schedule();
    private final Runnable update = this::update;
    private final Runnable endMotion = () -> { moving = false; schedule(); };
    private boolean active, closed, moving;
    private Dialog layer;
    private int lastX, lastY, lastW, lastH, lastRadius;

    DockBlur(GrainActivity activity, Glass dock, boolean active) {
        this.activity = activity; this.dock = dock; this.active = active;
        dock.addOnLayoutChangeListener(layoutChanged);
        activity.getWindowManager().addCrossWindowBlurEnabledListener(blurChanged);
        schedule();
    }
    void schedule() {
        if (closed) return;
        dock.removeCallbacks(update); dock.post(update);
    }
    void resume() { active=true; schedule(); }
    void suspend() { active=false; dismiss(); }
    void duringMotion(int ms) {
        moving=true; dismiss();
        dock.removeCallbacks(endMotion);
        dock.postDelayed(endMotion,ms);
    }
    private void update() {
        int radius=activity.dp(activity.blurDp());
        if (closed || !active || moving || activity.weatherLenses().live() || activity.weatherLenses().usePhoto() || !dock.isAttachedToWindow() || !dock.isShown()
                || dock.getWidth()==0 || dock.getHeight()==0 || radius==0
                || !activity.getWindowManager().isCrossWindowBlurEnabled()) { dismiss(); return; }
        int[] position=new int[2]; dock.getLocationInWindow(position);
        int x=position[0], y=position[1], w=dock.getWidth(), h=dock.getHeight();
        if (layer!=null && x==lastX && y==lastY && w==lastW && h==lastH && radius==lastRadius) return;
        if (layer==null) {
            layer=new Dialog(activity,R.style.GlassFloatTheme);
            View empty=new View(activity);
            empty.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            layer.setContentView(empty);
            layer.setCancelable(false);
        }
        Window window=layer.getWindow();
        window.setBackgroundDrawable(activity.rounded(0x01000000,Math.min(Math.round(dock.radiusPx()/activity.getResources().getDisplayMetrics().density),
                Math.round(h/(2*activity.getResources().getDisplayMetrics().density)))));
        WindowManager.LayoutParams lp=window.getAttributes();
        lp.type=WindowManager.LayoutParams.TYPE_APPLICATION_MEDIA;
        lp.token=dock.getWindowToken();
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        lp.setFitInsetsTypes(0);
        lp.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        lp.x=x; lp.y=y; lp.width=w; lp.height=h; lp.windowAnimations=0;
        window.setAttributes(lp); window.setBackgroundBlurRadius(radius);
        try {
            if (!layer.isShowing()) layer.show();
            lastX=x; lastY=y; lastW=w; lastH=h; lastRadius=radius;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException | SecurityException unavailable) {
            dismiss();
        }
    }
    private void dismiss() {
        if (layer!=null) {
            if (layer.isShowing()) layer.dismiss();
            layer=null;
        }
    }
    @Override public void close() {
        if (closed) return;
        closed=true;
        dock.removeCallbacks(endMotion); dock.removeCallbacks(update);
        dock.removeOnLayoutChangeListener(layoutChanged);
        activity.getWindowManager().removeCrossWindowBlurEnabledListener(blurChanged);
        dismiss();
    }
}
