cmake_minimum_required(VERSION 3.19)
# Reads the two string pins used by the Java asset selectors from the checkout root.
if(NOT ASSET MATCHES "^(androidJava|javaHelper)$" OR NOT FIELD MATCHES "^(sha256|url)$")
    message(FATAL_ERROR "Expected a Java asset and its sha256 or url field")
endif()
# Resolve the script path when a selector fixture links just this entry point.
file(REAL_PATH "${CMAKE_CURRENT_LIST_FILE}" reader)
get_filename_component(reader_dir "${reader}" DIRECTORY)
include("${reader_dir}/asset-pin-json.cmake")
print_asset_pin_string("${ASSET}" "${FIELD}")
