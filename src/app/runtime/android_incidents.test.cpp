#ifdef NDEBUG
#undef NDEBUG
#endif
#include "android_incidents.hpp"

#include <cassert>
#include <exception>
#include <iostream>
#include <string_view>

using voyemu::runtime::AndroidIncidents;
using voyemu::runtime::IncidentSource;

namespace {
constexpr auto first_boot = "d5a59b88-6a46-43f7-a381-a382d92d9f09";
constexpr auto second_boot = "9f53379a-0e2c-4f6e-94d8-6bd332814a49";

void word(std::string &out, unsigned n, unsigned width = 4) {
    while (width--) {
        out += static_cast<char>(n & 255);
        n >>= 8;
    }
}

std::string frame(unsigned buffer, unsigned pid, unsigned tid, std::string_view payload,
                  unsigned seconds = 1795766868) {
    std::string result;

    word(result, static_cast<unsigned>(payload.size()), 2);
    word(result, 28, 2);
    word(result, pid);
    word(result, tid);
    word(result, seconds);
    word(result, 196000000);
    word(result, buffer);
    word(result, 1000);
    result += payload;

    return result;
}

std::string text(std::string_view tag, std::string_view message, unsigned pid = 25007,
                 unsigned tid = 25007, unsigned seconds = 1795766868) {
    std::string payload(1, '\6');

    payload += tag;
    payload += '\0';
    payload += message;
    payload += '\0';

    return frame(4, pid, tid, payload, seconds);
}

std::string java_fatal() {
    return text("AndroidRuntime", "FATAL EXCEPTION: main\nProcess: com.test.app, PID: 25007\n"
                                  "java.lang.IllegalStateException: password=unknown-secret\n"
                                  "\tat com.test.app.Activity.crash(Activity.java:20)");
}

std::string activity_report(bool anr) {
    std::string fields;

    word(fields, anr ? 30008 : 30039);
    const auto integer = [&](unsigned value) {
        fields += '\0';
        word(fields, value);
    };
    const auto string = [&](std::string_view value) {
        fields += '\2';
        word(fields, static_cast<unsigned>(value.size()));
        fields += value;
    };
    fields += '\3';
    fields += anr ? '\5' : '\10';
    // Actual Android 9 am_crash writer emits PID, user despite the event-log-tags labels.
    // am_anr emits user, PID.
    integer(anr ? 0 : 25007);
    integer(anr ? 25007 : 0);
    string("com.test.app");
    integer(0);

    if (anr) {
        string("Input dispatching timed out (unbounded details)");
    } else {
        string("java.lang.IllegalStateException");
        string("password=unknown-secret");
        string("Activity.java");
        integer(20);
    }

    return frame(2, 1399, 1404, fields);
}

void fresh_only_and_updates() {
    AndroidIncidents monitor("test-session", "test-stream");

    monitor.observe_boot(first_boot, 7);
    const auto retained = java_fatal();
    assert(monitor.ingest(IncidentSource::text, retained.substr(0, 13), 100));
    assert(monitor.ingest(IncidentSource::text, retained.substr(13), 100));
    assert(monitor.ingest(IncidentSource::events, activity_report(false), 100));
    monitor.flush(500);
    assert(monitor.read({}, 16, 0).at("entries").empty());

    assert(monitor.ingest(IncidentSource::text, java_fatal(), 501));
    monitor.flush(800);
    const auto first = monitor.read({}, 16, 0);
    assert(first.at("entries").size() == 1);
    const auto one = first.at("entries").at(0).at("incident");
    assert(one.at("kind") == "java_fatal" && one.at("boot_id") == first_boot &&
           one.at("process").at("pid") == 25007 && one.at("stack").at("frames").size() == 1);
    assert(first.dump().find("unknown-secret") == std::string::npos);
    assert(first.dump().find("password") == std::string::npos);

    assert(monitor.ingest(IncidentSource::events, activity_report(false), 815));
    monitor.flush(850);
    const auto update = monitor.read(first.at("cursor"), 16, 0);
    const auto entry = update.at("entries").at(0);
    assert(entry.at("change") == "enriched");
    assert(entry.at("incident").at("id") == one.at("id") &&
           entry.at("incident").at("revision") == 2);
    assert(monitor.read(first.at("cursor"), 16, 0).at("entries") == update.at("entries"));

    assert(monitor.ingest(IncidentSource::text, java_fatal(), 900));
    assert(monitor.ingest(IncidentSource::events, activity_report(true), 910));
    monitor.flush(1500);
    const auto page = monitor.read(update.at("cursor"), 1, 0);
    assert(page.at("entries").at(0).at("incident").at("id") != one.at("id") &&
           page.at("has_more") == true);
    const auto anr = monitor.read(page.at("cursor"), 16, 0).at("entries").at(0).at("incident");
    assert(anr.at("kind") == "am_anr" && anr.at("process").at("pid") == 25007 &&
           anr.at("reason").at("summary") == "Input dispatching timed out");
}

void events_disconnect_preserves_text_assembly() {
    AndroidIncidents monitor("test-session", "test-stream");

    monitor.observe_boot(first_boot, 7);
    assert(monitor.ingest(IncidentSource::text, text("unrelated", "old"), 100));
    assert(monitor.ingest(IncidentSource::events, activity_report(false), 100));
    const auto baseline = monitor.read({}, 16, 0).at("cursor");

    assert(monitor.ingest(IncidentSource::text, java_fatal(), 200));
    monitor.lost(IncidentSource::events, "transport_lost");
    assert(monitor.ingest(IncidentSource::text,
                          text("AndroidRuntime", "at com.test.app.Activity.run(Activity.java:30)"),
                          210));
    const auto unavailable = monitor.read(baseline, 16, 0);
    assert(unavailable.at("sources").at("logcat_text").at("status") == "ready" &&
           unavailable.at("sources").at("logcat_events").at("status") == "unavailable");

    assert(monitor.ingest(IncidentSource::events, activity_report(false), 220));
    assert(monitor.ingest(IncidentSource::events, activity_report(false), 230));
    monitor.flush(700);
    const auto entries = monitor.read(baseline, 16, 0).at("entries");
    assert(entries.size() == 3);
    const auto &gap = entries.at(0);
    assert(gap.at("type") == "gap" && gap.at("reason") == "transport_lost" &&
           gap.at("sources") == nlohmann::json::array({"logcat_events"}));
    const auto &java = entries.at(1).at("incident");
    assert(java.at("kind") == "java_fatal" && java.at("stack").at("frames").size() == 2 &&
           java.at("evidence").size() == 1);
    const auto &report = entries.at(2).at("incident");
    assert(report.at("kind") == "am_crash" && report.at("correlation") == "unresolved" &&
           report.at("id") != java.at("id"));
}

enum class Retirement {
    replace_boot,
    lose_boot,
    close
};

void retirement_publishes_accepted_frames(Retirement retirement) {
    AndroidIncidents monitor("test-session", "test-stream");

    monitor.observe_boot(first_boot, 7);
    assert(monitor.ingest(IncidentSource::text, text("unrelated", "old"), 0));
    assert(monitor.ingest(IncidentSource::events, activity_report(false), 0));

    const auto baseline = monitor.read({}, 16, 0).at("cursor");
    const auto crash = java_fatal();
    assert(monitor.ingest(IncidentSource::text, crash, 100));
    assert(monitor.ingest(IncidentSource::events, activity_report(true), 110));
    assert(monitor.ingest(IncidentSource::text, crash.substr(0, crash.size() - 1), 120));
    assert(monitor.read(baseline, 16, 0).at("entries").empty());

    switch (retirement) {
    case Retirement::replace_boot:
        monitor.observe_boot(second_boot, 8);
        break;
    case Retirement::lose_boot:
        monitor.boot_unavailable("boot_unverified");
        break;
    case Retirement::close:
        monitor.close();
        break;
    }

    const bool closed = retirement == Retirement::close;
    const auto page = monitor.read(baseline, 16, 0);
    const auto &entries = page.at("entries");
    assert(entries.size() == (closed ? 2 : 3));
    assert(entries.at(0).at("incident").at("kind") == "java_fatal");
    assert(entries.at(1).at("incident").at("kind") == "am_anr");

    for (const auto &entry : {entries.at(0), entries.at(1)}) {
        assert(entry.at("change") == "opened");
        assert(entry.at("incident").at("boot_id") == first_boot);
        assert(entry.at("incident").at("android_generation") == "7");
    }

    if (!closed) {
        const auto &boundary = entries.at(2);
        assert(boundary.at("type") == "gap" && boundary.at("boot_before") == first_boot);
        assert(boundary.at("reason") ==
               (retirement == Retirement::replace_boot ? "boot_changed" : "boot_unverified"));
    }

    assert(monitor.read(page.at("cursor"), 16, 0).at("entries").empty());
}

void reconnect_discards_retained_frames_and_keeps_new_frames() {
    AndroidIncidents monitor("test-session", "test-stream");

    monitor.observe_boot(first_boot, 7);
    const auto crash = java_fatal();
    assert(monitor.ingest(IncidentSource::text, text("unrelated", "old"), 0));
    assert(monitor.ingest(IncidentSource::text, crash, 100));
    assert(monitor.ingest(IncidentSource::text, crash.substr(0, crash.size() - 1), 110));
    monitor.lost(IncidentSource::text, "transport_lost");

    const auto before = monitor.read({}, 16, 0);
    const auto &entries = before.at("entries");
    assert(entries.size() == 2);
    const auto &original = entries.at(0).at("incident");
    assert(original.at("kind") == "java_fatal" && original.at("boot_id") == first_boot);
    assert(entries.at(1).at("type") == "gap" && entries.at(1).at("reason") == "transport_lost");

    // A new stream can return the previous tail first. The following fatal is
    // live.
    assert(monitor.ingest(IncidentSource::text, crash.substr(0, 13), 120));
    assert(monitor.ingest(IncidentSource::text, crash.substr(13), 130));
    const auto fresh = text("AndroidRuntime", "FATAL EXCEPTION: main", 25008, 25008, 1795766870);
    assert(monitor.ingest(IncidentSource::text, fresh, 140));
    monitor.flush(500);
    const auto after = monitor.read(before.at("cursor"), 16, 0);
    const auto &reconnected = after.at("entries");
    assert(reconnected.size() == 1);
    const auto &incident = reconnected.at(0).at("incident");
    assert(incident.at("id") != original.at("id") && incident.at("boot_id") == first_boot);
    assert(incident.at("process").at("pid") == 25008);
    assert(monitor.read(after.at("cursor"), 16, 0).at("entries").empty());
}

void terminal_batch_keeps_complete_frames_before_gap(bool combined_preamble) {
    AndroidIncidents monitor("test-session", "test-stream");
    voyemu::runtime::IncidentLogcatStream stream;

    monitor.observe_boot(first_boot, 7);
    const auto preamble = std::string("VOYEMU_INCIDENT_BOOT ") + first_boot + "\n";
    const auto baseline = text("unrelated", "retained tail");
    std::string output;

    if (combined_preamble) {
        output = preamble + baseline;
    } else {
        assert(stream.consume(monitor, IncidentSource::text, first_boot, {preamble, {}, true}, 0,
                              false)
                       .empty());
        assert(stream.consume(monitor, IncidentSource::text, first_boot, {baseline, {}, true}, 1,
                              false)
                       .empty());
    }

    const auto cursor = monitor.read({}, 16, 0).at("cursor");
    const auto crash = java_fatal();
    output += crash + crash.substr(0, crash.size() - 1);
    const auto loss = stream.consume(monitor, IncidentSource::text, first_boot,
                                     {output, "stream_ended", true}, 100, false);
    assert(loss == "stream_ended");
    monitor.lost(IncidentSource::text, loss);

    const auto entries = monitor.read(cursor, 16, 0).at("entries");
    assert(entries.size() == 2);
    const auto &incident = entries.at(0).at("incident");
    assert(incident.at("kind") == "java_fatal" && incident.at("boot_id") == first_boot);
    assert(incident.at("stack").at("frames").size() == 1);
    assert(entries.at(1).at("type") == "gap" && entries.at(1).at("reason") == loss);
}

void retired_lease_and_old_boot_discard_terminal_output() {
    AndroidIncidents monitor("test-session", "test-stream");
    voyemu::runtime::IncidentLogcatStream stream;

    monitor.observe_boot(first_boot, 7);
    const auto preamble = std::string("VOYEMU_INCIDENT_BOOT ") + first_boot + "\n";
    const auto retained = preamble + java_fatal();
    assert(stream.consume(monitor, IncidentSource::text, first_boot, {retained, {}, true}, 0, false)
                   .empty());
    const auto cursor = monitor.read({}, 16, 0).at("cursor");
    const auto crash = java_fatal();
    const auto loss = stream.consume(monitor, IncidentSource::text, first_boot,
                                     {crash, "stream_ended", false}, 100, false);
    assert(loss == "transport_lost");
    monitor.lost(IncidentSource::text, loss);
    const auto lost = monitor.read(cursor, 16, 0);
    assert(lost.at("entries").size() == 1);
    assert(lost.at("entries").at(0).at("reason") == "transport_lost");

    monitor.observe_boot(second_boot, 8);
    const auto new_epoch = monitor.read(lost.at("cursor"), 16, 0);
    assert(new_epoch.at("entries").size() == 1);
    assert(new_epoch.at("entries").at(0).at("reason") == "boot_changed");

    voyemu::runtime::IncidentLogcatStream next_stream;
    const auto stale = next_stream.consume(monitor, IncidentSource::text, second_boot,
                                           {retained + crash, "stream_ended", true}, 200, false);
    assert(stale == "boot_proof_mismatch");
    monitor.lost(IncidentSource::text, stale);
    const auto rejected = monitor.read(new_epoch.at("cursor"), 16, 0);
    assert(rejected.at("entries").empty());
    assert(rejected.at("sources").at("logcat_text").at("reason") == stale);
}

void native_boundaries_and_retention() {
    AndroidIncidents monitor("test-session", "test-stream", 3);

    monitor.observe_boot(first_boot, 7);
    assert(monitor.ingest(IncidentSource::text, text("unrelated", "old"), 0));
    const auto previous = monitor.read({}, 16, 0).at("cursor");
    const auto signal = text("libc",
                             "Fatal signal 6 (SIGABRT), code -1 (SI_QUEUE) in tid 43 "
                             "(app), pid 42 (app)",
                             42, 43);
    const auto dump = text("DEBUG",
                           "pid: 42, tid: 43, name: app >>> com.test.native <<<\n"
                           "signal 6 (SIGABRT), code -1 (SI_QUEUE), fault addr --------\n"
                           "    #00 pc 0000000000005678  /system/lib64/libc.so (abort+24)",
                           88, 88);
    assert(monitor.ingest(IncidentSource::text, signal + dump, 500));
    monitor.flush(1000);
    const auto crash = monitor.read(previous, 16, 0);
    const auto native = crash.at("entries").at(0).at("incident");
    assert(native.at("kind") == "native_fatal" && native.at("process").at("pid") == 42 &&
           native.at("evidence").size() == 2 && native.at("stack").at("frames").size() == 1);

    monitor.lost(IncidentSource::text, "transport_lost");
    assert(monitor.ingest(IncidentSource::text, signal, 1010));
    monitor.flush(1200);
    monitor.observe_boot(second_boot, 8);
    assert(monitor.ingest(IncidentSource::text, java_fatal(), 1300));
    assert(monitor.ingest(IncidentSource::text, java_fatal(), 1310));
    monitor.flush(1600);
    const auto resumed = monitor.read(previous, 16, 0).at("entries");
    assert(resumed.at(0).at("type") == "gap" && resumed.at(0).at("reason") == "journal_evicted");
    const auto new_crash = resumed.back().at("incident");
    assert(new_crash.at("boot_id") == second_boot && new_crash.at("id") != native.at("id"));
}
} // namespace

int main() try {
    fresh_only_and_updates();
    events_disconnect_preserves_text_assembly();
    reconnect_discards_retained_frames_and_keeps_new_frames();
    retirement_publishes_accepted_frames(Retirement::replace_boot);
    retirement_publishes_accepted_frames(Retirement::lose_boot);
    retirement_publishes_accepted_frames(Retirement::close);
    terminal_batch_keeps_complete_frames_before_gap(false);
    terminal_batch_keeps_complete_frames_before_gap(true);
    retired_lease_and_old_boot_discard_terminal_output();
    native_boundaries_and_retention();
} catch (const std::exception &error) {
    std::cerr << error.what() << '\n';

    return 1;
}
