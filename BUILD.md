# Build RosettaDrone from source

These instructions cover local debug builds. An assembled APK is not proof of DJI registration, phone compatibility, or safe operation.

## Prerequisites

- JDK 11, Android SDK Platform 33, NDK `22.0.7026061` (pinned by Gradle), and CMake. Android SDK CMake `3.10.2.4988404` is the tested version, not a project pin. Other CMake versions may work but have not been verified. A different NDK requires changing the Gradle pin and re-testing the native build. Set `JAVA_HOME` and `ANDROID_HOME` for your installation. Use the Gradle wrapper in the checkout.
- Git and Git LFS. Run the following in a shell from the root of this repo. The script fetches only the two pinned FFmpeg libraries, checks their SHA-256 digests, and installs them for the local build. The prebuilt JNI wrapper is not needed.

```sh
sh tools/fetch-upstream-ffmpeg.sh
```

## Build

Create a local `app/src/main/res/values/keys.xml` with the following content. An actual DJI SDK test requires your own registered DJI App Key for `sq.rogue.rosettadrone`. A placeholder is sufficient only to check compilation and packaging. This file is ignored by Git; do not share or commit your key.

```xml
<resources>
    <string name="dji_key" translatable="false">YOUR_DJI_APP_KEY</string>
</resources>
```

```sh
./gradlew :app:assembleDebug
```

The debug APK is written under `app/build/outputs/apk/debug/`. With upstream FFmpeg and a placeholder key, the debug build assembled both `arm64-v8a` and `armeabi-v7a` native wrappers. If the build succeeds but SDK registration or the preview fails, report it as a runtime issue, not a successful hardware test.

## Where the dependencies come from

The upstream RosettaDrone revision `805ca9e4525e3ae741877cf912883cd6e85e5478` tracks `libffmpeg.so` and `libdjivideojni.so` for both ARM ABIs using Git LFS. This build imports only the prebuilt FFmpeg libraries and compiles `libdjivideojni.so` from `app/src/main/cpp/dji_video_jni.c`. The DJI Mobile SDK is a separate Gradle dependency. Do not redistribute an APK or mirror the native libraries based on this guide alone; check the applicable [DJI SDK terms](https://developer.dji.com/policies/eula/) and [FFmpeg redistribution requirements](https://ffmpeg.org/legal.html).
