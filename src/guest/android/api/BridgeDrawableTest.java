package com.voyemu.api;

import java.util.Arrays;
import java.util.Map;

public final class BridgeDrawableTest {
    private static void require(boolean condition) {
        if (!condition) {
            throw new AssertionError();
        }
    }

    private static String entry(String key, String value) {
        return key + "=" + value.length() + "," + value + " ";
    }

    /** One bridge-v1 dump node as the pinned ViewDumpBridge frames it. */
    private static ViewDump.Node node(String... properties) {
        StringBuilder dump =
                new StringBuilder("android.widget.ImageView@7f01 ")
                        .append(entry("voyemu:bridge_version", "1"))
                        .append(entry("isSelected()", "false"))
                        .append(entry("voyemu:image_scale_type", "FIT_CENTER"));

        for (int i = 0; i < properties.length; i += 2) {
            dump.append(entry(properties[i], properties[i + 1]));
        }

        return ViewDump.parse(dump.append("\nDONE.\n").toString()).get(0);
    }

    private static ViewDump.Node level(String level) {
        return node(
                "voyemu:drawable_status", "available",
                "voyemu:drawable_intrinsic_width", "48",
                "voyemu:drawable_level", level,
                "voyemu:drawable_state", "");
    }

    private static void levels() {
        Map<String, Object> on = BridgeMetadata.image(level("1"));
        Map<String, Object> off = BridgeMetadata.image(level("0"));

        require("available".equals(on.get("drawable_status")));
        require(Integer.valueOf(1).equals(on.get("drawable_level")));
        require("available".equals(off.get("drawable_status")));
        require(Integer.valueOf(0).equals(off.get("drawable_level")));
        require(Integer.valueOf(48).equals(off.get("drawable_intrinsic_width")));
        // A LevelListDrawable switch changes only the level; selected stays false in both reads.
        on.remove("drawable_level");
        off.remove("drawable_level");
        require(on.keySet().equals(off.keySet()));

        for (String key : on.keySet()) {
            Object a = on.get(key), b = off.get(key);
            require(
                    a instanceof double[]
                            ? Arrays.equals((double[]) a, (double[]) b)
                            : a instanceof int[]
                                    ? Arrays.equals((int[]) a, (int[]) b)
                                    : String.valueOf(a).equals(String.valueOf(b)));
        }

        require(
                Integer.valueOf(10000)
                        .equals(BridgeMetadata.image(level("10000")).get("drawable_level")));
    }

    private static void absentAndUnavailable() {
        Map<String, Object> none = BridgeMetadata.image(node("voyemu:drawable_status", "none"));

        require("none".equals(none.get("drawable_status")) && !none.containsKey("drawable_level"));
        Map<String, Object> failed =
                BridgeMetadata.image(node("voyemu:drawable_status", "unavailable"));
        require(
                "unavailable".equals(failed.get("drawable_status"))
                        && !failed.containsKey("drawable_level")
                        && !failed.containsKey("drawable_intrinsic_width"));

        // An available drawable without a readable level is unavailable, never level 0.
        for (String bad : new String[] {null, "", "unknown", "1.5", "99999999999"}) {
            ViewDump.Node node =
                    bad == null
                            ? node("voyemu:drawable_status", "available")
                            : node(
                                    "voyemu:drawable_status",
                                    "available",
                                    "voyemu:drawable_level",
                                    bad);
            Map<String, Object> image = BridgeMetadata.image(node);
            require(
                    "unavailable".equals(image.get("drawable_status"))
                            && !image.containsKey("drawable_level"));
        }

        require(
                "unavailable"
                        .equals(
                                BridgeMetadata.image(node("voyemu:drawable_status", "broken"))
                                        .get("drawable_status")));
        ViewDump.Node text =
                ViewDump.parse(
                                "android.widget.TextView@1 "
                                        + entry("voyemu:bridge_version", "1")
                                        + "\nDONE.\n")
                        .get(0);
        require(!BridgeMetadata.image(text).containsKey("drawable_status"));
        ViewDump.Node legacy =
                ViewDump.parse(
                                "android.widget.ImageView@1 "
                                        + entry("mID", "id/icon")
                                        + "\nDONE.\n")
                        .get(0);
        require(
                BridgeMetadata.image(legacy).isEmpty()
                        && BridgeMetadata.background(legacy).isEmpty());
    }

    private static void stateSets() {
        ViewDump.Node pressed =
                node(
                        "voyemu:drawable_status", "available",
                        "voyemu:drawable_level", "0",
                        "voyemu:drawable_state", "16842910,16842913");
        Map<String, Object> image = BridgeMetadata.image(pressed);

        require("available".equals(image.get("drawable_state_status")));
        require(Arrays.equals((int[]) image.get("drawable_state"), new int[] {16842910, 16842913}));
        Map<String, Object> empty = BridgeMetadata.image(level("0"));
        require(((int[]) empty.get("drawable_state")).length == 0);

        // The bridge writes an ascending distinct set; any other shape is not reinterpreted.
        for (String bad :
                new String[] {
                    "unavailable", "16842913,16842910", "1,1", "0", "-1", "1,", "4294967296"
                }) {
            Map<String, Object> state =
                    BridgeMetadata.image(
                            node(
                                    "voyemu:drawable_status", "available",
                                    "voyemu:drawable_level", "1",
                                    "voyemu:drawable_state", bad));
            require(
                    "unavailable".equals(state.get("drawable_state_status"))
                            && state.get("drawable_state") == null
                            && Integer.valueOf(1).equals(state.get("drawable_level")));
        }

        Map<String, Object> missing =
                BridgeMetadata.image(
                        node("voyemu:drawable_status", "available", "voyemu:drawable_level", "1"));
        require("unavailable".equals(missing.get("drawable_state_status")));
    }

    private static void backgrounds() {
        Map<String, Object> on =
                BridgeMetadata.background(
                        node(
                                "voyemu:background_status", "available",
                                "voyemu:background_level", "1",
                                "voyemu:background_state", "16842919"));

        require(
                "available".equals(on.get("drawable_status"))
                        && Integer.valueOf(1).equals(on.get("drawable_level"))
                        && Arrays.equals((int[]) on.get("drawable_state"), new int[] {16842919}));
        Map<String, Object> off =
                BridgeMetadata.background(
                        node(
                                "voyemu:background_status", "available",
                                "voyemu:background_level", "0",
                                "voyemu:background_state", "16842919"));
        require(Integer.valueOf(0).equals(off.get("drawable_level")));
        Map<String, Object> none =
                BridgeMetadata.background(node("voyemu:background_status", "none"));
        require("none".equals(none.get("drawable_status")) && !none.containsKey("drawable_level"));
        // A bridge node without a background read is unavailable, not absent.
        Map<String, Object> unread = BridgeMetadata.background(node());
        require("unavailable".equals(unread.get("drawable_status")));
        Map<String, Object> failed =
                BridgeMetadata.background(node("voyemu:background_status", "unavailable"));
        require(
                "unavailable".equals(failed.get("drawable_status"))
                        && !failed.containsKey("drawable_level"));
        // Image and background of one node are read independently.
        ViewDump.Node both =
                node(
                        "voyemu:drawable_status", "available",
                        "voyemu:drawable_level", "1",
                        "voyemu:drawable_state", "",
                        "voyemu:background_status", "none");
        require(Integer.valueOf(1).equals(BridgeMetadata.image(both).get("drawable_level")));
        require("none".equals(BridgeMetadata.background(both).get("drawable_status")));
    }

    private static void identities() {
        Map<String, Object> color =
                BridgeMetadata.background(
                        node(
                                "voyemu:background_status", "available",
                                "voyemu:background_level", "0",
                                "voyemu:background_state", "",
                                "voyemu:background_identity_status", "available",
                                "voyemu:background_class",
                                        "android.graphics.drawable.ColorDrawable",
                                "voyemu:background_current_class",
                                        "android.graphics.drawable.ColorDrawable",
                                "voyemu:background_color_argb", "4279246896",
                                "voyemu:background_tint_status", "available",
                                "voyemu:background_tint_color_argb", "4294967295",
                                "voyemu:background_tint_mode", "SRC_IN"));

        require("available".equals(color.get("identity_status")));
        require("android.graphics.drawable.ColorDrawable".equals(color.get("drawable_class")));
        require(Long.valueOf(0xff102030L).equals(color.get("color_argb")));
        require(Long.valueOf(0xffffffffL).equals(color.get("tint_color_argb")));
        require("SRC_IN".equals(color.get("tint_mode")) && !color.containsKey("bitmap_status"));
        Map<String, Object> gradient =
                BridgeMetadata.foreground(
                        node(
                                "voyemu:foreground_status", "available",
                                "voyemu:foreground_level", "0",
                                "voyemu:foreground_state", "",
                                "voyemu:foreground_identity_status", "available",
                                "voyemu:foreground_gradient_colors", "4278190080,4294967295",
                                "voyemu:foreground_gradient_orientation", "LEFT_RIGHT",
                                "voyemu:foreground_gradient_type", "0",
                                "voyemu:foreground_shape", "0",
                                "voyemu:foreground_corner_radius", "12.5"));
        require(
                Arrays.equals(
                        (long[]) gradient.get("gradient_colors"),
                        new long[] {0xff000000L, 0xffffffffL}));
        require(
                "LEFT_RIGHT".equals(gradient.get("gradient_orientation"))
                        && Double.valueOf(12.5).equals(gradient.get("corner_radius"))
                        && Integer.valueOf(0).equals(gradient.get("shape")));
        String hash = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        Map<String, Object> bitmap =
                BridgeMetadata.image(
                        node(
                                "voyemu:drawable_status", "available",
                                "voyemu:drawable_level", "1",
                                "voyemu:drawable_state", "",
                                "voyemu:drawable_identity_status", "available",
                                "voyemu:drawable_bitmap_status", "available",
                                "voyemu:drawable_bitmap_width", "48",
                                "voyemu:drawable_bitmap_height", "48",
                                "voyemu:drawable_bitmap_sha256", hash));
        require(
                hash.equals(bitmap.get("bitmap_sha256"))
                        && Integer.valueOf(48).equals(bitmap.get("bitmap_width")));

        // Malformed identity values are absent, never reinterpreted.
        Map<String, Object> malformed =
                BridgeMetadata.image(
                        node(
                                "voyemu:drawable_status", "available",
                                "voyemu:drawable_level", "1",
                                "voyemu:drawable_state", "",
                                "voyemu:drawable_identity_status", "available",
                                "voyemu:drawable_class", "bad class",
                                "voyemu:drawable_color_argb", "4294967296",
                                "voyemu:drawable_gradient_colors", "1,4294967296",
                                "voyemu:drawable_gradient_orientation", "DIAGONAL",
                                "voyemu:drawable_bitmap_status", "too_large",
                                "voyemu:drawable_bitmap_sha256", hash));
        require(
                !malformed.containsKey("drawable_class")
                        && !malformed.containsKey("color_argb")
                        && !malformed.containsKey("gradient_colors")
                        && !malformed.containsKey("gradient_orientation")
                        && "too_large".equals(malformed.get("bitmap_status"))
                        && !malformed.containsKey("bitmap_sha256"));
        Map<String, Object> failed =
                BridgeMetadata.background(
                        node(
                                "voyemu:background_status", "available",
                                "voyemu:background_level", "0",
                                "voyemu:background_state", "",
                                "voyemu:background_identity_status", "unavailable",
                                "voyemu:background_color_argb", "1"));
        require(
                "unavailable".equals(failed.get("identity_status"))
                        && !failed.containsKey("color_argb"));
        require(
                BridgeMetadata.foreground(node("voyemu:foreground_status", "none"))
                        .get("drawable_status")
                        .equals("none"));
    }

    public static void main(String[] args) {
        levels();
        absentAndUnavailable();
        stateSets();
        backgrounds();
        identities();
        System.out.println("Bridge drawable metadata tests passed");
    }
}
