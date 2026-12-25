# Native layer of Anvo (SPEC 14.2): llama.cpp (git submodule, pinned) + a thin JNI library.
# CPU only, arm64-v8a only, -O3 in every build type. All native code lives under app/src/main/cpp.
cmake_minimum_required(VERSION 3.22.1)
project(anvo_native LANGUAGES C CXX)

set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/llama.cpp")
if(NOT EXISTS "${LLAMA_DIR}/CMakeLists.txt")
    message(FATAL_ERROR
        "third_party/llama.cpp is missing. Add the submodule at the pinned commit (see HANDOFF.md, phase 8) "
        "or run: git submodule update --init --recursive")
endif()

# -O3 even for the debug build type: unoptimised inference is unusably slow and would also mislead measurements.
set(CMAKE_C_FLAGS_DEBUG   "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)
# A non-debuggable build is configured as RelWithDebInfo, which would otherwise drop to -O2.
set(CMAKE_C_FLAGS_RELWITHDEBINFO   "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS_RELWITHDEBINFO "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_compile_options(-O3 -DNDEBUG)

# CPU instruction set baseline. dotprod (Armv8.2) is present on almost all phones since 2018 but NOT on
# Cortex-A53-class phones. NativeLlama refuses to load when /proc/cpuinfo lacks "asimddp", so an unsupported
# CPU gives a clear message instead of an illegal-instruction crash. Override with -DANVO_ARM_ARCH=armv8-a.
set(ANVO_ARM_ARCH "armv8.2-a+dotprod" CACHE STRING "-march value for the ggml CPU backend on arm64")

# llama.cpp as a static sub-project: only the libraries, no tools, tests, server or network code.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON   OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL        OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP          OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE          OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE          OFF CACHE BOOL "" FORCE)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_ARM_ARCH "${ANVO_ARM_ARCH}" CACHE STRING "" FORCE)
endif()
message(STATUS "Anvo: ABI=${ANDROID_ABI} arm arch=${ANVO_ARM_ARCH}")

add_subdirectory("${LLAMA_DIR}" llama_build)

# Phase 12: whisper.cpp (pinned submodule). It is added AFTER llama.cpp so that it reuses llama.cpp's "ggml"
# target instead of building its own copy (its CMakeLists skips ggml when the target already exists).
set(WHISPER_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp")
if(NOT EXISTS "${WHISPER_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "third_party/whisper.cpp is missing: git submodule update --init --recursive")
endif()
set(WHISPER_BUILD_TESTS    OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER   OFF CACHE BOOL "" FORCE)
add_subdirectory("${WHISPER_DIR}" whisper_build)

add_library(anvo_llama SHARED llama_jni.cpp whisper_jni.cpp)
target_include_directories(anvo_llama PRIVATE "${LLAMA_DIR}/include" "${LLAMA_DIR}/ggml/include" "${WHISPER_DIR}/include")
target_compile_features(anvo_llama PRIVATE cxx_std_17)
# llama_decode / llama_batch_get_one are marked deprecated in the pinned commit but still shipped.
target_compile_options(anvo_llama PRIVATE -O3 -fvisibility=hidden -ffunction-sections -fdata-sections -Wno-deprecated-declarations)
target_link_libraries(anvo_llama PRIVATE llama whisper log)
# 16 KB page alignment (Android 15+ devices), and drop unused code.
target_link_options(anvo_llama PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
