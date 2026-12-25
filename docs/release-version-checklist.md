# Release Version Checklist

Group routine changes into an approved release. Reuse passing evidence for unchanged code. The [current release](README.md#发布记录) and [release archive](releases/README.md) record what shipped. Android reminder behavior is documented [separately](android-core-file-manager.md#更新提醒与安装).

## Version Fields

- `androidApp/build.gradle.kts`
  - `defaultConfig.versionCode`: each new APK must exceed every published code in the current manifest and its archive. `nextLatestJson` checks this before either upload. A draft head with `apkSize: 0` is excluded; keep the last published version in `releases`. Regenerating the same latest entry requires the same name, code, fingerprint and size.
  - `defaultConfig.versionName`: user-facing Android version, for example `"2.1.0"`.

- `desktopApp/build.gradle.kts`
  - `compose.desktop.application.nativeDistributions.packageVersion`: desktop package version, for example `"2.1.0"`.

- About and Settings both call `rememberAppVersion()`. When the installed package name/version cannot be read, the version name falls back to `BuildConfig.VERSION_NAME` from `androidApp/build.gradle.kts`; no separate string to bump.

## Update Metadata

- `downloadPage/downloads/latest.json`
  - `versionName`
  - `versionCode`
   - `changelog` (Chinese) and `changelogEn` (English website): update both before `webDist` (including `webDeploy`); the task copies the existing notes verbatim. Use an empty array for unavailable English notes.
  - `publishedAt`
  - `apkUrl` / `apkSize`
  - `releases`: archive list served by the homepage. `webDist` reads the release variant's APK output, verifies its signature and package/version, and uploads the same bytes to `android/CalabiYauVoice-<version>.apk` and `android/CalabiYauVoice-latest.apk` in `calabiyau-releases`. It atomically replaces `latest.json` after both uploads succeed. Keep older entries, including 2.1.6. APKs are ignored by Git.
  - `apkUrl` stays a same-origin path (`/downloads/CalabiYauVoice-<version>.apk?build=<fingerprint>`). The Pages Worker serves versioned and `latest` APKs from R2. Android `UpdateApi` resolves the URL for the native download; keep this flow out of WebView.

## Site build

Vite copies [the Pages routing manifest](../downloadPage/public/_routes.json) into `dist/`. Preserve the API and APK prefixes when changing download paths. For routing changes, [check the local Pages build](worker-operations.md#pages-routes) before deploying.

`downloadPage/dist/` is generated; do not edit or commit it. `webBuild` runs `pnpm build` in `downloadPage/`: Vite builds the site, then esbuild bundles `src/api/_worker.ts` into `dist/_worker.js`. `webStatic` copies `_headers`, `_redirects`, `download.html`, `downloads/latest.json` and `icon.svg` into `dist/`. Do not copy the Worker source over the bundle. `webPush` deploys that output; `webDeploy` runs `webDist` before the site build and push.

## Change-scoped checks

Search tracked source for the previous `versionCode`, `versionName` and `packageVersion`. Leave historical entries, unrelated dependency versions, lockfiles and generated build outputs intact.

### Readable JSON metadata

`nextLatestJson` in `buildSrc/src/main/kotlin/buildlogic/WebRelease.kt` uses `JsonOutput.prettyPrint(JsonOutput.toJson(value), true)` and the task writes UTF-8. The second argument disables Unicode escaping during formatting, so Chinese changelog entries remain readable. Keep JSON escapes for quotes, backslashes and control characters; never globally replace `\\uXXXX` sequences, which can corrupt literal text. `JsonBuilder.toPrettyString()` defaults to escaped Unicode and must not replace this formatter.

For formatting-only metadata changes, compare the parsed JSON with the committed version: all values, artifact URLs/fingerprints, sizes and archive entries must match. Do not run `webDist` to verify formatting: it rebuilds/uploads the release. Already deployed escaped JSON is semantically identical and can wait until the next normal site deployment.

### Validation scope

- Android code: relevant regression tests and compile/Lint as appropriate. `webDist` includes the final signed `assembleRelease`; a separate pre-release APK build and repeated compile are not mandatory.
- Shared or Desktop behavior/build changes: run the affected platform checks. A Desktop packageVersion-only bump does not require the entire Desktop suite or packaging.
- Website or Worker changes: run the relevant typecheck/tests. Android-only releases do not require search, balance and Worker suites merely because release metadata changes. `webPush` already builds the site and bundled Worker.
- Use normal incremental tasks. Do not default to `--rerun-tasks`, clean builds, live Wiki fetches, or repeated successful tests. Broaden checks when failures, new changes or a concrete unresolved concern justify it.
- Documentation-only closeout: `git diff --check` and review are sufficient; no app build or deployment.

## Default release sequence

1. Review all changes since the last release, including committed work. Complete the relevant checks and record optional skips separately.
2. If the Worker needs schema changes, follow [database backup and migration instructions](worker-operations.md#部署与运维) before deploying it. For new [anonymous counters](app-usage.md#d1-和上线顺序), deploy Worker support first: commit backend and admin changes with the **currently published** manifest, run `webPush`, then check that the primary site still advertises the current APK.
3. Prepare the new version fields and changelog, commit the source, then run `.\gradlew.bat webDist`. It builds and verifies the signed release from that commit, uploads both R2 objects and updates the manifest. Confirm task success, the version and nonzero size. Never deploy a draft with `apkSize: 0`.
4. Commit generated metadata and push normally, then run `.\gradlew.bat webPush`. For an Android-only release, first compare `downloadPage/` against the source of the current Pages production deployment. If there are pending website changes, build the site from the deployed source in a separate checkout with the new generated `downloads/latest.json`. Confirm deployment succeeds to the production project/branch. Avoid a separate duplicate website build.
5. Check **the primary domain only** by default: `latest.json` has the expected version, notes and download URL; the versioned download responds successfully with the expected size (HEAD or one small Range request is enough). No mandatory full APK download, browser screenshot or historical-file sweep.
6. Record the artifact, commits, deployment and checks in `docs/releases/<version>.md`. Add it to the [release archive](releases/README.md), update the [current release link](README.md#发布记录), and put outstanding device checks in [device acceptance](device-acceptance.md). Fold known evidence into the metadata commit where practical; use at most one necessary documentation closeout commit, push it, and leave the tree clean.

## Extra verification only when relevant

- Signing key, signing configuration, build toolchain or installation issues: verify the package and certificate, comparing to a previous release when needed.
- APK upload, R2 binding, download Worker, cache or metadata-generation changes: verify the affected object/alias and full hash or Range behavior.
- Domain/CDN/routing changes or discrepancies: compare the affected domains and deployment URL.
- Archive handling changes: check the relevant historical download(s).
- User-requested full audit: run the explicitly requested expanded checks.

`webDist` uses the build-tools version selected by AGP. After `apksigner verify` succeeds, require exactly one certificate SHA-256 record matching the configured release certificate. `WebRelease.kt` accepts the `Signer #n` (36.0.0) and `V2 Signer:` (37.0.0) formats. Check future format changes against a signed APK and `WebReleaseTest`; extra or ambiguous certificate records must fail closed.

APK VCS metadata can change the bytes when Git HEAD changes. Once published, a different artifact requires a new version and code. Keep the verified bytes, URL and fingerprint together.
