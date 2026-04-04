cmake_minimum_required(VERSION 3.16)
project(qyik_vulkan LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# --- Find dependencies ---
find_package(Vulkan REQUIRED)
find_package(glfw3 3.3 REQUIRED)
find_package(JNI REQUIRED)

# glm is header-only; try find_package, fall back to system include
find_package(glm QUIET)

# --- Gather sources ---
file(GLOB_RECURSE QYIK_SOURCES
    "${CMAKE_CURRENT_SOURCE_DIR}/src/main/cpp/*.cpp"
)

file(GLOB_RECURSE QYIK_HEADERS
    "${CMAKE_CURRENT_SOURCE_DIR}/src/main/cpp/*.h"
)

# --- Shared library target ---
add_library(qyik_vulkan SHARED ${QYIK_SOURCES} ${QYIK_HEADERS})

target_include_directories(qyik_vulkan PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/src/main/cpp"
    ${JNI_INCLUDE_DIRS}
    ${Vulkan_INCLUDE_DIRS}
)

target_link_libraries(qyik_vulkan PRIVATE
    Vulkan::Vulkan
    glfw
)

if(TARGET glm::glm)
    target_link_libraries(qyik_vulkan PRIVATE glm::glm)
endif()

# --- Platform-specific output name ---
if(WIN32)
    set_target_properties(qyik_vulkan PROPERTIES
        OUTPUT_NAME "qyik_vulkan"
        PREFIX ""
        SUFFIX ".dll"
    )
else()
    set_target_properties(qyik_vulkan PROPERTIES
        OUTPUT_NAME "qyik_vulkan"
        PREFIX "lib"
    )
endif()

# --- Debug validation layers ---
target_compile_definitions(qyik_vulkan PRIVATE
    $<$<CONFIG:Debug>:QYIK_VULKAN_VALIDATION=1>
    $<$<CONFIG:RelWithDebInfo>:QYIK_VULKAN_VALIDATION=1>
)

# --- Compiler warnings ---
if(MSVC)
    target_compile_options(qyik_vulkan PRIVATE /W4)
else()
    target_compile_options(qyik_vulkan PRIVATE -Wall -Wextra -Wpedantic)
endif()
