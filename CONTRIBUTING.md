# Contributing to Beebeeb 2FA

Thanks for your interest in contributing to Beebeeb 2FA.

## Prerequisites

- Rust through [rustup](https://rustup.rs); core picks its own version
- A Mac with Xcode and XcodeGen for `ios/`: [BUILD-APPLE.md](BUILD-APPLE.md)
- JDK, Android SDK and NDK for `android/`: [BUILD-ANDROID.md](BUILD-ANDROID.md)

## Before you open a pull request

Build the app you changed, and try the change on a simulator, an emulator or a phone. Say in the pull request what you
ran and what you only read.

To keep secrets and build files out of your commits, install the check once:

```sh
cp check-secrets.sh .git/hooks/pre-commit && chmod +x .git/hooks/pre-commit
```

## Rules that apply here

- Encryption happens on the phone, through beebeeb core. No app implements its own crypto.
- Rules about codes, import, backup, Trash and sync belong in core, not in an app.
- No app writes its own sign-in, plan or lock screen; the shared account packages do that.
- A feature exists on both platforms where it can, and behaves the same on each.
- No secret, setup key or code in a log, a crash text or a notification.
- Never use real setup keys in an issue, a test or a screenshot.

## Pull request process

1. Fork the repository and create a feature branch from `main`.
2. Make your changes.
3. Write or update tests for your changes where you can. Tests of the rules themselves go to
   [core](https://github.com/beebeeb-io/core).
4. Open a pull request with a clear description of what and why.

## Contributor license

Beebeeb does not require a separate Contributor License Agreement at this time.
By opening a pull request, you confirm you have the right to submit the work and
agree that it is licensed under AGPL-3.0-or-later.

## Security

If you discover a security vulnerability, **do not open a public issue**. Email [security@beebeeb.io](mailto:security@beebeeb.io) instead. See [SECURITY.md](SECURITY.md) for details.

## License

By contributing, you agree that your contributions will be licensed under the [AGPL-3.0-or-later](LICENSE).
