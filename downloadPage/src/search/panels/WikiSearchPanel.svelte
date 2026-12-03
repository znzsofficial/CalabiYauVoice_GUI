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
    onCancelFiles,
    onConcurrencyChange,
    children,
  }: {
    status: Status;
    assetsMode: boolean;
    resultSuggestion: string;
    totalHits: number;
    fileSelectionEnabled: boolean;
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

<div class={`wiki-workbench ${status === 'ready' && fileSelectionEnabled ? 'has-rail' : ''}`}>
  <section class="wiki-results-pane">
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
    {#if status === 'ready'}
      <div class="result-meta">
        找到 <strong>{totalHits.toLocaleString()}</strong> 条结果
        {#if resultSuggestion}
          · 相关搜索：<button class="suggestion-link" onclick={() => onSuggestion(resultSuggestion)}>{resultSuggestion}</button>
        {/if}
      </div>
    {:else if status === 'idle'}
      <div class="search-idle-portal">
        <div class="idle-portal-main">
          <div class="idle-portal-icon-box">
            <iconify-icon icon="lucide:compass"></iconify-icon>
          </div>
          <div class="idle-portal-texts">
            <h2 class="idle-portal-title">{assetsMode ? '文件与媒体资源检索' : 'Wiki 全站词条检索'}</h2>
            <p class="idle-portal-desc">{assetsMode ? '图片、音频及其他附件，支持大图预览、单文件下载与 ZIP 打包。' : '角色、武器、地图及玩法资料目录。'}</p>
          </div>
          <a class="idle-portal-btn" href="/nav/">
            <span>前往 Wiki 导航</span>
            <iconify-icon icon="lucide:arrow-right"></iconify-icon>
          </a>
        </div>
        {#if !assetsMode}<div class="idle-portal-chips">
          <span class="portal-chips-label">常用快捷入口：</span>
          <a class="portal-chip-item" href="/nav/"><iconify-icon icon="lucide:shirt"></iconify-icon><span>角色时装投票</span></a>
          <a class="portal-chip-item" href="/nav/"><iconify-icon icon="lucide:crosshair"></iconify-icon><span>武器筛选</span></a>
          <a class="portal-chip-item" href="/nav/"><iconify-icon icon="lucide:bar-chart-3"></iconify-icon><span>主武器理论数据</span></a>
          <a class="portal-chip-item" href="/nav/"><iconify-icon icon="lucide:map"></iconify-icon><span>地图一览</span></a>
          <a class="portal-chip-item" href="/nav/"><iconify-icon icon="lucide:gift"></iconify-icon><span>兑换码</span></a>
        </div>{/if}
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
