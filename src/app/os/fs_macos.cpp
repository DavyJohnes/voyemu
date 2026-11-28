#include "fs.hpp"
#include <fcntl.h>
#include <stdio.h>
#include <string_view>
#include <sys/clonefile.h>
#include <sys/mount.h>

namespace voyemu::os {
bool rename_exclusive(const std::filesystem::path &from, const std::filesystem::path &to) {
    return ::renamex_np(from.c_str(), to.c_str(), RENAME_EXCL) == 0;
}

bool cloning_volume(const std::filesystem::path &path) {
    struct statfs storage{};

    return !::statfs(path.c_str(), &storage) && std::string_view(storage.f_fstypename) == "apfs";
}

std::optional<std::uint64_t>
volume_with_volatile_lookup_indices(const std::filesystem::path &path) {
    struct statfs storage{};

    if (::statfs(path.c_str(), &storage) || !(storage.f_flags & MNT_RDONLY) ||
        (storage.f_flags & MNT_LOCAL) || std::string_view(storage.f_fstypename) != "macfuse") {
        return std::nullopt;
    }

    return static_cast<std::uint64_t>(static_cast<dev_t>(storage.f_fsid.val[0]));
}

bool clone_file(const std::filesystem::path &from, const std::filesystem::path &to) {
    return ::clonefile(from.c_str(), to.c_str(), CLONE_NOFOLLOW_ANY) == 0;
}

bool exchange_paths(const std::filesystem::path &first, const std::filesystem::path &second) {
    return ::renamex_np(first.c_str(), second.c_str(), RENAME_SWAP) == 0;
}
} // namespace voyemu::os
