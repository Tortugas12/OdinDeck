cmake_minimum_required(VERSION 3.22.1)
project(viture_beast_jni)

if(NOT DEFINED VITURE_SDK_DIR OR NOT EXISTS "${VITURE_SDK_DIR}/include/viture_glasses_provider.h")
    message(FATAL_ERROR "VITURE_SDK_DIR must point to extracted VITURE_XR_Glasses_SDK_for_Android")
endif()

set(VITURE_JNILIBS_DIR "${VITURE_SDK_DIR}/android/${ANDROID_ABI}")
set(VITURE_INCLUDE_DIR "${VITURE_SDK_DIR}/include")

add_library(glasses SHARED IMPORTED)
set_target_properties(glasses PROPERTIES
    IMPORTED_LOCATION "${VITURE_JNILIBS_DIR}/libglasses.so")

add_library(viture_beast_jni SHARED viture_beast_jni.cpp)
target_include_directories(viture_beast_jni PRIVATE "${VITURE_INCLUDE_DIR}")
target_compile_options(viture_beast_jni PRIVATE "-fstack-protector-strong")
target_link_options(viture_beast_jni PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,relro" "-Wl,-z,now")
target_link_libraries(viture_beast_jni glasses android log)
