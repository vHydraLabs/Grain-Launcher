package studio.vhydra.grain;

import android.graphics.Color;

/** Shared appearance of Home, the drawer and floating panels. */
enum UiMode {
    GLASS("Liquid Glass"), HYPER("HyperOS 4"), MATERIAL("Material 3 Expressive");

    final String title;
    UiMode(String title) { this.title=title; }

    boolean usesLenses() { return this!=MATERIAL; }

    int panelRadius(int dp) {
        if (this==HYPER && dp<=28) return Math.max(12,Math.round(dp*.92f));
        return dp;
    }

    int surface(int accent,int neutral) {
        return switch (this) {
            case GLASS -> Color.TRANSPARENT;
            case HYPER -> blend(0x801e222a,accent,.10f,138);
            case MATERIAL -> blend(neutral,accent,.17f,150);
        };
    }

    static int hyperIconColor(Glyph.Shape glyph) {
        return switch(glyph) {
            case PHOTO, WIDGET -> 0xff25836e;
            case PACK, UP -> 0xff7861b1;
            case HOME, PIN -> 0xffac6741;
            default -> 0xff4672ae;
        };
    }

    static int blend(int base,int tint,float amount,int alpha) {
        return Color.argb(alpha,channel(Color.red(base),Color.red(tint),amount),
                channel(Color.green(base),Color.green(tint),amount),channel(Color.blue(base),Color.blue(tint),amount));
    }
    private static int channel(int from,int to,float amount) { return Math.round(from+(to-from)*amount); }
}
