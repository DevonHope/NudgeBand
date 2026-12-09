# Releases and in-app updates

## Cutting a release

Push a tag that starts with `v`. GitHub Actions (`.github/workflows/release.yml`) then builds the
band firmware and the Android app from that tag and publishes them as a GitHub release:

```
git tag v0.7.0-beta.1
git push origin v0.7.0-beta.1
```

- A tag with a `-` in it (`-beta.1`, `-rc.1`, `-test`) becomes a **pre-release**.
- The release gets `nudgeband-firmware-<tag>.hex` (flash through the dock), the `.elf` with
  symbols, `nudgeband-app-<tag>.apk` and `SHA256SUMS.txt`.
- The app's version name is the tag without the `v` (`0.7.0-beta.1`).

## In-app updates

The app's Band tab checks this repo's releases on start (at most every 6 hours), and on
**Check for updates**. When a newer release has an APK it offers **Download**, checks the file's
SHA-256 against the digest GitHub lists for it, and opens Android's installer. The first time,
Android asks you to allow NudgeBand to install apps. **Include test builds** (on by default)
also offers pre-releases. The app contacts only api.github.com and GitHub's download servers and
sends nothing about you.

Android only installs an update over the app when both are signed with the same key, so releases
must be signed with one project key, set up once as below. Without it the release falls back to
a debug APK, which can't update an installed copy in place.

## Signing key setup (once)

1. Create the key on your computer (needs a JDK; `keytool` comes with it):
   ```
   keytool -genkeypair -v -keystore nudgeband-release.jks -alias nudgeband \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
   Pick a strong password. Any name and organisation is fine.
2. Back up `nudgeband-release.jks` and its password somewhere safe, outside this repo. If the key
   is lost, every phone has to uninstall the app (losing its data) to install newer releases.
   **Never commit the key.**
3. Copy it as text: `base64 -i nudgeband-release.jks | pbcopy` (Mac) or
   `base64 -w0 nudgeband-release.jks` (Linux).
4. In the repo, open Settings > Secrets and variables > Actions and add four repository secrets:

   | Name | Value |
   |---|---|
   | `SIGNING_KEY` | the base64 text from step 3 |
   | `KEY_ALIAS` | `nudgeband` |
   | `KEYSTORE_PASSWORD` | the password from step 1 |
   | `KEY_PASSWORD` | the same password, unless you set a separate key password |

## Moving a phone from a debug build to signed releases

Debug builds (CI artifacts and releases made before the key existed) are signed with a throwaway
key. Uninstall the debug app once, then install the first signed release. Later releases install
over it from inside the app.
