package studio.vhydra.grain;

import android.app.AlertDialog;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;

/** Retains Android's dialog semantics, list navigation and buttons inside a glass panel. */
final class GlassDialog extends AlertDialog.Builder {
    private final GrainActivity activity;
    GlassDialog(GrainActivity activity) { super(activity,R.style.GlassAlertTheme); this.activity=activity; }

    @Override public AlertDialog show() {
        AlertDialog dialog=super.show();
        Window w=dialog.getWindow();
        activity.styleWindow(w);
        int radius=activity.mode().panelRadius(26);
        w.setBackgroundDrawable(activity.rounded(activity.mode()==UiMode.MATERIAL?0x48202328:0x51202228,radius));

        w.setDimAmount(.20f);
        FrameLayout content=dialog.findViewById(android.R.id.content);
        if (content!=null) {
            for (String panel:new String[]{"parentPanel","topPanel","contentPanel","customPanel","buttonPanel"}) {
                int id=activity.getResources().getIdentifier(panel,"id","android");
                View part=id==0?null:content.findViewById(id);
                if (part!=null && part.getBackground()!=null) {
                    int l=part.getPaddingLeft(),t=part.getPaddingTop(),r=part.getPaddingRight(),b=part.getPaddingBottom();
                    part.setBackgroundColor(android.graphics.Color.TRANSPARENT); part.setPadding(l,t,r,b);
                }
            }
            Glass material=new Glass(activity,26).wallpaperLens();
            material.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            content.addView(material,0,new FrameLayout.LayoutParams(-1,-1));
            content.setBackground(activity.rounded(0,radius)); content.setClipToOutline(true);
        }
        for (int which:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}) {
            var button=dialog.getButton(which);
            if (button!=null) button.setTextColor(activity.palette().accent());
        }
        int max=activity.dp(480);
        int available=activity.getWindow().getDecorView().getWidth()-activity.dp(28);
        if (available>0) w.setLayout(Math.min(max,available),ViewGroup.LayoutParams.WRAP_CONTENT);
        return dialog;
    }
}
