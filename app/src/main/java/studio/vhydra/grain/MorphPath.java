package studio.vhydra.grain;

/** A reversible path between a measured launcher icon and a window. */
final class MorphPath {
    record Box(float left,float top,float right,float bottom) {
        float width() { return right-left; }
        float height() { return bottom-top; }
        float cx() { return (left+right)*.5f; }
        float cy() { return (top+bottom)*.5f; }
    }
    static float mix(float from,float to,float t) { return from+(to-from)*t; }
    static Box frame(Box icon,Box window,Motion.Style style,Motion.Profile profile,float time) {
        if (time<=0) return icon;
        if (time>=1) return window;
        if (style==Motion.Style.IOS27) return elastic(icon,window,time);
        float t=time*time*(3-2*time);
        // Each axis covers the complete distance. Different axis timing preserves the tap origin.
        float wx=t, hy=t;
        switch (style) {
            case IOS -> { wx=1-(1-t)*(1-t); hy=(float)Math.pow(t,.86); }
            case COLOR -> { hy=1-(1-t)*(1-t); wx=t*t; }
            case ORIGIN -> { wx=1-(1-t)*(1-t)*(1-t); hy=t*t; }
            case SAMSUNG -> { wx=t*(2-t); hy=wx; }
            case ADVANCED -> {
                wx=(float)Math.pow(t,profile.widthExponent());
                hy=(float)Math.pow(t,profile.heightExponent());
            }
            default -> {}
        }
        return new Box(mix(icon.left,window.left,wx),mix(icon.top,window.top,hy),
                mix(icon.right,window.right,wx),mix(icon.bottom,window.bottom,hy));
    }

    // Both the preview and the actual handoff reach this measured rectangle before Android takes over.
    private static Box elastic(Box icon,Box window,float time) {
        // The center keeps travelling at handoff. Size changes share one clock with the lift.
        float t=time, tail=1-t;
        float smooth=t*t*(3-2*t);
        float easeOut=1-tail*tail*tail*(1+3*t);
        float travel=mix(smooth,easeOut,.42f);
        float dx=window.cx()-icon.cx(),dy=window.cy()-icon.cy();
        float axis=(Math.abs(dy)-Math.abs(dx))/Math.max(1,Math.abs(dx)+Math.abs(dy));
        float wave=Math.min(1,t/.72f);
        double phase=Math.PI*wave;
        float stretch=(float)Math.exp(.12f*axis*Math.sin(2*phase)*Math.sin(phase));
        float width=mix(icon.width(),window.width(),travel)/stretch;
        float height=mix(icon.height(),window.height(),travel)*stretch;
        float lift=(float)(Math.sin(phase)*Math.sin(phase))*Math.min(window.height()*.022f,icon.height()*.26f);
        float cx=mix(icon.cx(),window.cx(),travel),cy=mix(icon.cy(),window.cy(),travel)-lift;
        return new Box(cx-width*.5f,cy-height*.5f,cx+width*.5f,cy+height*.5f);
    }
    static float handoff(Motion.Style style) {
        return switch(style) {
            case IOS27 -> .52f;
            case IOS, EXPAND -> .54f;
            case ADVANCED -> .50f;
            default -> .52f;
        };
    }
}
