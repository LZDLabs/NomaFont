# Área isolada: compilador C (TCC, LGPL 2.1, biblioteca separada) e Python 3.13 (compilação da Chaquopy, MIT/PSF).
FetchContent_Declare(tcc
    URL https://github.com/TinyCC/tinycc/archive/812efdd02eca37ff7602602550f1752f367ef38e.tar.gz
    URL_HASH SHA256=85bb1d5d3a1bb03cce6584c2ddb6cc20efeffddaa859ced8719c7506d8cf24ae
    SOURCE_SUBDIR nao-usa-cmake)
FetchContent_MakeAvailable(tcc)
enable_language(ASM)

add_library(nomatcc SHARED nomatcc.c)
target_include_directories(nomatcc BEFORE PRIVATE ${CMAKE_CURRENT_SOURCE_DIR} PUBLIC ${tcc_SOURCE_DIR})
target_compile_definitions(nomatcc PRIVATE ONE_SOURCE=1)
target_compile_options(nomatcc PRIVATE -w -fno-strict-aliasing)
target_link_libraries(nomatcc PRIVATE ${CMAKE_DL_LIBS} m)

# Funções de apoio do TCC, embutidas como texto e compiladas junto com cada programa.
if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64")
    file(READ ${tcc_SOURCE_DIR}/lib/lib-arm64.c support)
else()
    file(READ ${tcc_SOURCE_DIR}/lib/va_list.c support)
endif()
file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/tcc_support.inc "R\"NOMA(${support})NOMA\"")

add_library(box_c STATIC c_runner.cpp)
target_include_directories(box_c PUBLIC ${CMAKE_CURRENT_SOURCE_DIR} PRIVATE ${CMAKE_CURRENT_BINARY_DIR})
target_link_libraries(box_c PUBLIC nomatcc)
