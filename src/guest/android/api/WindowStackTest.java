package com.voyemu.api;

import com.voyemu.api.ViewServer.Window;

import java.util.Arrays;
import java.util.List;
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
        System.out.println("Window stack keeps the topmost windows");
    }
}
