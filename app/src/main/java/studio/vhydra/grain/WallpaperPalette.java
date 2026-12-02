package studio.vhydra.grain;

import android.app.WallpaperColors;
import android.graphics.Color;

final class WallpaperPalette {
    static int seed(WallpaperColors colors,int fallback) {
        if (colors==null) return fallback;
        Color primary=colors.getPrimaryColor();
        int chosen=primary.toArgb();
        float[] hsv=new float[3];
        Color.colorToHSV(chosen,hsv);
        if (hsv[1]*hsv[2]<.12f) {
            for (Color color:new Color[]{colors.getSecondaryColor(),colors.getTertiaryColor()}) {
                if (color==null) continue;
                Color.colorToHSV(color.toArgb(),hsv);
                if (hsv[1]*hsv[2]>=.12f) { chosen=color.toArgb(); break; }
            }
        }
        return chosen|0xff000000;
    }
    static int accent(int seed) {
        float[] hsv=new float[3]; Color.colorToHSV(seed,hsv);
        hsv[1]=Math.min(.48f,hsv[1]*.8f);
        hsv[2]=.96f;
        return Color.HSVToColor(hsv);
    }
}
