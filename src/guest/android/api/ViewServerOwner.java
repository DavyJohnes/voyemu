package com.voyemu.api;

/**
 * The record of the observer that started the window manager's view server: boot, process ID,
 * process start time and port. A running view server is released only when its record names an
 * owner of this boot that no longer runs; a server without a record belongs to someone else.
 */
final class ViewServerOwner {
    private ViewServerOwner() {}

    /** Reads the start time of a running process, or null when the process does not exist. */
    interface StartTimes {
        Long of(int pid);
    }

    static String record(String boot, int pid, long started, int port) {
        return boot + " " + pid + " " + started + " " + port + "\n";
    }

    /** Returns whether the record names an owner of this boot that has exited. */
    static boolean stale(String record, String boot, StartTimes processes) {
        if (record == null || boot == null) {
            return false;
        }

        String[] fields = record.trim().split(" ", -1);

        if (fields.length != 4
                || !fields[0].equals(boot)
                || !fields[1].matches("[1-9][0-9]{0,9}")
                || !fields[2].matches("[0-9]{1,19}")
                || !fields[3].matches("[1-9][0-9]{0,4}")) {
            return false;
        }

        long pid = Long.parseLong(fields[1]);

        if (pid > Integer.MAX_VALUE) {
            return false;
        }

        Long started = processes.of((int) pid);

        return started == null || started != Long.parseLong(fields[2]);
    }

    /** Field 22 of /proc/PID/stat, the start time in clock ticks after boot. */
    static Long startTime(String stat) {
        if (stat == null) {
            return null;
        }

        int end = stat.lastIndexOf(')');

        if (end < 0) {
            return null;
        }

        String[] fields = stat.substring(end + 1).trim().split(" +", -1);

        // Field 3 (state) is fields[0], so field 22 is fields[19].
        if (fields.length < 20 || !fields[19].matches("[0-9]{1,19}")) {
            return null;
        }

        return Long.parseLong(fields[19]);
    }
}
