# Releasing CuentaConMigo

Single source of truth for publishing a new version. Follow it top to bottom; do not improvise.

## How distribution works

| Piece | Where |
|---|---|
| App source | `github.com/daniospina9/CuentaConMigo` (local: `PersonalProjects/CuentaConMigo`) |
| APK hosting (GitHub Releases) | `github.com/daniospina9/releases` (local: `PersonalProjects/releases`) |
| OTA manifest (read by the app) | `releases/cuentaconmigo/version.json`, served by GitHub Pages at `https://daniospina9.github.io/releases/cuentaconmigo/version.json` (`UPDATE_MANIFEST_URL` in `app/build.gradle.kts`) |
| Signing | `keystore.properties` at the repo root (never committed). Release signer SHA-256: `c579fdf79c660285fc038b4f386c4b47e7b6e3034d24eadc25f32742534e40ae` |

Releases are created in the **`releases`** repo, NOT in `CuentaConMigo`.

## Pushing from this machine (corporate PC)

Both repos have a local `core.sshCommand` that uses the personal key, so a plain `git push` works:

```bash
git config --local core.sshCommand
# expected: ssh -i ~/.ssh_personal -o StrictHostKeyChecking=accept-new
```

If that prints nothing (fresh clone), push explicitly with the personal key:

```bash
GIT_SSH_COMMAND="ssh -i ~/.ssh_personal" git push origin main
```

## Naming conventions

| Item | Format | Example |
|---|---|---|
| Version | `MAJOR.MINOR.PATCH`, `versionCode` +1 every release | `1.8.1` / `10` |
| Bump commit (app repo) | `chore_bumped_version_to_X_Y_Z` | `chore_bumped_version_to_1_8_1` |
| Git tag (releases repo) | `cuentaconmigo-vX.Y.Z` | `cuentaconmigo-v1.8.1` |
| Release title | `CuentaConMigo X.Y.Z` | `CuentaConMigo 1.8.1` |
| APK asset | `cuentaconmigo-X.Y.Z.apk` | `cuentaconmigo-1.8.1.apk` |
| Manifest commit (releases repo) | `chore_bumped_cuentaconmigo_manifest_to_X_Y_Z` | `chore_bumped_cuentaconmigo_manifest_to_1_8_1` |

Commit messages are snake_case, no AI attribution.

## Steps

### 1. Preconditions

- All changes for the release are committed on `main`, reviewed, and tested on a device.
- `./gradlew :app:testDebugUnitTest` passes.

### 2. Bump the version

In `app/build.gradle.kts` increment `versionCode` by 1 and set `versionName`. Commit:

```bash
git add app/build.gradle.kts
git commit -m "chore_bumped_version_to_X_Y_Z"
```

### 3. Build and verify the signed APK

```bash
./gradlew :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk app/build/outputs/apk/release/cuentaconmigo-X.Y.Z.apk
```

Gradle always outputs `app-release.apk` and wipes previously renamed APKs in that folder: back up any older APK you still need first.

Verify (all three must match):

```bash
SDK=/c/Users/DanielF/AppData/Local/Android/Sdk/build-tools/36.1.0
APK=app/build/outputs/apk/release/cuentaconmigo-X.Y.Z.apk
$SDK/apksigner.bat verify --print-certs $APK | grep SHA-256   # must equal the signer above
$SDK/aapt2.exe dump badging $APK | head -1                    # versionCode / versionName
sha256sum $APK                                                # write it down for step 6
```

### 4. Push the app repo

```bash
git push origin main
```

### 5. Create the GitHub release (manual, in the browser)

1. Open **https://github.com/daniospina9/releases/releases/new**
2. Tag: type `cuentaconmigo-vX.Y.Z` → **Create new tag** (target `main`).
3. Title: `CuentaConMigo X.Y.Z`
4. Description: short Spanish changelog (user facing).
5. Attach `cuentaconmigo-X.Y.Z.apk` and wait for the upload to finish. In the file picker, paste this folder path into the address bar to jump straight to the APK:

   ```
   C:\Users\DanielF\AndroidStudioProjects\PersonalProjects\CuentaConMigo\app\build\outputs\apk\release
   ```

   Full file path: `C:\Users\DanielF\AndroidStudioProjects\PersonalProjects\CuentaConMigo\app\build\outputs\apk\release\cuentaconmigo-X.Y.Z.apk`
6. **Publish release**.

> When guiding this step, always give Daniel the direct link above and the full Windows folder path, ready to copy.

The download URL will be:
`https://github.com/daniospina9/releases/releases/download/cuentaconmigo-vX.Y.Z/cuentaconmigo-X.Y.Z.apk`

### 6. Verify the published asset

Download the asset and compare its SHA-256 with the one from step 3. They must be identical:

```bash
curl -sL -o /tmp/check.apk "https://github.com/daniospina9/releases/releases/download/cuentaconmigo-vX.Y.Z/cuentaconmigo-X.Y.Z.apk"
sha256sum /tmp/check.apk
```

### 7. Update the OTA manifest (releases repo)

Edit `../releases/cuentaconmigo/version.json`:

```json
{
  "versionCode": 10,
  "versionName": "1.8.1",
  "apkUrl": "https://github.com/daniospina9/releases/releases/download/cuentaconmigo-v1.8.1/cuentaconmigo-1.8.1.apk",
  "notes": "Spanish, one or two sentences, shown to users in the update dialog."
}
```

`apkUrl` must be `https`. Then:

```bash
cd ../releases
git add cuentaconmigo/version.json
git commit -m "chore_bumped_cuentaconmigo_manifest_to_X_Y_Z"
git push origin main
```

### 8. Verify OTA is live

GitHub Pages can take a minute or two:

```bash
curl -s https://daniospina9.github.io/releases/cuentaconmigo/version.json
```

It must show the new `versionCode`. Then open the installed (previous) release build on a phone and confirm the update dialog appears.

## Gotchas

- A **debug** build is signed with a different key: OTA updates fail on it. Uninstall the debug build and install the release APK before testing updates (back up data first from Settings → export).
- Never publish an APK whose signer SHA-256 differs from the one above: existing users could not update.
- Never reuse or decrease a `versionCode`.
