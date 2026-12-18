<script lang="ts">
  import { english } from '../i18n/locale';
  import { t } from '../i18n/locale';
  import CategoryTreeNode from './CategoryTreeNode.svelte';
  import NoticeCard from './NoticeCard.svelte';
  import AudioPlayButton from './voice/AudioPlayButton.svelte';
  import { proxyMediaUrl } from './searchApi';
  import { highlightMatch, categoryDisplayName, stripFileNamespace } from './utils';
  import type { CategoryTree, ResultSelection, SearchResult, Status } from './searchTypes';

  type SearchErrorFallback = {
    directTitle?: string;
    directUrl?: string;
    navUrl?: string;
    voiceCharacter?: string;
    onPivotVoice?: (charName: string) => void;
  };

  type Props = {
    status: Status;
    query: string;
    errorMessage: string;
    results: SearchResult[];
    assetsMode?: boolean;
    previewFailedUrl?: string;
    fallback?: SearchErrorFallback;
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

  let { status, query, errorMessage, results, assetsMode = false, previewFailedUrl = '', fallback, onRetry, categoryTree, fileSelection, onOpenLightbox, suggestion }: Props = $props();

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

  function isAudioAsset(file: SearchResult['file']): boolean {
    if (!file) return false;
    if (file.mime?.startsWith('audio/')) return true;
    return /\.(mp3|wav|ogg|m4a|flac)$/i.test(file.url.split('?')[0]);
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

<div class="results" id="results" aria-busy={status === 'loading' || undefined}>
  {#if status === 'loading'}
    {#each Array(5) as _, i (i)}
      <div class="result-card skeleton-card" class:skeleton-with-check={assetsMode || !!categoryTree}>
        {#if assetsMode || categoryTree}
          <span class="skeleton-line skeleton-check" aria-hidden="true"></span>
        {/if}
        {#if assetsMode}
          <span class="skeleton-line skeleton-thumb" aria-hidden="true"></span>
        {/if}
        <div class="result-body">
          <div class="skeleton-line" style:width={`${36 + (i % 3) * 14}%`} style:height="18px"></div>
          {#if categoryTree}
            <div class="skeleton-line" style="width: 52%; height: 12px; margin-top: 10px;"></div>
          {:else}
            <div class="skeleton-line" style="width: 100%; height: 14px; margin-top: 8px;"></div>
            <div class="skeleton-line" style="width: 78%; height: 14px; margin-top: 5px;"></div>
            <div class="skeleton-line" style="width: 34%; height: 12px; margin-top: 8px;"></div>
          {/if}
        </div>
      </div>
    {/each}
  {:else if status === 'empty'}
    <div class="empty-state">
      <div class="empty-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/><path d="m8 11 6 0"/></svg></div>
      <p>{$english ? `No results for “${query}”` : `未找到「${query}」相关结果`}</p>
      {#if suggestion}
        {@const { text, select } = suggestion}
        <p class="empty-hint">{$t('assetRelatedSearches')}<button class="search-tool search-suggestion" type="button" onclick={() => select(text)}>{text}</button></p>
      {/if}
      <div class="empty-nav-jump">
        <a class="empty-nav-link" href={fallback?.navUrl || (query ? `/nav/?q=${encodeURIComponent(query)}` : '/nav/')}>
          <iconify-icon icon="lucide:compass" aria-hidden="true"></iconify-icon>
          <span>{$t('assetBrowseTheWikiDirectory')}</span>
          <iconify-icon icon="lucide:arrow-right" aria-hidden="true"></iconify-icon>
        </a>
      </div>
    </div>
  {:else if status === 'error'}
    <NoticeCard center icon="lucide:alert-circle" tone="error" role="alert" title={$t('assetSearchFailed')} desc={errorMessage}>
      {#snippet actions()}
        <button class="btn primary" type="button" onclick={onRetry}>{$t('assetRetry')}</button>
        {#if fallback?.directTitle && fallback?.directUrl}
          <a class="btn outline" href={fallback.directUrl} target="_blank" rel="noopener noreferrer">
            <span>{$english ? `Open ${fallback.directTitle}` : `直达「${fallback.directTitle}」词条`}</span>
            <iconify-icon icon="lucide:external-link" aria-hidden="true"></iconify-icon>
          </a>
        {/if}
        {#if fallback?.voiceCharacter && fallback?.onPivotVoice}
          <button class="btn outline" type="button" onclick={() => fallback.onPivotVoice?.(fallback.voiceCharacter!)}>
            <iconify-icon icon="lucide:audio-lines" aria-hidden="true"></iconify-icon>
            <span>{$english ? `Voice lines for ${fallback.voiceCharacter}` : `切到「${fallback.voiceCharacter}」语音`}</span>
          </button>
        {/if}
        {#if fallback?.navUrl}
          <a class="btn outline" href={fallback.navUrl}>
            <iconify-icon icon="lucide:compass" aria-hidden="true"></iconify-icon>
            <span>{$t('assetSearchTheLocalWikiDirectory')}</span>
          </a>
        {/if}
      {/snippet}
    </NoticeCard>
  {:else}
    {#if errorMessage}
      <NoticeCard icon="lucide:alert-circle" tone="error" role="alert" title={$t('assetSomeResultsCouldNotBeRefreshed')} desc={errorMessage}>
        {#snippet actions()}<button class="btn outline" type="button" onclick={onRetry}>{$t('assetRetry')}</button>{/snippet}
      </NoticeCard>
    {/if}
    {#each results as result (result.title)}
      {@const tree = result.ns === 14 ? categoryTree : undefined}
      {@const openLightbox = onOpenLightbox}
      {@const displayTitle = result.ns === 6 ? stripFileNamespace(result.title) : result.title}
      {@const audioUrl = assetsMode && result.file && isAudioAsset(result.file) ? proxyMediaUrl(result.file.url) : ''}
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
            aria-label={`预览图片 ${displayTitle}`}
            onclick={(event) => runResultAction(event, openLightbox, image.full)}
          >
            <img src={image.thumb} alt="" loading="lazy" decoding="async">
          </button>
        {:else if audioUrl}
          <div class="result-audio-slot">
            <AudioPlayButton src={audioUrl} size="sm" label={displayTitle} />
          </div>
        {/if}
        <div class="result-body">
          <div class="result-title-row">
            {#if result.nsName}<span class="result-ns">{result.nsName}</span>{/if}
            <h3 class="result-title"><a class="result-title-link" data-search-tour="article" href={result.url} target="_blank" rel="noopener noreferrer">{@html highlightMatch(displayTitle, query)}</a></h3>
            {#if audioUrl && result.image}
              <AudioPlayButton src={audioUrl} size="sm" label={displayTitle} />
            {/if}
            <a class="result-open-link" href={result.url} target="_blank" rel="noopener noreferrer" aria-label={`打开 ${displayTitle}`}><iconify-icon icon="lucide:external-link" aria-hidden="true"></iconify-icon></a>
            {#if tree}
              <button
                class="category-item-files"
                type="button"
                data-search-tour="category-files"
                onclick={(event) => runResultAction(event, tree.onOpenFiles, result.title)}
                aria-label={`查看 ${categoryDisplayName(result.title)} 的文件`}
                title={$t('assetViewFiles')}
              >
                <iconify-icon icon="lucide:files" aria-hidden="true"></iconify-icon>
                <span>{$t('assetViewFiles')}</span>
              </button>
            {/if}
          </div>
          {#if result.image && result.image.full === previewFailedUrl}
            <p class="dialog-load-error" role="alert">{$t('assetImagePreviewUnavailable')}<a href={result.image.full} target="_blank" rel="noopener noreferrer">{$t('assetOpenOriginal')}</a></p>
          {/if}
          {#if result.redirecttitle}<div class="result-redirect">{$t('assetRedirectedFrom')}<span>{@html highlightMatch(result.redirecttitle, query)}</span></div>{/if}
          {#if result.sectiontitle}<span class="result-section">§ {result.sectiontitle}</span>{/if}
          {#if !categoryTree}
            <p class="result-snippet">{@html cleanSnippet(result.snippet ?? '')}</p>
            <div class="result-meta-row">
              <span title={$t('assetEdited')}>{result.dateStr}</span>
              {#if result.wordCountStr}<span title={$t('assetCharacters')}>{result.wordCountStr} 字</span>{/if}
              {#if result.fileSize}
                <span title={$t('assetFileSize')}>{result.fileSize}</span>
              {:else if result.pageSizeKB}
                <span title={$t('assetPageSize')}>{result.pageSizeKB}</span>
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
                <iconify-icon class="subcategory-tree-head-icon" icon="lucide:folder-tree" aria-hidden="true"></iconify-icon>
                <span class="subcategory-tree-head-title">{$t('assetDirectSubcategories')}</span>
                {#if children}
                  <span class="subcategory-tree-head-count">{children.length} 项</span>
                {:else if loading}
                  <span class="subcategory-tree-head-count">{$t('assetLoading')}</span>
                {/if}
                <button
                  class="subcategory-collapse-btn"
                  type="button"
                  onclick={(event) => runResultAction(event, tree.onToggleRootExpanded, result.title)}
                  aria-expanded={expanded}
                  aria-label={`${expanded ? $t('assetCollapse') : $t('assetExpand')} ${categoryDisplayName(result.title)} 的子分类`}
                >
                  <iconify-icon icon={expanded ? 'lucide:chevron-up' : 'lucide:chevron-down'} aria-hidden="true"></iconify-icon>
                  <span>{expanded ? $t('assetCollapse') : $t('assetExpand')}</span>
                </button>
              </div>
              {#if expanded}
                <div class="subcategory-body">
                  {#if loading && !children}
                    <div class="subcategory-loading" role="status"><span class="suggest-spinner" aria-hidden="true"></span><span>{$t('assetLoadingSubcategories')}</span></div>
                  {:else if error}
                    <div class="subcategory-error" role="alert">
                      <span>{error}</span>
                      <button
                        class="category-tree-action"
                        type="button"
                        onclick={(event) => runResultAction(event, tree.onRetrySubcats, result.title)}
                      >{$t('assetRetry')}</button>
                    </div>
                  {/if}
                  {#if children?.length}
                    <div class="subcategory-tree-list" role="tree" aria-label={`${categoryDisplayName(result.title)} 子分类`}>
                      {#each children as subcat (subcat)}
                        <CategoryTreeNode title={subcat} ancestors={[tree.keyForTitle(result.title)]} depth={0} {tree} />
                      {/each}
                    </div>
                  {:else if children && !loading && !error}
                    <span class="subcategory-empty">{$t('assetNoSubcategories')}</span>
                  {/if}
                </div>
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
  .skeleton-with-check {
    padding-left: 44px;
  }

  .skeleton-check {
    position: absolute;
    top: 16px;
    left: 14px;
    width: 18px;
    height: 18px;
    border-radius: 4px;
  }

  .skeleton-thumb {
    width: 64px;
    height: 64px;
    border-radius: var(--radius-md);
    flex-shrink: 0;
  }

  .result-audio-slot {
    flex-shrink: 0;
    width: 48px;
    height: 48px;
    display: flex;
    align-items: center;
    justify-content: center;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    background: var(--surface-subtle);
  }

  .category-tree-card { padding-left: 44px; }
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
    min-height: 32px;
    padding: 0 10px;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    background: var(--card);
    color: var(--foreground);
    font: inherit;
    font-size: 0.75rem;
    font-weight: 500;
    cursor: pointer;
    flex-shrink: 0;
    transition: background-color 0.15s ease, border-color 0.15s ease;
  }
  .category-item-files iconify-icon { font-size: 14px; color: var(--muted-foreground); }
  .category-item-files:hover {
    background: var(--surface-hover);
    border-color: var(--border-strong);
  }
  .category-item-files:hover iconify-icon { color: var(--foreground); }
  .category-item-files:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }

  .category-tree-action {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    min-height: 28px;
    padding: 0 10px;
    border: 1px solid var(--border);
    border-radius: var(--radius-sm);
    background: var(--card);
    color: var(--foreground);
    font: inherit;
    font-size: 0.75rem;
    cursor: pointer;
    transition: background-color 0.15s ease, border-color 0.15s ease;
  }
  .category-tree-action:hover {
    border-color: var(--border-strong);
    background: var(--surface-hover);
  }
  .category-tree-action:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }

  .subcategory-panel {
    margin-top: 10px;
    padding-top: 8px;
    border-top: 1px solid var(--border);
  }

  .subcategory-tree-head {
    display: flex;
    align-items: center;
    gap: 6px;
    min-height: 30px;
    color: var(--muted-foreground);
  }

  .subcategory-tree-head-icon {
    font-size: 14px;
    color: var(--muted-foreground);
    flex-shrink: 0;
  }

  .subcategory-tree-head-title {
    color: var(--muted-foreground);
    font-size: 0.75rem;
    font-weight: 600;
  }

  .subcategory-tree-head-count {
    font-size: 0.75rem;
    font-variant-numeric: tabular-nums;
    color: var(--muted-foreground);
  }

  .subcategory-collapse-btn {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    margin-left: auto;
    min-height: 28px;
    padding: 0 9px;
    border: 1px solid transparent;
    border-radius: var(--radius-sm);
    background: transparent;
    color: var(--muted-foreground);
    font: inherit;
    font-size: 0.75rem;
    cursor: pointer;
    flex-shrink: 0;
    transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
  }
  .subcategory-collapse-btn iconify-icon { font-size: 14px; }
  .subcategory-collapse-btn:hover {
    color: var(--foreground);
    border-color: var(--border);
    background: var(--surface-hover);
  }
  .subcategory-collapse-btn:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .subcategory-body {
    margin-top: 6px;
    padding: 6px;
    border-radius: var(--radius-md);
    background: var(--surface-subtle);
  }

  .subcategory-loading,
  .subcategory-empty,
  .subcategory-error {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 0.75rem;
    color: var(--muted-foreground);
    padding: 6px 4px;
  }
  .subcategory-error { color: var(--danger); flex-wrap: wrap; }

  .subcategory-tree-list {
    display: flex;
    flex-direction: column;
    gap: 2px;
    max-height: min(420px, 50vh);
    overflow: auto;
    padding-right: 2px;
  }

  @media (max-width: 640px) {
    .skeleton-thumb {
      width: 48px;
      height: 48px;
    }

    .category-tree-card { padding-left: 38px; }
    .category-item-files span,
    .subcategory-collapse-btn span { display: none; }
    .category-item-files,
    .subcategory-collapse-btn {
      width: 36px;
      min-height: 36px;
      padding: 0;
      justify-content: center;
    }
    .subcategory-collapse-btn {
      border-color: var(--border);
      background: var(--card);
    }
  }
</style>
