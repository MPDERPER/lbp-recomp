# Injected into SPIRV-Tools' project() via CMAKE_PROJECT_spirv-tools_INCLUDE (scripts/build_windows.sh).
# SPIRV-Tools links every target with "-static -static-libgcc -static-libstdc++" on non-MSVC Windows
# (its CMakeLists.txt, spirv_tools_default_target_options). zig refuses -static together with -shared,
# so the SPIRV-Tools-shared DLL (installed, never used by us) fails to link. Once the directory is
# configured, clear that one target's LINK_FLAGS; the static libraries we link keep theirs.
cmake_language(DEFER DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}" CALL
    set_target_properties SPIRV-Tools-shared PROPERTIES LINK_FLAGS "")
