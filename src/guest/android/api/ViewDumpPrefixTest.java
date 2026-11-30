package com.voyemu.api;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** A window dump cut at any point keeps exactly its leading complete nodes. */
public final class ViewDumpPrefixTest {
    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) throws Exception {
        String dump =
                new String(
                        Files.readAllBytes(
                                Paths.get(
                                        args[0],
                                        "src/prepare/test/fixtures/view-dump/"
                                                + "launcher3-secondary-display.txt")),
                        StandardCharsets.UTF_8);
        List<ViewDump.Node> full = ViewDump.parse(dump);
        int[] lineEnds = new int[full.size()];
        int line = 0;

        for (int i = 0; i < dump.length() && line < lineEnds.length; ++i) {
            if (dump.charAt(i) == '\n') {
                lineEnds[line++] = i + 1;
            }
        }

        for (int end = 0; end <= dump.length(); end += 97) {
            List<ViewDump.Node> prefix = ViewDump.prefix(dump.substring(0, end));
            int expected = 0;

            while (expected < lineEnds.length && lineEnds[expected] <= end) {
                ++expected;
            }

            require(prefix.size() == expected, "complete lines only at " + end);

            for (int i = 0; i < prefix.size(); ++i) {
                require(
                        prefix.get(i).identity.equals(full.get(i).identity)
                                && prefix.get(i).properties.equals(full.get(i).properties)
                                && java.util.Objects.equals(
                                        prefix.get(i).parent, full.get(i).parent),
                        "same leading node at " + end);
            }
        }

        require(ViewDump.prefix(dump).size() == full.size(), "a whole dump keeps every node");
        System.out.println("Cut view dumps keep their leading complete nodes");
    }
}
