package studio.vhydra.grain;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** A recycled cell always has artwork belonging to the app it currently represents. */
final class LetterIcon extends Drawable {
    private final String initial;
    private final int color;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    LetterIcon(String name,String key) {
        String label=name.strip();
        initial=label.isEmpty()?"•":label.substring(0,label.offsetByCodePoints(0,1));
        color=Color.HSVToColor(new float[]{Math.floorMod(key.hashCode(),360),.34f,.44f});
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
    }
    @Override public void draw(Canvas canvas) {
        Rect b=getBounds();
        float size=Math.min(b.width(),b.height());
        paint.setColor(color);
        canvas.drawRoundRect(b.left,b.top,b.right,b.bottom,size*.26f,size*.26f,paint);
        paint.setColor(Color.WHITE); paint.setTextSize(size*.50f);
        canvas.drawText(initial,b.exactCenterX(),b.exactCenterY()-(paint.ascent()+paint.descent())/2,paint);
    }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
