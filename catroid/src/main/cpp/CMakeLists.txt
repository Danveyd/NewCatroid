cmake_minimum_required(VERSION 3.22.1)
project("catroid")

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

include_directories(onnx)
include_directories(include)

find_library(log-lib log)
find_library(android-lib android)
find_library(dl-lib dl)

add_library(catroid SHARED
        catroid_core.cpp
        pocketensor.cpp
        qemu_bridge.cpp
        mesh_lod_generator.cpp
)

target_link_libraries(catroid
        ${log-lib}
        ${android-lib}
        ${dl-lib}
        unwind
)

add_library(onnxruntime SHARED IMPORTED)
set_target_properties(onnxruntime PROPERTIES IMPORTED_LOCATION
        ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libonnxruntime.so)

add_library(catroid_onnx SHARED onnx_bridge.cpp)
target_link_options(catroid_onnx PRIVATE "-Wl,-rpath,\$ORIGIN")
target_link_libraries(catroid_onnx onnxruntime ${log-lib})

if(ANDROID_ABI STREQUAL "arm64-v8a")
    include_directories(src/main/cpp/include)

    add_library(libpython SHARED IMPORTED)
    set_target_properties(libpython PROPERTIES IMPORTED_LOCATION
            ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libpython3.12.so)

    add_library(catroid_python SHARED python_bridge.cpp)
    target_link_options(catroid_python PRIVATE "-Wl,-rpath,\$ORIGIN")
    target_link_libraries(catroid_python libpython ${log-lib})

    set(MNN_DIR ${CMAKE_SOURCE_DIR}/mnn)
    include_directories(${MNN_DIR}/include)

    add_library(MNN SHARED IMPORTED)
    set_target_properties(MNN PROPERTIES IMPORTED_LOCATION
            ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libMNN.so)

    add_library(MNN_Express SHARED IMPORTED)
    set_target_properties(MNN_Express PROPERTIES IMPORTED_LOCATION
            ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libMNN_Express.so)

    add_library(llm SHARED IMPORTED)
    set_target_properties(llm PROPERTIES IMPORTED_LOCATION
            ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libllm.so)

    add_library(catroid_mnn SHARED mnn_bridge.cpp)
    target_compile_definitions(catroid_mnn PRIVATE USE_MNN=1)
    target_link_options(catroid_mnn PRIVATE "-Wl,-rpath,\$ORIGIN")
    target_link_libraries(catroid_mnn MNN MNN_Express llm ${log-lib})
else()
    add_library(catroid_python SHARED python_bridge.cpp)
    target_link_libraries(catroid_python ${log-lib})

    add_library(catroid_mnn SHARED mnn_bridge.cpp)
    target_link_libraries(catroid_mnn ${log-lib})
endif()