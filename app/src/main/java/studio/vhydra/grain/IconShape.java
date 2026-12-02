package studio.vhydra.grain;

import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

final class IconShape {
    static void apply(ImageView icon, HomeStore.Shape shape) {
        if (icon.getOutlineProvider() instanceof Mask mask && mask.shape == shape) return;
        icon.setOutlineProvider(new Mask(shape));
        boolean custom = shape != HomeStore.Shape.ORIGINAL;
        icon.setBackgroundColor(custom ? ((GrainActivity)icon.getContext()).palette().panel(255,.22f) : 0x00000000);
        icon.setClipToOutline(custom);
    }
    private static final class Mask extends ViewOutlineProvider {
        final HomeStore.Shape shape;
        Mask(HomeStore.Shape shape) { this.shape = shape; }
        @Override public void getOutline(View v, Outline out) {
            float radius = switch (shape) {
                case CIRCLE -> 0.5f;
                case ROUNDED -> 0.245f;
                default -> 0f;
            };
            out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Math.min(v.getWidth(), v.getHeight()) * radius);
        }
    }
}
