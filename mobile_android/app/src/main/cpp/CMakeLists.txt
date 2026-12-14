cmake_minimum_required(VERSION 3.22)
project(sony_lut_core LANGUAGES C CXX)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

find_program(SCCACHE_PROGRAM sccache)
find_program(CCACHE_PROGRAM ccache)
if(SCCACHE_PROGRAM)
    set(CMAKE_C_COMPILER_LAUNCHER "${SCCACHE_PROGRAM}")
    set(CMAKE_CXX_COMPILER_LAUNCHER "${SCCACHE_PROGRAM}")
elseif(CCACHE_PROGRAM)
    set(CMAKE_C_COMPILER_LAUNCHER "${CCACHE_PROGRAM}")
    set(CMAKE_CXX_COMPILER_LAUNCHER "${CCACHE_PROGRAM}")
endif()
set(LIBRAW_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/LibRaw")
set(LIBRAW_SOURCES
    "${LIBRAW_ROOT}/src/libraw_c_api.cpp"
    "${LIBRAW_ROOT}/src/libraw_datastream.cpp"
    "${LIBRAW_ROOT}/src/decoders/canon_600.cpp"
    "${LIBRAW_ROOT}/src/decoders/crx.cpp"
    "${LIBRAW_ROOT}/src/decoders/decoders_dcraw.cpp"
    "${LIBRAW_ROOT}/src/decoders/decoders_libraw_dcrdefs.cpp"
    "${LIBRAW_ROOT}/src/decoders/decoders_libraw.cpp"
    "${LIBRAW_ROOT}/src/decoders/dng.cpp"
    "${LIBRAW_ROOT}/src/decoders/fp_dng.cpp"
    "${LIBRAW_ROOT}/src/decoders/fuji_compressed.cpp"
    "${LIBRAW_ROOT}/src/decoders/generic.cpp"
    "${LIBRAW_ROOT}/src/decoders/kodak_decoders.cpp"
    "${LIBRAW_ROOT}/src/decoders/load_mfbacks.cpp"
    "${LIBRAW_ROOT}/src/decoders/smal.cpp"
    "${LIBRAW_ROOT}/src/decoders/unpack_thumb.cpp"
    "${LIBRAW_ROOT}/src/decoders/unpack.cpp"
    "${LIBRAW_ROOT}/src/demosaic/aahd_demosaic.cpp"
    "${LIBRAW_ROOT}/src/demosaic/ahd_demosaic.cpp"
    "${LIBRAW_ROOT}/src/demosaic/dcb_demosaic.cpp"
    "${LIBRAW_ROOT}/src/demosaic/dht_demosaic.cpp"
    "${LIBRAW_ROOT}/src/demosaic/misc_demosaic.cpp"
    "${LIBRAW_ROOT}/src/demosaic/xtrans_demosaic.cpp"
    "${LIBRAW_ROOT}/src/integration/dngsdk_glue.cpp"
    "${LIBRAW_ROOT}/src/integration/rawspeed_glue.cpp"
    "${LIBRAW_ROOT}/src/metadata/adobepano.cpp"
    "${LIBRAW_ROOT}/src/metadata/canon.cpp"
    "${LIBRAW_ROOT}/src/metadata/ciff.cpp"
    "${LIBRAW_ROOT}/src/metadata/cr3_parser.cpp"
    "${LIBRAW_ROOT}/src/metadata/epson.cpp"
    "${LIBRAW_ROOT}/src/metadata/exif_gps.cpp"
    "${LIBRAW_ROOT}/src/metadata/fuji.cpp"
    "${LIBRAW_ROOT}/src/metadata/identify_tools.cpp"
    "${LIBRAW_ROOT}/src/metadata/identify.cpp"
    "${LIBRAW_ROOT}/src/metadata/kodak.cpp"
    "${LIBRAW_ROOT}/src/metadata/leica.cpp"
    "${LIBRAW_ROOT}/src/metadata/makernotes.cpp"
    "${LIBRAW_ROOT}/src/metadata/mediumformat.cpp"
    "${LIBRAW_ROOT}/src/metadata/minolta.cpp"
    "${LIBRAW_ROOT}/src/metadata/misc_parsers.cpp"
    "${LIBRAW_ROOT}/src/metadata/nikon.cpp"
    "${LIBRAW_ROOT}/src/metadata/normalize_model.cpp"
    "${LIBRAW_ROOT}/src/metadata/olympus.cpp"
    "${LIBRAW_ROOT}/src/metadata/hasselblad_model.cpp"
    "${LIBRAW_ROOT}/src/metadata/p1.cpp"
    "${LIBRAW_ROOT}/src/metadata/pentax.cpp"
    "${LIBRAW_ROOT}/src/metadata/samsung.cpp"
    "${LIBRAW_ROOT}/src/metadata/sony.cpp"
    "${LIBRAW_ROOT}/src/metadata/tiff.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/aspect_ratio.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/dcraw_process.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/mem_image.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/postprocessing_aux.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/postprocessing_utils_dcrdefs.cpp"
    "${LIBRAW_ROOT}/src/postprocessing/postprocessing_utils.cpp"
    "${LIBRAW_ROOT}/src/preprocessing/ext_preprocess.cpp"
    "${LIBRAW_ROOT}/src/preprocessing/raw2image.cpp"
    "${LIBRAW_ROOT}/src/preprocessing/subtract_black.cpp"
    "${LIBRAW_ROOT}/src/tables/cameralist.cpp"
    "${LIBRAW_ROOT}/src/tables/colorconst.cpp"
    "${LIBRAW_ROOT}/src/tables/colordata.cpp"
    "${LIBRAW_ROOT}/src/tables/wblists.cpp"
    "${LIBRAW_ROOT}/src/utils/curves.cpp"
    "${LIBRAW_ROOT}/src/utils/decoder_info.cpp"
    "${LIBRAW_ROOT}/src/utils/init_close_utils.cpp"
    "${LIBRAW_ROOT}/src/utils/open.cpp"
    "${LIBRAW_ROOT}/src/utils/phaseone_processing.cpp"
    "${LIBRAW_ROOT}/src/utils/read_utils.cpp"
    "${LIBRAW_ROOT}/src/utils/thumb_utils.cpp"
    "${LIBRAW_ROOT}/src/utils/utils_dcraw.cpp"
    "${LIBRAW_ROOT}/src/utils/utils_libraw.cpp"
    "${LIBRAW_ROOT}/src/write/apply_profile.cpp"
    "${LIBRAW_ROOT}/src/write/file_write.cpp"
    "${LIBRAW_ROOT}/src/write/tiff_writer.cpp"
    "${LIBRAW_ROOT}/src/x3f/x3f_parse_process.cpp"
    "${LIBRAW_ROOT}/src/x3f/x3f_utils_patched.cpp"
)
add_library(raw STATIC ${LIBRAW_SOURCES})
set_target_properties(raw PROPERTIES CXX_STANDARD 11)
target_include_directories(raw PUBLIC "${LIBRAW_ROOT}")
target_compile_definitions(raw PUBLIC LIBRAW_NODLL)
include(ExternalProject)
set(JPEG_BINARY "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
set(JPEG_SIMD OFF)
if(ANDROID AND ANDROID_ABI STREQUAL "arm64-v8a")
    set(JPEG_SIMD ON)
endif()
set(JPEG_ARGUMENTS -DENABLE_SHARED=OFF -DENABLE_STATIC=ON -DWITH_SIMD=${JPEG_SIMD} -DWITH_TURBOJPEG=OFF -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DCMAKE_BUILD_TYPE=Release)
if(ANDROID)
    list(APPEND JPEG_ARGUMENTS -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE} -DANDROID_ABI=${ANDROID_ABI} -DANDROID_PLATFORM=${ANDROID_PLATFORM})
endif()
if(WIN32)
    set(JPEG_LIBRARY "${JPEG_BINARY}/jpeg-static.lib")
else()
    set(JPEG_LIBRARY "${JPEG_BINARY}/libjpeg.a")
endif()
if(CMAKE_MAKE_PROGRAM)
    list(APPEND JPEG_ARGUMENTS -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM})
endif()
ExternalProject_Add(jpeg_build
    SOURCE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo"
    BINARY_DIR "${JPEG_BINARY}"
    CMAKE_GENERATOR "${CMAKE_GENERATOR}"
    CMAKE_ARGS ${JPEG_ARGUMENTS}
    BUILD_COMMAND ${CMAKE_COMMAND} --build <BINARY_DIR> --target jpeg-static --parallel
    INSTALL_COMMAND ""
    BUILD_BYPRODUCTS "${JPEG_LIBRARY}"
    UPDATE_DISCONNECTED TRUE
)
add_library(jpeg-static STATIC IMPORTED)
set_target_properties(jpeg-static PROPERTIES IMPORTED_LOCATION "${JPEG_LIBRARY}")
add_dependencies(jpeg-static jpeg_build)
add_library(sony_color STATIC color_core.cpp raw_decoder.cpp image_pipeline.cpp pipeline_cache.cpp guided_filter.cpp scene_masks.cpp baked_lut.cpp film_effects.cpp)
target_precompile_headers(sony_color PRIVATE <algorithm> <array> <cmath> <memory> <string> <vector>)
target_include_directories(sony_color PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
target_link_libraries(sony_color PUBLIC jpeg-static)
target_link_libraries(sony_color PUBLIC raw)
if(WIN32)
    target_compile_definitions(sony_color PRIVATE NOMINMAX)
endif()
if(ANDROID)
    # Keep the signed debug APK's image processing optimized, without fast-math.
    target_compile_options(raw PRIVATE -O2)
    target_compile_options(sony_color PRIVATE -O2)
    add_library(sony_lut SHARED jni_bridge.cpp)
    target_link_libraries(sony_lut PRIVATE sony_color jnigraphics)
else()
    enable_testing()
    add_executable(core_tests core_tests.cpp)
    target_include_directories(core_tests PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
    target_link_libraries(core_tests PRIVATE sony_color)
    add_test(NAME color_boundaries COMMAND core_tests)
    add_executable(cache_tests cache_tests.cpp)
    target_link_libraries(cache_tests PRIVATE sony_color)
    add_test(NAME cache_invalidation COMMAND cache_tests)
    add_executable(phase_b_tests phase_b_tests.cpp)
    target_link_libraries(phase_b_tests PRIVATE sony_color)
    add_test(NAME phase_b_color_pipeline COMMAND phase_b_tests)
    add_executable(mask_tests mask_tests.cpp)
    target_include_directories(mask_tests PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
    target_link_libraries(mask_tests PRIVATE sony_color)
    add_test(NAME scene_mask_engine COMMAND mask_tests)
    add_executable(phase_c_tests phase_c_tests.cpp)
    target_include_directories(phase_c_tests PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
    target_link_libraries(phase_c_tests PRIVATE sony_color)
    add_test(NAME phase_c_engine COMMAND phase_c_tests)
    add_executable(precision_tests precision_tests.cpp)
    target_link_libraries(precision_tests PRIVATE sony_color)
    add_test(NAME perceptual_precision COMMAND precision_tests)
    add_executable(phase_d_tests phase_d_tests.cpp)
    target_include_directories(phase_d_tests PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
    target_link_libraries(phase_d_tests PRIVATE sony_color)
    add_test(NAME phase_d_film_effects COMMAND phase_d_tests)
    add_executable(phase_d_probe phase_d_probe.cpp)
    target_include_directories(phase_d_probe PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/libjpeg-turbo" "${CMAKE_CURRENT_BINARY_DIR}/jpeg-build")
    target_link_libraries(phase_d_probe PRIVATE sony_color)
    add_executable(phase_c_probe phase_c_probe.cpp)
    target_link_libraries(phase_c_probe PRIVATE sony_color)
    add_executable(phase_b_probe phase_b_probe.cpp)
    target_link_libraries(phase_b_probe PRIVATE sony_color)
    add_executable(performance_probe performance_probe.cpp)
    target_link_libraries(performance_probe PRIVATE sony_color)
    add_executable(preview_probe preview_probe.cpp)
    target_link_libraries(preview_probe PRIVATE sony_color)
    add_executable(color_probe color_probe.cpp)
    target_link_libraries(color_probe PRIVATE sony_color)
    add_executable(image_probe image_probe.cpp)
    target_link_libraries(image_probe PRIVATE sony_color)
    add_executable(raw_probe raw_probe.cpp)
    target_link_libraries(raw_probe PRIVATE sony_color)
endif()
