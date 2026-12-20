if(NOT TARGET cxx::cxx)
add_library(cxx::cxx STATIC IMPORTED)
set_target_properties(cxx::cxx PROPERTIES
    IMPORTED_LOCATION "/home/justinlee/data2/dev/lsp-ksu-ui/.gradle-home/caches/9.9.3/transforms/69ba525816d736757b55da48bf49e08d/transformed/libcxx-30.0.16248370/prefab/modules/cxx/libs/android.armeabi-v7a/libcxx.a"
    INTERFACE_INCLUDE_DIRECTORIES "/home/justinlee/data2/dev/lsp-ksu-ui/.gradle-home/caches/9.9.3/transforms/69ba525816d736757b55da48bf49e08d/transformed/libcxx-30.0.16248370/prefab/modules/cxx/include"
                        INTERFACE_LINK_LIBRARIES "#") #\
set_property(TARGET cxx::cxx PROPERTY INTERFACE_LINK_LIBRARIES "") #\
get_target_property(_cxx_aar_headers cxx::cxx INTERFACE_INCLUDE_DIRECTORIES) #\
include("${_cxx_aar_headers}/prefab/cmake-config.cmake") #\
set_target_properties(cxx::cxx PROPERTIES _CXX_AAR_MODULE_HOOK "1"
                    )
                    endif()

