<script lang="ts">
  import CategoryTreeNode from './CategoryTreeNode.svelte';
  import NoticeCard from './NoticeCard.svelte';
  import { highlightMatch, categoryDisplayName, stripFileNamespace } from './utils';
  import type { CategoryTree, ResultSelection, SearchResult, Status } from './searchTypes';

  type Props = {
    status: Status;
    query: string;
    errorMessage: string;
    results: SearchResult[];
    onRetry: () => void;
  } & (
    | { categoryTree: CategoryTree; fileSelection?: never; onOpenLightbox?: never; suggestion?: never }
    | {
        categoryTree?: never;
        fileSelection?: ResultSelection;
        onOpenLightbox: (src: string) => void;
        suggestion?: { text: string; select: (value: string) => void };
      }
  );

  let { status, query, errorMessage, results, onRetry, categoryTree, fileSelection, onOpenLightbox, suggestion }: Props = $props();

  function cleanSnippet(html: string): string {
    const div = document.createElement('div');
    div.innerHTML = html || '';
    div.querySelectorAll('.searchmatch').forEach(element => {
      const mark = document.createElement('mark');
      mark.innerHTML = element.innerHTML;
      element.replaceWith(mark);
    });
    return div.innerHTML;
  }

  function runResultAction(event: Event, action: (value: string) => void, value: string): void {
    event.preventDefault();
    event.stopPropagation();
    action(value);
  }

  function toggleSelection(event: Event, selection: ResultSelection, title: string): void {
    event.preventDefault();
    event.stopPropagation();
    if (!selection.disabled) selection.onToggle(title);
  }
</script>

{#snippet selectionBox(title: string, label: string, selection: ResultSelection, tourTarget: string | undefined)}
  {@const checked = selection.selected.has(title)}
  <div
    class:disabled={selection.disabled}
    class="checkbox-container result-select"
    role="checkbox"
    aria-disabled={selection.disabled}
    aria-checked={checked}
    aria-label={label}
    tabindex={selection.disabled ? -1 : 0}
    data-search-tour={tourTarget}
    onclick={(event) => toggleSelection(event, selection, title)}
    onkeydown={(event) => {
      if (event.key === 'Enter' || event.key === ' ') toggleSelection(event, selection, title);
    }}
  >
    <svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none">
      <rect x="3" y="3" width="18" height="18" rx="4" fill={checked ? 'currentColor' : 'none'} stroke="currentColor" stroke-width="1.75" />
      {#if checked}
        <path d="m7.5 12 3 3 6-6" stroke="var(--primary-foreground)" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" />
      {/if}
    </svg>
  </div>
{/snippet}

<div class="results" id="results">
  {#if status === 'loading'}
    {#each Array(5) as _}<div class="result-card skeleton-card"><div class="result-body"><div class="skeleton-line" style="width: 40%; height: 18px;"></div><div class="skeleton-line" style="width: 100%; height: 14px; margin-top: 8px;"></div><div class="skeleton-line" style="width: 80%; height: 14px; margin-top: 4px;"></div><div class="skeleton-line" style="width: 30%; height: 12px; margin-top: 8px;"></div></div></div>{/each}
  {:else if status === 'empty'}
    <div class="empty-state">
      <div class="empty-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/><path d="m8 11 6 0"/></svg></div>
      <p>未找到「{query}」相关结果</p>
      {#if suggestion}
        {@const { text, select } = suggestion}
        <p class="empty-hint">相关搜索：<button class="search-tool search-suggestion" type="button" onclick={() => select(text)}>{text}</button></p>
      {/if}
      <div class="empty-nav-jump">
        <a class="empty-nav-link" href="/nav/">
          <iconify-icon icon="lucide:compass"></iconify-icon>
          <span>在 Wiki 导航中按分类浏览目录</span>
          <iconify-icon icon="lucide:arrow-right"></iconify-icon>
        </a>
      </div>
    </div>
  {:else if status === 'error'}
    <NoticeCard center icon="lucide:alert-circle" tone="error" role="alert" title="搜索失败" desc={errorMessage}>
      {#snippet actions()}
        <button class="btn outline" type="button" onclick={onRetry}>重试</button>
      {/snippet}
    </NoticeCard>
  {:else}
    {#if errorMessage}
      <NoticeCard icon="lucide:alert-circle" tone="error" role="alert" title="搜索结果未更新完整" desc={errorMessage}>
        {#snippet actions()}<button class="btn outline" type="button" onclick={onRetry}>重试</button>{/snippet}
      </NoticeCard>
    {/if}
    {#each results as result (result.title)}
      {@const tree = result.ns === 14 ? categoryTree : undefined}
      {@const openLightbox = onOpenLightbox}
      {@const displayTitle = result.ns === 6 ? stripFileNamespace(result.title) : result.title}
      <article class:category-tree-card={!!tree} class="result-card" style:animation-delay={result.delay}>
        {#if fileSelection && result.file}
          {@render selectionBox(result.title, `选择 ${displayTitle}`, fileSelection, 'file-select')}
        {:else if tree}
          {@render selectionBox(result.title, `选择分类 ${result.title}`, tree.selection, undefined)}
        {/if}
        {#if result.image && openLightbox}
          {@const image = result.image}
          <button
            type="button"
            class="result-thumb"
            onclick={(event) => runResultAction(event, openLightbox, image.full)}
          >
            <img src={image.thumb} alt="" loading="lazy">
          </button>
        {/if}
        <div class="result-body">
          <div class="result-title-row">
            {#if result.nsName}<span class="result-ns">{result.nsName}</span>{/if}
            <h3 class="result-title"><a class="result-title-link" data-search-tour="article" href={result.url} target="_blank" rel="noopener noreferrer">{@html highlightMatch(displayTitle, query)}</a></h3>
            <a class="result-open-link" href={result.url} target="_blank" rel="noopener noreferrer" aria-label={`打开 ${displayTitle}`}><iconify-icon icon="lucide:external-link"></iconify-icon></a>
            {#if tree}
              <button
                class="category-item-files"
                type="button"
                data-search-tour="category-files"
                onclick={(event) => runResultAction(event, tree.onOpenFiles, result.title)}
                title="查看文件"
              >
                <iconify-icon icon="lucide:files"></iconify-icon>
                <span>查看文件</span>
              </button>
            {/if}
          </div>
          {#if result.redirecttitle}<div class="result-redirect">重定向自：<span>{@html highlightMatch(result.redirecttitle, query)}</span></div>{/if}
          {#if result.sectiontitle}<span class="result-section">§ {result.sectiontitle}</span>{/if}
          {#if !categoryTree}
            <p class="result-snippet">{@html cleanSnippet(result.snippet ?? '')}</p>
            <div class="result-meta-row">
              <span title="最后编辑">{result.dateStr}</span>
              {#if result.wordCountStr}<span title="字数">{result.wordCountStr} 字</span>{/if}
              {#if result.fileSize}
                <span title="文件大小">{result.fileSize}</span>
              {:else if result.pageSizeKB}
                <span title="页面大小">{result.pageSizeKB}</span>
              {/if}
            </div>
          {/if}
          {#if tree}
            {@const expanded = tree.expandedRoots.has(result.title)}
            {@const children = tree.children(result.title)}
            {@const loading = tree.loading(result.title)}
            {@const error = tree.error(result.title)}
            <div class="subcategory-panel" class:collapsed={!expanded}>
              <div class="subcategory-tree-head">
                <span class="subcategory-tree-head-icon"><iconify-icon icon="lucide:folder-tree"></iconify-icon></span>
                <span class="subcategory-tree-head-title">直接子分类</span>
                {#if children}
                  <span class="subcategory-tree-head-count">{children.length} 项</span>
                {:else if loading}
                  <span class="subcategory-tree-head-count">加载中…</span>
                {/if}
                <button
                  class="subcategory-collapse-btn"
                  type="button"
                  onclick={(event) => runResultAction(event, tree.onToggleRootExpanded, result.title)}
                  aria-expanded={expanded}
                  aria-label={`${expanded ? '收起' : '展开'} ${categoryDisplayName(result.title)} 的子分类`}
                >
                  <iconify-icon icon={expanded ? 'lucide:chevron-up' : 'lucide:chevron-down'} aria-hidden="true"></iconify-icon>
                  <span>{expanded ? '收起' : '展开'}</span>
                </button>
              </div>
              {#if expanded}
                {#if loading && !children}
                  <div class="subcategory-loading" role="status"><span class="suggest-spinner"></span><span>加载子分类…</span></div>
                {:else if error}
                  <div class="subcategory-error">
                    <span>{error}</span>
                    <button
                      class="category-tree-action"
                      type="button"
                      onclick={(event) => runResultAction(event, tree.onRetrySubcats, result.title)}
                    >重试</button>
                  </div>
                {/if}
                {#if children?.length}
                  <div class="subcategory-tree-list" role="tree" aria-label={`${categoryDisplayName(result.title)} 子分类`}>
                    {#each children as subcat (subcat)}
                      <CategoryTreeNode title={subcat} ancestors={[tree.keyForTitle(result.title)]} depth={0} {tree} />
                    {/each}
                  </div>
                {:else if children && !loading && !error}
                  <span class="subcategory-empty">没有子分类</span>
                {/if}
              {/if}
            </div>
          {/if}
          {#if result.categories.length > 0}<div class="result-cats">{#each result.categories.slice(0, 3) as category}<span class="cat-tag">{category}</span>{/each}</div>{/if}
        </div>
      </article>
    {/each}
  {/if}
</div>

<style>
  .category-tree-card { padding-left: 44px; }
  .category-tree-card::before {
    content: '';
    position: absolute;
    left: 28px;
    top: 42px;
    bottom: 18px;
    width: 1px;
    background: linear-gradient(var(--border), color-mix(in srgb, var(--border) 20%, transparent));
  }
  .category-tree-card .result-title-row {
    align-items: center;
    gap: 8px;
    flex-wrap: nowrap;
  }
  .category-tree-card .result-title {
    min-width: 0;
    flex: 1 1 auto;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .category-tree-card .result-title-link {
    display: inline;
  }
  .category-item-files {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    margin-left: auto;
    height: 30px;
    padding: 0 10px;
    border: 1px solid var(--border);
    border-radius: 7px;
    background: var(--primary);
    color: var(--primary-foreground);
    font: inherit;
    font-size: 12px;
    cursor: pointer;
    flex-shrink: 0;
    transition: filter 0.15s, transform 0.1s;
  }
  .category-item-files iconify-icon { font-size: 14px; }
  .category-item-files:hover { filter: brightness(1.05); }
  .category-item-files:active { transform: scale(0.98); }
  .category-item-files:focus-visible { outline: none; box-shadow: 0 0 0 2px var(--background), 0 0 0 4px var(--ring); }
  .category-tree-action {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 5px 10px;
    border: 1px solid var(--border);
    border-radius: 6px;
    background: var(--background);
    color: var(--muted-foreground);
    font: inherit;
    font-size: 12px;
    cursor: pointer;
    transition: background-color 0.15s, border-color 0.15s, color 0.15s;
  }
  .category-tree-action:hover {
    border-color: color-mix(in srgb, var(--border) 60%, var(--foreground));
    color: var(--foreground);
    background: var(--accent);
  }
  .subcategory-panel {
    margin-top: 10px;
    padding: 8px 10px;
    border: 1px solid var(--border);
    border-radius: 12px;
    background: linear-gradient(180deg, color-mix(in srgb, var(--card) 88%, var(--muted)), color-mix(in srgb, var(--muted) 86%, transparent));
    box-shadow: inset 0 1px 0 color-mix(in srgb, var(--foreground) 3%, transparent);
  }
  .subcategory-panel.collapsed {
    padding-bottom: 8px;
  }
  .subcategory-tree-head {
    display: flex;
    align-items: center;
    gap: 8px;
    min-height: 32px;
    margin-bottom: 0;
    padding: 0 2px;
    color: var(--muted-foreground);
  }
  .subcategory-panel:not(.collapsed) .subcategory-tree-head {
    margin-bottom: 8px;
    padding-bottom: 8px;
    border-bottom: 1px solid color-mix(in srgb, var(--border) 72%, transparent);
  }
  .subcategory-tree-head-icon {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 24px;
    height: 24px;
    border: 1px solid var(--border);
    border-radius: 7px;
    background: var(--background);
    color: var(--foreground);
    flex-shrink: 0;
  }
  .subcategory-tree-head-icon iconify-icon { font-size: 14px; }
  .subcategory-tree-head-title { color: var(--foreground); font-size: 13px; font-weight: 600; }
  .subcategory-tree-head-count { font-size: 12px; color: var(--muted-foreground); }
  .subcategory-collapse-btn {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    margin-left: auto;
    height: 28px;
    padding: 0 8px;
    border: 1px solid var(--border);
    border-radius: 7px;
    background: var(--background);
    color: var(--muted-foreground);
    font: inherit;
    font-size: 12px;
    cursor: pointer;
    flex-shrink: 0;
    transition: background-color 0.15s, border-color 0.15s, color 0.15s;
  }
  .subcategory-collapse-btn iconify-icon { font-size: 14px; }
  .subcategory-collapse-btn:hover {
    color: var(--foreground);
    border-color: color-mix(in srgb, var(--border) 55%, var(--foreground));
    background: var(--accent);
  }
  .subcategory-collapse-btn:focus-visible {
    outline: none;
    box-shadow: 0 0 0 2px var(--background), 0 0 0 4px var(--ring);
  }
  .subcategory-loading,
  .subcategory-empty,
  .subcategory-error {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    color: var(--muted-foreground);
    padding: 6px 4px;
  }
  .subcategory-error { color: var(--destructive, #dc2626); flex-wrap: wrap; }
  .subcategory-tree-list {
    display: flex;
    flex-direction: column;
    gap: 2px;
    max-height: min(420px, 50vh);
    overflow: auto;
    padding-right: 2px;
  }

  @media (prefers-color-scheme: dark) {
    .category-tree-action:hover,
    .subcategory-panel {
      border-color: color-mix(in srgb, var(--primary) 30%, var(--border));
    }
  }

  @media (max-width: 640px) {
    .category-tree-card { padding-left: 36px; }
    .category-tree-card::before { left: 22px; }
    .subcategory-panel { padding: 8px; }
    .category-item-files span,
    .subcategory-collapse-btn span { display: none; }
    .category-item-files,
    .subcategory-collapse-btn {
      width: 30px;
      padding: 0;
      justify-content: center;
    }
  }
</style>
