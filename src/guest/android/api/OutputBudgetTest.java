package com.voyemu.api;

public final class OutputBudgetTest {
    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        int[][] nodes = {{100, 100, 100, 100}, {10, 10}, {}};
        int[] all = OutputBudget.keep(1000, nodes, 1000 + 4 * 101 + 2 * 11);

        require(all[0] == 4 && all[1] == 2 && all[2] == 0, "a fitting response keeps every node");
        // The screen with the most node bytes loses its trailing nodes first.
        int[] cut = OutputBudget.keep(1000, nodes, 1000 + 2 * 101 + 2 * 11);
        require(cut[0] == 2 && cut[1] == 2, "the largest screen shrinks first");
        int[] even = OutputBudget.keep(0, new int[][] {{50, 50, 50}, {50, 50, 50}}, 4 * 51);
        require(even[0] == 2 && even[1] == 2, "equal screens shrink evenly");
        int[] none = OutputBudget.keep(1000, nodes, 1000);
        require(none[0] == 0 && none[1] == 0, "the metadata alone may fill the budget");
        require(OutputBudget.keep(1001, nodes, 1000) == null, "oversized metadata has no fit");
        System.out.println(
                "Output budget keeps leading nodes and shrinks the largest screen first");
    }
}
