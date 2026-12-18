<script lang="ts">
  import { english, gameName } from '../../i18n/locale';
  import { t } from '../../i18n/locale';
  import type { Snippet } from 'svelte';
  import BulkDownloadBar from '../BulkDownloadBar.svelte';
  import type { CategoryPage } from '../searchApi';
  import type { SearchAliasResolution } from '../../nav/searchAliases';
  import type { Status } from '../searchTypes';

  let {
    audioOnly,
    status,
    categoryCount,
    allCategoryCount,
    categoryShowAllResults,
    categoryGroupingLoading,
    categoryGroupingError,
    categoryIncludeSubcats,
    categorySelectionEnabled,
    selectedCategoriesOnPage,
    selectedCategoriesTotal,
    categoryStatusText,
    categoryDownloading,
    downloadConcurrency,
    aliasNotice,
    pivotCharacter = null,
    onSearchTerm,
    onPivotVoice,
    onPivotImages,
    onSelectPage,
    onClearAllSelections,
    onDownloadCategories,
    onCancelCategories,
    onConcurrencyChange,
    onSetCategoryShowAllResults,
    onToggleIncludeSubcats,
    children,
  }: {
    audioOnly: boolean;
    status: Status;
    categoryCount: number;
    allCategoryCount: number;
    categoryShowAllResults: boolean;
    categoryGroupingLoading: boolean;
    categoryGroupingError: string;
    categoryIncludeSubcats: boolean;
    categorySelectionEnabled: boolean;
    selectedCategoriesOnPage: number;
    selectedCategoriesTotal: number;
    categoryStatusText: string;
    categoryDownloading: boolean;
    downloadConcurrency: number;
    aliasNotice: SearchAliasResolution | null;
    pivotCharacter?: CategoryPage | null;
    onSearchTerm: (term: string) => void;
    onPivotVoice: (charName: string) => void;
    onPivotImages: (charName: string) => void;
    onSelectPage: (selected: boolean) => void;
    onClearAllSelections: () => void;
    onDownloadCategories: () => void;
    onCancelCategories: () => void;
    onConcurrencyChange: (value: number) => void;
    onSetCategoryShowAllResults: (value: boolean) => void;
    onToggleIncludeSubcats: () => void;
    children: Snippet;
  } = $props();

  let pageAllSelected = $derived(categoryCount > 0 && selectedCategoriesOnPage === categoryCount);
  let selectionInfo = $derived.by(() => {
    if (!selectedCategoriesTotal) return $english ? `Available here: ${categoryCount}` : `本页可选 ${categoryCount} 个分类`;
    const split = selectedCategoriesOnPage > 0 && selectedCategoriesOnPage !== selectedCategoriesTotal;
    if ($english) return split ? `Selected ${selectedCategoriesTotal} across pages, including ${selectedCategoriesOnPage} here` : `Categories selected: ${selectedCategoriesTotal}`;
    return split ? `共选 ${selectedCategoriesTotal} 个分类，本页占 ${selectedCategoriesOnPage} 个` : `已选 ${selectedCategoriesTotal} 个分类`;
  });
</script>

<div class={`category-workbench ${categorySelectionEnabled && status === 'ready' ? 'has-rail' : ''}`}>
  <section class="category-results-pane">
    {#if pivotCharacter && status !== 'idle'}
      <div class="character-pivot-bar" role="region" aria-label={`直达角色 ${$gameName(pivotCharacter.title)}`}>
        <div class="character-pivot-lead">
          {#if pivotCharacter.thumbnail}
            <img class="character-pivot-avatar" src={pivotCharacter.thumbnail} alt="" loading="lazy" decoding="async" width="28" height="28">
          {/if}
          <span>{$t('assetAgents')}<strong>「{$gameName(pivotCharacter.title)}」</strong></span>
        </div>
        <div class="character-pivot-actions">
          <button class="character-pivot-pill is-primary" type="button" disabled={categoryDownloading} onclick={() => onPivotVoice(pivotCharacter.title)}>
            <iconify-icon icon="lucide:audio-lines" aria-hidden="true"></iconify-icon>
            <span>{$t('assetListenToVoiceLines')}</span>
          </button>
          <button class="character-pivot-pill" type="button" disabled={categoryDownloading} onclick={() => onPivotImages(pivotCharacter.title)}>
            <iconify-icon icon="lucide:images" aria-hidden="true"></iconify-icon>
            <span>{$t('assetFindArtworkAndAudio')}</span>
          </button>
        </div>
      </div>
    {/if}
    {#if aliasNotice && (status === 'ready' || status === 'empty')}
      <div class="alias-notice" role="status">
        <iconify-icon icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
        <span>{$english ? `“${aliasNotice.from}” matches` : `已将「${aliasNotice.from}」匹配为`}</span>
        <button class="search-tool search-suggestion alias-term" type="button" onclick={() => onSearchTerm(aliasNotice.primary)}>{aliasNotice.primary}</button>
        {#if aliasNotice.alternates.length > 0}
          <span class="alias-alt-label">{$t('assetRelated')}</span>
          {#each aliasNotice.alternates as alt (alt)}
            <button class="search-tool search-suggestion" type="button" onclick={() => onSearchTerm(alt)}>{alt}</button>
          {/each}
        {/if}
      </div>
    {/if}
    {#if status === 'ready'}
      <div class="category-result-toolbar">
        <div class="result-meta">
          {$english ? 'Categories: ' : '本页显示 '}<strong>{categoryCount.toLocaleString()}</strong>{$english ? '' : ' 个分类'}
          {#if !categoryShowAllResults && allCategoryCount !== categoryCount}
            <span class="category-meta-muted">{$english ? 'All' : '全部'} {allCategoryCount.toLocaleString()}</span>
          {/if}
        </div>
        {#if allCategoryCount > 1}
          <div class="category-view-control">
            <div class="category-view-toggle" role="group" aria-label={$t('assetCategoryVisibility')}>
              <button class:active={categoryShowAllResults && !categoryGroupingLoading} aria-pressed={categoryShowAllResults && !categoryGroupingLoading} type="button" disabled={categoryDownloading} onclick={() => onSetCategoryShowAllResults(true)}>{categoryGroupingLoading ? $t('assetClearFilter') : $t('assetShowAll')}</button>
              <button class:active={!categoryShowAllResults} aria-pressed={!categoryShowAllResults} type="button" title={$t('assetHideCategoriesAlreadyIncludedByA')} disabled={categoryGroupingLoading || categoryDownloading} onclick={() => onSetCategoryShowAllResults(false)}>{categoryGroupingLoading ? $t('assetCheckingHierarchy') : $t('assetFilterByHierarchy')}</button>
            </div>
            <span class="category-view-hint">{$t('assetHideCategoriesAlreadyIncludedByA')}</span>
          </div>
        {/if}
      </div>
      {#if categoryGroupingLoading}
        <p class="category-grouping-note" role="status">{$t('assetCheckingCategoryRelationshipsResultsAreReady')}</p>
      {:else if categoryGroupingError}
        <div class="category-grouping-note" role="status">
          <span>{categoryGroupingError}</span> <span>{$english ? 'Showing all results' : '当前显示全部结果'}</span>
          <button class="search-tool" type="button" disabled={categoryDownloading} onclick={() => onSetCategoryShowAllResults(false)}>{$t('assetRetry')}</button>
        </div>
      {/if}
    {/if}

    {#if status === 'idle'}
      <div class="search-idle-hint">
        <div class="search-idle-head">
          <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
          <div class="search-idle-copy">
            <strong>{audioOnly ? $t('assetDownloadAudioByCategory') : $t('assetDownloadWikiCategoriesAsZip')}</strong>
            <p>{$t('assetBrowseSubcategoriesPreviewFilesAndSelect')}</p>
          </div>
        </div>
        <div class="scenario-grid">
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('角色')}>
            <iconify-icon icon="lucide:user-square-2" aria-hidden="true"></iconify-icon>
            <span><strong>{$t('assetAgentArtwork')}</strong><small>{$t('assetDownloadAssetsByAgent')}</small></span>
          </button>
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('语音')}>
            <iconify-icon icon="lucide:volume-2" aria-hidden="true"></iconify-icon>
            <span><strong>{$t('assetVoiceAndAudio')}</strong><small>{$t('assetFindVoiceAndAudioCategories')}</small></span>
          </button>
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('时装')}>
            <iconify-icon icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
            <span><strong>{$t('assetOutfitsAndWallpapers')}</strong><small>{$t('assetDownloadOutfitsAndWallpapers')}</small></span>
          </button>
        </div>
      </div>
    {:else}
      {@render children()}
    {/if}
  </section>

  {#if categorySelectionEnabled && status === 'ready'}
    <aside class="category-download-rail">
      <BulkDownloadBar
        variant="rail"
        title={audioOnly ? $t('assetAudioCategories') : $t('assetCategoryZip')}
        info={selectionInfo}
        progress={categoryStatusText}
        allSelected={pageAllSelected}
        disabled={selectedCategoriesTotal === 0}
        downloading={categoryDownloading}
        concurrency={downloadConcurrency}
        selectedCount={selectedCategoriesTotal}
        downloadingLabel={$t('assetCreatingZip')}
        includeSubcats={categoryIncludeSubcats}
        showIncludeSubcats={true}
        clearAllEnabled={selectedCategoriesTotal > 0}
        onToggleAll={() => onSelectPage(!pageAllSelected)}
        onClearAll={onClearAllSelections}
        onDownload={onDownloadCategories}
        onCancel={onCancelCategories}
        onConcurrencyChange={onConcurrencyChange}
        {onToggleIncludeSubcats}
      />
    </aside>
  {/if}
</div>

<style>
  .category-result-toolbar { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 10px; }
  .category-result-toolbar .result-meta { margin: 4px 0 0; font-variant-numeric: tabular-nums; }
  .category-meta-muted { color: var(--muted-foreground); font-weight: 400; margin-left: 6px; }
  .category-view-control { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; flex-shrink: 0; }
  .category-view-toggle { display: inline-flex; align-items: center; gap: 2px; padding: 2px; border: 1px solid var(--border); border-radius: var(--radius-md); background: var(--surface-subtle); flex-shrink: 0; }
  .category-view-toggle button { min-height: 28px; border: 0; border-radius: var(--radius-sm); padding: 4px 10px; background: transparent; color: var(--muted-foreground); font: inherit; font-size: 0.75rem; cursor: pointer; transition: background-color 0.15s ease, color 0.15s ease; }
  .category-view-toggle button:hover:not(:disabled) { color: var(--foreground); }
  .category-view-toggle button:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }
  .category-view-toggle button.active { background: var(--card); color: var(--foreground); font-weight: 600; box-shadow: 0 1px 2px oklch(0 0 0 / 0.06); }
  .category-view-toggle button:disabled { cursor: default; opacity: 0.6; }
  .category-view-hint { font-size: 0.6875rem; color: var(--muted-foreground); line-height: 1.3; }
  .category-grouping-note { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; margin: 0 0 10px; font-size: 0.75rem; color: var(--muted-foreground); }

  @media (max-width: 640px) {
    .category-result-toolbar { align-items: flex-start; flex-direction: column; }
    .category-view-control { width: 100%; align-items: flex-start; }
    .category-view-toggle { width: 100%; }
    .category-view-toggle button { flex: 1; min-height: 34px; }
  }
</style>
