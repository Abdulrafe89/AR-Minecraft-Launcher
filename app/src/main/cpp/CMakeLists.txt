cmake_minimum_required(VERSION 3.22.1)
project(ar_runtime LANGUAGES CXX)

add_library(ar_runtime SHARED ar_runtime.cpp)
target_compile_features(ar_runtime PRIVATE cxx_std_17)
target_compile_options(ar_runtime PRIVATE -Wall -Wextra -Werror=return-type -fvisibility=hidden)
find_library(android-log log)
find_library(android-dl dl)
target_link_libraries(ar_runtime PRIVATE ${android-log} ${android-dl})
