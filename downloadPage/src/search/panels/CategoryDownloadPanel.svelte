<script lang="ts">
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
    if (selectedCategoriesTotal === 0) return `本页 ${categoryCount} 个分类可选`;
    const parts = [`已选 ${selectedCategoriesTotal} 个分类`];
    if (selectedCategoriesOnPage > 0 && selectedCategoriesOnPage !== selectedCategoriesTotal) {
      parts.push(`本页 ${selectedCategoriesOnPage}`);
    }
    if (categoryIncludeSubcats) parts.push('含子分类');
    return parts.join(' · ');
  });
</script>

<div class={`category-workbench ${categorySelectionEnabled && status === 'ready' ? 'has-rail' : ''}`}>
  <section class="category-results-pane">
    {#if pivotCharacter && status !== 'idle'}
      <div class="character-pivot-bar" role="region" aria-label={`直达角色 ${pivotCharacter.title}`}>
        <div class="character-pivot-lead">
          {#if pivotCharacter.thumbnail}
            <img class="character-pivot-avatar" src={pivotCharacter.thumbnail} alt="" loading="lazy" decoding="async" width="28" height="28">
          {/if}
          <span>直达角色<strong>「{pivotCharacter.title}」</strong></span>
        </div>
        <div class="character-pivot-actions">
          <button class="character-pivot-pill is-primary" type="button" disabled={categoryDownloading} onclick={() => onPivotVoice(pivotCharacter.title)}>
            <iconify-icon icon="lucide:audio-lines" aria-hidden="true"></iconify-icon>
            <span>听语音与台词</span>
          </button>
          <button class="character-pivot-pill" type="button" disabled={categoryDownloading} onclick={() => onPivotImages(pivotCharacter.title)}>
            <iconify-icon icon="lucide:images" aria-hidden="true"></iconify-icon>
            <span>搜立绘/音频素材</span>
          </button>
        </div>
      </div>
    {/if}
    {#if aliasNotice && (status === 'ready' || status === 'empty')}
      <div class="alias-notice" role="status">
        <iconify-icon icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
        <span>已将「{aliasNotice.from}」匹配为</span>
        <button class="search-tool search-suggestion alias-term" type="button" onclick={() => onSearchTerm(aliasNotice.primary)}>{aliasNotice.primary}</button>
        {#if aliasNotice.alternates.length > 0}
          <span class="alias-alt-label">相关：</span>
          {#each aliasNotice.alternates as alt (alt)}
            <button class="search-tool search-suggestion" type="button" onclick={() => onSearchTerm(alt)}>{alt}</button>
          {/each}
        {/if}
      </div>
    {/if}
    {#if status === 'ready'}
      <div class="category-result-toolbar">
        <div class="result-meta">
          本页显示 <strong>{categoryCount.toLocaleString()}</strong> 个分类
          {#if !categoryShowAllResults && allCategoryCount !== categoryCount}
            <span class="category-meta-muted">全部 {allCategoryCount.toLocaleString()}</span>
          {/if}
        </div>
        {#if allCategoryCount > 1}
          <div class="category-view-control">
            <div class="category-view-toggle" role="group" aria-label="本页分类显示范围">
              <button class:active={categoryShowAllResults && !categoryGroupingLoading} aria-pressed={categoryShowAllResults && !categoryGroupingLoading} type="button" disabled={categoryDownloading} onclick={() => onSetCategoryShowAllResults(true)}>{categoryGroupingLoading ? '取消筛选' : '全部显示'}</button>
              <button class:active={!categoryShowAllResults} aria-pressed={!categoryShowAllResults} type="button" title="折叠已包含在父分类中的子分类" disabled={categoryGroupingLoading || categoryDownloading} onclick={() => onSetCategoryShowAllResults(false)}>{categoryGroupingLoading ? '正在核对层级…' : '按层级筛选'}</button>
            </div>
            <span class="category-view-hint">折叠已包含在父分类中的子分类</span>
          </div>
        {/if}
      </div>
      {#if categoryGroupingLoading}
        <p class="category-grouping-note" role="status">正在核对本页分类关系，结果仍可使用。</p>
      {:else if categoryGroupingError}
        <div class="category-grouping-note" role="status">
          {categoryGroupingError} · 当前显示全部结果
          <button class="search-tool" type="button" disabled={categoryDownloading} onclick={() => onSetCategoryShowAllResults(false)}>重试</button>
        </div>
      {/if}
    {/if}

    {#if status === 'idle'}
      <div class="search-idle-hint">
        <div class="search-idle-head">
          <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
          <div class="search-idle-copy">
            <strong>{audioOnly ? '按语音分类批量打包音频' : '按 Wiki 分类批量打包素材 ZIP'}</strong>
            <p>可展开子分类树、在线预览分类内文件，并勾选多个分类一次打包下载。</p>
          </div>
        </div>
        <div class="scenario-grid">
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('角色')}>
            <iconify-icon icon="lucide:user-square-2" aria-hidden="true"></iconify-icon>
            <span><strong>角色立绘分类</strong><small>按角色相关分类整包打包</small></span>
          </button>
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('语音')}>
            <iconify-icon icon="lucide:volume-2" aria-hidden="true"></iconify-icon>
            <span><strong>语音音频分类</strong><small>查找语音与音频素材分类</small></span>
          </button>
          <button class="scenario-card" type="button" onclick={() => onSearchTerm('时装')}>
            <iconify-icon icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
            <span><strong>时装壁纸分类</strong><small>批量获取时装与壁纸资源</small></span>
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
        title={audioOnly ? '语音分类打包' : '分类打包'}
        info={selectionInfo}
        progress={categoryStatusText}
        allSelected={pageAllSelected}
        disabled={selectedCategoriesTotal === 0}
        downloading={categoryDownloading}
        concurrency={downloadConcurrency}
        selectedCount={selectedCategoriesTotal}
        downloadingLabel="打包中…"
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
