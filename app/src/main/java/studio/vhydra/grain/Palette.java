package studio.vhydra.grain;

import java.util.Locale;

/** The selected alpha controls surfaces. Interactive text always has an opaque, readable color. */
final class Palette {
    static final int DEFAULT = 0xd0d4d9e2;
    final int argb;
    Palette(int argb) { this.argb = argb; }

    int alpha() { return argb >>> 24; }
    int panel(int strength, float brightness) {
        int a = Math.round(alpha()*strength/255f);
        return a<<24 | channel(16,brightness)<<16 | channel(8,brightness)<<8 | channel(0,brightness);
    }
    private int channel(int shift,float brightness) {
        return Math.round(((argb>>>shift)&255)*brightness);
    }
    int accent() {
        int r=(argb>>>16)&255, g=(argb>>>8)&255, b=argb&255;
        // Lift dark accents for labels on a dark sheet. Selected fills keep the original RGB.
        if (r*.2126 + g*.7152 + b*.0722 < 155) {
            r=(r+255)/2; g=(g+255)/2; b=(b+255)/2;
        }
        return 0xff000000 | r<<16 | g<<8 | b;
    }
    int onFill() {
        double brightness = (.2126*((argb>>>16)&255)+.7152*((argb>>>8)&255)+.0722*(argb&255))*alpha()/255;
        return brightness > 140 ? 0xff131313 : 0xffffffff;
    }
    static int parseRgba(String text) {
        String digits = text.trim();
        if (digits.startsWith("#")) digits = digits.substring(1);
        if (!digits.matches("[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?")) throw new IllegalArgumentException();
        if (digits.length() == 6) digits += "FF";
        return Integer.rotateRight((int)Long.parseLong(digits,16), 8);
    }

    String rgba() { return String.format(Locale.ROOT,"#%06X%02X",argb&0xffffff,alpha()); }
}
