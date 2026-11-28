#pragma once
#include "check.hpp"
#include "model.hpp"
#include "zip_archive.hpp"
#include <limits>
#include <map>
#include <set>
#include <span>

namespace voyemu {
struct UpdateImageZipRecipe {
    std::map<std::string, ZipEntry> entries;
    std::set<std::string> selected;
    std::uint64_t required_bytes;
};

// Validate a recipe against the pinned ZIP inventory before staging any files. The callers
// select the image roles and keep their own diagnostics, extraction and publication contracts.
inline UpdateImageZipRecipe
update_image_zip_recipe(const Json &images, std::span<const std::string_view> roles,
                        const std::vector<ZipEntry> &inventory, std::uint64_t reserve,
                        std::string_view error_prefix, const char *error_message) {
    const auto need = [&](bool condition, const char *code) {
        if (!condition) {
            throw VoyemuError((std::string(error_prefix) + code).c_str(), error_message);
        }
    };
    UpdateImageZipRecipe recipe{{}, {}, reserve};

    // The ZIP reader already rejects duplicate archive member names.
    for (const auto &entry : inventory) {
        recipe.entries.emplace(entry.name, entry);
    }

    constexpr auto image_limit = 4ULL << 30;
    constexpr auto segment_limit = 512ULL << 20;

    for (const auto role : roles) {
        need(images.contains(role), "ROLE");
        const auto &definition = images.at(role);
        need(definition.at("file") == Json(role) &&
                     sha256_text(definition.at("sha256").get<std::string>()) &&
                     definition.at("bytes").is_number_unsigned(),
             "IMAGE_PIN");
        const auto bytes = definition.at("bytes").get<std::uint64_t>();
        need(bytes > 0 && bytes <= image_limit &&
                     recipe.required_bytes <= std::numeric_limits<std::uint64_t>::max() - bytes,
             "IMAGE_BOUNDS");
        recipe.required_bytes += bytes;
        const auto &update = definition.at("update");
        const auto kind = update.at("kind").get<std::string>();
        const auto &names = update.at("entries");
        need((kind == "raw" || kind == "zero-base-zstd" || kind == "zero-base-zstd-segments") &&
                     names.is_array() && !names.empty() && names.size() <= 64 &&
                     (kind != "raw" || names.size() == 1),
             "RECIPE");
        const auto patch = std::string(role.substr(0, role.size() - 4)) + ".patch";
        std::string directory;
        std::uint64_t packed = 0;
        unsigned index = 0;

        for (const auto &name : names) {
            need(name.is_string(), "ENTRY_NAME");
            const auto value = name.get<std::string>();
            const auto found = recipe.entries.find(value);
            need(found != recipe.entries.end() && !found->second.directory &&
                         recipe.selected.insert(value).second && found->second.bytes > 0 &&
                         found->second.bytes <= image_limit - packed,
                 "ENTRY_PIN");
            packed += found->second.bytes;
            const auto slash = value.rfind('/');
            const auto filename =
                    std::string_view(value).substr(slash == std::string::npos ? 0 : slash + 1);

            if (kind == "raw") {
                need(filename == role && packed == bytes, "RAW_ROLE");
            } else {
                const auto parent = slash == std::string::npos ? std::string{}
                                                               : value.substr(0, slash);

                if (index == 0) {
                    directory = parent;
                }

                need(parent == directory && filename == patch + std::to_string(index),
                     "FRAGMENT_ORDER");
            }

            ++index;
        }

        if (kind != "raw") {
            const auto prefix = (directory.empty() ? std::string{} : directory + "/") + patch;

            for (const auto &[name, entry] : recipe.entries) {
                if (!entry.directory && name.starts_with(prefix)) {
                    need(recipe.selected.contains(name), "UNDECLARED_FRAGMENT");
                }
            }
        }

        if (kind == "zero-base-zstd-segments") {
            const auto &sizes = update.at("segment_bytes");
            need(sizes.is_array() && sizes.size() == names.size(), "SEGMENT_COUNT");
            std::uint64_t total = 0;

            for (const auto &size : sizes) {
                need(size.is_number_unsigned(), "SEGMENT_SIZE");
                const auto value = size.get<std::uint64_t>();
                need(value > 0 && value <= segment_limit && value <= bytes - total, "SEGMENT_SIZE");
                total += value;
            }

            need(total == bytes, "SEGMENT_EXTENT");
        }

        need(recipe.required_bytes <= std::numeric_limits<std::uint64_t>::max() - packed,
             "SPACE_OVERFLOW");
        recipe.required_bytes += packed;
    }

    return recipe;
}
} // namespace voyemu
