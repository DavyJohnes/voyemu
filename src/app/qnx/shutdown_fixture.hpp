#pragma once
#include "model.hpp"
// Synthetic owned process used by the adjacent monitor and Session lifecycle tests; no VM. The
// POSIX fixture serves Unix sockets (shutdown_fixture_posix.cpp), the Windows fixture loopback TCP
// (shutdown_fixture_windows.cpp).

namespace voyemu::shutdown_fixture {
inline std::string greeting(std::string_view scenario = {}) {
    Json version{{"major", 11}, {"minor", 1}, {"micro", 2}};

    if (scenario == "selected-version") {
        version = {{"major", 12}, {"minor", 3}, {"micro", 4}};
    } else if (scenario == "version") {
        version["micro"] = 3;
    } else if (scenario == "fractional-version") {
        version["micro"] = 2.0;
    }

    return Json{{"QMP", {{"version", {{"qemu", version}}}}}}.dump() + "\n";
}

// Runs the fixture mode of argv; the exit code of the fixture process.
int run(int argc, char **argv);
} // namespace voyemu::shutdown_fixture
