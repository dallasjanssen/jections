# Releasing

There are two ways to publish a signed APK. Both build, run every check below and
then create the GitHub release. Raise the version first (see "Bumping the version").

**From GitHub, no terminal needed.** Actions > Release > Run workflow, on `main`,
with "Publish a release" ticked. The version comes from `app/build.gradle.kts`, and
the tag is created along with the release. It refuses to run on another branch or
for a version that already has a tag.

**By pushing a tag.**

```
git tag v1.0.0
git push origin v1.0.0
```

Running the workflow without the box ticked does the same job without publishing,
which is the way to find out the release path is broken before the day you need it.

Don't create the release by hand on GitHub. That also creates the tag, which starts
the workflow, which then fails because the release already exists.

## The signing key

`release.jks` in the repo root, with its passwords in `keystore.properties`.
Both are git-ignored and neither is ever committed.

**Back both of them up somewhere that is not this machine.** Android identifies
an app by its signing certificate. If this keystore is lost, no future build can
update an installed copy of Jections: users would have to uninstall and lose
their data, and a Play Store listing could never be updated at all. A password
manager entry holding the file and the passwords is enough. Do this before the
first release, not after.

Certificate SHA-256, for checking any APK claiming to be this app:

```
72:D6:CB:0F:B3:A0:55:45:A4:9D:D5:75:F3:33:FD:35:F9:CA:BC:60:3E:F1:12:35:1D:59:41:1A:30:07:08:85
```

Builds are signed with APK Signature Scheme v2 and v3. v3 is what carries a key
rotation proof, and it has to be present in the first published APK for rotation
to ever be possible, so it is on from the start. v1 is off: it signs nothing
above API 24 and this app's minSdk is 26.

## Repository secrets

The workflow needs five, under Settings -> Secrets and variables -> Actions:

| Secret | What it is |
| --- | --- |
| `KEYSTORE_BASE64` | `base64 -i release.jks` |
| `KEYSTORE_PASSWORD` | `storePassword` from keystore.properties |
| `KEY_ALIAS` | `jections` |
| `KEY_PASSWORD` | `keyPassword` from keystore.properties |
| `SIGNING_CERT_SHA256` | the fingerprint above |

`SIGNING_CERT_SHA256` is the one that is optional, and it is the one worth
setting. Without it a build signed by the wrong key still passes; with it, a
swapped or regenerated keystore fails the release instead of shipping an update
nobody can install.

## What the workflow checks before publishing

In order, each failing the release rather than warning:

1. Unit tests and lint, on the release variant, before anything is signed.
2. The decoded keystore is non-empty. A truncated secret decodes without error
   and yields a keystore Gradle silently skips, producing an unsigned APK.
3. `apksigner verify` passes.
4. The signer certificate matches the pinned fingerprint.
5. The APK declares no `INTERNET`, `ACCESS_NETWORK_STATE`, location or contacts
   permission. This is the app's central claim, enforced rather than documented:
   a dependency can inject a permission through manifest merging without a line
   of this project's code changing.
6. `versionName` matches the tag. A tag that disagrees with the manifest makes a
   release whose filename and contents claim different versions.

The keystore is shredded in a step that runs even when the build fails.

## Bumping the version

`versionCode` and `versionName` are in `app/build.gradle.kts`. Raise both, commit,
then release. `versionCode` must increase for every build you ship; `versionName` is
what the tag is checked against, so `v1.1.0` requires `versionName = "1.1.0"`.
