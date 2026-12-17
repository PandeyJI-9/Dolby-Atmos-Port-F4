# Lunaris Dolby update channel

The app does **not** parse old GitHub release tags or the old v2.0 release.
It reads one controlled manifest:

```text
updates/app-update.json
```

The manifest is served from the `main` branch through `raw.githubusercontent.com`.
GitHub Releases are only used to host the APK and, optionally, the release page.

## App release flow

1. Build and sign the APK with the `pandeyji9` release key.
2. Create a GitHub release with a tag such as `v4.3.1-stable`.
3. Upload the APK with this asset name:
   `Dolby-Atmos-PocoF4-v4.3.1-stable.apk`.
4. Attach the matching dax Selector ZIP to the **same** release (do not create a
   separate module release). Use the full release asset URL in
   `updates/dax-module.json`.
5. Get the APK's SHA-256 and byte size.
6. Update `updates/app-update.json`:
   - `versionName` = `4.3.1-stable`
   - `versionCode` = `40301`
   - `apkUrl` = the release asset URL
   - `sha256` = the 64-character SHA-256
   - `sizeBytes` = exact byte count
   - `releaseNotes` = short list or Markdown string
   - `releasePageUrl` = the GitHub release page
   - `publishedAt` = ISO date
7. Commit and push the manifest to `main`.

`releaseNotes` is a single string. Use `\n` for line breaks and `•` for bullet
prefixes. The live example is `updates/app-update.json`; the blank template is
`updates/app-update.example.json`.

The app checks on launch and through WorkManager once per day. A notification is
posted once per newer `versionCode`; tapping it opens the update screen with the
changelog and version information.

## Validation performed by the app

- Manifest package must be `dolby.lunaris.pandeyji`.
- `schemaVersion` must be `1` and `channel` must be `stable`.
- `versionCode` must be higher than the installed build.
- APK URL must be an HTTPS GitHub URL.
- SHA-256 must be exactly 64 hex characters.
- The APK's package, versionCode, and signing certificate must match this app.
- A debug-signed APK cannot update a release-signed install. Future public
  assets must be signed with `pandeyji9.jks`.
- The download is installed through Android's package installer; the app never
  writes to `/vendor` and never uses root for updates.

## Module release flow

`updates/dax-module.json` uses the standard Magisk/KernelSU module update format:

```json
{
  "version": "1.2.0",
  "versionCode": 3,
  "zipUrl": "https://github.com/.../releases/download/v4.3.1-stable/Lunaris-Dolby-dax-Selector-v1.2.0.zip",
  "changelog": "https://raw.githubusercontent.com/.../main/updates/dax-changelog.md"
}
```

The module's `module.prop` points to this file with `updateJson`. Attach the
module ZIP to the **same release tag as the matching app APK** (for example,
`v4.3.1-stable`) so users find both downloads on one release page. Then update
the version fields and changelog.

## Files

- `updates/app-update.json` — live app update manifest
- `updates/app-update.example.json` — copy for the next app release
- `updates/dax-module.json` — module manager update metadata
- `updates/dax-changelog.md` — module changelog target
