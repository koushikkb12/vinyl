#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
root=$PWD
build="$root/build/alac"
version=8.1.4
file=ffmpeg-$version.tar.xz
out="$root/app/src/main/jniLibs/arm64-v8a"
ndk=${ANDROID_NDK_HOME:-${ANDROID_HOME:-$HOME/Library/Android/sdk}/ndk/28.2.13676358}
case "$(uname -s)" in Darwin) host=darwin-x86_64;; Linux) host=linux-x86_64;; *) exit 1;; esac
tools="$ndk/toolchains/llvm/prebuilt/$host/bin"
cc="$tools/aarch64-linux-android29-clang"
mkdir -p "$build" "$out"
cd "$build"
test -f "$file" || curl --fail --location "https://ffmpeg.org/releases/$file" -o "$file"
echo "8155bdaf6640bfcec206d543a152832d1737a225eb64edf7d9e4f912f0f04bac  $file" | shasum -a 256 -c -
test -d "ffmpeg-$version" || tar xf "$file"
cd "ffmpeg-$version"
cp COPYING.LGPLv2.1 "$root/app/src/main/assets/licenses/ffmpeg-lgpl.txt"
./configure --target-os=android --arch=aarch64 --enable-cross-compile --enable-pic \
  --cc="$cc" --ar="$tools/llvm-ar" --nm="$tools/llvm-nm" --ranlib="$tools/llvm-ranlib" --strip="$tools/llvm-strip" \
  --disable-everything --disable-autodetect --disable-network --disable-programs --disable-debug --disable-doc \
  --disable-avformat --disable-avdevice --disable-avfilter --disable-swresample --disable-swscale \
  --enable-decoder=alac --enable-small --extra-cflags="-ffunction-sections -fdata-sections"
make -j6 libavcodec/libavcodec.a libavutil/libavutil.a
"$cc" -O2 -fPIC -shared -I. "$root/app/src/main/cpp/alac.c" libavcodec/libavcodec.a libavutil/libavutil.a \
  -Wl,--exclude-libs,ALL,--gc-sections,-z,max-page-size=16384,-z,defs -lm -o "$out/libvinyl_alac.so"
"$tools/llvm-strip" --strip-unneeded "$out/libvinyl_alac.so"
