#include "pinned_update_source.hpp"
#include "check.hpp"
#include "disk_space.hpp"
#include "interruption.hpp"
#include "ordinary_path.hpp"
#include "os/digest.hpp"
#include "process.hpp"
#include "progress.hpp"
#include "quickboot.hpp"
#include <algorithm>
#include <array>

namespace voyemu {
namespace {
constexpr Check path_required{"FETCH_PATH"}, pin_required{"FETCH_PIN"}, stable{"FETCH_CHANGED"},
        read_required{"FETCH_FILE"};

void ordinary(const std::filesystem::path &path) {
    ordinary_path(path, path_required, PathForm::Normalized, "absolute normalized source required",
                  "linked update source rejected", PathLinks::Reparse);
}

std::filesystem::path relative_member(const std::string &name) {
    path_required(!name.empty() && name.size() <= 1024 && name.front() != '/' &&
                          name.back() != '/' && name.find("//") == std::string::npos,
                  "relative update member name required");

    for (const unsigned char byte : name) {
        path_required(byte > 32 && byte < 127 &&
                              std::string_view(R"(\:*?<>|")").find(byte) == std::string_view::npos,
                      "portable update member name required");
    }

    const std::filesystem::path path(name);
    path_required(!path.has_root_path() && path.lexically_normal() == path,
                  "normalized update member name required");

    for (const auto &part : path) {
        path_required(part != "." && part != ".." && !part.string().ends_with('.'),
                      "update member path component rejected");
    }

    return path;
}

os::EntryStamp entry(const std::filesystem::path &path, bool directory) {
    ordinary(path);
    const auto stamp = os::entry_stamp(path, directory);

    if (!stamp) {
        throw VoyemuError(path_required.code,
                          "ordinary single-link update source entry required: " + path.string());
    }

    return *stamp;
}

void exact_name(const std::filesystem::path &path) {
    for (const auto &item : std::filesystem::directory_iterator(path.parent_path())) {
        if (item.path().filename().native() == path.filename().native()) {
            return;
        }
    }

    throw VoyemuError(path_required.code, "exact update member path required");
}
} // namespace

PinnedUpdateSource::PinnedUpdateSource(const std::filesystem::path &path, std::string archive_sha,
                                       const Json &unpacked_members)
    : path_(path), archive_sha_(std::move(archive_sha)),
      directory_(std::filesystem::is_directory(path)) {
    ordinary(path_);

    if (!sha256_text(archive_sha_)) {
        throw VoyemuError("ZIP_PIN", "lowercase SHA256 required");
    }

    if (!directory_) {
        archive_epoch_ = cache_file_identity(path_);

        return;
    }

    pin_required(unpacked_members.is_object() && !unpacked_members.empty() &&
                         unpacked_members.size() <= 1024,
                 "exact member pins required for a directory source; supply the original ZIP");
    const auto root_identity = entry(path_, true);
    volatile_lookup_volume_ = os::volume_with_volatile_lookup_indices(path_);

    if (volatile_lookup_volume_) {
        stable(root_identity.object.volume == *volatile_lookup_volume_,
               "unpacked update volume changed");
    }

    directories_.emplace(path_, root_identity);

    for (auto it = unpacked_members.begin(); it != unpacked_members.end(); ++it) {
        const auto member = path_ / relative_member(it.key());
        const auto &pin = it.value();
        const auto sha = pin.at("sha256").get<std::string>();
        const auto bytes = pin.at("bytes").get<std::uint64_t>();
        pin_required(pin.at("bytes").is_number_unsigned() && bytes > 0 && bytes <= (16ULL << 30) &&
                             sha256_text(sha),
                     "exact update member SHA256 and size required");

        for (auto parent = member.parent_path(); !directories_.contains(parent);
             parent = parent.parent_path()) {
            const auto stamp = entry(parent, true);
            exact_name(parent);
            directories_.emplace(parent, stamp);
        }

        const auto stamp = entry(member, false);
        exact_name(member);
        pin_required(stamp.bytes == bytes, "unpacked update member size differs: " + it.key());
        members_.emplace(it.key(), Member{member, stamp, sha});
    }

    unchanged();
}

Json PinnedUpdateSource::provenance() const {
    if (!unpacked()) {
        return {{"archive_sha256", archive_sha_}};
    }

    Json pins = Json::object();

    for (const auto &[name, member] : members_) {
        pins[name] = {{"bytes", member.stamp.bytes}, {"sha256", member.sha}};
    }

    return {{"source_container", "unpacked-zip"},
            {"member_pins_sha256", sha256_bytes(pins.dump())}};
}

std::vector<ZipEntry> PinnedUpdateSource::inventory() const {
    if (!unpacked()) {
        unchanged();

        return pinned_zip_inventory(path_, archive_sha_);
    }

    std::vector<ZipEntry> result;

    for (const auto &[name, member] : members_) {
        result.push_back({name, member.stamp.bytes, false});
    }

    return result;
}

void PinnedUpdateSource::unchanged() const {
    if (!unpacked()) {
        stable(cache_file_identity(path_) == archive_epoch_, "owner ZIP changed during import");

        return;
    }

    for (const auto &[directory, stamp] : directories_) {
        stable(stamp.same_lookup(entry(directory, true), volatile_lookup_volume_),
               "unpacked update directory changed");
    }

    for (const auto &[name, member] : members_) {
        stable(member.stamp.same_lookup(entry(member.path, false), volatile_lookup_volume_),
               "unpacked update member changed");
    }
}

void PinnedUpdateSource::verify() {
    if (!unpacked()) {
        unchanged();

        if (pinned_file_sha256(path_) != archive_sha_) {
            throw VoyemuError("ZIP_PIN", "archive SHA256 mismatch");
        }

        unchanged();

        return;
    }

    std::uint64_t unread = 0;

    for (const auto &[name, member] : members_) {
        if (!member.verified) {
            unread += member.stamp.bytes;
        }
    }

    if (unread) {
        progress::block();
        progress::Meter meter("fetch_directory_check", {});
        meter.length(unread);

        for (auto &[name, member] : members_) {
            if (!member.verified) {
                stream(member, [&](std::uint64_t, const char *, std::size_t size) {
                    meter.advance(size);
                });
            }
        }

        meter.finish();
    }

    unchanged();
}

void PinnedUpdateSource::stream(Member &member, const Write &write,
                                const std::function<bool()> &cancelled) {
    stable(member.stamp.same_lookup(entry(member.path, false), volatile_lookup_volume_),
           "unpacked update member changed");
    const os::PositionalFile input(member.path, os::PositionalFile::Parents::NoLinks);
    const auto opened = input.stamp();
    stable(opened.has_value() && member.stamp.same_lookup(*opened, volatile_lookup_volume_),
           "opened update member differs from its path");
    os::Sha256 hash;
    std::array<char, 65536> buffer{};

    for (std::uint64_t offset = 0; offset < member.stamp.bytes;) {
        interruption::check();
        read_required(!cancelled || !cancelled(), "unpacked update import cancelled");
        const auto count = static_cast<std::size_t>(
                std::min<std::uint64_t>(buffer.size(), member.stamp.bytes - offset));
        read_required(input.read(offset, buffer.data(), count),
                      "unpacked update block unavailable");
        hash.update(buffer.data(), count);

        if (write) {
            write(offset, buffer.data(), count);
        }

        offset += count;
    }

    pin_required(os::hex_digest(hash.finish()) == member.sha,
                 "unpacked update member SHA256 differs: " + member.path.string());
    stable(input.stamp() == opened &&
                   member.stamp.same_lookup(entry(member.path, false), volatile_lookup_volume_),
           "unpacked update member changed while reading");
    member.verified = true;
}

void PinnedUpdateSource::extract_members(const std::vector<ZipExtraction> &members,
                                         const std::filesystem::path &output,
                                         std::uint64_t output_bytes, std::uint64_t reserve,
                                         const std::function<bool()> &cancelled,
                                         const std::function<void(std::uint64_t)> &advance) {
    if (!unpacked()) {
        unchanged();
        extract_pinned_zip_members(path_, archive_sha_, members, output, output_bytes, reserve,
                                   cancelled, advance);

        return;
    }

    std::uint64_t end = 0;

    for (const auto &item : members) {
        const auto member = members_.find(item.name);
        pin_required(member != members_.end() && member->second.stamp.bytes == item.bytes &&
                             item.offset >= end && item.offset <= output_bytes &&
                             item.bytes <= output_bytes - item.offset,
                     "pinned update member or output extent differs");
        end = item.offset + item.bytes;
    }

    require_disk_space("FETCH_DISK_SPACE", output.parent_path(), output_bytes, reserve);
    read_required(os::create_sparse_file(output, output_bytes) == os::SparseFile::created,
                  "cannot create staged update image");
    os::PositionalFile target(output, true);

    for (const auto &item : members) {
        stream(
                members_.at(item.name),
                [&](std::uint64_t offset, const char *data, std::size_t size) {
                    read_required(std::all_of(data, data + size,
                                              [](char c) {
                                                  return c == 0;
                                              }) ||
                                          target.write(item.offset + offset, data, size),
                                  "cannot write staged update image");

                    if (advance) {
                        advance(size);
                    }
                },
                cancelled);
    }

    read_required(target.sync(), "cannot flush staged update image");
    require_disk_space("FETCH_DISK_SPACE", output.parent_path(), 0, reserve);
    unchanged();
}

void PinnedUpdateSource::extract_tree(const std::vector<ZipTreeEntry> &members,
                                      std::uint64_t reserve) {
    if (!unpacked()) {
        unchanged();
        extract_pinned_zip_tree(path_, archive_sha_, members, reserve);

        return;
    }

    for (const auto &item : members) {
        const auto member = members_.find(item.name);
        pin_required(member != members_.end() && member->second.stamp.bytes == item.bytes,
                     "pinned update member or output extent differs");
        require_disk_space("FETCH_DISK_SPACE", item.output.parent_path(), item.bytes, reserve);
        os::ExclusiveFile output(item.output, false, os::ExclusiveFile::Owner::current_user);
        read_required(output.open(), "cannot create staged update member");
        stream(member->second, [&](std::uint64_t offset, const char *data, std::size_t size) {
            read_required(output.write(data, size), "cannot write staged update member");

            if ((offset + size) % (64ULL << 20) == 0) {
                require_disk_space("FETCH_DISK_SPACE", item.output.parent_path(), 0, reserve);
            }
        });
        read_required(output.sync() && output.close(), "cannot flush staged update member");
    }

    unchanged();
}
} // namespace voyemu
