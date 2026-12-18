#!/bin/sh
set -eu
cd "$(dirname "$0")"
umask 077
mkdir -p .signing
export VINYL_STORE="$PWD/.signing/vinyl.p12"
if [ ! -f "$VINYL_STORE" ]; then
    openssl rand -hex 32 > .signing/password
    "$JAVA_HOME/bin/keytool" -genkeypair -storetype PKCS12 -keystore "$VINYL_STORE" -alias vinyl -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Vinyl Personal" -storepass:file .signing/password
fi
export VINYL_PASSWORD="$(cat .signing/password)"
./gradlew --console=plain assembleRelease
"$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk
