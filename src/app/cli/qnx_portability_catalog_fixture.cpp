#include "model.hpp"
#include "os/process.hpp"
#include "process.hpp"
#include "qnx_host.hpp"
#include "toolchain_manifest.hpp"

namespace voyemu {
namespace {
Json fixture_catalog(const char *name) {
    return read_private_json(os::executable_path().parent_path() / name, 1 << 20);
}
} // namespace

const Json &qnx_host_catalog() {
    static const auto catalog = fixture_catalog("qnx-catalog.json");

    return catalog;
}

const Json &embedded_toolchain_manifest() {
    static const auto manifest = fixture_catalog("toolchain-catalog.json");

    return manifest;
}

const Json &native_ndk_archive() {
    throw VoyemuError("FIXTURE", "portability fixture does not install an NDK");
}

std::string native_runtime_file_pin(std::string_view, const std::string &) {
    throw VoyemuError("FIXTURE", "portability fixture does not start Android");
}

std::uint64_t native_runtime_file_bytes(std::string_view, const std::string &) {
    throw VoyemuError("FIXTURE", "portability fixture does not start Android");
}
} // namespace voyemu
