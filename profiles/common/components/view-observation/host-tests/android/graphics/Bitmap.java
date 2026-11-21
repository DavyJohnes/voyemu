package android.graphics;

public class Bitmap {
    public int width, height;
    public int[] pixels;
    public boolean recycled, hardware;

    public Bitmap(int width, int height, int[] pixels) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public boolean isRecycled() {
        return recycled;
    }

    public void getPixels(int[] out, int offset, int stride, int x, int y, int w, int h) {
        if (hardware) {
            throw new IllegalStateException("unable to getPixels(), pixel access is not supported");
        }

        for (int row = 0; row < h; row++) {
            System.arraycopy(pixels, (y + row) * width + x, out, offset + row * stride, w);
        }
    }
}
