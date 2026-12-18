<script lang="ts">
  import { english, gameName } from '../../i18n/locale';
  import { t } from '../../i18n/locale';
  import type { Snippet } from 'svelte';
  import BulkDownloadBar from '../BulkDownloadBar.svelte';
  import type { CategoryPage } from '../searchApi';
  import type { SearchAliasResolution } from '../../nav/searchAliases';
  import type { ProfileValue, Status } from '../searchTypes';

  let {
    status,
    assetsMode,
    resultSuggestion,
    totalHits,
    fileSelectionEnabled,
    fileDetailsStatus,
    fileCount,
    selectedFilesOnPage,
    selectedFilesTotal,
    zipProgress,
    zipDownloading,
    downloadConcurrency,
    aliasNotice,
    pivotCharacter = null,
    onSuggestion,
    onSearchTerm,
    onSwitchProfile,
    onPivotVoice,
    onPivotImages,
    onPivotCategory,
    onSelectPage,
    onClearAllSelections,
    onDownloadFiles,
    onRetry,
    onCancelFiles,
    onConcurrencyChange,
    children,
  }: {
    status: Status;
    assetsMode: boolean;
    resultSuggestion: string;
    totalHits: number;
    fileSelectionEnabled: boolean;
    fileDetailsStatus: 'idle' | 'loading' | 'error';
    fileCount: number;
    selectedFilesOnPage: number;
    selectedFilesTotal: number;
    zipProgress: string;
    zipDownloading: boolean;
    downloadConcurrency: number;
    aliasNotice: SearchAliasResolution | null;
    pivotCharacter?: CategoryPage | null;
    onSuggestion: (value: string) => void;
    onSearchTerm: (term: string) => void;
    onSwitchProfile: (profile: ProfileValue) => void;
    onPivotVoice: (charName: string) => void;
    onPivotImages: (charName: string) => void;
    onPivotCategory: (charName: string) => void;
    onSelectPage: (selected: boolean) => void;
    onClearAllSelections: () => void;
    onDownloadFiles: () => void;
    onRetry: () => void;
    onCancelFiles: () => void;
    onConcurrencyChange: (value: number) => void;
    children: Snippet;
  } = $props();

  let loadingDetails = $derived(assetsMode && fileDetailsStatus === 'loading' && fileCount === 0);
  let pageAllSelected = $derived(fileCount > 0 && selectedFilesOnPage === fileCount);
  let selectionInfo = $derived.by(() => {
    if (!selectedFilesTotal) {
      if (loadingDetails) return $english ? 'Loading files…' : '正在加载文件…';
      return $english ? `Available here: ${fileCount}` : `本页可选 ${fileCount} 个文件`;
    }
    const split = selectedFilesOnPage > 0 && selectedFilesOnPage !== selectedFilesTotal;
    if ($english) return split ? `Selected ${selectedFilesTotal} across pages, including ${selectedFilesOnPage} here` : `Files selected: ${selectedFilesTotal}`;
    return split ? `共选 ${selectedFilesTotal} 个文件，本页占 ${selectedFilesOnPage} 个` : `已选 ${selectedFilesTotal} 个文件`;
  });
</script>

<div class={`wiki-workbench ${status === 'ready' && fileSelectionEnabled ? 'has-rail' : ''}`}>
  <section class="wiki-results-pane">
    {#if pivotCharacter && status !== 'idle'}
      <div class="character-pivot-bar" role="region" aria-label={`直达角色 ${$gameName(pivotCharacter.title)}`}>
        <div class="character-pivot-lead">
          {#if pivotCharacter.thumbnail}
            <img class="character-pivot-avatar" src={pivotCharacter.thumbnail} alt="" loading="lazy" decoding="async" width="28" height="28">
          {/if}
          <span>{$t('assetAgents')}<strong>「{$gameName(pivotCharacter.title)}」</strong></span>
        </div>
        <div class="character-pivot-actions">
          <button class="character-pivot-pill is-primary" type="button" disabled={zipDownloading} onclick={() => onPivotVoice(pivotCharacter.title)}>
            <iconify-icon icon="lucide:audio-lines" aria-hidden="true"></iconify-icon>
            <span>{$t('assetListenToVoiceLines')}</span>
          </button>
          {#if !assetsMode}
            <button class="character-pivot-pill" type="button" disabled={zipDownloading} onclick={() => onPivotImages(pivotCharacter.title)}>
              <iconify-icon icon="lucide:images" aria-hidden="true"></iconify-icon>
              <span>{$t('assetFindArtworkAndAudio')}</span>
            </button>
          {/if}
          <button class="character-pivot-pill" type="button" disabled={zipDownloading} onclick={() => onPivotCategory(pivotCharacter.title)}>
            <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
            <span>{$t('assetDownloadByCategory')}</span>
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
      <div class="result-meta metadata-row">
        <span>{$english ? 'Results: ' : '找到 '}<strong>{totalHits.toLocaleString()}</strong>{$english ? '' : ' 条结果'}</span>
        {#if resultSuggestion}
          <span>{$english ? 'Related: ' : '相关搜索：'}<button class="search-tool search-suggestion" type="button" onclick={() => onSuggestion(resultSuggestion)}>{resultSuggestion}</button></span>
        {/if}
        {#if assetsMode}
          <span role="status">
            {#if fileDetailsStatus === 'loading'}{$english ? 'Loading file URLs…' : '正在读取文件地址…'}
            {:else if fileDetailsStatus === 'error'}{$english ? 'Could not load file URLs' : '文件地址加载失败'}
            {:else if fileCount === 0}{$english ? 'No files available on this page' : '本页暂无可下载文件'}
            {/if}
          </span>
          {#if fileDetailsStatus === 'error'}<button class="search-tool search-suggestion" type="button" disabled={zipDownloading} onclick={onRetry}>{$t('assetRetry')}</button>{/if}
        {/if}
      </div>
    {/if}

    {#if status === 'idle'}
      <div class="search-idle-hint">
        <div class="search-idle-head">
          <iconify-icon icon={assetsMode ? 'lucide:images' : 'lucide:book-open'} aria-hidden="true"></iconify-icon>
          <div class="search-idle-copy">
            <strong>{assetsMode ? $t('assetFindAndDownloadWikiAssets') : $t('assetSearchTheStrinovaWiki')}</strong>
            <p>{assetsMode ? $t('assetPreviewAudioAndArtworkThenSelect') : $t('assetSearchAgentProfilesWeaponStatsAnd')}</p>
          </div>
        </div>
        <div class="scenario-grid">
          {#if assetsMode}
            <button class="scenario-card" type="button" onclick={() => onSuggestion('立绘')}>
              <iconify-icon icon="lucide:image" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetArtworkAndOutfits')}</strong><small>{$t('assetFindAgentPortraitsAndOutfits')}</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('BGM')}>
              <iconify-icon icon="lucide:music" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetMusic')}</strong><small>{$t('assetPreviewAndDownloadAudio')}</small></span>
            </button>
            <button class="scenario-card is-accent" type="button" onclick={() => onSwitchProfile('categoryDownload')}>
              <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetCategoryZipLabel')}</strong><small>{$t('assetDownloadAnEntireCategory')}</small></span>
            </button>
          {:else}
            <button class="scenario-card" type="button" onclick={() => onSuggestion('超弦体')}>
              <iconify-icon icon="lucide:users" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetAgentIndex')}</strong><small>{$t('assetViewProfilesAndSkills')}</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('武器')}>
              <iconify-icon icon="lucide:crosshair" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetWeaponStats')}</strong><small>{$t('assetExplorePrimaryWeaponsAndStats')}</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('地图')}>
              <iconify-icon icon="lucide:map" aria-hidden="true"></iconify-icon>
              <span><strong>{$t('assetMapGuides')}</strong><small>{$t('assetExploreMapsAndModes')}</small></span>
            </button>
          {/if}
        </div>
      </div>
    {:else}
      {@render children()}
    {/if}
  </section>

  {#if status === 'ready' && fileSelectionEnabled}
    <aside class="wiki-download-rail">
      <BulkDownloadBar
        variant="rail"
        title={$t('assetBatchDownload')}
        info={selectionInfo}
        progress={zipProgress}
        allSelected={pageAllSelected}
        disabled={selectedFilesTotal === 0}
        loading={loadingDetails}
        downloading={zipDownloading}
        concurrency={downloadConcurrency}
        selectedCount={selectedFilesTotal}
        downloadingLabel={$t('assetCreatingZip')}
        clearAllEnabled={selectedFilesTotal > 0}
        onToggleAll={() => onSelectPage(!pageAllSelected)}
        onClearAll={onClearAllSelections}
        onDownload={onDownloadFiles}
        onCancel={onCancelFiles}
        {onConcurrencyChange}
      />
    </aside>
  {/if}
</div>
