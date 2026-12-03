<script lang="ts">
  import type { Snippet } from 'svelte';
  import BulkDownloadBar from '../BulkDownloadBar.svelte';
  import type { SearchAliasResolution } from '../../nav/searchAliases';
  import type { Status } from '../searchTypes';

  const QUICK_CATEGORIES: Array<{ label: string; icon: string; term: string }> = [
    { label: '角色', icon: 'lucide:users', term: '角色' },
    { label: '武器', icon: 'lucide:swords', term: '武器' },
    { label: '地图', icon: 'lucide:map', term: '地图' },
    { label: '时装', icon: 'lucide:shirt', term: '时装' },
    { label: '语音', icon: 'lucide:mic', term: '语音' }
  ];

  let {
    audioOnly,
    status,
    categoryCount,
    allCategoryCount,
    categoryShowAllResults,
    categoryIncludeSubcats,
    categorySelectionEnabled,
    selectedCategoriesOnPage,
    selectedCategoriesTotal,
    categoryStatusText,
    categoryDownloading,
    downloadConcurrency,
    aliasNotice,
    onQuickSearch,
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
    categoryIncludeSubcats: boolean;
    categorySelectionEnabled: boolean;
    selectedCategoriesOnPage: number;
    selectedCategoriesTotal: number;
    categoryStatusText: string;
    categoryDownloading: boolean;
    downloadConcurrency: number;
    aliasNotice: SearchAliasResolution | null;
    onQuickSearch: (term: string) => void;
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
        <button class="alias-term" type="button" onclick={() => onSearchTerm(aliasNotice.primary)}>{aliasNotice.primary}</button>
        {#if aliasNotice.alternates.length > 0}
          <span class="alias-alt-label">相关：</span>
          {#each aliasNotice.alternates as alt (alt)}
            <button class="alias-alt" type="button" onclick={() => onSearchTerm(alt)}>{alt}</button>
          {/each}
        {/if}
      </div>
    {/if}
    {#if status === 'idle'}
      <div class="search-idle-portal">
        <div class="idle-portal-main">
          <div class="idle-portal-icon-box">
            <iconify-icon icon="lucide:folder-down"></iconify-icon>
          </div>
          <div class="idle-portal-texts">
            <h2 class="idle-portal-title">Wiki 分类资源目录</h2>
            <p class="idle-portal-desc">角色、武器、时装等素材分类，支持文件预览与 ZIP 打包。</p>
          </div>
          <a class="idle-portal-btn" href="/nav/">
            <span>前往 Wiki 导航</span>
            <iconify-icon icon="lucide:arrow-right"></iconify-icon>
          </a>
        </div>
        <div class="idle-portal-chips">
          <span class="portal-chips-label">热门分类：</span>
          {#each QUICK_CATEGORIES as item (item.term)}
            <button class="portal-chip-item" type="button" onclick={() => onQuickSearch(item.term)}>
              <iconify-icon icon={item.icon}></iconify-icon>
              <span>{item.label}</span>
            </button>
          {/each}
        </div>
      </div>
    {/if}

    {#if status === 'ready'}
      <div class="category-result-toolbar">
        <div class="result-meta">
          找到 <strong>{categoryCount.toLocaleString()}</strong> 个分类
          {#if !categoryShowAllResults && allCategoryCount !== categoryCount}
            <span class="category-meta-muted">全部 {allCategoryCount.toLocaleString()}</span>
          {/if}
        </div>
        <div class="category-view-toggle" role="group" aria-label="分类显示范围">
          <button class:active={!categoryShowAllResults} type="button" onclick={() => onSetCategoryShowAllResults(false)}>仅主分类</button>
          <button class:active={categoryShowAllResults} type="button" onclick={() => onSetCategoryShowAllResults(true)}>全部显示</button>
        </div>
      </div>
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
  .category-view-toggle button:hover { color: var(--foreground); }
  .category-view-toggle button.active { background: var(--card); color: var(--foreground); box-shadow: 0 1px 2px color-mix(in srgb, var(--foreground) 8%, transparent); }

  @media (max-width: 640px) {
    .category-result-toolbar { align-items: flex-start; flex-direction: column; }
    .category-view-toggle { width: 100%; }
    .category-view-toggle button { flex: 1; }
  }
</style>
