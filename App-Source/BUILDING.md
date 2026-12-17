# Building the Lunaris Dolby Android app

This source builds the standalone **Lunaris Dolby 4.3.1-stable** app
(`dolby.lunaris.pandeyji`, version code `40301`) for Poco F4 (`munch`) on
HyperOS 4 / Android 17.

The app targets Android 16/API 36 (`compileSdk 36`, `targetSdk 36`, `minSdk 33`)
and is built for installation on Android 17/API 37 with Android 17 compatibility
behavior. Bytecode targets Java 17.

## Toolchain

- JDK 17
- Android SDK platform 36
- Android build-tools 36.0.0
- Gradle wrapper 8.13
- Android Gradle Plugin 8.13.2
- Kotlin 2.2.10

## Debug build

```sh
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:assembleDebug --no-daemon --stacktrace --console=plain
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Debug builds are for testing only. They use the Android debug certificate and
cannot update a release-signed install.

## Release build

Signing material is **not included** in this repository. Supply your own release
keystore through environment variables:

```sh
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export JAVA_HOME=/path/to/jdk-17

export DOLBY_KEYSTORE=/private/path/to/release.jks
export DOLBY_KEYSTORE_PASSWORD='your-store-password'
export DOLBY_KEY_ALIAS='your-key-alias'
export DOLBY_KEY_PASSWORD='your-key-password'   # optional; defaults to store password

./gradlew :app:assembleRelease --no-daemon --stacktrace --console=plain
```

The release APK is written to:

```text
app/build/outputs/apk/release/app-release.apk
```

Never commit a keystore, `*.jks`, `*.keystore`, password, or signing environment
file. The release keystore must stay private and backed up separately from the
repository.

## Verified release

The published 4.3.1-stable APK was built from this source on 2026-12-15:

- Package: `dolby.lunaris.pandeyji`
- Version: `4.3.1-stable` (`40301`)
- APK size: `49,786,968` bytes
- SHA-256: `27346d2cb4cd1b6c40e8f546b35bc22f1ae5f923c1c97f005e238fed21e5a86b`
- Signer certificate SHA-256: `d0c750a8aebf29fb09daef24f709ee1995d472c865a90f857e83e845879d0ef1`
- APK Signature Scheme v2; `zipalign -c -v 4` passed

## HiddenApiBypass dependency

The app needs `org.lsposed.hiddenapibypass:hiddenapibypass:6.2` for the hidden
`AudioEffect` constructor and parameter APIs. The published 6.2 AAR declares
`minCompileSdk=37`, which would force this project to compile against API 37.
The library bytecode itself only uses APIs available long before API 36, so its
`classes.jar` is vendored at `app/libs/hiddenapibypass-6.2.jar` and referenced as
a local JAR. The Apache-2.0 license is included alongside it.

When updating this library, check for references to newer Android APIs before
replacing the vendored JAR.

## JDK 21 note

Some JDK 21 build containers print container/cgroup warnings to stderr. Android
Gradle Plugin 8.13.2 can pass those warning lines into the `jmod` arguments,
which breaks the build. Using JDK 17 for `JAVA_HOME` avoids this issue.
