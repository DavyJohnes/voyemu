#pragma once
#include "model.hpp"
#include <optional>
#include <string_view>

namespace voyemu::api {
struct AdmissionResult {
    bool admitted = false;
    std::string operation_id;
    std::string status;
    std::optional<Json> response;
    std::string request_sha256;
    std::string operation_record_sha256;
};
// Private durable action receipts. No lock survives a call to this store.
class AdmissionStore {
public:
    explicit AdmissionStore(std::filesystem::path directory, bool create = true);
    AdmissionResult begin(const std::string &scope, const std::string &request_id,
                          const Json &payload);
    std::optional<AdmissionResult> lookup(const std::string &scope, const std::string &request_id,
                                          std::string_view operation_id = {});
    void complete(const std::string &scope, const std::string &request_id,
                  const std::string &operation_id, const Json &response,
                  const std::string &operation_record_sha256 = {});

private:
    std::filesystem::path directory_;
};
} // namespace voyemu::api
