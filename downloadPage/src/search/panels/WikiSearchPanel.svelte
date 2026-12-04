<script lang="ts">
  import type { Snippet } from 'svelte';
  import BulkDownloadBar from '../BulkDownloadBar.svelte';
  import type { SearchAliasResolution } from '../../nav/searchAliases';
  import type { Status } from '../searchTypes';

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
    onSuggestion,
    onSearchTerm,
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
    onSuggestion: (value: string) => void;
    onSearchTerm: (term: string) => void;
    onSelectPage: (selected: boolean) => void;
    onClearAllSelections: () => void;
    onDownloadFiles: () => void;
    onRetry: () => void;
    onCancelFiles: () => void;
    onConcurrencyChange: (value: number) => void;
    children: Snippet;
  } = $props();

  let pageAllSelected = $derived(fileCount > 0 && selectedFilesOnPage === fileCount);
  let selectionInfo = $derived.by(() => {
    if (selectedFilesTotal === 0) return `本页 ${fileCount} 个文件可选`;
    const selectedLabel = `已选 ${selectedFilesTotal} 个文件`;
    if (selectedFilesOnPage === 0 || selectedFilesOnPage === selectedFilesTotal) return selectedLabel;
    return `${selectedLabel} · 本页 ${selectedFilesOnPage}`;
  });
</script>

<div class={`wiki-workbench ${status === 'ready' && assetsMode ? 'has-rail' : ''}`}>
  <section class="wiki-results-pane">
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
      <div class="result-meta">
        找到 <strong>{totalHits.toLocaleString()}</strong> 条结果
        {#if resultSuggestion}
          · 相关搜索：<button class="search-tool search-suggestion" type="button" onclick={() => onSuggestion(resultSuggestion)}>{resultSuggestion}</button>
        {/if}
        {#if assetsMode}
          <span role="status">
            {#if fileDetailsStatus === 'loading'} · 正在读取文件地址…
            {:else if fileDetailsStatus === 'error'} · 文件地址加载失败
            {:else if fileCount === 0} · 本页暂无可下载文件
            {/if}
          </span>
          {#if fileDetailsStatus === 'error'}<button class="search-tool search-suggestion" type="button" disabled={zipDownloading} onclick={onRetry}>重试</button>{/if}
        {/if}
      </div>
    {/if}

    {#if status !== 'idle'}
      {@render children()}
    {/if}
  </section>

  {#if status === 'ready' && fileSelectionEnabled}
    <aside class="wiki-download-rail">
      <BulkDownloadBar
        variant="rail"
        title="批量下载"
        info={selectionInfo}
        progress={zipProgress}
        allSelected={pageAllSelected}
        disabled={selectedFilesTotal === 0}
        downloading={zipDownloading}
        concurrency={downloadConcurrency}
        downloadingLabel="打包中…"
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
