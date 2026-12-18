<script lang="ts">
  import { english } from '../i18n/locale';
  import { t } from '../i18n/locale';
  import { onMount } from 'svelte';
  import { ensureProxyDownloadUrl, proxyMediaUrl, type CategoryFile as ApiCategoryFile } from './searchApi';
  import { downloadBlob, downloadUrlWithRetry } from './download';
  import { formatFileSize } from './utils';
  import AudioPlayButton from './voice/AudioPlayButton.svelte';

  type CategoryFile = ApiCategoryFile & { thumb?: string };
  type FileFilter = 'all' | 'image' | 'audio' | 'other';
  const PAGE_STEP = 60;

  let {
    title = '',
    subtitle = '',
    emptyMessage = '分类内没有可显示文件',
    files = [],
    loading = false,
    error = '',
    missing = 0,
    previewOpen = false,
    previewFailedUrl = '',
    onClose = () => {},
    onPreview = (_url: string, _size?: number) => {},
    onRetry = () => {},
  }: {
    title?: string;
    subtitle?: string;
    emptyMessage?: string;
    files?: CategoryFile[];
    loading?: boolean;
    error?: string;
    missing?: number;
    previewOpen?: boolean;
    previewFailedUrl?: string;
    onClose?: () => void;
    onPreview?: (url: string, size?: number) => void;
    onRetry?: () => void;
  } = $props();

  let filter = $state('all' as FileFilter);
  let query = $state('');
  let visibleLimit = $state(PAGE_STEP);
  let downloadingFile = $state<CategoryFile>();
  let downloadFailure = $state<{ file: CategoryFile; message: string }>();
  let downloadController: AbortController | undefined;
  let dialogEl: HTMLDialogElement | undefined = $state();

  onMount(() => {
    if (dialogEl && !dialogEl.open) dialogEl.showModal();
    return () => {
      stopDialogWork();
      if (dialogEl?.open) dialogEl.close();
    };
  });

  $effect(() => {
    // Reset local UI when dialog switches category.
    void title;
    filter = 'all';
    query = '';
    visibleLimit = PAGE_STEP;
    stopDialogWork();
  });

  $effect(() => {
    void query;
    void filter;
    visibleLimit = PAGE_STEP;
  });

  function isAudioFile(url: string, mime?: string): boolean {
    const clean = url.split('?')[0];
    return mime?.startsWith('audio/') === true || /\.(wav|mp3|ogg)$/i.test(clean);
  }

  function isImageFile(url: string, mime?: string): boolean {
    const clean = url.split('?')[0];
    return mime?.startsWith('image/') === true || /\.(png|jpe?g|gif|webp|avif|svg)$/i.test(clean);
  }

  function fileKind(file: CategoryFile): FileFilter {
    if (isImageFile(file.url, file.mime)) return 'image';
    if (isAudioFile(file.url, file.mime)) return 'audio';
    return 'other';
  }

  let counts = $derived.by(() => {
    let image = 0;
    let audio = 0;
    let other = 0;
    for (const file of files) {
      const kind = fileKind(file);
      if (kind === 'image') image += 1;
      else if (kind === 'audio') audio += 1;
      else other += 1;
    }
    return { all: files.length, image, audio, other };
  });

  let filteredFiles = $derived.by(() => {
    const q = query.trim().toLowerCase();
    return files.filter(file => {
      if (filter !== 'all' && fileKind(file) !== filter) return false;
      if (!q) return true;
      return file.name.toLowerCase().includes(q) || (file.mime || '').toLowerCase().includes(q);
    });
  });

  let visibleFiles = $derived(filteredFiles.slice(0, visibleLimit));
  let remainingFiles = $derived(Math.max(0, filteredFiles.length - visibleFiles.length));

  function stopDialogWork(): void {
    downloadFailure = undefined;
    downloadController?.abort();
    downloadController = undefined;
    downloadingFile = undefined;
  }

  function close(): void {
    stopDialogWork();
    if (dialogEl?.open) dialogEl.close();
    else onClose();
  }

  function handleBackdropClick(event: MouseEvent): void {
    if (event.target === dialogEl) close();
  }

  function handleCancel(event: Event): void {
    event.preventDefault();
    if (previewOpen) return;
    close();
  }

  async function downloadOne(file: CategoryFile): Promise<void> {
    if (downloadController) return;
    const controller = new AbortController();
    downloadController = controller;
    downloadingFile = file;
    downloadFailure = undefined;
    try {
      const blob = await downloadUrlWithRetry(ensureProxyDownloadUrl(file.url), { signal: controller.signal }, file.size);
      if (downloadController === controller) downloadBlob(blob, file.name || 'download');
    } catch (error) {
      if (downloadController === controller) {
        downloadFailure = { file, message: error instanceof Error ? error.message : '下载失败' };
      }
    } finally {
      if (downloadController === controller) {
        downloadController = undefined;
        downloadingFile = undefined;
      }
    }
  }
</script>

<dialog
  class="category-file-dialog"
  bind:this={dialogEl}
  aria-labelledby="category-file-dialog-title"
  onclick={handleBackdropClick}
  oncancel={handleCancel}
  onclose={() => {
    stopDialogWork();
    onClose();
  }}
>
  <section class="category-file-panel">
    <div class="category-file-header">
      <div class="category-file-heading">
        <h2 id="category-file-dialog-title">{title}</h2>
        <p class="metadata-row">
          {#if subtitle}<span>{subtitle}</span>{/if}
          {#if files.length > 0}
            <span>{$english ? `Files: ${files.length}` : `${files.length} 个文件`}</span>
            {#if filteredFiles.length !== files.length}
              <span>{$english ? `Showing ${filteredFiles.length}` : `显示 ${filteredFiles.length} 个`}</span>
            {/if}
          {/if}
          {#if missing > 0}<span>{$english ? `Missing URLs: ${missing}` : `${missing} 个文件没有可下载地址`}</span>{/if}
        </p>
      </div>
      <button class="btn outline" type="button" onclick={close}>{$t('assetClose')}</button>
    </div>

    {#if files.length > 0}
      <div class="category-file-toolbar">
        <div class="category-file-filters" role="group" aria-label={$t('assetFileType')}>
          <button class:active={filter === 'all'} aria-pressed={filter === 'all'} type="button" onclick={() => filter = 'all'}>{$english ? 'All' : '全部'} {counts.all}</button>
          {#if counts.image > 0}
            <button class:active={filter === 'image'} aria-pressed={filter === 'image'} type="button" onclick={() => filter = 'image'}>{$english ? 'Images' : '图片'} {counts.image}</button>
          {/if}
          {#if counts.audio > 0}
            <button class:active={filter === 'audio'} aria-pressed={filter === 'audio'} type="button" onclick={() => filter = 'audio'}>{$english ? 'Audio' : '音频'} {counts.audio}</button>
          {/if}
          {#if counts.other > 0}
            <button class:active={filter === 'other'} aria-pressed={filter === 'other'} type="button" onclick={() => filter = 'other'}>{$english ? 'Other' : '其他'} {counts.other}</button>
          {/if}
        </div>
        <label class="category-file-search">
          <iconify-icon icon="lucide:search" aria-hidden="true"></iconify-icon>
          <input bind:value={query} type="search" aria-label={$t('assetFilterByFileName')} placeholder={$t('assetFilterFileNames')} autocomplete="off">
        </label>
      </div>
    {/if}

    {#if downloadingFile}
      <div class="category-transfer">
        <span role="status">{$english ? 'Downloading: ' : '正在下载：'}{downloadingFile.name}</span>
        <button class="btn outline" type="button" onclick={stopDialogWork}>{$t('assetCancelDownload')}</button>
      </div>
    {:else if downloadFailure}
      {@const failed = downloadFailure.file}
      <div class="category-transfer">
        <span role="alert">{failed.name} {$english ? 'Download failed: ' : '下载失败：'}{downloadFailure.message}</span>
        <a href={proxyMediaUrl(failed.url)} target="_blank" rel="noopener noreferrer">{$t('assetOpenOriginalFile')}</a>
        <button class="btn outline" type="button" onclick={() => downloadOne(failed)}>{$t('assetRetryDownload')}</button>
      </div>
    {/if}

    <div class="category-file-list" aria-busy={loading || undefined}>
      {#if loading}
        <div class="category-file-skeletons" role="status" aria-label={$t('assetLoadingCategoryFiles')}>
          {#each Array(6) as _, i (i)}
            <div class="category-file-skeleton">
              <span class="skeleton-line skel-media"></span>
              <div class="skel-meta">
                <span class="skeleton-line skel-name" style:width={`${56 + (i % 3) * 14}%`}></span>
                <span class="skeleton-line skel-size"></span>
              </div>
              <div class="skel-actions">
                <span class="skeleton-line skel-btn"></span>
                <span class="skeleton-line skel-btn"></span>
              </div>
            </div>
          {/each}
        </div>
      {:else if error}
        <div class="category-file-state error" role="alert">
          <iconify-icon icon="lucide:alert-circle" aria-hidden="true"></iconify-icon>
          <span>{error}</span>
          <button class="btn outline" type="button" onclick={onRetry}>{$t('assetRetry')}</button>
        </div>
      {/if}
      {#if !loading && !error && files.length === 0}
        <div class="category-file-state">
          <iconify-icon icon="lucide:folder-open" aria-hidden="true"></iconify-icon>
          <span>{emptyMessage}</span>
        </div>
      {:else if !loading && files.length > 0 && filteredFiles.length === 0}
        <div class="category-file-state">
          <iconify-icon icon="lucide:search-x" aria-hidden="true"></iconify-icon>
          <span>{$t('assetNoMatchingFiles')}</span>
          <button class="btn outline" type="button" onclick={() => { filter = 'all'; query = ''; }}>{$t('assetClearFilters')}</button>
        </div>
      {:else if !loading}
        {#each visibleFiles as file (file.url)}
          {@const mediaUrl = proxyMediaUrl(file.url)}
          {@const thumbUrl = file.thumb ? proxyMediaUrl(file.thumb) : mediaUrl}
          {@const kind = fileKind(file)}
          <div class="category-file-item">
            {#if kind === 'image'}
              <button
                class="category-file-preview"
                type="button"
                onclick={() => onPreview(mediaUrl, file.size)}
                aria-label={`预览图片 ${file.name}`}
                title={$t('assetPreview')}
              >
                <img src={thumbUrl} alt="" loading="lazy" decoding="async" width="48" height="48">
              </button>
            {:else if kind === 'audio'}
              <AudioPlayButton src={mediaUrl} size="md" label={file.name} />
            {:else}
              <span class="category-file-icon" aria-hidden="true">
                <iconify-icon icon="lucide:file"></iconify-icon>
              </span>
            {/if}

            <div class="category-file-meta">
              <span class="category-file-name">{file.name}</span>
              <small>{formatFileSize(file.size || 0) || file.mime || $t('assetFile')}</small>
              {#if kind === 'image' && mediaUrl === previewFailedUrl}
                <p class="dialog-load-error" role="alert">{$t('assetImagePreviewUnavailable')}<a href={mediaUrl} target="_blank" rel="noopener noreferrer">{$t('assetOpenOriginal')}</a></p>
              {/if}
            </div>

            <div class="category-file-actions">
              <a
                class="category-file-action"
                href={mediaUrl}
                target="_blank"
                rel="noopener noreferrer"
                aria-label={`新标签打开 ${file.name}`}
                title={$t('assetOpenInNewTab')}
              >
                <iconify-icon icon="lucide:external-link" aria-hidden="true"></iconify-icon>
              </a>
              <button
                class="category-file-action primary"
                type="button"
                aria-label={`下载 ${file.name}`}
                title={$t('assetDownload')}
                disabled={!!downloadingFile}
                onclick={() => downloadOne(file)}
              >
                {#if downloadingFile?.url === file.url}
                  <span class="suggest-spinner" aria-hidden="true"></span>
                {:else}
                  <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>
                {/if}
              </button>
            </div>
          </div>
        {/each}
        {#if remainingFiles > 0}
          <div class="category-file-more">
            <button class="btn outline" type="button" onclick={() => visibleLimit += PAGE_STEP}>
              {$english ? `Show more (${remainingFiles} left)` : `显示更多（剩余 ${remainingFiles} 个文件）`}
            </button>
          </div>
        {/if}
      {/if}
    </div>
  </section>
</dialog>

<style>
  .category-file-dialog {
    width: min(760px, calc(100% - 32px));
    max-width: none;
    max-height: min(780px, calc(100dvh - 40px));
    padding: 0;
    border: 1px solid var(--border);
    border-radius: var(--radius-lg);
    background: var(--card);
    color: var(--card-foreground);
    box-shadow: 0 20px 44px -16px oklch(0 0 0 / 0.28);
    overflow: hidden;
  }

  .category-file-dialog::backdrop {
    background: oklch(0.1 0.005 255 / 0.56);
    backdrop-filter: blur(4px);
    -webkit-backdrop-filter: blur(4px);
  }

  .category-file-dialog[open] {
    display: flex;
    flex-direction: column;
    animation: dialogIn 0.22s cubic-bezier(0.22, 1, 0.36, 1);
  }

  .category-file-panel {
    display: flex;
    flex-direction: column;
    min-height: 0;
    max-height: inherit;
    overflow: hidden;
  }

  .category-file-header {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: 16px;
    padding: 14px 16px 12px;
    border-bottom: 1px solid var(--border);
    flex-shrink: 0;
  }

  .category-file-heading { min-width: 0; }
  .category-file-header h2 { margin: 0; font-size: 1.0625rem; line-height: 1.3; }
  .category-file-header p {
    margin: 4px 0 0;
    color: var(--muted-foreground);
    font-size: 0.8125rem;
    font-variant-numeric: tabular-nums;
  }

  .category-file-toolbar {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 10px 16px;
    border-bottom: 1px solid var(--border);
    background: var(--surface-subtle);
    flex-shrink: 0;
  }

  .category-file-filters {
    display: inline-flex;
    align-items: center;
    gap: 2px;
    padding: 2px;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    background: var(--muted);
    flex-wrap: wrap;
  }

  .category-file-filters button {
    min-height: 28px;
    border: 0;
    border-radius: var(--radius-sm);
    padding: 4px 10px;
    background: transparent;
    color: var(--muted-foreground);
    font: inherit;
    font-size: 0.75rem;
    font-variant-numeric: tabular-nums;
    cursor: pointer;
    transition: background-color 0.15s ease, color 0.15s ease;
  }

  .category-file-filters button:hover { color: var(--foreground); }
  .category-file-filters button:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }
  .category-file-filters button.active {
    background: var(--card);
    color: var(--foreground);
    font-weight: 600;
    box-shadow: 0 1px 2px oklch(0 0 0 / 0.06);
  }

  .category-file-search {
    margin-left: auto;
    min-width: 0;
    flex: 1 1 160px;
    max-width: 240px;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    height: 34px;
    padding: 0 10px;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    background: var(--card);
    color: var(--muted-foreground);
    transition: border-color 0.15s ease;
  }

  .category-file-search:focus-within {
    border-color: var(--ring);
  }

  .category-file-search iconify-icon { font-size: 14px; flex-shrink: 0; }
  .category-file-search input {
    min-width: 0;
    flex: 1;
    border: 0;
    outline: none;
    background: transparent;
    color: var(--foreground);
    font: inherit;
    font-size: 0.8125rem;
  }

  .category-transfer {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 6px 12px;
    padding: 8px 16px;
    border-bottom: 1px solid var(--border);
    font-size: 0.8125rem;
    overflow: auto;
    max-height: 25dvh;
    flex-shrink: 0;
  }

  .category-transfer span { flex: 1 1 12rem; overflow-wrap: anywhere; }
  .category-transfer [role="alert"] { color: var(--danger); }
  .category-transfer a { color: var(--brand-accent-ink); }
  .category-transfer a:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }

  .category-file-list {
    overflow: auto;
    padding: 8px;
    flex: 1 1 auto;
    overscroll-behavior: contain;
  }

  .category-file-skeletons {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }

  .category-file-skeleton {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 10px 12px;
  }

  .skel-media {
    width: 48px;
    height: 48px;
    border-radius: var(--radius-md);
    flex-shrink: 0;
  }

  .skel-meta {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  .skel-name { height: 14px; }
  .skel-size { width: 72px; height: 11px; }

  .skel-actions {
    display: inline-flex;
    gap: 6px;
    flex-shrink: 0;
  }

  .skel-btn {
    width: 36px;
    height: 36px;
    border-radius: var(--radius-md);
  }

  .category-file-state {
    display: grid;
    justify-items: center;
    gap: 10px;
    padding: 40px 16px;
    color: var(--muted-foreground);
    text-align: center;
    font-size: 0.875rem;
  }

  .category-file-state.error { color: var(--danger); }
  .category-file-state iconify-icon { font-size: 1.25rem; }

  .category-file-item {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 8px 12px;
    border-radius: var(--radius-md);
    transition: background-color 0.15s ease;
  }

  .category-file-item:hover { background: var(--surface-hover); }

  .category-file-preview {
    width: 48px;
    height: 48px;
    padding: 0;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    overflow: hidden;
    background: var(--surface-subtle);
    flex: 0 0 auto;
    cursor: pointer;
    transition: transform 0.18s ease, border-color 0.18s ease;
    appearance: none;
  }

  .category-file-preview:hover {
    transform: scale(1.04);
    border-color: var(--border-strong);
  }

  .category-file-preview:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .category-file-preview img { width: 100%; height: 100%; object-fit: cover; display: block; }

  .category-file-icon {
    width: 48px;
    height: 48px;
    border-radius: var(--radius-md);
    display: grid;
    place-items: center;
    background: var(--surface-subtle);
    color: var(--muted-foreground);
    font-size: 1.1rem;
    flex: 0 0 auto;
  }

  .category-file-meta { min-width: 0; display: grid; gap: 3px; flex: 1 1 auto; }
  .category-file-name {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: 0.875rem;
    color: var(--foreground);
  }

  .category-file-meta small {
    color: var(--muted-foreground);
    font-size: 0.75rem;
    font-variant-numeric: tabular-nums;
  }

  .category-file-actions { display: inline-flex; align-items: center; gap: 6px; flex-shrink: 0; }
  .category-file-action {
    width: 36px;
    height: 36px;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    display: inline-flex;
    align-items: center;
    justify-content: center;
    background: var(--card);
    color: var(--muted-foreground);
    text-decoration: none;
    cursor: pointer;
    transition: background-color 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }

  .category-file-action:hover:not(:disabled) {
    color: var(--foreground);
    background: var(--surface-hover);
    border-color: var(--border-strong);
  }

  .category-file-action:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .category-file-action.primary {
    color: var(--primary-foreground);
    background: var(--primary);
    border-color: var(--primary);
  }

  .category-file-action.primary:hover:not(:disabled) {
    background: var(--primary-hover);
    border-color: var(--primary-hover);
    color: var(--primary-foreground);
  }

  .category-file-action:disabled {
    opacity: 0.6;
    cursor: wait;
  }

  .category-file-action iconify-icon,
  .category-file-action .suggest-spinner {
    font-size: 15px;
  }

  .category-file-more {
    display: flex;
    justify-content: center;
    padding: 12px 8px 6px;
  }

  .category-file-more .btn {
    min-height: 36px;
    font-size: 0.8125rem;
    font-variant-numeric: tabular-nums;
  }

  @media (max-width: 640px) {
    .category-file-dialog {
      width: 100%;
      height: 100dvh;
      max-height: 100dvh;
      margin: 0;
      border: 0;
      border-radius: 0;
    }

    .category-file-toolbar {
      flex-direction: column;
      align-items: stretch;
      padding: 8px 12px;
    }

    .category-file-search { max-width: none; margin-left: 0; }
    .category-file-filters { width: 100%; }
    .category-file-filters button { flex: 1; min-height: 32px; }
    .category-file-item { padding: 8px; gap: 10px; }
    .category-file-action { width: 40px; height: 40px; }
  }

  @media (prefers-reduced-motion: reduce) {
    .category-file-dialog[open] { animation: none; }
    .category-file-preview,
    .category-file-action,
    .category-file-item { transition: none; }
    .category-file-preview:hover { transform: none; }
  }
</style>
