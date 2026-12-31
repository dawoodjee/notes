#!/bin/bash
# Rebuild the checked-in Android libraries. Requires cargo and both rust-std Android targets.
set -eu
cd "$(dirname "$0")/../.."
root=$PWD
rev=c2e03f26442ab2e4b9e14c3919a85eede2f86d84
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}
case "$(uname)" in Darwin) host=darwin-x86_64;; Linux) host=linux-x86_64;; esac
mkdir -p build/tinyasr
cd build/tinyasr
while read -r digest path; do
    mkdir -p "$(dirname "$path")"
    if [ ! -f "$path" ]; then
        curl -fsSL --retry 4 "https://raw.githubusercontent.com/dkaraush/tinyasr/$rev/$path" -o "$path"
    fi
done < "$root/tools/tinyasr/sources.sha256"
shasum -a 256 -c "$root/tools/tinyasr/sources.sha256"
# Export the current Silero decision once per 40 ms frame, independently of sentence boundaries.
mkdir -p ../notes-stream
cp -R src Cargo.toml ../notes-stream/
cd ../notes-stream
sed 's/^    v_on: bool,/    pub(crate) v_on: bool,/' ../tinyasr/src/session.rs > src/session.rs
cat >> src/ffi.rs <<'RUST'

#[unsafe(no_mangle)]
pub unsafe extern "C" fn notes_voiced(session: *const CSession) -> i32 {
    unsafe { (*session).s.v_on as i32 }
}
RUST
build() {
    cargo build --offline --release --features c-api --target "$1"
    out="$root/app/src/main/jniLibs/$2"
    mkdir -p "$out"
    "$ndk/toolchains/llvm/prebuilt/$host/bin/${3}24-clang" -I../tinyasr/include -O2 -shared -fPIC \
      "$root/tools/tinyasr/bridge.c" "target/$1/release/libtinyasr.a" -Wl,--exclude-libs,ALL \
      -Wl,-z,max-page-size=16384 -Wl,-z,defs -lm -ldl -llog -s -o "$out/libnotes_asr.so"
}
build aarch64-linux-android arm64-v8a aarch64-linux-android
export RUSTFLAGS="-C target-feature=+neon"
build armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi
