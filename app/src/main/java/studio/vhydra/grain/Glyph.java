package studio.vhydra.grain;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class Glyph extends View {
    enum Shape { GRID, TUNE, BACK, PLUS, SEARCH, PHOTO, WIDGET, HOME, PACK, CHEVRON, PIN, UP, TRASH, HIDE, INFO }
    private final Shape shape;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    Glyph(Context context, Shape shape, int color) {
        super(context);
        this.shape = shape;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.65f);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(color);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private void stroke(Canvas c, float... points) {
        path.reset();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i+1]);
        c.drawPath(path, line);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float size = Math.min(getWidth(), getHeight());
        c.save();
        c.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        c.scale(size / 24f, size / 24f);
        switch (shape) {
            case GRID -> {
                for (int x : new int[]{4,14}) for (int y : new int[]{4,14})
                    c.drawRoundRect(x,y,x+6,y+6,1.7f,1.7f,line);
            }
            case TUNE -> {
                stroke(c,4,8,10,8); stroke(c,15,8,20,8); c.drawCircle(12.5f,8,2.5f,line);
                stroke(c,4,16,7,16); stroke(c,12,16,20,16); c.drawCircle(9.5f,16,2.5f,line);
            }
            case BACK -> { stroke(c,12,5,5,12,12,19); stroke(c,5,12,20,12); }
            case PLUS -> { stroke(c,12,5,12,19); stroke(c,5,12,19,12); }
            case SEARCH -> { c.drawCircle(10.5f,10.5f,6.1f,line); stroke(c,15,15,20,20); }
            case PHOTO -> {
                c.drawRoundRect(3,4,21,20,3,3,line); c.drawCircle(8,9,1,line);
                stroke(c,4,17,9,12,13,16,16,12,20,16);
            }
            case WIDGET -> {
                c.drawRoundRect(3,4,21,20,3,3,line); stroke(c,3,10,21,10); stroke(c,11,11,11,20);
            }
            case HOME -> { stroke(c,3,11,12,4,21,11); stroke(c,6,10,6,20,18,20,18,10); }
            case PACK -> { stroke(c,3,8,12,3,21,8,12,13,3,8); stroke(c,3,12,12,17,21,12); stroke(c,3,16,12,21,21,16); }
            case CHEVRON -> stroke(c,9,6,15,12,9,18);
            case UP -> stroke(c,6,15,12,9,18,15);
            case PIN -> { stroke(c,8,4,17,4,15,8,15,12,18,15,6,15,9,12,9,8,8,4); stroke(c,12,15,12,21); }
            case HIDE -> { stroke(c,3,12,6,8,9,6); stroke(c,13,6,17,8,21,12,17,16,14,18); stroke(c,4,3,20,21); }
            case INFO -> { c.drawCircle(12,12,9,line); stroke(c,12,11,12,17); c.drawCircle(12,7,0.45f,line); }
            case TRASH -> { stroke(c,4,6,20,6); stroke(c,8,6,9,20,15,20,16,6); stroke(c,10,4,14,4); }
        }
        c.restore();
    }
}
