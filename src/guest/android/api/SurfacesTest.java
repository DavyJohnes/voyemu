package com.voyemu.api;

public final class SurfacesTest {
    public static void main(String[] args) {
        if (Surfaces.slot("media_primary") != 0
                || Surfaces.slot("secondary") != 1
                || Surfaces.slot("media_rear") != 2
                || Surfaces.slot("rear") != 2) {
            throw new AssertionError("surface names map to their slots");
        }

        if (Surfaces.slot("hud") != -1
                || Surfaces.slot("media_hud") != -1
                || Surfaces.slot(null) != -1) {
            throw new AssertionError("only the Android screens are surfaces");
        }

        if (!Surfaces.surface(2).equals("media_rear")
                || !Surfaces.rear("virtual:com.android.emulator.multidisplay:1234563")
                || Surfaces.rear("virtual:com.android.emulator.multidisplay:1234562")) {
            throw new AssertionError("the rear surface is the rear provider display");
        }

        for (int slot = 0; slot < Surfaces.SCREENS.length; ++slot) {
            if (!Surfaces.surface(slot).equals("media_" + Surfaces.screen(slot))) {
                throw new AssertionError("a surface and its nodes name the same screen");
            }
        }

        if (!Surfaces.screen(0).equals("primary")
                || !Surfaces.screen(1).equals("secondary")
                || !Surfaces.screen(2).equals("rear")) {
            throw new AssertionError("rear nodes are labelled with the rear screen");
        }

        System.out.println("surface slots and the rear display identity tests passed");
    }
}
