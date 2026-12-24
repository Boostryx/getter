# Working on and releasing Getter

`main` always holds working code. Every change arrives through a pull request, and a version is released by tagging `main`.

## Every change

1. Start a branch from an up-to-date `main`:
   ```
   git switch main && git pull
   git switch -c fix-short-name
   ```
2. Make the change. If users will notice it, add a line under `## [Unreleased]` in `CHANGELOG.md`.
3. Test the signed release build on a phone connected over USB, then try the changed feature by hand:
   ```
   tools/test-release.sh
   ```
4. Commit, push the branch and open a pull request.
5. When the **Build and test** check is green, choose **Squash and merge**.

The daily supporters workflow is the only thing that commits to `main` directly, besides `version.json` below.

## Every release

1. In a pull request named `Release X.Y.Z`:
   - In `app/build.gradle.kts`, raise `versionCode` by 1 and set `versionName`: `1.0.1` for fixes, `1.1.0` for new features, `2.0.0` for major changes.
   - In `CHANGELOG.md`, rename `Unreleased` to the version and date.
2. Merge it, then update your copy: `git switch main && git pull`.
3. Test and build the release files from that exact commit. `notes.md` holds this version's changelog text and stays outside the repository:
   ```
   tools/test-release.sh
   ./gradlew prepareGitHubRelease -PreleaseChangelogFile=/path/to/notes.md
   ```
   Everything lands in `app/build/github-release/vX.Y.Z/`.
4. Tag the commit: `git tag -a vX.Y.Z -m "Getter X.Y.Z"`, then `git push origin vX.Y.Z`.
5. Create the GitHub release for that tag as a **draft**, with `RELEASE_NOTES.md` as the notes and the APKs and `SHA256SUMS.txt` attached. Check it, then publish it.
6. **Last**, copy the generated `version.json` to the repository root, commit it and push it to `main`. Installed apps read this file to find updates, so its download links must already work. The CDN can take up to 12 hours to show the new file.

Never replace the files of a published release. If something is wrong, release a new version.

## Beta releases

Publish a beta before a big or risky version, such as a new download engine, a database change or a major redesign. Small fixes go straight to a normal release. Published normal releases stay normal releases.

Follow the steps above, with these differences:

- Name it after the coming version: `versionName` `1.1.0-beta.1`, tag `v1.1.0-beta.1`, then `-beta.2` and so on.
- Raise `versionCode` by 1 for every beta, and again for the final version. Android can't install a lower code over a higher one.
- Create the GitHub release with **Set as a pre-release** ticked (`gh release create --draft --prerelease`). It must not become **Latest**.
- **Skip step 6.** `version.json` keeps pointing to the last normal release, so the app never offers a beta to everyone.
- In the notes, say that it's a test version, what to try, and that going back to an older version means uninstalling, which deletes Getter's data.

Testers install a beta from the Releases page, or turn on **Include prereleases** for Getter in Obtainium. When the final version is published and `version.json` is updated, the app offers it to testers too.

Avoid releasing a small fix for the old version while a beta is out: its higher `versionCode` would be offered to testers and replace the beta with older code. Put the fix in the next beta or finish the new version first.

## Never commit

`keystore.properties`, `*.jks`, passwords or tokens. They are in `.gitignore`. Keep a backup of the release keystore: without it, existing users can't install updates.
