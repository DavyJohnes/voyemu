package android.widget;

import android.content.res.ColorStateList;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;

public class ImageView extends View {
    public enum ScaleType {
        MATRIX,
        CENTER_CROP
    }

    public Drawable drawable = new Drawable();
    public ColorStateList imageTint;

    public ScaleType getScaleType() {
        return ScaleType.MATRIX;
    }

    public Matrix getImageMatrix() {
        return new Matrix();
    }

    public Drawable getDrawable() {
        return drawable;
    }

    public ColorStateList getImageTintList() {
        return imageTint;
    }

    public PorterDuff.Mode getImageTintMode() {
        return imageTint == null ? null : PorterDuff.Mode.MULTIPLY;
    }

    public void setImageLevel(int level) {
        drawable.setLevel(level);
    }
}
