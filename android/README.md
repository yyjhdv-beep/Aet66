# Android APK

The app runs Aether behind an Android `VpnService` and forwards IPv4/IPv6 traffic
to its local SOCKS5 listener with HEV SOCKS5 Tunnel. Android 10 (API 29) or later
is required. The app itself is excluded from its VPN so Aether's upstream
connections do not loop back into the tunnel.

Release builds are produced for `arm64-v8a`, `armeabi-v7a`, and `x86_64`. To sign
them, configure these repository Actions secrets with one persistent release
keystore:

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Do not rotate or replace the keystore after publishing an APK; Android will not
accept a differently signed APK as an update. The private key must never be
committed to the repository.

The APK includes the Aet66 and HEV license texts under `assets/LICENSES`.
Generate the keystore locally, then add its base64 encoding and passwords as
the four Actions secrets above:

```sh
keytool -genkeypair -keystore aet66-release.keystore -alias aet66 \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 aet66-release.keystore
```

Add the secrets in the repository's Settings → Secrets and variables → Actions.

To build locally, use JDK 17, Gradle 8.9, Android SDK 35, and NDK r26d. For
example, from the repository root:

```sh
cd aether
cargo ndk -t arm64-v8a --platform 29 build --release
install -D -m 755 target/aarch64-linux-android/release/aether \
  ../android/app/src/main/jniLibs/arm64-v8a/libaether.so
cd ../android
NDK_HOME=/path/to/ndk ./build-hev.sh arm64-v8a
gradle assembleDebug
```
