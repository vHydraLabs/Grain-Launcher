package studio.vhydra.grain;

/** Sizes are in dp. Legacy preferences retain their relative size on the new scale. */
final class LauncherLayout {
    static final int MIN_ICON = 40, MAX_ICON = 88;
    static int clamp(int value, int min, int max) { return Math.max(min,Math.min(max,value)); }
    static int migratedIcon(int legacy) { return clamp(legacy + 16, MIN_ICON, MAX_ICON); }

    record Columns(int width,int gap) {}
    static Columns drawerGrid(int width,int count,int preferredGap,int minIcon) {
        int gap=Math.min(preferredGap,Math.max(0,(width-count*minIcon)/(count-1)));
        return new Columns(Math.max(1,(width-(count-1)*gap)/count),gap);
    }

    static int fittedDockIcon(int preferred, int usableWidth, int count) {
        return count == 0 ? preferred : Math.max(1,Math.min(preferred, usableWidth / count - 4));
    }
    static boolean upwardSwipe(float dx,float dy,int threshold) {
        return dy>threshold && dy>Math.abs(dx)*1.2f;
    }
    static boolean insideSearch(float x,float y,int left,int top,int width,int height) {
        return x>=left && x<left+width && y>=top && y<top+height;
    }
}
