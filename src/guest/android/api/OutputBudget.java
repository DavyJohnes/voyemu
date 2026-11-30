package com.voyemu.api;

/** Fits an observer response into its byte limit by dropping trailing nodes of its screens. */
final class OutputBudget {
    private OutputBudget() {}

    /**
     * How many leading nodes of each screen to keep so that the fixed bytes and the kept nodes,
     * each with one separator byte, fit the budget. Nodes leave the end of the screen with the most
     * node bytes first, so the screens shrink evenly; a node follows its ancestors, so every kept
     * node keeps them. Null when the fixed bytes alone exceed the budget.
     */
    static int[] keep(long fixed, int[][] nodeBytes, long budget) {
        int[] kept = new int[nodeBytes.length];
        long[] sums = new long[nodeBytes.length];
        long total = fixed;

        for (int i = 0; i < nodeBytes.length; ++i) {
            kept[i] = nodeBytes[i].length;

            for (int bytes : nodeBytes[i]) {
                sums[i] += bytes + 1L;
            }

            total += sums[i];
        }

        while (total > budget) {
            int largest = -1;

            for (int i = 0; i < nodeBytes.length; ++i) {
                if (kept[i] > 0 && (largest < 0 || sums[i] > sums[largest])) {
                    largest = i;
                }
            }

            if (largest < 0) {
                return null;
            }

            long dropped = nodeBytes[largest][--kept[largest]] + 1L;
            sums[largest] -= dropped;
            total -= dropped;
        }

        return kept;
    }
}
