# Changelog

All notable changes to this project will be documented in this file, one entry per released app version.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
The iPhone app and the Android app are versioned on their own.

## Android 1.4.0 - 2027-01-02

It holds everything of 1.3.0 below.

- Share an export file or a screenshot of a QR code from another app with Beebeeb 2FA, and it opens here.
- Import from Bitwarden's export with a password on it, and from the older export of Stratum.
- Help has a new first page, "Your first code": where to find the QR code, what to do when it is on this same phone, and how to finish at the service.
- A banner reminds you to make a backup file when codes are new or changed since your last one.
- A backup file counts as saved only when all of it is on the phone's storage.
- "Devices and sessions" gives every other phone a row of its own, also one of the same model.

### Android 1.3.0
Not in a store: people who test the apps had it.

- The page Sync says that sync comes with a Beebeeb plan.
- Your codes are there the moment the app opens, also in search when the list turns.
- A long list scrolls smoothly and typing in it keeps up, and a tap copies while sync is busy.
- Import from Proton Authenticator, Bitwarden, Stratum, andOTP and FreeOTP+.
- Widgets on the home screen: one code or three codes, with the code only after you prove it's you.
- The empty list offers "Enter a setup key", so a code can be added without scanning a QR code.
- When you lost your phone, Help tells you to use a backup code of your Beebeeb account.
- A pull without internet says so, and codes changed in Pass arrive within seconds once the network is back.
- After your account is deleted, the app is simply an app without an account.

## Android 1.2.0 - 2027-01-01

The first version on Google Play. It holds everything of 1.0.0 and 1.1.0 below.

- Codes you keep in Beebeeb Pass stand in the list, under “From Pass”.

### Android 1.1.0
Not in a store: people who test the apps had it.

- A counter code stays on the screen for 2 minutes, and a tap copies the digits you see.
- After signing out with sync off, the app says what your account still has.
- Signing in on an empty phone says that your codes come to it.
- Signing in begins with your email and password on the page.
- Sync starts at once when the app gets its connection back.
- On a phone without a screen lock, the question before a backup or a setup key says why it is asked.
- Who had sync on signs in once more after this update. The codes stay on the phone.

## iPhone 1.2.1 - 2026-12-30

- “Continue as” asks for Face ID once.
- The page Sync says that sync comes with a Beebeeb plan.

## iPhone 1.2.0 - 2026-12-29

The first version in the App Store. It holds everything of 1.0.0 and 1.1.0 below.

- Codes you keep in Beebeeb Pass stand in the list, under “From Pass”.

### iPhone 1.1.0
Not in a store: people who test the apps had it.

- A counter code stays on the screen for 2 minutes, and a tap copies the digits you see.
- After signing out with sync off, the app says what your account still has.
- Signing in on an empty phone says that your codes come to it.
- Signing in begins with your email and password on the page.
- Buttons, lists and the account pages have the look of Beebeeb Pass, with full black in the dark.
- Settings shows when sync is paused.
- "Copied" can be seen while you search with the keyboard open.
- The cover for the app switcher stays away while the account screens ask something.

### 1.0.0, both apps
Not in a store: people who test the apps had it.

- Time-based and counter-based codes, with groups, favourites, search and a Trash of 30 days.
- Adding a code by QR code, picture or setup key.
- Import from Google Authenticator, Aegis, 2FAS, Ente Auth, Raivo and plain `otpauth` links.
- Encrypted backup file.
- Optional end-to-end encrypted sync with a Beebeeb account.
- iPhone: AutoFill for one-time codes, and a widget.
- Android: quick settings tile.
