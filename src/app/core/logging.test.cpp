#include "logging.hpp"
#include "os/process.hpp"
#include "process.hpp"
#include <algorithm>
#include <cassert>
#include <chrono>
#include <exception>
#include <filesystem>
#include <fstream>
#include <future>
#include <iostream>
#include <regex>
#include <sstream>
#include <thread>
#include <type_traits>
#include <vector>

namespace {
using namespace voyemu;
using namespace voyemu::logging;
using namespace std::chrono_literals;

void await_file(const std::filesystem::path &path) {
    const auto deadline = std::chrono::steady_clock::now() + 5s;

    while (!std::filesystem::exists(path)) {
        if (std::chrono::steady_clock::now() >= deadline) {
            throw std::runtime_error("timed out waiting for " + path.string());
        }

        std::this_thread::sleep_for(10ms);
    }
}

int write_command_log(const std::string &writer) {
    const auto same_second = std::chrono::system_clock::time_point(1764230400s);

    human_console(true);

    if (open_file(std::filesystem::current_path(), "build", same_second).empty()) {
        throw std::runtime_error("failed to create the command log");
    }

    write(Level::info, "build", writer + " before");
    std::ofstream(writer + ".ready").close();
    await_file("release");
    write(Level::info, "build", writer + " after");

    return 0;
}

std::future<void> launch_log_writer(const std::filesystem::path &directory, const char *name) {
    ProcessSpec spec{.executable = os::executable_path(),
                     .arguments = {"--writer", name},
                     .directory = directory};

    return std::async(std::launch::async, [spec] {
        const auto result = execute(spec, 12000);

        if (result.exit_code != 0 || result.timed_out) {
            throw std::runtime_error("log writer failed: " + result.output);
        }
    });
}

void concurrent_writers(const std::filesystem::path &directory) {
    ensure_private_directory(directory);
    auto first = launch_log_writer(directory, "first");
    auto second = launch_log_writer(directory, "second");
    await_file(directory / "first.ready");
    await_file(directory / "second.ready");
    std::ofstream(directory / "release").close();
    first.get();
    second.get();

    std::vector<std::vector<std::string>> logs;

    for (const auto &entry : std::filesystem::directory_iterator(directory)) {
        if (entry.path().extension() == ".log") {
            std::ifstream lines(entry.path());
            std::vector<std::string> messages;

            for (std::string line; std::getline(lines, line);) {
                messages.push_back(Json::parse(line).at("message").get<std::string>());
            }

            logs.push_back(std::move(messages));
        }
    }

    std::sort(logs.begin(), logs.end());

    if (logs != std::vector<std::vector<std::string>>{{"first before", "first after"},
                                                      {"second before", "second after"}}) {
        throw std::runtime_error("same-second command writers did not keep distinct records");
    }
}

void rotation_preserves_live_writer(const std::filesystem::path &directory) {
    ensure_private_directory(directory);
    auto writer = launch_log_writer(directory, "active");
    await_file(directory / "active.ready");
    std::filesystem::path active;

    for (const auto &entry : std::filesystem::directory_iterator(directory)) {
        if (entry.path().extension() == ".log") {
            active = entry.path();
            break;
        }
    }

    assert(!active.empty());
    const auto later = std::filesystem::file_time_type::clock::now() + 1h;

    for (int i = 0; i < 22; ++i) {
        const auto closed = directory / ("completed-" + std::to_string(i) + ".log");
        std::ofstream(closed) << "{}\n";
        std::filesystem::last_write_time(closed, later + std::chrono::seconds(i));
    }

    const auto rotation = open_file(directory, "build");
    const bool active_kept = std::filesystem::exists(active);
    const bool old_pruned = !std::filesystem::exists(directory / "completed-0.log");
    std::ofstream(directory / "release").close();
    writer.get();

    if (rotation.empty() || !old_pruned) {
        throw std::runtime_error("rotation failed to prune the older completed logs");
    }

    if (!active_kept) {
        throw std::runtime_error("rotation removed the active command's published log path");
    }

    std::ifstream stream(active);
    std::vector<std::string> messages;

    for (std::string line; std::getline(stream, line);) {
        messages.push_back(Json::parse(line).at("message").get<std::string>());
    }

    stream.close();

    if (messages != std::vector<std::string>{"active before", "active after"}) {
        throw std::runtime_error("rotation lost records from an active command");
    }

    assert(!open_file(directory, "build").empty());
    std::size_t remaining = 0;

    for (const auto &entry : std::filesystem::directory_iterator(directory)) {
        remaining += entry.path().extension() == ".log";
    }

    assert(remaining == 20 && !std::filesystem::exists(active));
}
} // namespace

int main(int argc, char **argv) try {
    if (argc == 3 && std::string_view(argv[1]) == "--writer") {
        return write_command_log(argv[2]);
    }

    using namespace voyemu;
    using namespace voyemu::logging;
    auto info = record(Level::info, "supervisor", "session.started", {{"pid", 42}});
    assert(info.at("schemaVersion") == 1 && info.at("level") == "info" &&
           info.at("source").at("kind") == "host");
    assert(std::regex_match(info.at("timestamp").get<std::string>(),
                            std::regex(R"(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z)")));
    auto error = record(Level::error, "graphics", "rpc.failed"),
         debug = record(Level::debug, "graphics", "rpc.completed");
    assert(error.at("level") == "error" && debug.at("level") == "debug" &&
           error.at("sequence") == info.at("sequence").get<unsigned>() + 1);
    assert(Json::parse(record(Level::debug, "cluster", "text\nwith\"quotes").dump())
                   .at("message") == "text\nwith\"quotes");
    bool failed = false;
    try {
        record(Level::info, "", "invalid");
    } catch (...) {
        failed = true;
    }

    assert(failed);
    failed = false;
    try {
        record(Level::info, "module", "invalid", Json::array());
    } catch (...) {
        failed = true;
    }

    assert(failed);
    // An ordinary command shows no record on its console; --verbose shows them as text.
    std::ostringstream captured;
    auto *prior = std::cerr.rdbuf(captured.rdbuf());
    human_console(true);
    write(Level::info, "fetch", "hidden");
    write(Level::error, "fetch", "hidden");
    verbose(true);
    write(Level::info, "fetch", "inputs verified", {{"files", 2}});
    verbose(false);
    human_console(false);
    write(Level::info, "fixture", "retained JSON");
    std::cerr.rdbuf(prior);
    const auto split = captured.str().find('\n');
    assert(captured.str().substr(0, split) == "fetch: inputs verified; files=2");
    assert(Json::parse(captured.str().substr(split + 1)).at("message") == "retained JSON");
    // A live line is replaced in place, padded over its longer predecessor; a log line or empty
    // text ends it.
    std::ostringstream console;
    prior = std::cerr.rdbuf(console.rdbuf());
    human_console(true);
    verbose(true);
    console_line("12.0 MiB", true);
    console_line("9 MiB", true);
    console_line("Done", false);
    console_line("1 MiB", true);
    write(Level::info, "fetch", "inputs verified");
    console_line("2 MiB", true);
    console_line({}, false);
    console_line({}, false);
    verbose(false);
    human_console(false);
    std::cerr.rdbuf(prior);
    assert(console.str() == "12.0 MiB\r9 MiB   \rDone \n1 MiB\nfetch: inputs verified\n2 MiB\n");
    // Chinese ideographs take two terminal columns each, so a shorter live line covers them all.
    std::ostringstream wide;
    prior = std::cerr.rdbuf(wide.rdbuf());
    console_line("\u4e0b\u8f7d 12 MiB", true);
    console_line("9 MiB", true);
    console_line({}, false);
    std::cerr.rdbuf(prior);
    assert(terminal_columns("\u4e0b\u8f7d 12 MiB") == 11 &&
           wide.str() == "\u4e0b\u8f7d 12 MiB\r9 MiB      \n");
    // try_write() records like write() but drops an invalid record instead of throwing.
    using JsonTryWrite = void (*)(Level, std::string_view, std::string_view, Json) noexcept;
    using FieldTryWrite = void (*)(Level, std::string_view, std::string_view, std::string_view,
                                   const char *) noexcept;
    static_assert(std::is_nothrow_invocable_v<JsonTryWrite, Level, std::string_view,
                                              std::string_view, Json>);
    static_assert(std::is_nothrow_invocable_v<FieldTryWrite, Level, std::string_view,
                                              std::string_view, std::string_view, const char *>);
    [[maybe_unused]] const JsonTryWrite json_try_write = &try_write;
    [[maybe_unused]] const FieldTryWrite field_try_write = &try_write;
    std::ostringstream cleanup_records;
    prior = std::cerr.rdbuf(cleanup_records.rdbuf());
    try_write(Level::error, "", "invalid component");
    try_write(Level::error, "session", "terminal.stop_failed", "error", "stop failed");
    std::cerr.rdbuf(prior);
    const auto cleanup_record = Json::parse(cleanup_records.str());
    assert(cleanup_record.at("component") == "session" &&
           cleanup_record.at("fields").at("error") == "stop failed");
    // The log file of a command keeps every record as JSON Lines, debug included, while the
    // console shows none; the newest 20 log files stay.
    const auto directory = std::filesystem::canonical(std::filesystem::temp_directory_path()) /
                           ("voyemu-logging-" + random_token());
    struct Cleanup {
        std::filesystem::path path;

        ~Cleanup() {
            std::error_code ignored;

            std::filesystem::remove_all(path, ignored);
        }
    } cleanup{directory};
    concurrent_writers(directory / "concurrent");
    rotation_preserves_live_writer(directory / "rotation");
    const auto past = std::filesystem::file_time_type::clock::now() - std::chrono::hours(1);

    for (int i = 0; i < 25; ++i) {
        const auto old = directory / ("fetch-old-" + std::to_string(100 + i) + ".log");
        std::ofstream(old) << "{}\n";
        std::filesystem::last_write_time(old, past + std::chrono::seconds(i));
    }

    std::ofstream(directory / "notes.txt") << "kept\n";
    std::ostringstream quiet;
    prior = std::cerr.rdbuf(quiet.rdbuf());
    human_console(true);
    const auto file = open_file(directory, "build");
    write(Level::info, "qnx", "checkpoint.selected", {{"mode", "cold"}});
    write(Level::debug, "qnx", "guest.marker");
    write(Level::error, "build", "build output retained");
    human_console(false);
    std::cerr.rdbuf(prior);
    assert(quiet.str().empty());
    assert(file.parent_path() == directory &&
           std::regex_match(file.filename().string(), std::regex(R"(build-\d{8}-\d{6}\.log)")));
    std::ifstream lines(file);
    std::vector<Json> records;

    for (std::string line; std::getline(lines, line);) {
        records.push_back(Json::parse(line));
    }

    assert(records.size() == 3 && records[0].at("message") == "checkpoint.selected" &&
           records[0].at("fields").at("mode") == "cold" && records[1].at("level") == "debug" &&
           records[2].at("level") == "error");
    std::size_t logs = 0;

    for (const auto &entry : std::filesystem::directory_iterator(directory)) {
        if (entry.path().extension() == ".log") {
            ++logs;
            const auto name = entry.path().filename().string();
            // The new file and the 19 newest old ones stay: fetch-old-106 .. fetch-old-124.
            assert(entry.path() == file || name >= "fetch-old-106.log");
        }
    }

    assert(logs == 20 && std::filesystem::exists(directory / "notes.txt"));
    std::cout << "native canonical DEBUG/INFO/ERROR JSONL record guards passed\n";
} catch (const std::exception &error) {
    std::cerr << error.what() << '\n';

    return 1;
}
