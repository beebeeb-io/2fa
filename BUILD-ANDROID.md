# Building Beebeeb 2FA for Android

The app builds, debug and release, and has been run in an emulator.

The account screens come from a package of their own, [android-kit](https://github.com/beebeeb-io/android-kit). The app calls it from one file, `android/app/src/main/kotlin/io/beebeeb/twofa/account/AccountGate.kt`.

## What you need

| Tool | Version | Check |
| --- | --- | --- |
| JDK | 21 | `java -version` |
| Android SDK | platform 37.1, build tools 36.0.0 | `sdkmanager --list_installed` |
| Android NDK | 28.2.13676358 | `ls "$ANDROID_HOME/ndk"` |
| Rust | through [rustup](https://rustup.rs), 1.96.0 (core picks it itself) | `rustup --version` |
| cargo-ndk | a recent one | `cargo ndk --version` |
| perl and make | any | `perl -v`, `make -v` |
| On Linux: a C compiler, pkg-config and the headers of OpenSSL | any | `pkg-config --modversion openssl` |

Gradle comes with the wrapper in `android/` (Gradle 9.9.4). The Android Gradle plugin (9.5.3) and Kotlin (2.5.0) are fetched by it. All versions are in `android/gradle/libs.versions.toml`.

Core builds OpenSSL from source for Android, that is what perl and make are for.

Core also builds itself for your own computer, to write the Kotlin functions. On Linux that takes the OpenSSL of the system. On Debian and Ubuntu: `sudo apt install build-essential pkg-config libssl-dev`. On macOS the Xcode command line tools are enough.

The commands on this page are for Linux and macOS.

Set `ANDROID_HOME` to your SDK, then:

```bash
sdkmanager "platform-tools" "platforms;android-37.1" "build-tools;36.0.0" "ndk;28.2.13676358"
cargo install cargo-ndk
rustup toolchain install 1.96.0
rustup target add --toolchain 1.96.0 aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

The toolchain version is the one in `rust-toolchain.toml` of core. If core moves on, use the version named there.

## Where everything stands

```
some-folder/
  2fa/                 this repository
    CORE_REV           the revision of core
    ANDROID_KIT_REV    the revision of the account package
    build/core-src/    core, fetched and built by scripts/build-android-core.sh
    android/           the Gradle project
  android-kit/         the shared look and account screens, beside this repository
```

The kit is an included build: Gradle compiles it from source together with the app. `android/gradle.properties` names both folders, relative to `android/`:

```properties
beebeeb.core.dir=../build/core-src
beebeeb.kit.dir=../../android-kit
```

The kit needs core too. `settings.gradle.kts` hands it the same folder, so there is one copy of core.

## Step by step

Run everything from the root of this repository.

**1. The kit**

```bash
git clone https://github.com/beebeeb-io/android-kit.git ../android-kit
git -C ../android-kit checkout "$(cat ANDROID_KIT_REV)"
```

`ANDROID_KIT_REV` names the revision this repository builds with. It is newer than the one in version 1.2.0 on Google Play. `main` of that repository can be newer still.

**2. Core**

```bash
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
scripts/build-android-core.sh
```

This fetches core at the revision in `CORE_REV` and builds the native library (`jniLibs/`, for `arm64-v8a`, `armeabi-v7a` and `x86_64`) and the Kotlin functions (`bindings/kotlin/`) in `build/core-src`.

The script sets `BEEBEEB_OTP=1` for core: the functions for two-factor codes are only in the library with that switch.

To use your own checkout of core instead, give the same folder to Gradle with every command below:

```bash
BEEBEEB_CORE_SRC=../core scripts/build-android-core.sh
cd android && ./gradlew :app:assembleDebug -Pbeebeeb.core.dir="$(cd ../../core && pwd)"
```

Do this step again whenever `CORE_REV` changes. The build uses whatever revision `CORE_REV` names; a release needs the full hash there, not a branch.

**3. The app**

```bash
cd android
./gradlew :app:compileDebugKotlin
./gradlew :app:assembleDebug
```

The APK is `android/app/build/outputs/apk/debug/app-debug.apk`. With a phone or an emulator connected:

```bash
./gradlew :app:installDebug
```

Or open the folder `android/` in Android Studio, after step 2.

## The variants

| Build type | Name on the phone | App id | Server |
| --- | --- | --- | --- |
| `debug` | 2FA debug | `io.beebeeb.twofa.debug` | `http://10.0.2.2:3001` |
| `trial` | 2FA test | `io.beebeeb.twofa.test` | `http://10.0.2.2:3001` |
| `release` | Beebeeb 2FA | `io.beebeeb.twofa` | `https://api.beebeeb.io` |

Signing in is in the app: with the email and password, a passkey or another device. No page in the browser is needed for it. All three can be on one phone. Codes work without a server; only signing in and sync need one.

Only `release` talks to beebeeb.io. `10.0.2.2` is how an emulator reaches the computer it runs on. For another server of your own, give both addresses to Gradle:

```bash
./gradlew :app:assembleTrial -Pbeebeeb.test.api=https://api.example.com -Pbeebeeb.test.account=https://account.example.com
```

Such an address has to be `https`. Without it the server can only be `10.0.2.2` or `localhost`, and the account page only `localhost`; the app does not open that page now. A real phone on a cable needs `adb reverse tcp:3001 tcp:3001` and `-Pbeebeeb.test.api=http://localhost:3001`.

`trial` is the release build, shrunk the same way, beside the real app. It is always signed with the debug key, so it never shares a sign-in with the real apps.

## Release build and signing

```bash
cd android
./gradlew :app:lintDebug
./gradlew :app:assembleRelease
./gradlew :app:bundleRelease
```

`assembleRelease` makes an APK in `app/build/outputs/apk/release/`; `bundleRelease` makes the `.aab` for Google Play in `app/build/outputs/bundle/release/`. Without `android/keystore.properties` the release build is not signed and the APK can't be installed. To sign, put that file next to `settings.gradle.kts`:

```properties
storeFile=path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

`storeFile` is relative to `android/`. Neither this file nor the key belongs in git.

### Signing a build by hand

If the build above is unsigned, `scripts/android-release.sh` signs it with a key and a password file from the environment, and prints only the SHA-256 of the certificate:

```bash
ANDROID_KEYSTORE=path/to/your.jks ANDROID_KEY_ALIAS=your-alias \
ANDROID_KEYSTORE_PASS_FILE=path/to/pass.txt \
scripts/android-release.sh sign <unsigned .aab or .apk> <out>
```

An `.aab` is signed with `jarsigner`; an `.apk` with `zipalign` and `apksigner`. It verifies the result before it prints the fingerprint. The password file holds the password of the key, and is never passed on the command line.

## When it does not compile

Look in this order. The first error is often the cause of all the others.

1. **Gradle stops before it compiles, about an included build or a folder that does not exist.** `android-kit` is not beside this repository, or has another name.
2. **Unresolved `uniffi`, or names that start with `Otp`.** `build/core-src/bindings/kotlin` is missing or from another revision. Run step 2 and read its last line. It must start with "done".
3. **Errors in the kit about `sealForDevice` or `openDeviceSeal`.** Core is older than the kit. Use the revision in `CORE_REV` and run step 2 again.
4. **Errors in `AccountGate.kt`** (for example `BeebeebConfirm` or `signals`). The kit doesn't have that call yet, or gave it another name. Repair it there. No other file uses the account module.
5. **Other errors about `Otp` calls.** Compare the call with the generated `beebeeb_uniffi.kt` under `build/core-src/bindings/kotlin`: that file is right, the app has to follow it. Start with `AppModel.kt` and `vault/VaultBox.kt`.
6. **A library asks for a newer `compileSdk`.** The app and the kit both compile against 37.1. Raise `compileSdk` in `android/app/build.gradle.kts` and in the kit together.
7. **The NDK is not found, or a Rust target is missing.** Check `ANDROID_NDK_HOME`, and that the targets were added to the toolchain core uses.
8. **It builds, but stops at start with a missing native library.** `build/core-src/jniLibs` has no library for the processor of that phone or emulator.
9. **Core stops at `openssl-sys`.** On Linux: `pkg-config` or the headers of OpenSSL are missing, see "What you need".

To see only the Kotlin errors, put `2>&1 | grep -E '^e:|BUILD'` after the Gradle command.

## Texts

The texts of the app are in `android/app/src/main/res/values/`, in the `strings_*.xml` files.
