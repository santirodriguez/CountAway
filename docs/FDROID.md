# F-Droid

This document tracks CountAway's upstream contract with the official F-Droid repository.

F-Droid documentation:

- https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- https://f-droid.org/docs/Build_Metadata_Reference/
- https://f-droid.org/docs/Reproducible_Builds/
- https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/

## Accepted and published

CountAway's initial inclusion merge request, `fdroid/fdroiddata!46416`, was merged into official `fdroiddata` on September 18, 2026.

The initial accepted metadata identified CountAway 1.1.7 / versionCode 7 and preserved:

- category `Timer`;
- source repository `https://github.com/santirodriguez/CountAway.git`;
- upstream binary pattern `CountAway-v%v.apk`;
- the historical signing certificate;
- `AutoUpdateMode: Version`;
- stable semantic tag detection.

Gate A was completed on September 22, 2026: CountAway 1.1.7 / versionCode 7 is publicly listed in the official F-Droid repository, its official APK is downloadable under the expected signing contract, and the maintainer installed and smoke-tested that F-Droid build successfully.

## Upstream readiness

CountAway remains intentionally straightforward for F-Droid:

- source is public;
- license is Apache-2.0;
- the Android project uses the Gradle wrapper and standard Maven repositories;
- runtime code has no proprietary SDK dependency;
- the manifest has no Internet permission;
- Fastlane metadata lives under `fastlane/metadata/android/`;
- English metadata uses F-Droid's `en-US` locale, alongside `es`, `ca`, `zh-CN`, and `ja`;
- localized phone screenshots use the corresponding `en-US`, `es`, `ca`, `zh-CN`, and `ja` Fastlane image directories when approved for the release; do not copy English UI pixels into another locale;
- official releases use stable semantic `v<version>` tags;
- release APKs use the same long-lived upstream signing identity.

The README may include the official F-Droid badge now that Gate A has been verified against the public repository.

## Reproducible upstream APKs

F-Droid uses the upstream GitHub release binary together with the CountAway signing certificate to verify reproducible builds. This also preserves Android signing identity between compatible upstream and F-Droid builds.

The expected signing certificate SHA-256 is:

```text
dfbf9e4ba5b71bc4f7e70ee58f514410f90fb1aee9e9ebe522af68ad93cad42a
```

The release workflow verifies this fingerprint explicitly and pins `apksigner` to Android Build Tools 34.0.0. Do not weaken verification, replace the signing identity, add scanner exceptions, or publish a tag merely to force a reproducibility test. Investigate mismatches at their source.

For a release candidate, retain the exact source SHA, signed/unsigned APK SHA-256, certificate, APK size, dependency/permission reports, R8 mapping, and independent rebuild comparison. A mismatch blocks readiness.

## Gate A — initial public F-Droid publication

Gate A is satisfied only when all of the following are true:

1. the CountAway package appears in F-Droid's public package API/index;
2. an official F-Droid CountAway APK is directly downloadable;
3. the downloaded APK verifies with the expected CountAway signing certificate above;
4. the maintainer installs/smoke-tests that official F-Droid APK successfully.

A merged metadata change, merged inclusion MR, passing inclusion pipeline, F-Droid website 404, API error, or failed fetch is not by itself proof that Gate A passed or failed.

The CountAway release workflow verifies items 1–3 during stable draft preparation and fails closed on missing/error evidence. The original maintainer installation check (item 4) was accepted with CountAway 1.1.8 by September 22, 2026 and is not a recurring requirement for ordinary updates. Recheck it only for an actual signing, distribution, or compatibility regression. No Gate A network logic is included in the Android app.

## Stable tag and upstream binary gates

The fdroiddata recipe uses stable semantic tags for update detection. A normal branch commit or merge to `main` is not a new F-Droid version.

In the normal web release path, `prepare-draft-release` creates a draft GitHub Release configured with tag name `v<version>` and the exact validated target commit, but GitHub does not create the actual `refs/tags/v<version>` Git ref while the release remains a draft. Publishing the validated draft is the deliberate stable-tag gate.

Before F-Droid can consume a newly published CountAway version, verify the exact upstream binary URL publicly:

```text
https://github.com/santirodriguez/CountAway/releases/download/v<version>/CountAway-v<version>.apk
```

A practical check is:

```bash
VERSION="<version>"
curl --fail --location --silent --show-error --output /dev/null \
  "https://github.com/santirodriguez/CountAway/releases/download/v${VERSION}/CountAway-v${VERSION}.apk"
```

Never move an existing stable tag after publication.

## Normal updates after inclusion

Because official metadata now uses `AutoUpdateMode: Version` with stable tag detection, ordinary future CountAway releases should normally be discovered from the published stable tag without manually editing fdroiddata.

After publishing a new upstream release:

1. verify the stable tag resolves to the exact approved commit;
2. verify the public APK URL and checksum;
3. verify the public GitHub asset is the reviewed immutable APK;
4. allow F-Droid's configured update machinery to detect the new version;
5. verify F-Droid builds/reproduces the version, indexes it, and exposes the APK;
6. investigate rather than bypass any reproducibility or signing mismatch.

Manual fdroiddata intervention is appropriate only if a maintainer requests it or the configured update path demonstrably fails.

## Gate B — released version on F-Droid

Gate B happens after the upstream version under review is public. It must not be used to create a circular dependency that blocks the upstream release before a public binary exists.

Gate B is complete when F-Droid:

- detects the published release's versionName/versionCode from its stable tag (historical version evidence remains separate);
- builds/reproduces it successfully;
- indexes it;
- exposes its official APK publicly.

A green upstream release, public GitHub binary, or tag alone is not Gate B.

## Release checklist

For CountAway 1.1.8 and later stable releases:

1. Keep `versionName`, `versionCode`, `CHANGELOG.md`, `docs/releases/<version>.md`, Fastlane changelogs, and screenshots synchronized.
2. Get normal Android CI green and review its retained reports; remember that pull-request CI may validate a merge ref rather than the raw branch SHA.
3. Build the signed `release-candidate` and record its exact source SHA. Handle documentation-only changes as described in [RELEASING.md](RELEASING.md), then review checksum, signing, package/SDK, permission, dependency, native-code, R8, APK-size, independent-rebuild, emulator, and instrumentation evidence.
4. Complete the required human/device acceptance, including a real data-bearing upgrade from the previous public release.
5. Let the existing automated draft-preparation checks verify the public F-Droid package/API, APK and signing identity. Carry forward the previously accepted Gate A installation check unless evidence of a relevant regression requires new human testing.
6. Keep the exact `release/<version>` branch present and frozen while the reviewed release is integrated.
7. Merge the reviewed release pull request into `main`, verify that the merged tree exactly matches the reviewed release-branch tree, and require Android CI green on that exact `main` head.
8. Run `prepare-draft-release` from the exact current `main` head and supply that exact SHA. The workflow re-fetches `main` and rejects stale or mismatched heads. The version-derived release branch remains available as a recovery/exception path.
9. Review the unpublished draft. The missing `v<version>` Git ref at this stage is expected and must not be recreated manually.
10. Publish the draft only after the APK, checksum, notes, screenshots, upgrade behavior, exact target commit, and validation evidence are approved. Publication creates the stable tag in the normal web path.
11. Verify `v<version>` resolves to the exact approved `main` commit and the public upstream APK/checksum URLs resolve.
12. Let F-Droid's configured auto-update machinery detect the stable version unless maintainers or a concrete failure require manual intervention.
13. Track Gate B until the new F-Droid version is built/reproduced, indexed, and publicly downloadable. Keep the release branch until immediate release/tag/distribution verification is complete; deletion remains a separate action.

Gate A is complete for CountAway 1.1.8, and the README includes the official F-Droid badge/link.
