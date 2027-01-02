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
<p align="center">
  <img src="docs/pictures/1-codes.png" alt="The iPhone app: a list of one-time codes with the seconds left on each" width="220" /> &nbsp;
  <img src="docs/pictures/2-add.png" alt="The iPhone app: adding a code from a QR code, from a picture, by hand, or from another app" width="220" /> &nbsp;
  <img src="docs/pictures/3-import.png" alt="The iPhone app: importing from another app, with the steps in that app and the kind of file to export" width="220" />
</p>

---

> **The app is in the [App Store](https://apps.apple.com/app/id6851478813) for iPhone and on
> [Google Play](https://play.google.com/store/apps/details?id=io.beebeeb.twofa) for Android.** There has been no outside
> security audit. Keep the backup codes that each service gives you, or save an encrypted backup file, so that a lost phone
> does not lock you out.
>
> Both apps can be built from this repository and their shared account screens: [apple-kit](https://github.com/beebeeb-io/apple-kit) for
> iPhone, see [BUILD-APPLE.md](BUILD-APPLE.md), and [android-kit](https://github.com/beebeeb-io/android-kit) for Android, see
> [BUILD-ANDROID.md](BUILD-ANDROID.md).

## What it does

- Makes the codes of two-factor sign-in: time-based (TOTP) and counter-based (HOTP).
- Works without an account. Making codes needs no network.
- Adds a code by scanning a QR code, reading one from a picture, or typing the setup key.
- Imports from Google Authenticator, Aegis, 2FAS, Ente Auth, Raivo and plain `otpauth` links. On Android also from Proton Authenticator, Bitwarden, Stratum, andOTP and FreeOTP+; on iPhone in the next version.
- On Android a file or a screenshot from another app can be shared straight into it; on iPhone a file, in the next version.
- Saves an encrypted backup file, locked with a password you choose.
- Keeps deleted codes in the Trash for 30 days.
- Can sync between phones through a Beebeeb account, end-to-end encrypted. Sync is off until you turn it on, and it
  comes with a Beebeeb plan.
- Shows the one-time codes you keep in Beebeeb Pass, to see and copy.
- iPhone: AutoFill for one-time codes, and a widget. Android: a quick settings tile, and widgets on the home screen.

## Coming from another app

Choose the app you are coming from; the app shows the steps and opens the file or pictures it gives you. On Android you can often share the exported file straight to Beebeeb 2FA, and it opens here. That does not work for a `.txt` file (Ente Auth, a list of links): save it and choose it in the app.

Proton Authenticator, Bitwarden, Stratum, andOTP and FreeOTP+ are in the Android app now, and in the next version of the iPhone app.

| App | What to export | What to know |
|---|---|---|
| Google Authenticator | Transfer accounts → Export accounts, as QR codes | If the QR code is on the same phone, photograph each one with another device and scan the photos here. With many codes it shows more than one QR code. Some versions say Transfer codes and Export codes. |
| Aegis | Settings → Import & Export → Export, as Aegis (.JSON) | Use the password of Aegis, or the separate password for exports if you set one. |
| 2FAS | Settings → 2FAS Backup → Export, as a `.2fas` file | You can set a password. If you did, use it. |
| Ente Auth | Settings → Data → Export codes, as Encrypted or Plain text, not HTML | Use the password you set for the file, not the password of your Ente account. On a phone with too little memory, export again as plain text. |
| Raivo | Settings → Export OTPs to ZIP archive | The `.zip` does not need to be unpacked. Use the master password of Raivo, not the passcode. |
| Proton Authenticator | Settings → Export, as a `.json` file | You can set a password. If you did, use it. |
| Bitwarden | Settings → Vault → Export vault (or Export vault to a file), format `.json` (Password protected) | Use the password you set for the file, not your master password. For Bitwarden Authenticator: Settings → Export, `.json`. The format Account restricted is not read. |
| Stratum | Menu → Back up → Back up to encrypted file | Use the password you set for the file, or the password of Stratum itself. |
| andOTP | Menu → Backup, Plain-text or Encrypted, not OpenPGP | Create the backup and save the file. |
| FreeOTP+ | Three dots → Export → FreeOTP+ JSON | Choose Export decrypted if it asks: an encrypted one cannot be read. |
| A list of links | A `.txt` file with one `otpauth://` link on each line | |
| Beebeeb 2FA backup file | A backup file made in this app | Use the password you chose when you made the backup. |

Codes that use Steam's own kind, another algorithm or number of digits, or that have no usable setup key are skipped and listed. Try one code at its service before you delete the other app. An export without a password can be read by anyone who finds it: delete it when you are done. Pictures of QR codes hold your setup keys: delete them too.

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
| `CORE_REV` | the revision of core the Android app is built with; for the iPhone app see [BUILD-APPLE.md](BUILD-APPLE.md) |

```mermaid
flowchart LR
    ios["ios/"] --> core["beebeeb-io/core<br/>codes, encryption, import, backup, sync"]
    android["android/"] --> core
    ios -. "with sync on, or signed in<br/>with Codes from Pass on" .-> server["beebeeb server<br/>encrypted records (not public)"]
    android -. "with sync on, or signed in<br/>with Codes from Pass on" .-> server
```

The account screens (sign-in, plan, app lock) come from a shared package:
[apple-kit](https://github.com/beebeeb-io/apple-kit) for iPhone and [android-kit](https://github.com/beebeeb-io/android-kit) for Android.

## Build from source

- **iPhone:** [BUILD-APPLE.md](BUILD-APPLE.md). Needs a Mac with Xcode.
- **Android:** [BUILD-ANDROID.md](BUILD-ANDROID.md). Needs Linux or a Mac, with the Android SDK.

Each app needs core, and its account package beside this repository; the pages say how.

## Security

To report a vulnerability, read [SECURITY.md](SECURITY.md); do not open a public issue.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and [CHANGELOG.md](CHANGELOG.md).

## License

[AGPL-3.0-or-later](LICENSE). Copyright (C) 2026 - 2027 Initlabs B.V.
