package com.voyemu.prepare;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** JSON steps of the qinggan11 media session check; it reads only Voyemu API responses. */
final class Qinggan11MediaJson {
    private static final String BOOT = "boot_id";

    private Qinggan11MediaJson() {}

    public static void main(String[] args) throws IOException {
        try {
            switch (args[0]) {
                case "profile" -> printString(get(read(args[1]), "profile"));
                case "platform" -> {
                    var profile = read(args[1]);
                    check(
                            "qinggan11".equals(get(profile, "platform"))
                                    && "8155".equals(get(profile, "board"))
                                    && Boolean.TRUE.equals(
                                            get(
                                                    profile,
                                                    "features",
                                                    "usb_test_volume_visibility")));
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
                                        "screens",
                                        List.of("primary", "secondary"),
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
                case "cold" ->
                        check(
                                "cold"
                                        .equals(
                                                get(
                                                        read(args[1]),
                                                        "result",
                                                        "deliveries",
                                                        "android",
                                                        "quickboot",
                                                        "mode")));
                case "attached" ->
                        check(Boolean.TRUE.equals(get(read(args[1]), "result", "attached")));
                case "session" -> {
                    var session = get(read(args[1]), "result", "session");
                    var identity = selectFields(session, "id", "ownership_id");
                    check(identity.values().stream().allMatch(Qinggan11MediaJson::nonemptyString));
                    printJson(identity);
                }
                case "boot" -> printString(get(primary(read(args[1])), BOOT));
                case "failure" -> failure(args[1]);
                case "state" -> {
                    var evidence = state(args[1], primary(read(args[2])));

                    if (evidence == null) {
                        System.exit(4);
                    }

                    printJson(evidence);
                }
                case "tap" -> {
                    var tap = tap(args[1], primary(read(args[2])));

                    if (tap == null) {
                        System.exit(4);
                    }

                    printJson(tap);
                }
                case "position" -> {
                    var position = position(primary(read(args[1])));

                    if (position == null) {
                        System.exit(4);
                    }

                    System.out.println(position);
                }
                case "advanced" -> check(Long.parseLong(args[2]) > Long.parseLong(args[1]));
                default -> throw new IllegalArgumentException("Unknown media JSON operation");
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

    static Object get(Object value, String... path) {
        for (String member : path) {
            value = value instanceof Map<?, ?> object ? object.get(member) : null;
        }

        return value;
    }

    static List<?> array(Object value) {
        return value instanceof List<?> items ? items : List.of();
    }

    private static boolean nonemptyString(Object value) {
        return value instanceof String string && !string.isEmpty();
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

    /** The primary slot of a session.ui response, or null. */
    static Object primary(Object observation) {
        for (Object slot : array(get(observation, "result", "multimedia"))) {
            if ("primary".equals(get(slot, "screen"))) {
                return slot;
            }
        }

        return null;
    }

    /** Prints the error code and message of a failed observation; exits 1 when it succeeded. */
    private static void failure(String file) {
        Object observation;

        try {
            observation = read(file);
        } catch (IOException | IllegalArgumentException unreadable) {
            System.out.println("UNREADABLE");

            return;
        }

        Object error = get(observation, "error");
        Object slot = primary(observation);

        if (error == null && slot != null) {
            error = get(slot, "error");

            if (error == null && get(slot, "error_code") != null) {
                error = fields("code", get(slot, "error_code"));
            }
        }

        if (error == null && slot != null && "ok".equals(get(slot, "status"))) {
            System.exit(1);
        }

        if (error == null) {
            System.out.println("INCOMPLETE status=" + get(slot, "status"));

            return;
        }

        System.out.println(get(error, "code") + ": " + Objects.toString(get(error, "message"), ""));
    }

    static List<Object> nodes(Object surface, String packageName) {
        List<Object> result = new ArrayList<>();

        for (Object node : array(get(surface, "nodes"))) {
            if (packageName.equals(get(node, "package"))) {
                result.add(node);
            }
        }

        return result;
    }

    static boolean visible(Object node, long width, long height) {
        Object bounds = get(node, "clipped_bounds");

        if (!Boolean.TRUE.equals(get(node, "visible")) || !(bounds instanceof Map<?, ?>)) {
            return false;
        }

        long x = coordinate(bounds, "x"), y = coordinate(bounds, "y");
        long w = coordinate(bounds, "width"), h = coordinate(bounds, "height");

        return x >= 0 && y >= 0 && w > 0 && h > 0 && x + w <= width && y + h <= height;
    }

    static long coordinate(Object rectangle, String key) {
        Object value = get(rectangle, key);

        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("Expected a JSON number for " + key);
        }

        return new BigDecimal(value.toString()).longValueExact();
    }

    static long area(Object node) {
        Object bounds = get(node, "clipped_bounds");

        return coordinate(bounds, "width") * coordinate(bounds, "height");
    }

    private static final String VIDEO = "com.qinggan.app.video";
    private static final String GALLERY = "com.qinggan.app.gallery";
    private static final String DVR = "com.qinggan.dvr";

    /** The confirmed state of a stage with its evidence, or null when the stage is not reached. */
    static Object state(String stage, Object surface) {
        if (!complete(surface)) {
            return null;
        }

        Screen screen = new Screen(surface);

        return switch (stage) {
            case "video-playing" -> {
                Object video = screen.largest(VIDEO, Qinggan11MediaJson::videoClass, 4);

                yield video == null
                                || screen.anyShown(
                                        VIDEO,
                                        "errorOut",
                                        "netfailOut",
                                        "emtpyOut",
                                        "unconnectedOut")
                                || position(surface) == null
                        ? null
                        : evidence(surface, "video", video);
            }
            case "photo-shown" -> {
                Object photo = screen.largest(GALLERY, Qinggan11MediaJson::photo, 3);

                yield photo == null ? null : evidence(surface, "photo", photo);
            }
            case "dvr-preview" -> {
                Object preview = screen.largest(DVR, Qinggan11MediaJson::videoClass, 4);

                yield preview == null ? null : evidence(surface, "preview", preview);
            }
            default -> throw new IllegalArgumentException("Unknown stage " + stage);
        };
    }

    /** A plain tap on the next navigation target of a stage, or null when there is none. */
    static Object tap(String stage, Object surface) {
        if (!complete(surface)) {
            return null;
        }

        Screen screen = new Screen(surface);
        Object target =
                switch (stage) {
                    case "video-playing" -> {
                        Object tab = screen.uncheckedTab(VIDEO, "usb_radio1", "usb_radio2");

                        yield tab != null ? tab : screen.first(VIDEO, "item_content_relview");
                    }
                    case "photo-shown" -> {
                        Object tab = screen.uncheckedTab(GALLERY, "local_radio");

                        yield tab != null ? tab : screen.thumbnail(GALLERY);
                    }
                    default -> null;
                };

        if (target == null) {
            return null;
        }

        Object bounds = get(target, "clipped_bounds");

        return fields(
                "screen",
                "primary",
                "x",
                coordinate(bounds, "x") + coordinate(bounds, "width") / 2,
                "y",
                coordinate(bounds, "y") + coordinate(bounds, "height") / 2);
    }

    /** The playback position of the OEM Video: the progress of its time bar. */
    static Long position(Object surface) {
        Long found = null;

        for (Object node : nodes(surface, VIDEO)) {
            if (!"timeBar".equals(get(node, "resource_name"))
                    || !"available".equals(get(node, "progress", "status"))
                    || Boolean.TRUE.equals(get(node, "progress", "indeterminate"))) {
                continue;
            }

            if (found != null) {
                return null;
            }

            found = new BigDecimal(get(node, "progress", "progress").toString()).longValueExact();
        }

        return found;
    }

    private static boolean complete(Object surface) {
        return surface != null
                && "ok".equals(get(surface, "status"))
                && Boolean.TRUE.equals(get(surface, "complete"));
    }

    private static boolean videoClass(Object node) {
        String type = Objects.toString(get(node, "class"), "");

        return type.endsWith("SurfaceView") || type.endsWith("TextureView");
    }

    private static boolean photo(Object node) {
        String type = Objects.toString(get(node, "class"), "");
        Object width = get(node, "image", "drawable_intrinsic_width");

        return (type.endsWith("ImageView") || type.endsWith("PhotoView"))
                && "available".equals(get(node, "image", "drawable_status"))
                && width instanceof Number
                && new BigDecimal(width.toString()).compareTo(BigDecimal.valueOf(640)) >= 0;
    }

    private static Map<String, Object> evidence(Object surface, String role, Object node) {
        return fields(
                BOOT,
                get(surface, BOOT),
                "observation_id",
                get(surface, "observation_id"),
                role,
                selectFields(
                        node,
                        "id",
                        "class",
                        "resource_id",
                        "package",
                        "clipped_bounds",
                        "image",
                        "progress"));
    }

    /** The nodes of one primary observation, indexed for ancestor visibility. */
    private static final class Screen {
        private final Object surface;
        private final Map<String, Object> index = new LinkedHashMap<>();
        private final long width, height;

        Screen(Object surface) {
            this.surface = surface;
            this.width = coordinate(surface, "width");
            this.height = coordinate(surface, "height");

            for (Object node : array(get(surface, "nodes"))) {
                index.put(String.valueOf(get(node, "id")), node);
            }
        }

        /** Whether the node and all its ancestors are visible and it lies on the screen. */
        boolean shown(Object node) {
            if (!visible(node, width, height)) {
                return false;
            }

            Object current = node;

            for (int depth = 0; depth < 128 && current != null; ++depth) {
                if (!Boolean.TRUE.equals(get(current, "visible"))) {
                    return false;
                }

                Object parent = get(current, "parent");
                current = parent == null ? null : index.get(String.valueOf(parent));
            }

            return true;
        }

        /** The largest shown node that matches and covers at least 1/divisor of the screen. */
        Object largest(String owner, java.util.function.Predicate<Object> match, long divisor) {
            Object best = null;

            for (Object node : nodes(surface, owner)) {
                if (match.test(node)
                        && shown(node)
                        && area(node) * divisor >= width * height
                        && (best == null || area(node) > area(best))) {
                    best = node;
                }
            }

            return best;
        }

        boolean anyShown(String owner, String... names) {
            for (Object node : nodes(surface, owner)) {
                if (List.of(names).contains(get(node, "resource_name")) && shown(node)) {
                    return true;
                }
            }

            return false;
        }

        Object uncheckedTab(String owner, String... names) {
            for (Object node : nodes(surface, owner)) {
                if (List.of(names).contains(get(node, "resource_name"))
                        && shown(node)
                        && Boolean.FALSE.equals(get(node, "checked"))) {
                    return node;
                }
            }

            return null;
        }

        /** The shown node with the name nearest to the top left corner. */
        Object first(String owner, String name) {
            Object best = null;

            for (Object node : nodes(surface, owner)) {
                if (name.equals(get(node, "resource_name"))
                        && shown(node)
                        && (best == null || before(node, best))) {
                    best = node;
                }
            }

            return best;
        }

        /** The first shown image of a list item: an image with a drawable smaller than a photo. */
        Object thumbnail(String owner) {
            Object best = null;

            for (Object node : nodes(surface, owner)) {
                String type = Objects.toString(get(node, "class"), "");

                if (type.endsWith("ImageView")
                        && "available".equals(get(node, "image", "drawable_status"))
                        && shown(node)
                        && area(node) * 40 >= width * height
                        && area(node) * 3 < width * height
                        && (best == null || before(node, best))) {
                    best = node;
                }
            }

            return best;
        }

        private static boolean before(Object a, Object b) {
            Object first = get(a, "clipped_bounds"), second = get(b, "clipped_bounds");
            long ay = coordinate(first, "y"), by = coordinate(second, "y");

            return ay < by || (ay == by && coordinate(first, "x") < coordinate(second, "x"));
        }
    }
}
