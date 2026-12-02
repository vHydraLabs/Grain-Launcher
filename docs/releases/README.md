# Publishing a signed preview

The Android project lives on `main`. The `distribution` branch holds the signed APK, its SHA-256 checksum and the source commit used for that build. GitHub Releases uses that source commit as the tag target, so its source archives contain the corresponding project.

1. Commit the versioned source and English notes to `main`. Use `docs/releases/v<VERSION>.md` for the notes and include the SHA-256 digest of the signed APK.
2. Bring that source commit into `distribution`. Put its full commit SHA in `packages/source-revision` and the matching APK in `packages/Grain-Launcher-<VERSION>-debug.apk`. From the `packages` directory, generate `SHA256SUMS` with `sha256sum Grain-Launcher-<VERSION>-debug.apk > SHA256SUMS`. APKs are ignored by default, so stage the signed file explicitly with `git add -f` on this branch.
3. Push the distribution update. The publishing job checks the source revision, package identity, APK alignment, signing certificate and checksum. It publishes the APK and checksum together as a prerelease.

To publish the staged build manually, open **Publish signed Android preview**, choose **Run workflow**, and leave the branch selector on **main**. A rerun checks both assets and the source tag when the release already exists. [Publishing workflow](https://github.com/vHydraLabs/Grain-Launcher/actions/workflows/publish-preview.yml)
