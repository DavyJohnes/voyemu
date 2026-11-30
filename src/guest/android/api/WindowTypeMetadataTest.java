package com.voyemu.api;

public final class WindowTypeMetadataTest {
    public static void main(String[] args) {
        if (!Integer.valueOf(2010)
                .equals(WindowTypeMetadata.parse(" mAttrs={(0,0)(fillxfill) ty=SYSTEM_ERROR"))) {
            throw new AssertionError("actual OEM Phone type missing");
        }

        if (!Integer.valueOf(2106)
                .equals(
                        WindowTypeMetadata.parse(
                                " mAttrs={(0,0)(fillxfill) sim=#20 ty=2106 fl=#0}"))) {
            throw new AssertionError();
        }

        if (!Integer.valueOf(1).equals(WindowTypeMetadata.parse(" mAttrs={ty=1}"))) {
            throw new AssertionError();
        }

        if (!Integer.valueOf(2013)
                .equals(
                        WindowTypeMetadata.parse(
                                " mAttrs={(0,0)(1920x720) ty=WALLPAPER fmt=RGBX_8888"))) {
            throw new AssertionError();
        }

        String[][] stock = {
            {"BASE_APPLICATION", "1"},
            {"APPLICATION_STARTING", "3"},
            {"APPLICATION_ATTACHED_DIALOG", "1003"},
            {"TOAST", "2005"},
            {"SYSTEM_ALERT", "2003"},
            {"INPUT_METHOD", "2011"},
            {"INPUT_METHOD_DIALOG", "2012"},
            {"KEYGUARD_DIALOG", "2009"},
            {"APPLICATION_OVERLAY", "2038"},
            {"NOTIFICATION_SHADE", "2040"},
            {"STATUS_BAR_ADDITIONAL", "2041"}
        };

        for (String[] type : stock) {
            Integer value = Integer.valueOf(type[1]);

            if (!value.equals(
                            WindowTypeMetadata.parse(
                                    " mAttrs={(0,0)(fillxfill) ty=" + type[0] + " fmt=OPAQUE"))
                    || !type[0].equals(WindowTypeMetadata.name(value))) {
                throw new AssertionError("stock WM type " + type[0]);
            }
        }

        if (WindowTypeMetadata.name(Integer.valueOf(2106)) != null
                || WindowTypeMetadata.name(null) != null) {
            throw new AssertionError("vendor WM type named");
        }

        for (String invalid :
                new String[] {
                    "type=2106",
                    "ty=unknown",
                    "ty=-1",
                    "ty=12345678901",
                    "empty=0",
                    "ty=SYSTEM_ERROR_FAKE",
                    "ty=SYSTEM_ERROR1",
                    "ty=NAVIGATION_BAR_PANEL_FAKE",
                    "ty=NAVIGATION_BAR_PANEL1",
                    "ty=WALLPAPER_FAKE",
                    "ty=WALLPAPER1",
                    "ty=2013FAKE",
                    "ty=TOAST_FAKE",
                    "ty=UNKNOWN_TYPE",
                    "ty=Toast"
                }) {
            if (WindowTypeMetadata.parse(invalid) != null) {
                throw new AssertionError("invented WM type");
            }
        }

        System.out.println(
                "WM numeric vendor type, stock symbol table and unknown metadata tests passed");
    }
}
