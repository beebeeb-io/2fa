# Building Beebeeb 2FA for iPhone

The app builds for the simulator with Xcode 27.3. Version 1.0.0 passed one test on a simulator.

The account screens come from [apple-kit](https://github.com/beebeeb-io/apple-kit), a package of its own. The app calls it from one file, `ios/App/Account/AccountGate.swift`.

Version 1.2.1 in the App Store was built with that package just before it became public. `APPLE_KIT_REV` names its first public revision, which has a few repairs more. The app in the store gets them with its next version.

Until that next version, build the iPhone app from the revision below. `CORE_REV` on `main` is now the one of Android 1.4.0.

```bash
git checkout a88bf4b119f3938e2ef5c0ae1513ca2e19c8c576
```

## What you need

| Tool | Version | Check |
| --- | --- | --- |
| Mac with Xcode | 26.2 or later, with the iOS 26.2 platform | `xcodebuild -version` |
| Rust | through [rustup](https://rustup.rs); core picks its own version | `rustup --version` |
| XcodeGen | 2.48 or later, `brew install xcodegen` | `xcodegen --version` |

If `xcodebuild` says it needs Xcode: `sudo xcode-select -s /Applications/Xcode.app`.

## Where everything stands

```
some-folder/
  2fa/                 this repository
    CORE_REV           the revision of core, a hash of 40 characters
    APPLE_KIT_REV      the revision of the account package, a hash of 40 characters
    build/core/        core as a Swift package, made by scripts/build-apple.sh
    ios/project.yml    the description of the Xcode project
  apple-kit/           the account package, beside this repository
```

`ios/project.yml` looks for the account package at `../../apple-kit`, seen from `ios/`. The folder must have exactly that name and place, or be a link to it.

## Step by step

Run everything from the root of this repository, in this order and in one terminal. Each step ends with a check. Go on when it is right.

**1. The account package**

```bash
git clone https://github.com/beebeeb-io/apple-kit.git ../apple-kit
git -C ../apple-kit checkout "$(cat APPLE_KIT_REV)"
```

`APPLE_KIT_REV` names the revision that belongs to this app. `main` of that repository can be newer.

Check. This lists folders such as `Account` and `Start`. If it doesn't exist, run `git -C ../apple-kit fetch` and the second line again.

```bash
ls ../apple-kit/Sources/BeebeebAccountKit/App
```

**2. Core**

```bash
scripts/build-apple.sh
```

This fetches core at the revision in `CORE_REV` into `build/core-src`, builds it for iPhone and simulator with the functions for two-factor codes, and writes the Swift package `build/core`. It installs the Rust targets it needs by itself.

Check. The last line of the script is `done:` with the path of `build/core`. This shows `Info.plist`, `ios-arm64` (iPhone) and `ios-arm64_x86_64-simulator`:

```bash
ls build/core/BeebeebCore.xcframework
```

Run the script again whenever `CORE_REV` changes.

To use your own checkout of core instead, as it is:

```bash
BEEBEEB_CORE_SRC=../core scripts/build-apple.sh
```

That checkout needs the functions for two-factor codes too, so take the revision in `CORE_REV` or a later one.

**3. Tell the account package which core to use**

```bash
export BEEBEEB_CORE_PACKAGE="$PWD/build/core"
```

It has to be the whole path. The app and the account package must use the same core. Without this variable the account package leaves out all its account screens, and says nothing about it. A new terminal doesn't have it, so set it again there.

Check. This prints the path of a file that exists:

```bash
ls "$BEEBEEB_CORE_PACKAGE/Package.swift"
```

**4. The Xcode project**

```bash
(cd ios && xcodegen generate)
```

This writes `ios/BeebeebTwoFactor.xcodeproj`. It is not in the repository. Make it again after every change in `project.yml` and after adding or removing a file.

Check. This ends without an error, and lists the scheme `BeebeebTwoFactor`:

```bash
xcodebuild -project ios/BeebeebTwoFactor.xcodeproj -list
```

**5. Build**

Start with the simulator, see [below](#simulator). To work in Xcode, quit it first. An Xcode that is open, or opened from the Dock, doesn't know the variables of your terminal, so set this one for apps too:

```bash
launchctl setenv BEEBEEB_CORE_PACKAGE "$BEEBEEB_CORE_PACKAGE"
xed ios/BeebeebTwoFactor.xcodeproj
```

It stays set until you restart the Mac, or until `launchctl unsetenv BEEBEEB_CORE_PACKAGE`.

## The scheme and the variants

There is one scheme, `BeebeebTwoFactor`. It builds the app with its two extensions, AutoFill and Widget. It runs in Debug and archives in Release.

`TWOFA_VARIANT` picks which app you get:

| | `prod` (default) | `test` |
| --- | --- | --- |
| Name on the Home Screen | 2FA | 2FA Test |
| App | `io.beebeeb.twofa` | `io.beebeeb.twofa.test` |
| AutoFill | `io.beebeeb.twofa.autofill` | `io.beebeeb.twofa.test.autofill` |
| Widget | `io.beebeeb.twofa.widget` | `io.beebeeb.twofa.test.widget` |
| App group | `group.io.beebeeb.twofa` | `group.io.beebeeb.twofa.test` |
| Keychain group | `io.beebeeb.twofa.shared` | `io.beebeeb.twofa.test.shared` |

Both can be on one phone.

A Debug build and every build of `test` talk to a server at `http://localhost:3001`. Only a Release build of `prod` talks to `https://api.beebeeb.io`. Codes work without a server. Only signing in and sync need one. Another address goes on the command line and has to be `https`, also for a real iPhone: `BB_API_ORIGIN=https://api.example.com`.

## Simulator

```bash
xcodebuild -project ios/BeebeebTwoFactor.xcodeproj -scheme BeebeebTwoFactor \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath build/DerivedData build
```

Check: the last lines say `** BUILD SUCCEEDED **`. If not, see [When it does not compile](#when-it-does-not-compile).

Don't switch signing off for the simulator: the keychain and the app group need the entitlements. It needs no Apple account.

Start a simulator with iOS 26.2 or later (`open -a Simulator`), put the app on it and open it:

```bash
xcrun simctl install booted "build/DerivedData/Build/Products/Debug-iphonesimulator/Beebeeb 2FA.app"
xcrun simctl launch booted io.beebeeb.twofa
```

Check: the last command prints the id of the app and a number, and the app is on the screen.

The simulator has no camera. Use a picture, a setup key or an import to add a code.

## On an iPhone

Signing comes first, see [Signing](#signing). Connect the iPhone, turn on Developer Mode (Settings, Privacy & Security), pick the iPhone in Xcode and press Run. That is the Debug build of `prod`: it has the ids of the real app and takes its place on the phone.

To have the `test` variant beside it, with a server of your own, build it in the terminal. `xcrun devicectl list devices` gives the name of the iPhone.

```bash
xcodebuild -project ios/BeebeebTwoFactor.xcodeproj -scheme BeebeebTwoFactor \
  -configuration Debug -destination 'generic/platform=iOS' \
  -derivedDataPath build/DerivedData -allowProvisioningUpdates \
  TWOFA_VARIANT=test BB_API_ORIGIN=https://api.example.com build
xcrun devicectl device install app --device "<name of the iPhone>" \
  "build/DerivedData/Build/Products/Debug-iphoneos/Beebeeb 2FA.app"
```

Check: "2FA Test" is on the Home Screen and opens.

### Look at this first

These can only be seen on a real iPhone, or in a Release build.

1. **An `otpauth` link of the account page in this same app.** Sign in, open the account page, start turning on two-factor sign-in and tap "Open in authenticator app". This app is that authenticator. "Check and save" has to open over the account page. After "Save code" that page is still there and the code is on the clipboard: paste it. This needs a server. Do it once more with a link from Safari while the sign-in is open: the sign-in has to stay too.
2. **The setup key in a screenshot.** Open a code, "Show setup key", and take a screenshot. The QR code and the key are on the screen and not in the picture. The same for a screen recording.
3. **A code tapped above the keyboard with App lock on.** Turn on AutoFill and App lock, and pick the code from our list once on a site. The next time iOS offers it above the keyboard. Tap it: Face ID is asked, then the code is filled.
4. **"Show code" on the widget.** Put the widget on the Home Screen and tap "Show code". The app opens and asks who you are. Back on the Home Screen the widget shows the code for 30 seconds at most, then hides it. On a locked iPhone it never shows digits.
5. **`_statfs` in the Release executables.** Make the unsigned archive [below](#archive), then:

   ```bash
   APP="build/Beebeeb2FA-unsigned.xcarchive/Products/Applications/Beebeeb 2FA.app"
   for f in "$APP/Beebeeb 2FA" "$APP/PlugIns/AutoFill.appex/AutoFill" "$APP/PlugIns/Widget.appex/Widget"; do
     echo "$f"; nm -u "$f" | grep -E '_f?statfs'
   done
   ```

   The SQLite in core calls `statfs` and `fstatfs`. Apple refuses an upload that uses them without a reason, so all three `PrivacyInfo.xcprivacy` files name disk space with reason `E174.1`. Keep that in every file whose executable shows one of the two names.

## Archive

One script, three steps: `scripts/ios-release.sh archive|export|upload [--unsigned] [--variant prod|test]`. Everything it writes lands in `build/release/<variant>/` (the archive, the `.ipa`, the logs). It only builds, packages and uploads: it never installs or opens an app and never reads the codes.

**Core is pinned.** `CORE_REV` holds the full hash of 40 characters, so every build gets the same core. `archive` stops when `CORE_REV` is not such a hash. To move to a newer one, build it first. This prints the hash that was built, when `scripts/build-apple.sh` fetched core itself:

```bash
git -C build/core-src rev-parse HEAD
```

Put that in `CORE_REV`, run `scripts/build-apple.sh` again, and check that its line `core:` shows the same hash. The Android app reads the same `CORE_REV`. The account package is pinned in the same way by `APPLE_KIT_REV`; check it out before you build.

To see whether a Release build compiles, without signing:

```bash
scripts/ios-release.sh archive --unsigned --variant prod
```

Check: the last line starts with `archived prod` and ends with `unsigned`. This one can't be installed. A signed archive:

```bash
scripts/ios-release.sh archive --variant prod
```

The archive is `build/release/<variant>/Beebeeb2FA.xcarchive` (the build number is 140 + `git rev-list --count HEAD`; `MARKETING_VERSION` stays in `ios/project.yml`). The dSYMs stay inside it. Keep the archive of every build that ships: crash reports are symbolicated from it.

### Export

```bash
scripts/ios-release.sh export --variant prod
```

It writes the `.ipa` to `build/release/prod/export/` using `ios/ExportOptions-appstore.plist` (method `app-store-connect`, team `R8352WDJJR`, automatic signing). Archive and export sign with the account in Xcode's settings.

### Upload (prod only)

```bash
BB_IOS_UPLOAD_OK=1 ASC_KEY_ID=… ASC_ISSUER_ID=… ASC_KEY_PATH=/path/to/AuthKey.p8 \
  scripts/ios-release.sh upload --variant prod
```

It refuses with one line and exit 1 unless `BB_IOS_UPLOAD_OK=1` and all three `ASC_*` values are set. The test variant is never uploaded. Uploads the exported `.ipa` with `xcrun altool --upload-app` and prints only the build number and the result; the full output is in `build/release/prod/upload.log`. The key values are never printed; keep the `.p8` outside the repo.

App Store Connect takes each build number once. A new commit gives a new build number; to upload again, commit and archive again.

## Signing

Signing is automatic, with the team in `ios/project.yml`. Sign in to Xcode with an account in that team (Settings, Accounts). Each id needs these capabilities in the developer portal:

| Id | Capabilities |
| --- | --- |
| App | App Groups, Keychain Sharing, AutoFill Credential Provider, Associated Domains |
| AutoFill | App Groups, Keychain Sharing, AutoFill Credential Provider |
| Widget | App Groups, Keychain Sharing |

- **App group.** The locked file with the codes is in it. App, AutoFill and Widget read the same file.
- **Keychain group.** The key of that file is in the first group of each entitlements file. Keep that group first: a new key goes there by default.
- **`io.beebeeb.shared`.** The second keychain group of the app, for the sign-in it shares with other Beebeeb apps of the same team.
- **Associated domains.** `webcredentials:beebeeb.io` for passkeys, `applinks:beebeeb.io` and `applinks:app.beebeeb.io` (the web app) for the links in our emails and QR codes. They only work for the ids that beebeeb.io names. The `test` variant has none: for passkeys and links in a test, add the domain of your own server, with an `apple-app-site-association` that names your id.

With a team of your own you can't use these ids. Change them in both places, or the app can't find its own file:

1. In `ios/project.yml`: `DEVELOPMENT_TEAM`, `BB_APP_ID_…` and `BB_APP_GROUP_…`.
2. In the entitlements files in `ios/App`, `ios/AutoFill` and `ios/Widget`: the app group and the keychain groups. Remove the associated domains.

The files that end in `-Test` belong to the `test` variant.

## When it does not compile

Look in this order. The first error is often the cause of all the others.

1. **"No such module BeebeebCore", or a missing package.** `build/core` is missing or incomplete. Run `scripts/build-apple.sh` and read its last line. It must start with `done:`. If rustup says that the toolchain is not installed: `(cd build/core-src && rustup toolchain install)`.
2. **"No such module BeebeebAccountKit", or a package at `apple-kit` that can't be found.** The folder is not beside this repository, or has another name.
3. **Errors in `AccountGate.swift`.** "Cannot find 'BeebeebAccount' in scope" means that the account package was built without its account screens. First check `echo $BEEBEEB_CORE_PACKAGE` in the terminal that builds (for Xcode: `launchctl getenv BEEBEEB_CORE_PACKAGE`), and that `../apple-kit` is up to date. If both are right, the package gave the call another name. Repair it in `AccountGate.swift`. No other file uses the package.
4. **Two types with the same name that differ, or a module defined twice.** App and account package use different copies of core. Set `BEEBEEB_CORE_PACKAGE` as in step 3 and step 5, quit Xcode, remove `build/DerivedData` and start again.
5. **Names that start with `Otp`.** They come from core. Compare the call with `build/core/BeebeebCore.swift`: that file is right, the app has to follow it. Most calls are in `ios/App/AppModel.swift` and the files beside it that start with `AppModel+`, and in `ios/Shared/VaultBox.swift`.
6. **Errors only in AutoFill or Widget.** Both compile `ios/Shared` and `ios/App/Kit` too, and AutoFill also `AccountGate.swift`. A file in those folders may not use anything from the rest of `ios/App`, or anything an extension is not allowed to call.
7. **Errors about actors and threads.** The project uses the Swift 5 language mode. The vault does its work on a queue of its own, in `VaultBox.swift`, and the screens run on the main actor.
8. **It builds, but says the codes can't be opened.** Compare the app group and the keychain groups in the entitlements with the ids in `project.yml`.

To see only the errors, put `2>&1 | grep -E 'error:|BUILD|ARCHIVE'` after the command.

## Texts

Every text of the app and both extensions is in `ios/App/Localizable.xcstrings`. Xcode adds a new text there by itself when you build in Xcode; `xcodebuild` in a terminal does not.
