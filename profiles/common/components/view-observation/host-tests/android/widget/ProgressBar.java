package android.widget;

import android.view.View;

public class ProgressBar extends View {
    public boolean indeterminate;

    public boolean isIndeterminate() {
        return indeterminate;
    }

    public int getProgress() {
        return 35;
    }

    public int getMin() {
        return 0;
    }

    public int getMax() {
        return 100;
    }
}
