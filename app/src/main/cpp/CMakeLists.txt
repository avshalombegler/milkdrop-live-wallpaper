cmake_minimum_required(VERSION 3.22.1)
project(mdwallpaper CXX)

# Provided by the projectm-android AAR through Prefab.
find_package(projectm-android REQUIRED CONFIG)

add_library(mdwallpaper SHARED projectm_jni.cpp)

target_link_libraries(mdwallpaper
    projectm-android::projectM-4
    projectm-android::projectM-4-playlist
    GLESv3
    log)
