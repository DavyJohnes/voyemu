#pragma once
#include "error.hpp"
#include <array>
#include <cstdint>
#include <string_view>

namespace voyemu {
// One element per hardware_adapter value of profile-qnx.json. Only the registry below binds an
// element to its adapter string and to the exact facts of the pinned OEM build it adapts; code
// takes the element as a parameter and reads those facts from the registry.
enum class QnxGuestAdapter {
    sa8155_qinggan09,
    sa8155_qinggan11_731,
    sa8155_passion_21480,
    sa8155_qinggan11_611
};

enum class QnxGuestPlatform {
    qinggan09,
    qinggan11,
    passion
};

struct QnxAdapterSpec {
    QnxGuestAdapter adapter;
    // hardware_adapter of profile-qnx.json and the key of qnxGuestModules in toolchain.json.
    std::string_view name;
    QnxGuestPlatform platform;
    // Pinned OEM host image: hyp_la.img, or mifs_hyp_la.img on Passion.
    std::string_view hyp_sha256;
    std::uint64_t hyp_bytes;
    // The facts below describe a qinggan11 OEM build and are zero or empty elsewhere.
    // Header word at 0x3024: end of the host LZO stream, counted from 0x3000.
    std::uint32_t host_stream_end;
    // Startup word at 0x32d9c that the build is checked against; 0 when it has no such check.
    std::uint32_t startup_fdt_size;
    // ImageFS bytes at the start of ifs2_la.img.
    std::uint32_t imagefs_extent;
    // OEM theme scene library and theme manager sizes in system_la.img.
    std::uint64_t theme_scene_bytes, theme_manager_bytes;
    // Bytes 201 and 257 of devb-ram, inside the p_paddr of its two PT_LOAD segments; {0, 0} when
    // the build does not check them.
    std::array<std::uint8_t, 2> ram_driver_paddr;
    // Fields of the qinggan11 catalogue that the guest projects; 0 for none.
    unsigned mcu_projected_fields;
    // Whether the OEM MCU engine reports settings back to the guest.
    bool mcu_settings_feedback;
    // Named MCU field layout in src/guest/qnx and the OEM parser and engine it was derived from.
    std::string_view mcu_layout_file, mcu_parser_sha256, mcu_engine_sha256;
    // Extra compile definition of the guest modules; empty for none.
    std::string_view guest_define;
    // Whether the launcher embeds mcu_layout_file (src/app/project_files.cmake), so that
    // preparation checks it against initial_native_state before the guest build and the MCU
    // delivery of a session reads it.
    bool mcu_layout_embedded;
    // Whether the guest sets the theme skin through the OEM setters and its theme receipt reports
    // the requested theme and skin getters.
    bool theme_receipt_skin;
};

extern const std::array<QnxAdapterSpec, 4> qnx_adapter_registry;

inline const QnxAdapterSpec &qnx_adapter(QnxGuestAdapter adapter) {
    for (const auto &spec : qnx_adapter_registry) {
        if (spec.adapter == adapter) {
            return spec;
        }
    }

    throw VoyemuError("QNX_GUEST_ADAPTER", "unknown guest adapter");
}

// The registry entry of a hardware_adapter string of profile-qnx.json.
inline const QnxAdapterSpec &qnx_adapter(std::string_view name) {
    for (const auto &spec : qnx_adapter_registry) {
        if (spec.name == name) {
            return spec;
        }
    }

    throw VoyemuError("QNX_GUEST_ADAPTER", "unknown guest adapter");
}
} // namespace voyemu
