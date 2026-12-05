<script lang="ts">
  import type { Snippet } from 'svelte';
  import BulkDownloadBar from '../BulkDownloadBar.svelte';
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
    onSearchTerm,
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
    onSearchTerm: (term: string) => void;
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
    {#if aliasNotice && (status === 'ready' || status === 'empty')}
      <div class="alias-notice" role="status">
        <iconify-icon icon="lucide:sparkles"></iconify-icon>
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
          <div class="category-view-toggle" role="group" aria-label="本页分类显示范围">
            <button class:active={categoryShowAllResults && !categoryGroupingLoading} aria-pressed={categoryShowAllResults && !categoryGroupingLoading} type="button" disabled={categoryDownloading} onclick={() => onSetCategoryShowAllResults(true)}>{categoryGroupingLoading ? '取消筛选' : '全部显示'}</button>
            <button class:active={!categoryShowAllResults} aria-pressed={!categoryShowAllResults} type="button" disabled={categoryGroupingLoading || categoryDownloading} onclick={() => onSetCategoryShowAllResults(false)}>{categoryGroupingLoading ? '正在核对层级…' : '按层级筛选'}</button>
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

    {#if status !== 'idle'}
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
  .category-result-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 10px; }
  .category-result-toolbar .result-meta { margin: 0; }
  .category-meta-muted { color: var(--muted-foreground); font-weight: 400; margin-left: 6px; }
  .category-view-toggle { display: inline-flex; align-items: center; gap: 2px; padding: 2px; border: 1px solid var(--border); border-radius: 8px; background: var(--muted); flex-shrink: 0; }
  .category-view-toggle button { border: 0; border-radius: 6px; padding: 5px 10px; background: transparent; color: var(--muted-foreground); font: inherit; font-size: 12px; cursor: pointer; transition: background-color 0.15s, color 0.15s, box-shadow 0.15s; }
  .category-view-toggle button:hover:not(:disabled) { color: var(--foreground); }
  .category-view-toggle button.active { background: var(--card); color: var(--foreground); box-shadow: 0 1px 2px color-mix(in srgb, var(--foreground) 8%, transparent); }
  .category-view-toggle button:disabled { cursor: default; }
  .category-grouping-note { display: flex; align-items: center; flex-wrap: wrap; gap: 6px; margin: 0 0 10px; font-size: 12px; }

  @media (max-width: 640px) {
    .category-result-toolbar { align-items: flex-start; flex-direction: column; }
    .category-view-toggle { width: 100%; }
    .category-view-toggle button { flex: 1; }
  }
</style>
