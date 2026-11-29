cmake_minimum_required(VERSION 3.22.1)
project("hyperpods_hook" CXX C)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Android 15+ devices can use a 16 KiB memory page size. Align every LOAD
# segment accordingly so the module can be loaded on both 4 KiB and 16 KiB
# page-size devices.
set(PAGE_FLAGS "-Wl,-z,max-page-size=16384")

# ---------------------------------------------------------------------------
# L2CAP hook（HyperPods 原有）
# ---------------------------------------------------------------------------
add_library(${CMAKE_PROJECT_NAME} SHARED hyperpods.cpp)
target_link_options(${CMAKE_PROJECT_NAME} PRIVATE ${PAGE_FLAGS})
target_link_libraries(${CMAKE_PROJECT_NAME} android log)


# ---------------------------------------------------------------------------
# AAC-ELD 已迁到独立的 KSU 模块（aaceld_a2dp，Zygisk 注入蓝牙栈）。
# 这个 so 只保留 HyperPods 自己的 hook（hyperpods.cpp）。
# 两边都加载 libaaceld.so 会让 Zygisk 和 LSPosed 各自装一遍 AAC-ELD hook，
# 互相踩，日志是「installed N hooks, some failed」。
# ---------------------------------------------------------------------------
