package android.graphics.drawable;

public class LevelListDrawable extends Drawable {
    public Drawable[] children;

    @Override
    public Drawable getCurrent() {
        return children == null ? this : children[getLevel()];
    }
}
