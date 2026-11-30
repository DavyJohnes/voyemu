package com.voyemu.api;

import com.voyemu.api.ViewServer.Window;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class WindowStackTest {
    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Window window(String hash, Integer display, Integer order) {
        Window window = new Window(hash, hash);

        window.display = display;
        window.order = order;

        return window;
    }

    private static Window shown(String hash, int order, int[] frame, boolean touchable, int type) {
        Window window = window(hash, 0, order);

        window.visible = true;
        window.touchable = touchable;
        window.frame = frame;
        window.type = type;

        return window;
    }

    private static void layers() {
        Map<String, Integer> layers =
                WindowStack.layers(
                        Arrays.asList(
                                window("top", 0, 0),
                                window("rear", 2, 1),
                                window("middle", 0, 2),
                                window("bottom", 0, 7),
                                window("unknown", 0, null),
                                window("detached", null, 3)));

        require(
                layers.get("bottom") == 0 && layers.get("middle") == 1 && layers.get("top") == 2,
                "layers count the windows below on the same display");
        require(layers.get("rear") == 0, "another display has its own layers");
        require(
                !layers.containsKey("unknown") && !layers.containsKey("detached"),
                "no layer without order or display");
    }

    private static void cover() {
        int[] full = {0, 0, 1920, 720}, bar = {0, 0, 1920, 50};
        Window app = shown("app", 4, full, true, 1);
        Window statusBar = shown("bar", 0, bar, true, 2000);
        Window shade = shown("shade", 1, full, false, 2040);
        Window keyboard = shown("ime", 2, full, true, 2011);
        Window hidden = shown("hidden", 3, full, true, 2);

        hidden.visible = false;
        List<Window> stack = Arrays.asList(app, statusBar, shade, keyboard, hidden);

        require(
                WindowStack.cover(app, stack, 1920, 720) == null,
                "partial, untouchable, input method or hidden windows do not cover");
        Window dialog = shown("dialog", 3, new int[] {-10, -10, 1930, 730}, true, 2008);
        Window error = shown("error", 2, full, true, 2010);
        List<Window> covered = Arrays.asList(app, statusBar, dialog, error);

        require(
                WindowStack.cover(app, covered, 1920, 720) == dialog,
                "the nearest touchable fullscreen window above covers");
        require(WindowStack.cover(error, covered, 1920, 720) == null, "nothing above covers");
        require(
                WindowStack.cover(app, covered, 1940, 720) == null,
                "a frame must contain the display");
        Window other = shown("other", 0, full, true, 1);
        other.display = 2;
        require(
                WindowStack.cover(app, Arrays.asList(app, other), 1920, 720) == null,
                "a window of another display does not cover");
    }

    public static void main(String[] args) {
        List<Window> windows =
                Arrays.asList(
                        window("a", 0, 5),
                        window("b", 0, 1),
                        window("c", 0, null),
                        window("d", 0, 3));
        Set<String> top = WindowStack.topmost(windows, 2);

        require(top.size() == 2 && top.contains("b") && top.contains("d"), "topmost windows");
        require(WindowStack.topmost(windows, 64).size() == 4, "every window under the limit");
        require(WindowStack.topmost(windows, 3).contains("a"), "ordered windows before unknown");
        layers();
        cover();
        System.out.println(
                "Window stack keeps the topmost windows, numbers layers per display and finds"
                        + " covering windows");
    }
}
