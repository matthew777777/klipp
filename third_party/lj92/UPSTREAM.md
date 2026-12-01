# Lossless JPEG (LJ92) decoder

`tiny_dng_ljpeg92_v2.c/.h` as used by the Rawr 17U fork (utalpt/rawr, branch yuv-probe, commit b00fa2b),
whose RAW video (.rraw) stores each frame as LJ92 tiles. Originally from TinyDNG
(https://github.com/syoyo/tinydng, Syoyo Fujita and contributors), MIT - see LICENSE.

Klipp Lab uses only the decoder (`tdng_lj92_open` / `tdng_lj92_decode` / `tdng_lj92_close`), in
`app/src/main/cpp/rraw17u_jni.cpp`. The file is unchanged.
