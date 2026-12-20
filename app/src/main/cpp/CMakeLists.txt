cmake_minimum_required(VERSION 3.22.1)
project(lantern_aubio C)

# aubio 0.4.9 (GPL-3.0), vendored in aubio/: only what aubio_tempo_* needs, built with its own ooura FFT (no external libraries).
add_library(lantern_aubio SHARED
    lantern_aubio.c
    aubio/fvec.c aubio/cvec.c aubio/fmat.c aubio/lvec.c aubio/mathutils.c aubio/vecutils.c
    aubio/onset/peakpicker.c
    aubio/spectral/fft.c aubio/spectral/ooura_fft8g.c aubio/spectral/phasevoc.c aubio/spectral/specdesc.c aubio/spectral/statistics.c
    aubio/tempo/beattracking.c aubio/tempo/tempo.c
    aubio/temporal/filter.c aubio/temporal/biquad.c
    aubio/utils/hist.c aubio/utils/log.c aubio/utils/scale.c)
target_include_directories(lantern_aubio PRIVATE aubio)
target_compile_definitions(lantern_aubio PRIVATE
    HAVE_STDLIB_H HAVE_STDIO_H HAVE_MATH_H HAVE_STRING_H HAVE_LIMITS_H HAVE_STDARG_H HAVE_C99_VARARGS_MACROS HAVE_MEMCPY_HACKS)
target_compile_options(lantern_aubio PRIVATE -O2)
target_link_libraries(lantern_aubio m)
# 16 KB page alignment, required for Android 15+ devices with 16 KB pages
target_link_options(lantern_aubio PRIVATE -Wl,-z,max-page-size=16384)
