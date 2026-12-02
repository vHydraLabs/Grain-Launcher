package studio.vhydra.grain;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;

import java.util.function.IntConsumer;

final class AppActions {
    record Item(String label, Glyph.Shape glyph, boolean destructive) {}
    static void show(GrainActivity a, View anchor, AppCatalog.Entry app, String title, Item[] items, IntConsumer pick) {
        int[] location=new int[2]; anchor.getLocationOnScreen(location);
        showAt(a,anchor,location[0]+anchor.getWidth()/2,location[1]+anchor.getHeight()/2,app,title,items,pick);
    }
    static void showAt(GrainActivity a, View anchor, int screenX, int screenY, AppCatalog.Entry app,
                       String title, Item[] items, IntConsumer pick) {
        if (!anchor.isAttachedToWindow() || a.isFinishing()) return;
        Dialog dialog = new Dialog(a,R.style.GlassFloatTheme);
        Glass card = new Glass(a,26).wallpaperLens();
        card.setOrientation(LinearLayout.VERTICAL); a.pad(card,8,8);
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL); a.pad(header,8,6);
        if (app!=null) {
            ImageView mark = new ImageView(a); a.setIcon(app,mark);
            header.addView(mark,a.dp(38),a.dp(38));
        }
        TextView name = a.text(title,17,GrainActivity.WHITE,"sans-serif-medium");
        name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
        name.setPadding(app==null?0:a.dp(12),0,0,0); header.addView(name);
        name.setAccessibilityHeading(true);
        card.addView(header,-1,-2); a.gap(card,4);
        View divider = new View(a); divider.setBackgroundColor(0x36ffffff);
        card.addView(divider,-1,a.dp(1));
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout actions = a.column(); scroll.addView(actions);
        card.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        for (int i=0;i<items.length;i++) {
            int choice=i;
            Item item=items[i];
            int color=item.destructive()?0xffffaca5:GrainActivity.WHITE;
            LinearLayout row = new LinearLayout(a);
            a.pad(row,12,9); row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(a.dp(50));
            row.addView(new Glyph(a,item.glyph(),color),a.dp(22),a.dp(22));
            TextView label=a.text(item.label(),16,color,"sans-serif");
            label.setPadding(a.dp(14),0,0,0); row.addView(label);
            row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35ffffff),null,a.rounded(-1,13)));
            row.setFocusable(true);
            row.setOnClickListener(v -> { dialog.dismiss(); pick.accept(choice); });
            actions.addView(row,-1,-2);
        }
        View decor = a.getWindow().getDecorView();
        Rect safe = new Rect();
        decor.getWindowVisibleDisplayFrame(safe);
        int[] origin=new int[2];
        decor.getLocationOnScreen(origin);
        safe.offset(-origin[0],-origin[1]); safe.intersect(0,0,decor.getWidth(),decor.getHeight());
        safe.inset(a.dp(6),a.dp(6));
        if (safe.width()<=0 || safe.height()<=0) return;
        int width=Math.min(a.dp(274),safe.width());
        card.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(safe.height(),View.MeasureSpec.AT_MOST));
        int height=Math.min(safe.height(),card.getMeasuredHeight());
        int ax=screenX-origin[0], ay=screenY-origin[1];
        int half=app==null?0:anchor.getHeight()/2;
        int x=Math.max(safe.left,Math.min(safe.right-width,ax-width/2));
        int below=ay+half+a.dp(6);
        int y=below+height<=safe.bottom?below:Math.max(safe.top,Math.min(safe.bottom-height,ay-half-height-a.dp(6)));
        dialog.setContentView(card);
        dialog.setCanceledOnTouchOutside(true);
        Window window=dialog.getWindow();
        a.styleWindow(window);
        window.setBackgroundDrawable(a.rounded(a.mode()==UiMode.MATERIAL?0x54202328:0x651d1e22,a.mode().panelRadius(26)));

        WindowManager.LayoutParams lp=window.getAttributes();
        lp.setFitInsetsTypes(0); lp.gravity=Gravity.TOP|Gravity.LEFT;
        lp.flags|=WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        lp.flags&=~WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.x=x; lp.y=y; lp.width=width; lp.height=height;
        window.setAttributes(lp);
        window.setElevation(a.mode()==UiMode.MATERIAL?0:a.dp(10));
        dialog.show();
        if (ValueAnimator.areAnimatorsEnabled()) {
            card.setPivotX(Math.max(0,Math.min(width,ax-x)));
            card.setPivotY(y>=ay?0:height);
            card.setScaleX(.94f); card.setScaleY(.94f); card.setAlpha(.65f);
            card.animate().scaleX(1).scaleY(1).alpha(1).setDuration(155).start();
        }
    }
}
