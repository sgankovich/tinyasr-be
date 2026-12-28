# Native TinyASR bridge

`bridge/` contains the project-owned Rust C ABI and host-side tests. `tinyasr/` is fetched by `scripts/fetch-tinyasr.sh` from the official `dkaraush/tinyasr` repository at commit `39021c5372df3d311c9968583c60331e03ab097b`.

The bridge calls TinyASR's Rust `Models` and `Transcription` APIs directly. It does not contain or invoke another speech-recognition engine. C++ only adapts this C ABI to Android JNI.
