function(read_asset_pin_document asset_pin_document output)
    file(READ "${asset_pin_document}" pins)

    # The CMake JSON reader accepts comments, trailing commas and raw string controls.
    # Mask quoted strings first so their punctuation cannot trigger this check.
    string(ASCII 1 control_first)
    string(ASCII 31 control_last)
    set(quoted_string "\"([^\"\\\\${control_first}-${control_last}]|\\\\[^${control_first}-${control_last}])*\"")
    string(REGEX REPLACE "${quoted_string}" "x" punctuation "${pins}")
    if(punctuation MATCHES "\"|//|/\\*|,[ \t\r\n]*[]}]")
        message(FATAL_ERROR "Malformed JSON in ${asset_pin_document}")
    endif()

    # Counting array entries with and without a following value makes the reader
    # consume one complete input document instead of ignoring trailing input.
    string(JSON count ERROR_VARIABLE error LENGTH "[${pins}]")
    if(NOT count EQUAL 1)
        message(FATAL_ERROR "Expected one JSON document in ${asset_pin_document}")
    endif()
    set(framed "[${pins},null]")
    string(JSON count ERROR_VARIABLE error LENGTH "${framed}")
    if(NOT count EQUAL 2)
        message(FATAL_ERROR "Unexpected trailing input in ${asset_pin_document}")
    endif()
    set("${output}" "${framed}" PARENT_SCOPE)
endfunction()

function(read_asset_pin_string output)
    string(JSON type ERROR_VARIABLE error TYPE "${framed}" 0 ${ARGN})
    if(NOT type STREQUAL "STRING")
        string(JOIN "." path ${ARGN})
        message(FATAL_ERROR "Expected a JSON string at ${path} in ${asset_pin_document}")
    endif()
    string(JSON value GET "${framed}" 0 ${ARGN})
    set("${output}" "${value}" PARENT_SCOPE)
endfunction()

function(print_asset_pin_string)
    set(asset_pin_document "src/app/toolchain.json")
    read_asset_pin_document("${asset_pin_document}" framed)
    read_asset_pin_string(value ${ARGN})
    execute_process(COMMAND "${CMAKE_COMMAND}" -E echo "${value}" COMMAND_ERROR_IS_FATAL ANY)
endfunction()
