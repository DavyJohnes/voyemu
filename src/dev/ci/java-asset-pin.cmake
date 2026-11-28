cmake_minimum_required(VERSION 3.19)
# Reads the two string pins used by the Java asset selectors from the checkout root.
if(NOT ASSET MATCHES "^(androidJava|javaHelper)$" OR NOT FIELD MATCHES "^(sha256|url)$")
    message(FATAL_ERROR "Expected a Java asset and its sha256 or url field")
endif()
file(READ "src/app/toolchain.json" pins)

# The CMake JSON reader accepts comments, trailing commas and raw string controls.
# Mask quoted strings first so their punctuation cannot trigger this check.
string(ASCII 1 control_first)
string(ASCII 31 control_last)
set(quoted_string "\"([^\"\\\\${control_first}-${control_last}]|\\\\[^${control_first}-${control_last}])*\"")
string(REGEX REPLACE "${quoted_string}" "x" punctuation "${pins}")
if(punctuation MATCHES "\"|//|/\\*|,[ \t\r\n]*[]}]")
    message(FATAL_ERROR "Malformed JSON in src/app/toolchain.json")
endif()

# Counting array entries with and without a following value makes the reader
# consume one complete input document instead of ignoring trailing input.
string(JSON count ERROR_VARIABLE error LENGTH "[${pins}]")
if(NOT count EQUAL 1)
    message(FATAL_ERROR "Expected one JSON document in src/app/toolchain.json")
endif()
set(framed "[${pins},null]")
string(JSON count ERROR_VARIABLE error LENGTH "${framed}")
if(NOT count EQUAL 2)
    message(FATAL_ERROR "Unexpected trailing input in src/app/toolchain.json")
endif()
string(JSON type ERROR_VARIABLE error TYPE "${framed}" 0 "${ASSET}" "${FIELD}")
if(NOT type STREQUAL "STRING")
    message(FATAL_ERROR "Expected a JSON string at ${ASSET}.${FIELD} in src/app/toolchain.json")
endif()
string(JSON value GET "${framed}" 0 "${ASSET}" "${FIELD}")
execute_process(COMMAND "${CMAKE_COMMAND}" -E echo "${value}" COMMAND_ERROR_IS_FATAL ANY)
