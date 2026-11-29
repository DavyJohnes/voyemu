#pragma once

#include <string>
#include <string_view>
#include <vector>

namespace voyemu {
inline std::vector<std::string> android_multidisplay_wake_command() {
    return {"am",
            "broadcast",
            "--receiver-foreground",
            "--user",
            "0",
            "-a",
            "com.android.emulator.multidisplay.START",
            "-n",
            "com.android.emulator.multidisplay/.MultiDisplayServiceReceiver"};
}

inline bool android_multidisplay_wake_acknowledged(std::string_view output) {
    unsigned acknowledgements = 0;

    while (!output.empty()) {
        const auto end = output.find('\n');
        const auto row = output.substr(0, end);
        output = end == std::string_view::npos ? std::string_view{} : output.substr(end + 1);
        constexpr std::string_view whitespace = " \t\r";
        const auto first = row.find_first_not_of(whitespace);

        if (first != std::string_view::npos &&
            row.substr(first, row.find_last_not_of(whitespace) - first + 1) ==
                    "Broadcast completed: result=0") {
            ++acknowledgements;
        }
    }

    return acknowledgements == 1;
}
} // namespace voyemu
