package studio.vhydra.grain;

import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

final class Motion {
    enum Style {
        EXPAND(null), SYSTEM(null), IOS27("iOS 27"), IOS("iOS 26"), COLOR("ColorOS 17"), ORIGIN("OriginOS 7"),
        SAMSUNG("Samsung One UI"), ADVANCED(null), NONE(null);
        final String title;
        Style(String title) { this.title=title; }
        String label(GrainActivity a) {
            if (title != null) return title;
            return a.getString(this == EXPAND ? R.string.expand : this == SYSTEM ? R.string.system
                    : this == NONE ? R.string.off : R.string.advanced);
        }
    }
    private static final class Curves {
        static final Interpolator SPRING = new PathInterpolator(.18f,1.08f,.31f,1f);
    }
    record Profile(int ms,float widthExponent,float heightExponent) {}
    static Profile profile(Style style, HomeStore prefs) {
        if (style==Style.ADVANCED)
            return new Profile(prefs.level(HomeStore.Level.DURATION),
                    1-prefs.level(HomeStore.Level.SCALE)/100f,1+prefs.level(HomeStore.Level.TRAVEL)/50f);
        int ms=switch(style) {
            case EXPAND -> 365;
            case IOS27 -> 440;
            case IOS -> 420;
            case COLOR -> 380;
            case ORIGIN -> 400;
            case SAMSUNG -> 340;
            default -> 0;
        };
        return new Profile(ms,1,1);
    }

    static boolean adjustable(Style style) {
        return style!=Style.SYSTEM && style!=Style.NONE && style!=Style.ADVANCED;
    }
    static int openingMs(Style style,HomeStore prefs,int percent) {
        int ms=profile(style,prefs).ms();
        return adjustable(style)?Math.round(ms*percent/100f):ms;
    }

    static void unlock(View view, int index, float spread) {
        float d=view.getResources().getDisplayMetrics().density;
        reset(view);
        view.setAlpha(.64f); view.setScaleX(1.10f); view.setScaleY(1.10f);
        view.setTranslationX(spread*d); view.setTranslationY((index==0?-14:20)*d);
        settle(view,365,Math.min(index,3)*8,Curves.SPRING);
    }
    private static void settle(View v,int ms,int delay,Interpolator curve) {
        v.animate().scaleX(1).scaleY(1).alpha(1).translationX(0).translationY(0)
                .setStartDelay(delay).setDuration(ms).setInterpolator(curve).start();
    }
    static void reset(View v) {
        v.animate().cancel(); v.animate().setStartDelay(0);
        v.setScaleX(1); v.setScaleY(1); v.setTranslationX(0); v.setTranslationY(0); v.setAlpha(1);
    }
}
