#pragma once
#include "model.hpp"
#include "os/fs.hpp"
#include "zip_archive.hpp"
#include <map>

namespace voyemu {
// Read only recipe-selected firmware members. A ZIP is authenticated as a whole. A directory
// carries the original member names with independently pinned extents and decoded bytes.
class PinnedUpdateSource {
public:
    PinnedUpdateSource(const std::filesystem::path &path, std::string archive_sha,
                       const Json &unpacked_members = Json::object());

    bool unpacked() const {
        return directory_;
    }

    // Record the transport actually authenticated. For directory input the archive bytes are
    // absent.
    Json provenance() const;
    // ZIP inventory and extraction authenticate the archive through the existing cached reader.
    std::vector<ZipEntry> inventory() const;
    // Recheck identity after a verified read. A source can also be checked before reading.
    void unchanged() const;
    // Authenticate a ZIP when no inventory or extraction is needed, or the unread DIR members.
    void verify();

    void extract_members(const std::vector<ZipExtraction> &members,
                         const std::filesystem::path &output, std::uint64_t output_bytes,
                         std::uint64_t reserve_bytes, const std::function<bool()> &cancelled = {},
                         const std::function<void(std::uint64_t)> &advance = {});
    void extract_tree(const std::vector<ZipTreeEntry> &members, std::uint64_t reserve_bytes);

private:
    struct Member {
        std::filesystem::path path;
        os::EntryStamp stamp;
        std::string sha;
        bool verified = false;
    };

    using Write = std::function<void(std::uint64_t, const char *, std::size_t)>;
    void stream(Member &member, const Write &write = {},
                const std::function<bool()> &cancelled = {});

    std::filesystem::path path_;
    std::string archive_sha_;
    bool directory_;
    Json archive_epoch_;
    std::optional<std::uint64_t> volatile_lookup_volume_;
    std::map<std::filesystem::path, os::EntryStamp> directories_;
    std::map<std::string, Member> members_;
};
} // namespace voyemu
