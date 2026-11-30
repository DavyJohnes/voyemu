package com.voyemu.api;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** A Launcher3 secondary-display dump whose BubbleTextView exports property keys with spaces. */
public final class ViewDumpLauncherTest {
    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        byte[] fixture =
                Files.readAllBytes(
                        Paths.get(
                                args[0],
                                "src/prepare/test/fixtures/view-dump/launcher3-secondary-display.txt"));
        String dump = new String(fixture, StandardCharsets.UTF_8);
        List<ViewDump.Node> nodes = ViewDump.parse(dump);
        int bubbles = 0;

        require(nodes.size() == 8, "every node of the window");
        require(nodes.get(0).parent == null, "one root");

        for (ViewDump.Node node : nodes) {
            if (node.identity.startsWith("com.android.launcher3.BubbleTextView@")) {
                ++bubbles;
                require(
                        node.properties.containsKey("notification dot:color")
                                && node.properties.containsKey("notification dot:leftAlign"),
                        "spaced key");
                require("id/icon".equals(node.properties.get("mID")), "property after spaced key");
            }
        }

        require(bubbles == 2, "both icons");
        require(dump.equals(ViewDump.complete(fixture)), "complete terminated dump");

        // A terminated dump that breaks the grammar fails at once instead of waiting for more
        // bytes until the socket times out.
        for (String broken :
                new String[] {
                    "android.View@a k\u0001ey=1,x \nDONE.\n",
                    "android.View@a key=x,0 \nDONE.\n",
                    "android.View@a mLeft=1,00 \nDONE.\n",
                    "android.View@a mLeft=1,0 mLeft=1,1 \nDONE.\n",
                    "android View@a mLeft=1,0 \nDONE.\n"
                }) {
            try {
                ViewDump.complete(bytes(broken));
                throw new AssertionError("malformed terminated dump awaited: " + broken);
            } catch (ViewDump.Incomplete awaited) {
                throw new AssertionError("malformed terminated dump awaited: " + broken);
            } catch (IllegalArgumentException expected) {
                // The read fails with the grammar reason.
            }
        }

        // A value that runs past the received bytes still waits for the rest.
        require(
                ViewDump.complete(bytes("android.View@a text=99,x \nDONE.\n")) == null,
                "long value awaited");
        System.out.println(
                "Launcher3 spaced property keys parse; malformed terminated dumps fail at once");
    }
}
