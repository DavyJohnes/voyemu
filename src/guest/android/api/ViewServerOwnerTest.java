package com.voyemu.api;

public final class ViewServerOwnerTest {
    private static final String BOOT = "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0";

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        String record = ViewServerOwner.record(BOOT, 4321, 98765, 4939);

        check(ViewServerOwner.stale(record, BOOT, pid -> null), "an exited owner keeps the server");
        check(
                ViewServerOwner.stale(record, BOOT, pid -> pid == 4321 ? 11L : null),
                "a reused process ID keeps the server");
        check(
                !ViewServerOwner.stale(record, BOOT, pid -> pid == 4321 ? 98765L : null),
                "a running owner lost the server");
        check(
                !ViewServerOwner.stale(record, "other-boot", pid -> null),
                "a record of another boot released the server");
        check(!ViewServerOwner.stale(null, BOOT, pid -> null), "a foreign server was released");
        check(
                !ViewServerOwner.stale("garbage", BOOT, pid -> null),
                "a malformed record released the server");
        check(
                !ViewServerOwner.stale(BOOT + " 0 1 4939", BOOT, pid -> null),
                "process ID 0 released the server");
        check(
                !ViewServerOwner.stale(BOOT + " 99999999999 1 4939", BOOT, pid -> null),
                "an out-of-range process ID released the server");
        check(
                !ViewServerOwner.stale(BOOT + " 12 1 4939 extra", BOOT, pid -> null),
                "a record with extra fields released the server");
        String stat =
                "4321 (app_process (x)) S 1 4321 0 0 -1 4194560 100 0 0 0 1 2 0 0 20 0 9 0 98765"
                        + " 100000 200 18446744073709551615";
        check(Long.valueOf(98765).equals(ViewServerOwner.startTime(stat)), "start time field");
        check(ViewServerOwner.startTime("4321 (short) S 1 2") == null, "short stat accepted");
        check(ViewServerOwner.startTime(null) == null, "missing stat accepted");
        System.out.println("View server owner records passed");
    }
}
