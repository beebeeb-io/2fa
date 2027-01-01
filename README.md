<p align="center">
  <a href="https://beebeeb.io"><img src="https://beebeeb.io/assets/beebeeb-icon.png" alt="beebeeb" width="72" height="72" /></a>
</p>
<h1 align="center">beebeeb 2FA</h1>
<p align="center">Your codes for two-factor sign-in, on iPhone and Android. Encrypted on your phone.</p>
<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0-555.svg" alt="License" /></a> &nbsp;
  <a href="SECURITY.md"><img src="https://img.shields.io/badge/security-policy-555.svg" alt="Security" /></a>
</p>
<p align="center"><a href="https://beebeeb.io">Website</a> &nbsp;·&nbsp; <a href="SECURITY.md">Report a vulnerability</a></p>
<p align="center"><sub>End-to-end encrypted, built in Europe. Operated by Initlabs B.V.</sub></p>

---

> **The app is in the [App Store](https://apps.apple.com/app/id6851478813) for iPhone and on
> [Google Play](https://play.google.com/store/apps/details?id=io.beebeeb.twofa) for Android.** There has been no outside
> security audit. Keep the backup codes that each service gives you, or save an encrypted backup file, so that a lost phone
> does not lock you out.
>
> The iPhone app can be built from this repository and [apple-kit](https://github.com/beebeeb-io/apple-kit), the shared account screens: see
> [BUILD-APPLE.md](BUILD-APPLE.md). You can read all of the Android app here, but not build it yet: its shared package `android-kit` is not public yet.

## What it does

- Makes the codes of two-factor sign-in: time-based (TOTP) and counter-based (HOTP).
- Works without an account. Making codes needs no network.
- Adds a code by scanning a QR code, reading one from a picture, or typing the setup key.
- Imports from Google Authenticator, Aegis, 2FAS, Ente Auth, Raivo and plain `otpauth` links.
- Saves an encrypted backup file, locked with a password you choose.
- Keeps deleted codes in the Trash for 30 days.
- Can sync between phones through a Beebeeb account, end-to-end encrypted. Sync is off until you turn it on, and it
  comes with a Beebeeb plan.
- Shows the one-time codes you keep in Beebeeb Pass, to see and copy.
- iPhone: AutoFill for one-time codes, and a widget. Android: a quick settings tile.

## How your codes are kept safe

**On the phone.** All codes are in one encrypted file (XChaCha20-Poly1305). Its key is random and is held by the Keychain
on iPhone, and wrapped by a key in the Keystore on Android. On Android the app is left out of the phone's backups. On
iPhone the encrypted file is part of the phone's backup, and the key stays on that one device.

**On screen and clipboard.** A copied code leaves the clipboard after 30 seconds. On Android the app blocks screenshots;
on iPhone it covers itself in the app switcher.

**In a backup file.** The codes and groups are encrypted with a key made from your password (Argon2id). Without the
password the file cannot be opened, by you or by anyone else.

**With sync on.** Every code and every group is encrypted on your phone before it is sent, with a key that comes from your
account's keys. The server stores one record for each. Of a record it sees an id, a revision, a size and a time. It does
not see the service, the account name, the setup key or the codes. Like any server, it also knows which account is
talking to it, and when. The data is stored in Europe.

**Codes from Pass.** While you are signed in and the switch "Codes from Pass" is on, the app also reads your Beebeeb Pass, with
sync on or off. The items arrive encrypted and are opened on your phone. The app keeps only those with a one-time code, and of
those only the name, the user name and the key of the code: no password, note or web address. An item without a user name
keeps its email address instead. They are in the same encrypted file as your other codes, so they work without internet. You change them in Pass; here you see and copy them. They are not
in sync, the backup file, AutoFill, the widget or the quick settings tile. Sign out or turn the switch off, and they are removed from
this app. They stay in Pass. Not shown are a second code in an extra field, items that were shared with you one by one, and items
in the archive or the Trash of Pass.

A code that another phone or the server says is deleted goes to the Trash first, so it is not lost at once.

**What it does not protect against.** Someone who can unlock your phone and pass the app's lock, or malware that controls
the phone, can see your codes.

The rules about keys, encryption, import, backup and sync are not written in the apps. They are in
[beebeeb core](https://github.com/beebeeb-io/core) (Rust), and both apps call the same functions. The part for these codes is
the crate `beebeeb-otp`, at the revision that `CORE_REV` names; it is not on core's `main` yet.

## Layout

| Path | What it is |
|---|---|
| `ios/` | iPhone app, AutoFill extension and widget (SwiftUI; the Xcode project is generated from `ios/project.yml`) |
| `android/` | Android app (Kotlin, Jetpack Compose) |
| `scripts/` | fetch core and build it for each platform |
| `CORE_REV` | the revision of core the apps are built against |

```mermaid
flowchart LR
    ios["ios/"] --> core["beebeeb-io/core<br/>codes, encryption, import, backup, sync"]
    android["android/"] --> core
    ios -. "with sync on, or signed in<br/>with Codes from Pass on" .-> server["beebeeb server<br/>encrypted records (not public)"]
    android -. "with sync on, or signed in<br/>with Codes from Pass on" .-> server
```

The account screens (sign-in, plan, app lock) come from a shared package:
[apple-kit](https://github.com/beebeeb-io/apple-kit) for iPhone, and one for Android that is not public yet.

## Build from source

- **iPhone:** [BUILD-APPLE.md](BUILD-APPLE.md). Needs a Mac with Xcode.
- **Android:** [BUILD-ANDROID.md](BUILD-ANDROID.md).

The iPhone app needs core and apple-kit beside this repository; the page says how. The Android app does not build from a
plain checkout yet: its page says what is still missing.

## Security

To report a vulnerability, read [SECURITY.md](SECURITY.md); do not open a public issue.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and [CHANGELOG.md](CHANGELOG.md).

## License

[AGPL-3.0-or-later](LICENSE). Copyright (C) 2026 Initlabs B.V.
