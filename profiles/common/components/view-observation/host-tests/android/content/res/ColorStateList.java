package android.content.res;

public class ColorStateList {
    public int defaultColor, pressedColor;

    public ColorStateList(int defaultColor, int pressedColor) {
        this.defaultColor = defaultColor;
        this.pressedColor = pressedColor;
    }

    public int getColorForState(int[] state, int fallback) {
        for (int attribute : state) {
            if (attribute == 16842919) {
                return pressedColor;
            }
        }

        return fallback;
    }

    public int getDefaultColor() {
        return defaultColor;
    }
}
