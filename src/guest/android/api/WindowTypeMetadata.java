package com.voyemu.api;

/** WindowManager.LayoutParams numeric type or exact stock symbols. */
final class WindowTypeMetadata {
    /** Every stock WindowManager.LayoutParams TYPE_ constant of API 28 and API 30 by its value. */
    private static final java.util.Map<String, Integer> TYPES = types();

    private static final java.util.Map<Integer, String> NAMES = names();

    private static final java.util.regex.Pattern TYPE =
            java.util.regex.Pattern.compile("\\bty=(\\d{1,4}|[A-Z][A-Z_]*)(?![A-Za-z0-9_])");

    private static java.util.Map<String, Integer> types() {
        java.util.Map<String, Integer> types = new java.util.LinkedHashMap<>();
        Object[] table = {
            "BASE_APPLICATION", 1,
            "APPLICATION", 2,
            "APPLICATION_STARTING", 3,
            "DRAWN_APPLICATION", 4,
            "APPLICATION_PANEL", 1000,
            "APPLICATION_MEDIA", 1001,
            "APPLICATION_SUB_PANEL", 1002,
            "APPLICATION_ATTACHED_DIALOG", 1003,
            "APPLICATION_MEDIA_OVERLAY", 1004,
            "APPLICATION_ABOVE_SUB_PANEL", 1005,
            "STATUS_BAR", 2000,
            "SEARCH_BAR", 2001,
            "PHONE", 2002,
            "SYSTEM_ALERT", 2003,
            "KEYGUARD", 2004,
            "TOAST", 2005,
            "SYSTEM_OVERLAY", 2006,
            "PRIORITY_PHONE", 2007,
            "SYSTEM_DIALOG", 2008,
            "KEYGUARD_DIALOG", 2009,
            "SYSTEM_ERROR", 2010,
            "INPUT_METHOD", 2011,
            "INPUT_METHOD_DIALOG", 2012,
            "WALLPAPER", 2013,
            "STATUS_BAR_PANEL", 2014,
            "SECURE_SYSTEM_OVERLAY", 2015,
            "DRAG", 2016,
            "STATUS_BAR_SUB_PANEL", 2017,
            "POINTER", 2018,
            "NAVIGATION_BAR", 2019,
            "VOLUME_OVERLAY", 2020,
            "BOOT_PROGRESS", 2021,
            "INPUT_CONSUMER", 2022,
            "DREAM", 2023,
            "NAVIGATION_BAR_PANEL", 2024,
            "DISPLAY_OVERLAY", 2026,
            "MAGNIFICATION_OVERLAY", 2027,
            "PRIVATE_PRESENTATION", 2030,
            "VOICE_INTERACTION", 2031,
            "ACCESSIBILITY_OVERLAY", 2032,
            "VOICE_INTERACTION_STARTING", 2033,
            "DOCK_DIVIDER", 2034,
            "QS_DIALOG", 2035,
            "SCREENSHOT", 2036,
            "PRESENTATION", 2037,
            "APPLICATION_OVERLAY", 2038,
            "ACCESSIBILITY_MAGNIFICATION_OVERLAY", 2039,
            "NOTIFICATION_SHADE", 2040,
            "STATUS_BAR_ADDITIONAL", 2041
        };

        for (int i = 0; i < table.length; i += 2) {
            types.put((String) table[i], (Integer) table[i + 1]);
        }

        return java.util.Collections.unmodifiableMap(types);
    }

    private static java.util.Map<Integer, String> names() {
        java.util.Map<Integer, String> names = new java.util.HashMap<>();

        for (java.util.Map.Entry<String, Integer> type : TYPES.entrySet()) {
            names.put(type.getValue(), type.getKey());
        }

        return java.util.Collections.unmodifiableMap(names);
    }

    /** The type of a WindowState dump line: a number or an exact stock symbol, else null. */
    static Integer parse(String line) {
        java.util.regex.Matcher match = TYPE.matcher(line);

        if (!match.find()) {
            return null;
        }

        String value = match.group(1);

        if (Character.isDigit(value.charAt(0))) {
            return Integer.valueOf(value);
        }

        return TYPES.get(value);
    }

    /** The stock symbol of a type without its TYPE_ prefix, or null for a vendor type. */
    static String name(Integer type) {
        return type == null ? null : NAMES.get(type);
    }
}
