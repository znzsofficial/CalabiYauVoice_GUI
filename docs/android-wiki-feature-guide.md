# Android Wiki Feature Guide

This document records the conventions used by native Android Wiki pages. Use it when adding or refactoring pages under `androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki`.

## Goals

- Keep native Wiki pages predictable to maintain.
- Separate network/cache, parsing, data models, API orchestration, and UI.
- Make parser failures diagnosable because BWiki HTML is not a stable API.
- Prefer small page-specific implementations over a new generic abstraction unless at least two pages benefit immediately.

## Standard Package Layout

Most native Wiki features should use this layout:

```text
feature/wiki/<feature>/
├── <Feature>Screen.kt
├── api/
│   └── <Feature>Api.kt
├── model/
│   └── <Feature>Models.kt
├── parser/
│   └── <Feature>Parsers.kt
└── source/
    └── <Feature>RemoteSource.kt
```

Use shorter layouts only for genuinely tiny pages. If a file starts mixing network requests, parsing, models, and UI, split it before adding more behavior.

## Responsibilities

### `model`

- Contains immutable data classes and page constants.
- Keep UI-only state out of model files.
- Prefer explicit page objects such as `AchievementPage` or `PlayerLevelPage` over raw lists when the page has metadata, source URL, notes, or sections.
- If the screen uses `ApiResourceContent`, define what "empty" means in the screen with `isDataEmpty` when the model is not a `Collection` or `Map`.

### `source`

- Owns remote access and disk cache keys.
- Returns a validated model or source data with cache metadata. `WikiParseSource.readHtml` requires an explicit `acceptHtml` predicate for network, fallback and disk-only reads. Only a page with a known migration may opt into `legacyDiskTitles` (a former title or `null` for a missing field). A malformed title is rejected even on disk. New responses must match the current title.
- For a named article whose parsed content must pass validation before replacing disk data, use `WikiParseSource.readArticle`. It checks the response title and passes the validated model and cache metadata to the caller. `WikiArticleRequest` defaults to `wikitext|text`; use `prop = "text"` when only rendered HTML is required. A fresh dual-view response must supply both views; legacy disk formats can still be accepted by the page parser.
- Do not use `WikiParseSource` for non-standard requests such as `action=ask`, `allmessages`, custom voting APIs, or `parse&text=...` unless its contract is expanded deliberately.
- Cache keys must be stable and versioned when parser behavior changes in a way that can make old cached payloads invalid.

For a single article, use [ReadableWikiArticle](../androidApp/src/main/kotlin/com/nekolaska/calabiyau/feature/wiki/ReadableWikiArticle.kt) with `WikiArticleApi`. The parser returns `ParsedWikiPage(value, readable, complete)`. Verify the identities and sections declared in the same response. A valid shorter revision may replace an older, larger catalog. A missing section, malformed row or ambiguous identity must not replace a complete copy. If no usable copy exists, readable partial results carry `isPartial` for display and remain retryable; they are excluded from both disk and memory publication. Unreadable pages report a parse failure. A fallback keeps the original cache age.

[CatalogPublicationTest](../androidApp/src/test/kotlin/com/nekolaska/calabiyau/feature/wiki/CatalogPublicationTest.kt) covers achievements, imprints, friend items, submissions, memes, oaths and player levels. It combines small versioned examples with local HTML snapshots when available. The achievement and imprint readers share `CatalogGalleries.kt`. Oath table headers and tab targets identify sections and characters. Player levels merge experience records by level and validate rewards separately. Keep those domain rules in the corresponding parser.

### `parser`

- Converts raw HTML/wikitext into model objects.
- Must not perform network requests.
- For catalog descriptions and effect text, use `HtmlText.detail(element)` on the value node. Keep explicit `<br>` breaks (two breaks leave an empty line), block boundaries, and inline text together. Use `preserveTextLines = true` for source fields that carry literal newlines, such as Lua descriptions. Names, filter keys and table headers still use compact text. Existing raw HTML/Lua disk caches can be parsed again without migration.
- Resolve images and other dependencies through API/source after parsing. Optional cover art can load independently after the readable content has been published, as in the story and game history indexes. Offline parser audits must never trigger network calls.
- Should tolerate missing optional fields.
- Should not throw for normal content drift; return partial data when possible.
- Use parser diagnostics for list-like pages where missing content is likely.
- Prefer small extraction helpers over one long selector-heavy function.
- Avoid relying on a single CSS class when the same content can appear as gallery boxes, plain `a.image`, tabs, or tables.

Parser robustness checklist:

- Android and the desktop JVM have different regex engines. Compile fixed patterns once in their owning parser, not for each Wiki row, text node, or keystroke. Use `Regex.escape` for dynamic literal names; don't keep an unbounded map of player-entered patterns. Keep domain-specific capture groups and the distinction between `find` and `matchEntire` at the call site.
- Use `htmlHeadingLevel()` for Jsoup headings and `collapseWikiWhitespace()` for collapsing a run of whitespace without trimming the span's edges. `withoutWikiComments()` ignores unpublished markup, including a trailing unclosed comment. For mode articles `readWikiTableDeclaration` reads `{|`, `|-` and `|}` as line markers, not a multi-line regex. Activity tables use `ActivityDetailTables` to check row and cell shapes, free/paid captions and declared reward quantities against the same revision.
- `python scripts/check_android_icu_regex.py` checks directly recoverable Kotlin pattern literals from Android and its shared source sets against host ICU (Windows/Linux; no Gradle or Wiki access). It reports skipped dynamic expressions separately. [CI](../.github/workflows/android-regex.yml) runs this syntax check on affected paths; parser fixtures verify *what matches*, and `ActivityDetailAndroidTest` runs the real activity parser on ART. A successful host check isn't device acceptance. See [device acceptance](device-acceptance.md).
- Skip page chrome or intro images that appear before the first content heading when appropriate.
- Deduplicate by stable IDs such as file name, page title, item name plus section, or URL.
- Normalize whitespace in captions and text fields.
- Treat `srcset`, `data-src`, and `src` carefully. Do not store thumbnail URLs as original image URLs unless thumbnails are the intended data.
- Support protocol-relative URLs (`//...`) and site-relative URLs (`/...`) when extracting direct links.
- For image pages, prefer direct original URLs from HTML only when they are not `/thumb/`; otherwise fall back to `imageinfo`.

### `api`

- Orchestrates memory cache, source fetch, parsing, image URL resolution, and `ApiResult` mapping.
- Runs network and parse work on `Dispatchers.IO`.
- Registers memory caches with `MemoryCacheRegistry` when local API-level caches are used.
- Returns `ApiResult.Success` with `isOffline` and `cacheAgeMs` from the source result.
- Returns `ApiResult.Error` with meaningful `ErrorKind` values.

Every `imageinfo` request needs `redirects=1`. A single-file lookup can read the returned page directly. For a batch use `fetchBatchImageUrls`: it follows normalized titles and redirects to `query.pages` and indexes the resolved URL under the requested name too. For example, `武器-大剑.png` resolves to `武器外观图鉴 15701001.png`.

Typical API flow:

```kotlin
object ExampleApi : CachedWikiApi<ExamplePage>("ExampleApi") {
    override suspend fun fetchFromCache(): ApiResult<ExamplePage> =
        ioApiCall("读取缓存失败") { parseSource(ExampleSource.readCache()) }

    override suspend fun fetchFromNetwork(forceRefresh: Boolean): ApiResult<ExamplePage> =
        ioApiCall("获取资料失败") { parseSource(ExampleSource.fetch(forceRefresh)) }

    // parseSource preserves offline metadata and rejects incomplete source documents.
    // Source validates content before disk publication; see BeginnerGuideRemoteSource.
}
```

For stale-while-revalidate screens, the cache prefetch may populate API memory cache before the network validation starts. The validation fetch must therefore pass `allowMemoryCache = false`, otherwise it can be short-circuited by the cached prefetch result and never verify fresh data.

### `Screen`

- Owns UI state only: filters, selected tabs, dialogs, preview targets, selected section, etc.
- Use `rememberLoadState` and `ApiResourceContent` for standard API-backed pages.
- For cache-first pages, use `rememberLoadState(initial, cachedFetch, fetch)` and make the validation fetch bypass API memory cache.
- Provide `isDataEmpty` for page model objects; the default only treats `null`, `Collection`, and `Map` as empty.
- Use `BackNavButton`, `RefreshActionButton`, and `OpenWikiActionButton` for top app bar actions.
- Use `WikiListSkeleton` or page-specific skeletons for initial loading, not a spinner-only state, when the page is list-heavy.
- Use `ImagePreviewDialog` and `PreviewImage` for ordinary URL/URI image previews.
- Keep special image preview/save flows local only when the feature has custom confirmation, bitmap data, or non-standard storage behavior.

## UI Conventions

- Top app bar actions should use shared components: `RefreshActionButton` and `OpenWikiActionButton`.
- Do not replace content-level actions with top-bar components. For example, a card's external-link icon or random button has different semantics.
- `Modifier` should be the first parameter for reusable composables when practical.
- Prefer stable Lazy keys: URL, page title, item ID, or a section name plus item name.
- Avoid large top statistic cards unless they add decision-making value.
- Do not put long, flat lists on the Hub home page. Prefer second-level aggregate pages.

## Gallery Pages

Gallery-like pages include wallpapers, stickers, and comics. Their parser must handle several shapes:

- Plain `a.image` links.
- MediaWiki `li.gallerybox` entries.
- `resp-tabs` panes.
- Bootstrap-like tab panes.
- Mixed panes that contain both `gallerybox` entries and standalone images.

Gallery metadata conventions:

- `caption`: primary display title.
- `description`: secondary text such as sticker flavor text.
- `obtainMethod`: acquisition source parsed separately from sticker gallery text.
- `directImageUrl`: optional URL parsed directly from HTML. If it is absent or points to a thumbnail, resolve via `imageinfo` in the API layer.

## Cache Conventions

- Disk cache belongs in `source` through `OfflineCache` or `WikiParseSource`.
- Memory cache belongs in `api` and must be registered with `MemoryCacheRegistry`.
- If parsed output depends on secondary requests, cache those secondary requests too. Gallery image URL resolution is the common example.
- Use versioned cache keys when cached HTML or wikitext can produce invalid output after a parser change.

Cache-first screen pattern:

```kotlin
val state = rememberLoadState(
    initial = ExamplePage.EMPTY,
    cachedFetch = { ExampleApi.fetch(cacheOnly = true) },
    fetch = { force -> ExampleApi.fetch(forceRefresh = force, allowMemoryCache = false) }
)
```

The `cacheOnly` path must not perform network requests, including secondary requests such as `imageinfo` or module wikitext. If secondary data is unavailable in disk cache, return partial data or an empty secondary map and let the validation fetch fill it.

## Error Handling

- Network/cache miss: `ErrorKind.NETWORK`.
- HTML/wikitext found but no expected content: `ErrorKind.NOT_FOUND`.
- Unexpected parser or schema issue: `ErrorKind.PARSE` when identifiable, otherwise `toErrorKind()`.
- Keep user messages specific enough to identify the failing feature.

## Standardization Opportunities

Before creating another sheet, save dialog or selection state, check the implemented primitives in
[`android-wiki-ui-architecture.md`](android-wiki-ui-architecture.md): `WikiScrollableSheet` for short
details, `WikiContentSheet` for lazy long content, `WikiSelectionSheet` / `SelectionOptionRow`,
`DetailField`, `CatalogEmptyResults`, `ConfirmImageSaveDialog`, and `rememberSectionSelection`.
Keep quality meanings, filtering/grouping and mutation retry policy in the owning feature.
Complex read/write orchestration can use a small injectable feature state holder; do not put it in
a generic UI component or route every screen through a large configurable base page.

Existing building blocks include `ReadableWikiArticle` / `WikiArticleApi`, `CachedWikiApi` / `KeyedCachedWikiApi`, page-specific parser fixtures, explicit `isDataEmpty`, and shared rich-text parsing/rendering for beginner and mechanics pages.

Potential follow-up: reuse a parsed document within one validated request if profiling demonstrates useful savings. Preserve both publication/read validation and per-page contracts; do not introduce a global DOM cache or a universal configurable page framework. Broader module extraction is optional, not an unfinished release task. See [current architecture](android-architecture.md) and [device acceptance](device-acceptance.md).
