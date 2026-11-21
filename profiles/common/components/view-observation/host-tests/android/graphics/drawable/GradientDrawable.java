package android.graphics.drawable;

import android.content.res.ColorStateList;

public class GradientDrawable extends Drawable {
    public enum Orientation {
        TOP_BOTTOM,
        LEFT_RIGHT
    }

    public ColorStateList color;
    public int[] colors;
    public Orientation orientation = Orientation.TOP_BOTTOM;
    public float radius;

    public ColorStateList getColor() {
        return color;
    }

    public int[] getColors() {
        return colors;
    }

    public Orientation getOrientation() {
        return orientation;
    }

    public int getGradientType() {
        return 0;
    }

    public int getShape() {
        return 0;
    }

    public float getCornerRadius() {
        return radius;
    }
}
