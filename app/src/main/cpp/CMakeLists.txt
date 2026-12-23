cmake_minimum_required(VERSION 3.24)
project(noma LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
if(ANDROID)
    # Uma biblioteca por geração de processador; a melhor é escolhida quando o app abre.
    set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
    set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
    set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
    set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
endif()

# llama.cpp v1.2.0 (licença MIT)
include(FetchContent)
FetchContent_Declare(llama
    URL https://github.com/ggml-org/llama.cpp/archive/7b923e60af99239b876f33c192b736623ab573cf.tar.gz
    URL_HASH SHA256=f9de435f3b356d0be32198a3db551c100dcf2f6a4c85afb9c0f69a986a422fc0)
FetchContent_MakeAvailable(llama)

add_subdirectory(box)

if(ANDROID)
    add_library(noma SHARED engine.cpp jni.cpp)
    target_link_libraries(noma PRIVATE llama log)

    # PYTHON_DIR vem do Gradle (tarefa preparePython).
    add_library(python SHARED IMPORTED)
    set_target_properties(python PROPERTIES
        IMPORTED_LOCATION ${PYTHON_DIR}/jniLibs/${ANDROID_ABI}/libpython3.13.so
        INTERFACE_INCLUDE_DIRECTORIES ${PYTHON_DIR}/include/python3.13)
    add_library(nomabox SHARED box/box_jni.cpp box/py_runner.cpp)
    target_link_libraries(nomabox PRIVATE box_c python)
else()
    add_executable(engine_test engine.cpp ${CMAKE_CURRENT_SOURCE_DIR}/../../../../tools/engine_test.cpp)
    target_include_directories(engine_test PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_definitions(engine_test PRIVATE CHAT_KT="${CMAKE_CURRENT_SOURCE_DIR}/../kotlin/dev/lzlabs/noma/Chat.kt")
    target_link_libraries(engine_test PRIVATE llama)

    find_package(Python3 3.13 COMPONENTS Development.Embed)
    if(Python3_FOUND)
        add_executable(box_test ${CMAKE_CURRENT_SOURCE_DIR}/../../../../tools/box_test.cpp box/py_runner.cpp)
        target_link_libraries(box_test PRIVATE box_c Python3::Python)
    endif()
endif()
