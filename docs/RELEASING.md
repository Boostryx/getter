# Releasing Getter

`main` always holds working code. Day-to-day changes go there as small commits; a version is released by tagging it.

## Every change

1. Make the change.
2. Test the release build on a phone connected over USB:
   ```
   tools/test-release.sh
   ```
   It runs the unit tests, builds the signed release, installs it, opens it and checks for a crash. Then try the changed feature by hand.
3. Add a line under `## [Unreleased]` in `CHANGELOG.md` if users will notice the change.
4. Commit with a short message that says what changed, then `git pull --rebase` and `git push`. (The daily supporters workflow can also commit to `main`.)

## Every release

1. In `app/build.gradle.kts`, raise `versionCode` by 1 and set `versionName`:
   - `1.0.1` for fixes, `1.1.0` for new features, `2.0.0` for major changes.
2. In `CHANGELOG.md`, rename `Unreleased` to the version and date, and save that section's text to a file outside the repository.
3. Build the release files and test them on the phone:
   ```
   tools/test-release.sh
   ./gradlew prepareGitHubRelease -PreleaseChangelogFile=/path/to/notes.md
   ```
   Everything lands in `app/build/github-release/vX.Y.Z/`.
4. Commit the version bump, push it, then tag it: `git tag -a vX.Y.Z -m "Getter X.Y.Z"` and `git push origin vX.Y.Z`.
5. Create the GitHub release for that tag with `RELEASE_NOTES.md` as the notes, and upload the APKs and `SHA256SUMS.txt`.
6. **Last**, copy the generated `version.json` to the repository root, commit and push it. Installed apps read this file from `main` to find updates, so its download links must already work. The CDN can take up to 12 hours to show the new file.

## Never commit

`keystore.properties`, `*.jks`, passwords or tokens. They are in `.gitignore`. Keep a backup of the release keystore: without it, existing users can't install updates.
