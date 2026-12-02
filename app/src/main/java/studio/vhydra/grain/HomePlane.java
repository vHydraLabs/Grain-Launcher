package studio.vhydra.grain;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import java.util.LinkedHashMap;
import java.util.Map;

/** The free part of Home. X is saved as a fraction of available travel, Y in scrollable dp. */
final class HomePlane extends ViewGroup {
    record Place(int xPermille,int yDp) {}
    private final GrainActivity activity;
    private final Map<String,Rect> slots=new LinkedHashMap<>();
    private final Paint mark=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] location=new int[2];
    private Rect preview;
    private String moving;
    private int cellWidth,cellHeight;
    HomePlane(GrainActivity a) { super(a); activity=a; setWillNotDraw(false); }

    @Override protected void onMeasure(int widthSpec,int heightSpec) {
        int width=Math.max(1,MeasureSpec.getSize(widthSpec));
        int columns=activity.prefs().homeColumns();
        cellWidth=Math.max(1,Math.min(width/columns,activity.dp(activity.iconSize()+14)));
        cellHeight=activity.dp(activity.iconSize()+(activity.prefs().homeLabels()?46:12));

        slots.clear();
        // Reserve saved locations before filling gaps with shortcuts from older versions.
        for (int i=0;i<getChildCount();i++) {
            View child=getChildAt(i);
            if (child instanceof ViewGroup group && group.getChildCount()>0) {
                View image=group.getChildAt(0);
                int size=Math.min(activity.dp(activity.iconSize()),Math.max(1,cellWidth-child.getPaddingLeft()-child.getPaddingRight()));
                var lp=image.getLayoutParams();
                if (lp.width!=size || lp.height!=size) { lp.width=size; lp.height=size; image.setLayoutParams(lp); }
            }
            child.measure(MeasureSpec.makeMeasureSpec(cellWidth,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(cellHeight,MeasureSpec.EXACTLY));
            String key=(String)child.getTag();
            Place pos=activity.prefs().place(key);
            if (pos!=null) {
                int x=Math.round((width-cellWidth)*pos.xPermille()/1000f), y=activity.dp(pos.yDp());
                if (activity.prefs().alignHome()) {
                    x=snapX(x,width); y=Math.round((float)y/cellHeight)*cellHeight;
                }
                Rect rect=new Rect(x,y,x+cellWidth,y+cellHeight);
                if (!occupied(rect,key)) slots.put(key,rect);
            }
        }
        int next=0;
        for (int i=0;i<getChildCount();i++) {
            String key=(String)getChildAt(i).getTag();
            if (slots.containsKey(key)) continue;
            Rect rect;
            do {
                int x=(next%columns)*width/columns,y=(next/columns)*cellHeight;
                rect=new Rect(x,y,x+cellWidth,y+cellHeight); next++;
            } while (occupied(rect,key));
            slots.put(key,rect);
        }
        int h=cellHeight;
        for (Rect slot:slots.values()) h=Math.max(h,slot.bottom);
        if (moving!=null) h+=cellHeight;
        setMeasuredDimension(width,resolveSize(h,heightSpec));
    }
    @Override protected void onLayout(boolean changed,int x,int y,int r,int b) {
        for (int i=0;i<getChildCount();i++) {
            View child=getChildAt(i); Rect slot=slots.get((String)child.getTag());
            if (slot!=null) child.layout(slot.left,slot.top,slot.right,slot.bottom);
        }
    }
    private int snapX(int x,int width) {
        int cols=activity.prefs().homeColumns();
        return Math.min(cols-1,Math.round((float)x*cols/width))*width/cols;
    }
    private boolean occupied(Rect rect,String key) {
        int epsilon=activity.dp(1);
        for (var entry:slots.entrySet()) {
            Rect other=entry.getValue();
            if (!entry.getKey().equals(key) && Math.min(other.right,rect.right)-Math.max(other.left,rect.left)>epsilon &&
                    Math.min(other.bottom,rect.bottom)-Math.max(other.top,rect.top)>epsilon) return true;
        }
        return false;
    }
    void begin(String key) { moving=key; requestLayout(); }
    void end() { preview=null; moving=null; requestLayout(); invalidate(); }
    boolean point(float rawX,float rawY) {
        getLocationOnScreen(location);
        float x=rawX-location[0],y=rawY-location[1];
        preview=null;
        Rect visible=new Rect();
        if (moving!=null && cellWidth>0 && getLocalVisibleRect(visible) && visible.contains((int)x,(int)y)) {
            int left=Math.max(0,Math.min(getWidth()-cellWidth,Math.round(x-cellWidth*.5f)));
            int top=Math.max(0,Math.min(getHeight()-cellHeight,Math.round(y-cellHeight*.5f)));
            if (activity.prefs().alignHome()) {
                left=snapX(left,getWidth());
                top=Math.min(Math.round((float)top/cellHeight),(getHeight()-cellHeight)/cellHeight)*cellHeight;
            }
            Rect candidate=new Rect(left,top,left+cellWidth,top+cellHeight);
            if (!occupied(candidate,moving)) preview=candidate;
        }
        invalidate(); return preview!=null;
    }
    private Place placeFor(Rect r) {
        float density=getResources().getDisplayMetrics().density;
        return new Place(Math.round(1000f*r.left/Math.max(1,getWidth()-cellWidth)),Math.round(r.top/density));
    }
    boolean drop() {
        if (preview==null || moving==null) return false;
        Map<String,Place> fixed=new LinkedHashMap<>();
        for (var entry:slots.entrySet()) {
            if (activity.prefs().place(entry.getKey())==null) fixed.put(entry.getKey(),placeFor(entry.getValue()));
        }
        fixed.put(moving,placeFor(preview));
        activity.prefs().placeDesktop(moving,fixed);
        return true;
    }
    @Override protected void onDraw(Canvas c) {
        if (preview!=null) {
            mark.setColor(0x55ffffff);
            c.drawRoundRect(preview.left,preview.top,preview.right,preview.bottom,activity.dp(15),activity.dp(15),mark);
        }
    }
}
