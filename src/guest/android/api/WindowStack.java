package com.voyemu.api;

import com.voyemu.api.ViewServer.Window;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Window stacking from the WindowManager order, which lists the top window first. */
final class WindowStack {
    private WindowStack() {}

    /** The IDs of at most max windows, the topmost first; windows without an order come last. */
    static Set<String> topmost(List<Window> windows, int max) {
        List<Window> sorted = new ArrayList<>(windows);

        sorted.sort((a, b) ->
                Integer.compare(
                        a.order == null ? Integer.MAX_VALUE : a.order,
                        b.order == null ? Integer.MAX_VALUE : b.order));
        Set<String> kept = new HashSet<>();

        for (int i = 0; i < Math.min(max, sorted.size()); ++i) {
            kept.add(sorted.get(i).hash);
        }

        return kept;
    }
}
