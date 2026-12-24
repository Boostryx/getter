# Contributing to Getter

Bug reports, ideas and pull requests are welcome.

- **Bugs and ideas:** use the [issue forms](https://github.com/Boostryx/getter/issues/new/choose).
- **Security problems:** report them privately, see [SECURITY.md](SECURITY.md).

## Pull requests

1. For anything bigger than a small fix, open an issue first so we can agree on the idea.
2. Fork the repository and create a branch from `main`.
3. Build and test. See [Building from source](README.md#building-from-source):
   ```
   ./gradlew testDebugUnitTest assembleDebug
   ```
4. Keep each pull request to one change, and say what you tested it on.

New text shown in the app goes through `tr("...")`, so it can be translated in `app/src/main/assets/i18n`.

By contributing, you agree that your work is released under the [GPL-3.0](LICENSE). Only add code or assets from other projects if their license allows it, and list them in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
