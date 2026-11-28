package com.voyemu.prepare;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

final class Qinggan09LeftShadeJson {
    private static final Set<String> TITLES =
            Set.of("Electric", "Hybrid", "Save", "纯电优先", "油电混合", "保电模式");
    private static final String BOOT = "boot_id";
    private static final String SOURCE = "source_instance";

    public static void main(String[] args) throws IOException {
        try {
            switch (args[0]) {
                case "profile" -> printString(get(read(args[1]), "profile"));
                case "platform" -> {
                    var profile = read(args[1]);
                    check(
                            "qinggan09".equals(get(profile, "platform"))
                                    && "8155".equals(get(profile, "board")));
                }
                case "request" -> printJson(request(args));
                case "start-fields" ->
                        printJson(
                                fields(
                                        "machine_path",
                                        args[1],
                                        "scenario",
                                        "fresh",
                                        "timeout_ms",
                                        120000));
                case "launch-fields" ->
                        printJson(fields("package", args[1], BOOT, args[2], "screen", "primary"));
                case "screenshot-fields" ->
                        printJson(
                                fields(
                                        "screen",
                                        "primary",
                                        "artifact_dir",
                                        args[1],
                                        "timeout_ms",
                                        10000));
                case "ok" -> check(Boolean.TRUE.equals(get(read(args[1]), "ok")));
                case "ready" -> check(Boolean.TRUE.equals(get(read(args[1]), "result", "ready")));
                case "clean" ->
                        check(
                                Boolean.TRUE.equals(
                                        get(read(args[1]), "result", "cleanup", "verified")));
                case "session" -> {
                    var session = get(read(args[1]), "result", "session");
                    var identity = selectFields(session, "id", "ownership_id");
                    check(
                            identity.values().stream()
                                    .allMatch(Qinggan09LeftShadeJson::nonemptyString));
                    printJson(identity);
                }
                case "boot" -> printString(get(surface(read(args[1])), BOOT));
                case "guest-boot" -> printString(get(read(args[1]), "expected", BOOT));
                case "guest-port" -> guestPort(read(args[1]), Json.parse(args[2]));
                case "select" -> {
                    var selected = select(read(args[4]), args[1], args[2], args[3]);

                    if (selected == null) {
                        System.exit(4);
                    }

                    printJson(selected);
                }
                case "gesture-fields" -> {
                    var gesture = Json.object(read(args[1]));
                    gesture.remove("observed_end_ns");
                    printJson(gesture);
                }
                case "gesture-ok" -> {
                    var result = get(read(args[1]), "result");
                    check(
                            Boolean.TRUE.equals(get(result, "pre_dispatch_fenced"))
                                    && Boolean.TRUE.equals(get(result, "sdk_completed"))
                                    && Boolean.TRUE.equals(get(result, "pointer_released"))
                                    && array(get(result, "sent")).size() == 11);
                }
                case "fresh" -> fresh(read(args[1]), read(args[2]), read(args[3]));
                case "same-boot" ->
                        check(sameSource(read(args[1]), get(read(args[2]), "expected")));
                default -> throw new IllegalArgumentException("Unknown left-shade JSON operation");
            }
        } catch (IllegalArgumentException | ArithmeticException failure) {
            System.err.println(failure.getMessage());
            System.exit(1);
        }
    }

    private static Object read(String file) throws IOException {
        return Json.parse(Files.readString(Path.of(file)));
    }

    private static void check(boolean condition) {
        if (!condition) {
            System.exit(1);
        }
    }

    private static void printString(Object value) {
        if (value instanceof String string && !string.isEmpty()) {
            System.out.println(string);
        } else {
            System.exit(1);
        }
    }

    private static void printJson(Object value) {
        System.out.println(Json.write(value));
    }

    private static Object get(Object value, String... path) {
        for (String member : path) {
            value = value instanceof Map<?, ?> object ? object.get(member) : null;
        }

        return value;
    }

    private static List<?> array(Object value) {
        return value instanceof List<?> items ? items : List.of();
    }

    private static boolean nonemptyString(Object value) {
        return value instanceof String string && !string.isEmpty();
    }

    private static boolean truthy(Object value) {
        return value != null && !Boolean.FALSE.equals(value);
    }

    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();

        for (int i = 0; i < pairs.length; i += 2) {
            result.put((String) pairs[i], pairs[i + 1]);
        }

        return result;
    }

    private static Map<String, Object> selectFields(Object value, String... keys) {
        Map<String, Object> fields = new LinkedHashMap<>();

        for (String key : keys) {
            fields.put(key, get(value, key));
        }

        return fields;
    }

    private static Object request(String[] args) {
        var request = fields("schema", 1, "request_id", args[1], "op", args[2], "profile", args[3]);
        var session = Json.parse(args[4]);

        if (session != null) {
            request.put("session", session);
        }

        request.putAll(Json.object(Json.parse(args[5])));

        return request;
    }

    private static Object surface(Object observation) {
        var screens = array(get(observation, "result", "multimedia"));

        return screens.isEmpty() ? null : screens.get(0);
    }

    private static BigDecimal number(Object value) {
        return new BigDecimal(Objects.toString(value, ""));
    }

    private static long coordinate(Object rectangle, String key) {
        Object value = get(rectangle, key);

        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("Expected a JSON number for " + key);
        }

        return number(value).longValueExact();
    }

    private static boolean inBounds(Object rectangle, long width, long height) {
        if (!(rectangle instanceof Map<?, ?>)) {
            return false;
        }

        long x = coordinate(rectangle, "x"), y = coordinate(rectangle, "y");
        long w = coordinate(rectangle, "width"), h = coordinate(rectangle, "height");

        return x >= 0 && y >= 0 && w > 0 && h > 0 && w <= width - x && h <= height - y;
    }

    private static Object ancestor(Map<String, Object> nodes, Object node, String resource) {
        Object window = get(node, "window_id");

        for (int i = 0; i < 32 && node != null; i++) {
            if (resource.equals(get(node, "resource_id"))
                    && Objects.equals(window, get(node, "window_id"))) {
                return node;
            }

            Object parent = get(node, "parent");
            node = nodes.get(String.valueOf(parent));
        }

        return null;
    }

    private static boolean resource(Object node, String packageName, String name) {
        return packageName.equals(get(node, "package"))
                && (packageName + ":id/" + name).equals(get(node, "resource_id"))
                && truthy(get(node, "visible"));
    }

    private static boolean exactBounds(Object node, long width, long height) {
        Object bounds = get(node, "bounds"), clipped = get(node, "clipped_bounds");

        return Objects.equals(bounds, clipped) && inBounds(clipped, width, height);
    }

    private static boolean sameWindow(Object node, Object window) {
        return Objects.equals(get(node, "window_id"), get(window, "id"));
    }

    private static List<Object> cards(
            List<?> nodes, List<Object> overlays, String owner, long width, long height) {
        Map<String, Object> index = new HashMap<>();

        for (Object node : nodes) {
            index.put(String.valueOf(get(node, "id")), node);
        }

        List<Object> cards = new ArrayList<>();

        for (Object title : nodes) {
            if (!resource(title, owner, "tv_title")
                    || !(get(title, "text") instanceof String text)
                    || !TITLES.contains(text)
                    || !inBounds(get(title, "clipped_bounds"), width, height)) {
                continue;
            }

            Object card = ancestor(index, title, owner + ":id/rl_root");

            if (card == null
                    || !owner.equals(get(card, "package"))
                    || !"android.widget.RelativeLayout".equals(get(card, "class"))
                    || !truthy(get(card, "visible"))
                    || !truthy(get(card, "enabled"))
                    || !truthy(get(card, "clickable"))
                    || !exactBounds(card, width, height)) {
                continue;
            }

            Object drawer = ancestor(index, card, owner + ":id/screen_up_vehicle_hiboard_new");

            if (!resource(drawer, owner, "screen_up_vehicle_hiboard_new")) {
                continue;
            }

            for (Object window : overlays) {
                if (activeDrawerWindow(title, window, width)) {
                    cards.add(
                            fields(
                                    "title", title, "card", card, "drawer", drawer, "window",
                                    window));
                }
            }
        }

        return cards;
    }

    private static boolean activeDrawerWindow(Object title, Object window, long width) {
        Object bounds = get(window, "bounds");

        return sameWindow(title, window)
                && coordinate(bounds, "x") == 0
                && coordinate(bounds, "width") * 2 > width
                && Boolean.TRUE.equals(get(window, "current_focus"));
    }

    private static Object select(
            Object observation, String stage, String owner, String foreground) {
        if (!"voyemu.session.ui.v1".equals(get(observation, "result", "format"))) {
            return null;
        }

        Object surface = surface(observation);

        if (!"primary".equals(get(surface, "screen"))
                || !truthy(get(surface, "complete"))
                || !"ok".equals(get(surface, "status"))) {
            return null;
        }

        var identity = selectFields(surface, BOOT, SOURCE, "revision");

        if (!identity.values().stream().allMatch(Qinggan09LeftShadeJson::nonemptyString)) {
            return null;
        }

        long width = coordinate(surface, "width"), height = coordinate(surface, "height");
        List<?> nodes = array(get(surface, "nodes")), windows = array(get(surface, "windows"));
        List<Object> overlays = verifiedOverlays(windows, owner);
        var cards = cards(nodes, overlays, owner, width, height);

        if ("open".equals(stage)) {
            if (cards.size() != 1) {
                return null;
            }

            identity.put("observed_start_ns", get(surface, "host_interval", "start_ns"));
            identity.put("card", cards.get(0));

            return identity;
        }

        if (!cards.isEmpty()
                || nodes.stream()
                        .anyMatch(node ->
                                (owner + ":id/screen_up_vehicle_hiboard_new")
                                                .equals(get(node, "resource_id"))
                                        && Boolean.TRUE.equals(get(node, "visible")))) {
            return null;
        }

        if (!hasForegroundWindow(windows, foreground, width, height)) {
            return null;
        }

        return closed(surface, identity, nodes, overlays, owner, width, height);
    }

    private static List<Object> verifiedOverlays(List<?> windows, String owner) {
        List<Object> overlays = new ArrayList<>();

        for (Object window : windows) {
            Object type = get(window, "type");

            if (owner.equals(get(window, "package"))
                    && type instanceof Number
                    && number(type).compareTo(BigDecimal.valueOf(2000)) >= 0
                    && Boolean.TRUE.equals(get(window, "read_complete"))) {
                overlays.add(window);
            }
        }

        return overlays;
    }

    private static boolean hasForegroundWindow(
            List<?> windows, String foreground, long width, long height) {
        int applications = 0;
        Object application = null;

        for (Object window : windows) {
            Object bounds = get(window, "bounds");

            if ("1".equals(String.valueOf(get(window, "type")))
                    && coordinate(bounds, "x") == 0
                    && coordinate(bounds, "y") == 0
                    && coordinate(bounds, "width") == width
                    && coordinate(bounds, "height") == height) {
                application = window;
                applications++;
            }
        }

        return applications == 1 && foreground.equals(get(application, "package"));
    }

    private static Object closed(
            Object surface,
            Map<String, Object> identity,
            List<?> nodes,
            List<Object> overlays,
            String owner,
            long width,
            long height) {
        Object handle = null, overlay = null;

        for (Object node : nodes) {
            if (!resource(node, owner, "line_view")
                    || !truthy(get(node, "enabled"))
                    || !"android.view.View".equals(get(node, "class"))
                    || !exactBounds(node, width, height)) {
                continue;
            }

            for (Object window : overlays) {
                Object bounds = get(window, "bounds");

                if (sameWindow(node, window)
                        && coordinate(bounds, "x") == 0
                        && coordinate(bounds, "height") > coordinate(bounds, "width")) {
                    if (handle != null) {
                        return null;
                    }

                    handle = node;
                    overlay = window;
                }
            }
        }

        if (handle == null) {
            return null;
        }

        Object bounds = get(handle, "bounds");
        long start = coordinate(bounds, "x") + coordinate(bounds, "width") / 2, end = width / 2;
        long y = coordinate(bounds, "y") + coordinate(bounds, "height") / 2;

        if (end <= start) {
            return null;
        }

        var window = selectFields(overlay, "id", "type", "layer", "bounds", "title", "package");
        var target =
                selectFields(
                        handle,
                        "window_id",
                        "resource_id",
                        "package",
                        "class",
                        "text",
                        "bounds",
                        "clipped_bounds");
        window.values().removeIf(Objects::isNull);
        target.values().removeIf(Objects::isNull);
        identity.put("window", window);
        identity.put("target", target);
        List<Object> points = new ArrayList<>();

        for (int step = 0; step <= 10; step++) {
            points.add(fields("x", start + (end - start) * step / 10, "y", y, "at_ms", step * 30));
        }

        return fields(
                "screen",
                "primary",
                "observed_end_ns",
                get(surface, "host_interval", "end_ns"),
                "expected",
                identity,
                "points",
                points);
    }

    private static boolean sameSource(Object a, Object b) {
        Object boot = get(a, BOOT), source = get(a, SOURCE);

        return nonemptyString(boot)
                && nonemptyString(source)
                && boot.equals(get(b, BOOT))
                && source.equals(get(b, SOURCE));
    }

    private static void guestPort(Object ready, Object session) {
        Object adb = get(ready, "result", "last_observation", "deliveries", "android", "owned_adb");
        Object port = get(adb, "adbd_port");
        Object id = get(session, "id"), consolePort = get(adb, "console_port");

        check(
                nonemptyString(id)
                        && id.equals(get(adb, "owner"))
                        && port instanceof Number
                        && consolePort instanceof Number);
        BigDecimal value = number(port);
        check(
                value.compareTo(BigDecimal.valueOf(1024)) >= 0
                        && value.compareTo(BigDecimal.valueOf(65535)) <= 0
                        && value.compareTo(number(consolePort).add(BigDecimal.ONE)) == 0);
        System.out.println(value.intValueExact());
    }

    private static void fresh(Object closed, Object open, Object gesture) {
        var sent = array(get(gesture, "result", "sent"));

        check(!sent.isEmpty() && sameSource(get(closed, "expected"), open));
        Object completed = get(sent.get(sent.size() - 1), "completed_monotonic_us");
        check(completed instanceof Number);
        var end =
                number(get(closed, "observed_end_ns")).max(number(completed).scaleByPowerOfTen(3));
        check(end.compareTo(number(get(open, "observed_start_ns"))) <= 0);
    }
}
