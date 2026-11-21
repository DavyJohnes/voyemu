package com.voyemu.api;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.text.method.TransformationMethod;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.widget.Checkable;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.BufferedWriter;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Read-only replacement for API28 ViewDebug's three-argument property writer. */
public final class ViewDumpBridge {
    private static final int MAX_TEXT = 4096;
    private static final int MAX_DESCRIPTION = 1024;
    private static final int MAX_SAMPLE = 16384;
    private static final int MAX_STATES = 64;
    private static final int MAX_NESTING = 8;
    private static final int MAX_GRADIENT_COLORS = 16;
    // Pixel hashing is bounded per bitmap and per request so that it stays within the time budget.
    private static final long MAX_BITMAP_PIXELS = 256 * 256;
    private static final long MAX_REQUEST_PIXELS = 4 * MAX_BITMAP_PIXELS;
    private static final int IMAGE = 0, BACKGROUND = 1, FOREGROUND = 2;

    private ViewDumpBridge() {}

    // ViewDebug can catch IOException and continue siblings: one failed writer stays failed.
    private static final Map<BufferedWriter, Budget> BUDGETS =
            new WeakHashMap<BufferedWriter, Budget>();
    private static final long REQUEST_NANOS = TimeUnit.SECONDS.toNanos(1);
    private static final long NODE_NANOS = TimeUnit.MILLISECONDS.toNanos(200);

    private static final class Budget {
        final long started = System.nanoTime();
        boolean failed;
        // Written only by the sample that the request waits for.
        long pixels = MAX_REQUEST_PIXELS;

        long remaining() {
            return REQUEST_NANOS - (System.nanoTime() - started);
        }
    }

    private static Budget budget(BufferedWriter writer) {
        synchronized (BUDGETS) {
            Budget budget = BUDGETS.get(writer);

            if (budget == null) {
                budget = new Budget();
                BUDGETS.put(writer, budget);
            }

            return budget;
        }
    }

    public static void dumpViewProperties(Context context, Object object, BufferedWriter out)
            throws IOException {
        Budget budget = budget(out);

        synchronized (budget) {
            if (budget.failed || budget.remaining() <= 0) {
                budget.failed = true;
                throw new IOException("VIEW_BRIDGE_REQUEST");
            }

            if (!(object instanceof View)) {
                budget.failed = true;
                throw new IOException("VIEW_BRIDGE_TYPE");
            }

            final View view = (View) object;
            Handler handler = view.getHandler();

            if (handler == null) {
                budget.failed = true;
                throw new IOException("VIEW_BRIDGE_UNATTACHED");
            }

            final FutureTask<String> task =
                    new FutureTask<String>(
                            new Callable<String>() {
                                @Override
                                public String call() {
                                    return sample(view, budget);
                                }
                            });

            try {
                if (Looper.myLooper() == handler.getLooper()) {
                    task.run();
                } else if (!handler.post(task)) {
                    throw new IOException("VIEW_BRIDGE_POST");
                }

                long remaining = budget.remaining();

                if (remaining <= 0) {
                    throw new IOException("VIEW_BRIDGE_REQUEST");
                }

                String properties = task.get(Math.min(NODE_NANOS, remaining), TimeUnit.NANOSECONDS);

                if (budget.remaining() <= 0) {
                    throw new IOException("VIEW_BRIDGE_REQUEST");
                }

                out.write(properties);
            } catch (InterruptedException error) {
                budget.failed = true;
                Thread.currentThread().interrupt();
                throw new IOException("VIEW_BRIDGE_INTERRUPTED");
            } catch (IOException error) {
                budget.failed = true;
                throw error;
            } catch (Exception error) {
                // checkstyle-allow IllegalCatch: any sample failure fails this writer, not the app.
                budget.failed = true;
                throw new IOException("VIEW_BRIDGE_SAMPLE");
            } finally {
                task.cancel(false);
                handler.removeCallbacks(task);
            }
        }
    }

    private static boolean passwordType(int inputType) {
        int kind = inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);

        return kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                || kind == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || kind
                        == (InputType.TYPE_CLASS_TEXT
                                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                || kind == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    private static String sample(View view, Budget budget) {
        StringBuilder result = new StringBuilder();
        TextView text = view instanceof TextView ? (TextView) view : null;
        boolean[] privacy = privacy(text);
        boolean password = privacy[0], editable = privacy[1], sensitive = privacy[2];

        entry(result, "voyemu:bridge_version", "1");
        entry(result, "voyemu:sensitive", String.valueOf(sensitive));
        entry(result, "voyemu:editable", String.valueOf(editable));
        entry(result, "voyemu:password", String.valueOf(password));
        entry(
                result,
                "voyemu:input_type",
                text == null ? "unknown" : String.valueOf(text.getInputType()));
        entry(
                result,
                "voyemu:text_status",
                text == null ? "none" : sensitive ? "redacted" : "available");
        resource(result, view);
        geometry(result, view);
        drawing(result, view);
        description(result, view, sensitive);

        if (text != null) {
            entry(
                    result,
                    "voyemu:current_text_color_argb",
                    String.valueOf(text.getCurrentTextColor() & 0xffffffffL));
            entry(result, "voyemu:text_size_px", finite(text.getTextSize()));
            entry(result, "voyemu:text_scale_x", finite(text.getTextScaleX()));
            entry(result, "voyemu:letter_spacing", finite(text.getLetterSpacing()));
        }

        textLayout(result, text, sensitive);
        editor(result, text, editable, sensitive);

        if (view instanceof ImageView) {
            image(result, (ImageView) view, budget);
        }

        viewDrawable(result, view, BACKGROUND, budget);
        viewDrawable(result, view, FOREGROUND, budget);

        if (text != null && !sensitive) {
            CharSequence value = text.getText();

            if (value != null) {
                if (value.length() > MAX_TEXT) {
                    throw new IllegalStateException("VIEW_BRIDGE_TEXT_LIMIT");
                }

                entry(result, "text:mText", value.toString());
            }
        }

        if (result.length() > MAX_SAMPLE) {
            throw new IllegalStateException("VIEW_BRIDGE_SAMPLE_LIMIT");
        }

        return result.toString();
    }

    /**
     * The hint, its display and the UTF-16 selection of an editor whose text is not sensitive;
     * Accessibility reads the same TextView getters.
     */
    private static void editor(
            StringBuilder result, TextView text, boolean editable, boolean sensitive) {
        if (text == null || !editable || sensitive) {
            return;
        }

        CharSequence hint = text.getHint(), value = text.getText();

        if (hint != null && hint.length() > MAX_TEXT) {
            throw new IllegalStateException("VIEW_BRIDGE_TEXT_LIMIT");
        }

        entry(result, "voyemu:hint", hint == null ? "" : hint.toString());
        entry(
                result,
                "voyemu:showing_hint",
                String.valueOf(
                        (value == null || value.length() == 0)
                                && hint != null
                                && hint.length() > 0));
        entry(result, "voyemu:selection_start", String.valueOf(text.getSelectionStart()));
        entry(result, "voyemu:selection_end", String.valueOf(text.getSelectionEnd()));
    }

    /**
     * Returns password, editable and sensitive verdicts; a view without text has none. Like
     * Accessibility, editor text is sensitive only as a password or under an unknown
     * transformation.
     */
    private static boolean[] privacy(TextView text) {
        if (text == null) {
            return new boolean[] {false, false, false};
        }

        TransformationMethod transformation = text.getTransformationMethod();
        boolean password =
                passwordType(text.getInputType())
                        || transformation instanceof PasswordTransformationMethod;
        // Disabled editors are still editors; do not use isTextEditable/isEnabled as proof.
        boolean editable =
                text.getEditableText() != null
                        || text.getKeyListener() != null
                        || text.onCheckIsTextEditor();
        String transform = transformation == null ? "" : transformation.getClass().getName();
        boolean knownTransform =
                transformation == null
                        || transform.equals("android.text.method.SingleLineTransformationMethod")
                        || transform.equals("android.text.method.AllCapsTransformationMethod");

        return new boolean[] {password, editable, password || !knownTransform};
    }

    private static void resource(StringBuilder result, View view) {
        String resource = "unknown", shortResource = "NO_ID";

        if (view.getId() != View.NO_ID) {
            try {
                resource = view.getResources().getResourceName(view.getId());
                shortResource =
                        view.getResources().getResourceTypeName(view.getId())
                                + "/"
                                + view.getResources().getResourceEntryName(view.getId());
            } catch (Resources.NotFoundException missing) {
                /* Resource absence remains unknown. */
            }
        }

        entry(result, "voyemu:resource_name", resource);
        entry(result, "mID", shortResource);
    }

    private static void geometry(StringBuilder result, View view) {
        entry(result, "layout:mLeft", String.valueOf(view.getLeft()));
        entry(result, "layout:mTop", String.valueOf(view.getTop()));
        entry(result, "layout:mRight", String.valueOf(view.getRight()));
        entry(result, "layout:mBottom", String.valueOf(view.getBottom()));
        entry(result, "voyemu:measured_width", String.valueOf(view.getMeasuredWidth()));
        entry(result, "voyemu:measured_height", String.valueOf(view.getMeasuredHeight()));
        entry(result, "voyemu:min_width", String.valueOf(view.getMinimumWidth()));
        entry(result, "voyemu:min_height", String.valueOf(view.getMinimumHeight()));
        entry(result, "voyemu:padding_left", String.valueOf(view.getPaddingLeft()));
        entry(result, "voyemu:padding_top", String.valueOf(view.getPaddingTop()));
        entry(result, "voyemu:padding_right", String.valueOf(view.getPaddingRight()));
        entry(result, "voyemu:padding_bottom", String.valueOf(view.getPaddingBottom()));
        entry(result, "voyemu:scroll_x", String.valueOf(view.getScrollX()));
        entry(result, "voyemu:scroll_y", String.valueOf(view.getScrollY()));
        ViewGroup.LayoutParams layout = view.getLayoutParams();
        entry(
                result,
                "voyemu:layout_params_type",
                layout == null
                        ? "none"
                        : layout instanceof ViewGroup.MarginLayoutParams ? "margin" : "basic");

        if (layout != null) {
            // Preserve MATCH_PARENT=-1 and WRAP_CONTENT=-2, not fabricated pixel bounds.
            entry(result, "voyemu:layout_width", String.valueOf(layout.width));
            entry(result, "voyemu:layout_height", String.valueOf(layout.height));

            if (layout instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margin = (ViewGroup.MarginLayoutParams) layout;
                entry(result, "voyemu:margin_left", String.valueOf(margin.leftMargin));
                entry(result, "voyemu:margin_top", String.valueOf(margin.topMargin));
                entry(result, "voyemu:margin_right", String.valueOf(margin.rightMargin));
                entry(result, "voyemu:margin_bottom", String.valueOf(margin.bottomMargin));
            }
        }
    }

    private static void drawing(StringBuilder result, View view) {
        int[] position = new int[2];

        view.getLocationOnScreen(position);
        entry(result, "layout:getLocationOnScreen_x()", String.valueOf(position[0]));
        entry(result, "layout:getLocationOnScreen_y()", String.valueOf(position[1]));
        entry(result, "drawing:getScaleX()", String.valueOf(view.getScaleX()));
        entry(result, "drawing:getScaleY()", String.valueOf(view.getScaleY()));
        entry(result, "drawing:getRotation()", String.valueOf(view.getRotation()));
        entry(result, "drawing:getRotationX()", String.valueOf(view.getRotationX()));
        entry(result, "drawing:getRotationY()", String.valueOf(view.getRotationY()));
        entry(result, "drawing:getAlpha()", String.valueOf(view.getAlpha()));
        entry(result, "getVisibility()", String.valueOf(view.getVisibility()));
        entry(result, "isEnabled()", String.valueOf(view.isEnabled()));
        entry(result, "isClickable()", String.valueOf(view.isClickable()));
        entry(result, "isLongClickable()", String.valueOf(view.isLongClickable()));
        entry(result, "isFocusable()", String.valueOf(view.isFocusable()));
        entry(result, "isFocused()", String.valueOf(view.isFocused()));
        entry(result, "isSelected()", String.valueOf(view.isSelected()));

        if (view instanceof CompoundButton) {
            entry(result, "isChecked()", String.valueOf(((CompoundButton) view).isChecked()));
        }

        entry(result, "voyemu:checkable", String.valueOf(view instanceof Checkable));
        entry(
                result,
                "voyemu:scrollable",
                String.valueOf(
                        view.canScrollHorizontally(-1)
                                || view.canScrollHorizontally(1)
                                || view.canScrollVertically(-1)
                                || view.canScrollVertically(1)));

        entry(result, "voyemu:pressed", String.valueOf(view.isPressed()));
        entry(result, "voyemu:activated", String.valueOf(view.isActivated()));
        entry(result, "voyemu:hovered", String.valueOf(view.isHovered()));
        entry(result, "voyemu:shown", String.valueOf(view.isShown()));
        entry(result, "voyemu:elevation", finite(view.getElevation()));
        entry(result, "voyemu:translation_z", finite(view.getTranslationZ()));
        entry(result, "voyemu:transient_state", String.valueOf(view.hasTransientState()));
        Animation animation = view.getAnimation();
        entry(
                result,
                "voyemu:animation",
                animation == null
                        ? "none"
                        : animation.hasStarted() && !animation.hasEnded() ? "running" : "idle");

        if (view instanceof ProgressBar) {
            ProgressBar bar = (ProgressBar) view;
            entry(result, "voyemu:progress_indeterminate", String.valueOf(bar.isIndeterminate()));
            entry(result, "voyemu:progress", String.valueOf(bar.getProgress()));
            entry(result, "voyemu:progress_min", String.valueOf(bar.getMin()));
            entry(result, "voyemu:progress_max", String.valueOf(bar.getMax()));
        }
    }

    /** The content description of a view without sensitive text, within its own bound. */
    private static void description(StringBuilder result, View view, boolean sensitive) {
        if (sensitive) {
            entry(result, "voyemu:description_status", "redacted");

            return;
        }

        CharSequence description = view.getContentDescription();

        if (description == null) {
            entry(result, "voyemu:description_status", "none");
        } else if (description.length() > MAX_DESCRIPTION) {
            entry(result, "voyemu:description_status", "overflow");
        } else {
            entry(result, "voyemu:description_status", "available");
            entry(result, "voyemu:content_description", description.toString());
        }
    }

    private static void image(StringBuilder result, ImageView image, Budget budget) {
        ImageView.ScaleType scale = image.getScaleType();

        entry(
                result,
                "voyemu:image_scale_type",
                scale == null ? "unknown" : ((Enum<?>) scale).name());
        float[] matrix = new float[9];
        image.getImageMatrix().getValues(matrix);
        StringBuilder values = new StringBuilder();

        for (int i = 0; i < matrix.length; i++) {
            if (i != 0) {
                values.append(',');
            }

            values.append(finite(matrix[i]));
        }

        entry(result, "voyemu:image_matrix", values.toString());
        StringBuilder read = new StringBuilder();
        Drawable drawable;

        try {
            drawable = image.getDrawable();

            if (drawable != null) {
                entry(
                        read,
                        "voyemu:drawable_intrinsic_width",
                        String.valueOf(drawable.getIntrinsicWidth()));
                entry(
                        read,
                        "voyemu:drawable_intrinsic_height",
                        String.valueOf(drawable.getIntrinsicHeight()));
                Rect bounds = drawable.getBounds();
                entry(read, "voyemu:drawable_bounds_left", String.valueOf(bounds.left));
                entry(read, "voyemu:drawable_bounds_top", String.valueOf(bounds.top));
                entry(read, "voyemu:drawable_bounds_right", String.valueOf(bounds.right));
                entry(read, "voyemu:drawable_bounds_bottom", String.valueOf(bounds.bottom));
                entry(read, "voyemu:drawable_level", String.valueOf(drawable.getLevel()));
            }
        } catch (RuntimeException unavailable) {
            // checkstyle-allow IllegalCatch: an app getDrawable or Drawable override may throw.
            entry(result, "voyemu:drawable_status", "unavailable");

            return;
        }

        entry(result, "voyemu:drawable_status", drawable == null ? "none" : "available");
        result.append(read);

        if (drawable != null) {
            drawableState(result, "voyemu:drawable_state", drawable);
            identity(result, "voyemu:drawable", image, drawable, IMAGE, budget);
        }
    }

    /**
     * The live View.getBackground() or View.getForeground(): presence, level, state set and
     * identity, read like an image.
     */
    private static void viewDrawable(StringBuilder result, View view, int kind, Budget budget) {
        String prefix = kind == FOREGROUND ? "voyemu:foreground" : "voyemu:background";
        Drawable drawable;
        int level;

        try {
            drawable = kind == FOREGROUND ? view.getForeground() : view.getBackground();
            level = drawable == null ? 0 : drawable.getLevel();
        } catch (RuntimeException unavailable) {
            // checkstyle-allow IllegalCatch: an app drawable getter override may throw.
            entry(result, prefix + "_status", "unavailable");

            return;
        }

        entry(result, prefix + "_status", drawable == null ? "none" : "available");

        if (drawable != null) {
            entry(result, prefix + "_level", String.valueOf(level));
            drawableState(result, prefix + "_state", drawable);
            identity(result, prefix, view, drawable, kind, budget);
        }
    }

    /**
     * Writes under PREFIX the drawable class, the current drawable of a container, the colour,
     * gradient or bitmap of that current drawable and the tint the view applies; an app override
     * that throws leaves only PREFIX_identity_status unavailable.
     */
    private static void identity(
            StringBuilder result,
            String prefix,
            View view,
            Drawable drawable,
            int kind,
            Budget budget) {
        StringBuilder read = new StringBuilder();

        try {
            entry(read, prefix + "_class", drawable.getClass().getName());
            Drawable current = current(drawable);
            entry(read, prefix + "_current_class", current.getClass().getName());

            if (current instanceof ColorDrawable) {
                entry(read, prefix + "_color_argb", argb(((ColorDrawable) current).getColor()));
            } else if (current instanceof GradientDrawable) {
                gradient(read, prefix, (GradientDrawable) current);
            } else if (current instanceof BitmapDrawable) {
                bitmap(read, prefix, ((BitmapDrawable) current).getBitmap(), budget);
            }

            tint(read, prefix, view, kind);
        } catch (RuntimeException unavailable) {
            // checkstyle-allow IllegalCatch: an app Drawable or tint override may throw.
            entry(result, prefix + "_identity_status", "unavailable");

            return;
        }

        entry(result, prefix + "_identity_status", "available");
        result.append(read);
    }

    /**
     * The drawable that a container such as a StateListDrawable currently shows, followed through
     * at most MAX_NESTING levels; a plain drawable is its own current drawable.
     */
    // Compares identity on purpose: getCurrent() returns this drawable itself, and an app may
    // override equals().
    @SuppressWarnings("ReferenceEquality")
    private static Drawable current(Drawable drawable) {
        Drawable current = drawable;

        for (int depth = 0; depth < MAX_NESTING; depth++) {
            Drawable next = current.getCurrent();

            if (next == null || next == current) {
                break;
            }

            current = next;
        }

        return current;
    }

    /** The tint list, its colour for the current view state and the tint mode of one drawable. */
    private static void tint(StringBuilder read, String prefix, View view, int kind) {
        ColorStateList tint =
                kind == IMAGE
                        ? ((ImageView) view).getImageTintList()
                        : kind == FOREGROUND
                                ? view.getForegroundTintList()
                                : view.getBackgroundTintList();
        PorterDuff.Mode mode =
                kind == IMAGE
                        ? ((ImageView) view).getImageTintMode()
                        : kind == FOREGROUND
                                ? view.getForegroundTintMode()
                                : view.getBackgroundTintMode();

        entry(read, prefix + "_tint_status", tint == null ? "none" : "available");

        if (tint != null) {
            entry(
                    read,
                    prefix + "_tint_color_argb",
                    argb(tint.getColorForState(view.getDrawableState(), tint.getDefaultColor())));
        }

        if (mode != null) {
            entry(read, prefix + "_tint_mode", ((Enum<?>) mode).name());
        }
    }

    /** The current solid colour, the gradient colours and the shape of a GradientDrawable. */
    private static void gradient(StringBuilder read, String prefix, GradientDrawable gradient) {
        ColorStateList color = gradient.getColor();

        if (color != null) {
            entry(
                    read,
                    prefix + "_color_argb",
                    argb(color.getColorForState(gradient.getState(), color.getDefaultColor())));
        }

        int[] colors = gradient.getColors();

        if (colors != null && colors.length <= MAX_GRADIENT_COLORS) {
            StringBuilder values = new StringBuilder();

            for (int i = 0; i < colors.length; i++) {
                values.append(i == 0 ? "" : ",").append(argb(colors[i]));
            }

            entry(read, prefix + "_gradient_colors", values.toString());
        }

        GradientDrawable.Orientation orientation = gradient.getOrientation();
        entry(
                read,
                prefix + "_gradient_orientation",
                orientation == null ? "unknown" : ((Enum<?>) orientation).name());
        entry(read, prefix + "_gradient_type", String.valueOf(gradient.getGradientType()));
        entry(read, prefix + "_shape", String.valueOf(gradient.getShape()));
        entry(read, prefix + "_corner_radius", finite(gradient.getCornerRadius()));
    }

    /**
     * The size of a bitmap and the SHA-256 of its row-major ARGB pixels, big-endian, while the
     * bitmap and the request stay within their pixel bounds.
     */
    private static void bitmap(StringBuilder read, String prefix, Bitmap bitmap, Budget budget) {
        if (bitmap == null || bitmap.isRecycled()) {
            entry(read, prefix + "_bitmap_status", "none");

            return;
        }

        int width = bitmap.getWidth(), height = bitmap.getHeight();
        long pixels = (long) width * height;
        entry(read, prefix + "_bitmap_width", String.valueOf(width));
        entry(read, prefix + "_bitmap_height", String.valueOf(height));

        if (pixels > MAX_BITMAP_PIXELS || pixels > budget.pixels) {
            entry(
                    read,
                    prefix + "_bitmap_status",
                    pixels > MAX_BITMAP_PIXELS ? "too_large" : "budget_exhausted");

            return;
        }

        budget.pixels -= pixels;
        MessageDigest digest;

        try {
            digest = MessageDigest.getInstance("SHA-256");
            int[] row = new int[width];
            byte[] bytes = new byte[width * 4];

            for (int y = 0; y < height; y++) {
                bitmap.getPixels(row, 0, width, 0, y, width, 1);

                for (int x = 0; x < width; x++) {
                    bytes[4 * x] = (byte) (row[x] >>> 24);
                    bytes[4 * x + 1] = (byte) (row[x] >>> 16);
                    bytes[4 * x + 2] = (byte) (row[x] >>> 8);
                    bytes[4 * x + 3] = (byte) row[x];
                }

                digest.update(bytes);
            }
        } catch (NoSuchAlgorithmException | RuntimeException unavailable) {
            // checkstyle-allow IllegalCatch: a hardware bitmap has no readable pixels.
            entry(read, prefix + "_bitmap_status", "unavailable");

            return;
        }

        StringBuilder hex = new StringBuilder();

        for (byte value : digest.digest()) {
            hex.append(Character.forDigit((value >> 4) & 15, 16))
                    .append(Character.forDigit(value & 15, 16));
        }

        entry(read, prefix + "_bitmap_status", "available");
        entry(read, prefix + "_bitmap_sha256", hex.toString());
    }

    private static String argb(int color) {
        return String.valueOf(color & 0xffffffffL);
    }

    /** Ascending distinct nonzero state attributes; an app getState override may fail alone. */
    private static void drawableState(StringBuilder result, String key, Drawable drawable) {
        int[] state;

        try {
            state = drawable.getState();
        } catch (RuntimeException unavailable) {
            // checkstyle-allow IllegalCatch: an app Drawable.getState override may throw.
            state = null;
        }

        if (state == null || state.length > MAX_STATES) {
            entry(result, key, "unavailable");

            return;
        }

        int[] sorted = state.clone();
        Arrays.sort(sorted);
        StringBuilder value = new StringBuilder();
        int previous = 0;

        for (int attribute : sorted) {
            if (attribute == 0 || (value.length() != 0 && attribute == previous)) {
                continue;
            }

            if (value.length() != 0) {
                value.append(',');
            }

            value.append(attribute);
            previous = attribute;
        }

        entry(result, key, value.toString());
    }

    private static void textLayout(StringBuilder output, TextView text, boolean sensitive) {
        if (text == null) {
            entry(output, "voyemu:text_layout_status", "none");

            return;
        }

        if (sensitive) {
            entry(output, "voyemu:text_layout_status", "redacted");

            return;
        }

        android.text.Layout layout = text.getLayout();

        if (layout == null) {
            entry(output, "voyemu:text_layout_status", "unavailable");

            return;
        }

        int count = layout.getLineCount();
        CharSequence content = layout.getText();

        if (count < 1 || count > 32 || content == null || content.length() > MAX_TEXT) {
            entry(output, "voyemu:text_layout_status", "overflow");

            return;
        }

        android.graphics.Paint paint = text.getPaint();
        android.graphics.Typeface face = paint.getTypeface();
        entry(output, "voyemu:text_layout_version", "1");
        entry(output, "voyemu:text_layout_status", "available");
        entry(output, "voyemu:text_layout_text_length", String.valueOf(content.length()));
        entry(
                output,
                "voyemu:text_layout_spanned",
                String.valueOf(content instanceof android.text.Spanned));
        entry(output, "voyemu:text_layout_width", String.valueOf(layout.getWidth()));
        entry(output, "voyemu:text_layout_height", String.valueOf(layout.getHeight()));
        entry(output, "voyemu:text_layout_baseline", String.valueOf(text.getBaseline()));
        entry(output, "voyemu:text_layout_gravity", String.valueOf(text.getGravity()));
        entry(
                output,
                "voyemu:text_layout_padding_left",
                String.valueOf(text.getCompoundPaddingLeft()));
        entry(
                output,
                "voyemu:text_layout_padding_right",
                String.valueOf(text.getCompoundPaddingRight()));
        entry(
                output,
                "voyemu:text_layout_padding_top",
                String.valueOf(text.getExtendedPaddingTop()));
        entry(
                output,
                "voyemu:text_layout_padding_bottom",
                String.valueOf(text.getExtendedPaddingBottom()));
        entry(
                output,
                "voyemu:text_layout_include_font_padding",
                String.valueOf(text.getIncludeFontPadding()));
        entry(
                output,
                "voyemu:text_layout_font_style",
                face == null ? "unknown" : String.valueOf(face.getStyle()));
        entry(output, "voyemu:text_layout_fake_bold", String.valueOf(paint.isFakeBoldText()));
        entry(output, "voyemu:text_layout_skew_x", finite(paint.getTextSkewX()));
        entry(output, "voyemu:text_layout_paint_flags", String.valueOf(paint.getFlags()));
        entry(output, "voyemu:text_layout_break_strategy", String.valueOf(text.getBreakStrategy()));
        entry(
                output,
                "voyemu:text_layout_hyphenation",
                String.valueOf(text.getHyphenationFrequency()));
        entry(output, "voyemu:text_layout_alignment", layout.getAlignment().name());
        entry(output, "voyemu:text_layout_line_count", String.valueOf(count));

        for (int i = 0; i < count; i++) {
            String value =
                    layout.getLineStart(i)
                            + ","
                            + layout.getLineEnd(i)
                            + ","
                            + finite(layout.getLineLeft(i))
                            + ","
                            + finite(layout.getLineRight(i))
                            + ","
                            + layout.getLineTop(i)
                            + ","
                            + layout.getLineBaseline(i)
                            + ","
                            + layout.getLineBottom(i)
                            + ","
                            + layout.getEllipsisStart(i)
                            + ","
                            + layout.getEllipsisCount(i)
                            + ","
                            + layout.getParagraphDirection(i);
            entry(output, "voyemu:text_layout_line_" + i, value);
        }
    }

    private static String finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? "unknown" : String.valueOf(value);
    }

    private static void entry(StringBuilder output, String key, String value) {
        // Preserve legacy UTF16 length-prefixed framing, including its newline escaping.
        String escaped = value.replace("\n", "\\n").replace("\r", "\\r");

        output.append(key)
                .append('=')
                .append(escaped.length())
                .append(',')
                .append(escaped)
                .append(' ');
    }
}
