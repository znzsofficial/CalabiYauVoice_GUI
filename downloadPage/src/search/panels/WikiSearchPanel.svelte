<script lang="ts">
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
    if (loadingDetails && selectedFilesTotal === 0) return '正在加载文件信息以开启批量勾选…';
    if (selectedFilesTotal === 0) return `本页 ${fileCount} 个文件可选`;
    const selectedLabel = `已选 ${selectedFilesTotal} 个文件`;
    if (loadingDetails) return `${selectedLabel} · 正在加载本页文件信息…`;
    if (selectedFilesOnPage === 0 || selectedFilesOnPage === selectedFilesTotal) return selectedLabel;
    return `${selectedLabel} · 本页 ${selectedFilesOnPage}`;
  });
</script>

<div class={`wiki-workbench ${status === 'ready' && fileSelectionEnabled ? 'has-rail' : ''}`}>
  <section class="wiki-results-pane">
    {#if pivotCharacter && status !== 'idle'}
      <div class="character-pivot-bar" role="region" aria-label={`直达角色 ${pivotCharacter.title}`}>
        <div class="character-pivot-lead">
          {#if pivotCharacter.thumbnail}
            <img class="character-pivot-avatar" src={pivotCharacter.thumbnail} alt="" loading="lazy" decoding="async" width="28" height="28">
          {/if}
          <span>直达角色<strong>「{pivotCharacter.title}」</strong></span>
        </div>
        <div class="character-pivot-actions">
          <button class="character-pivot-pill is-primary" type="button" disabled={zipDownloading} onclick={() => onPivotVoice(pivotCharacter.title)}>
            <iconify-icon icon="lucide:audio-lines" aria-hidden="true"></iconify-icon>
            <span>听语音与台词</span>
          </button>
          {#if !assetsMode}
            <button class="character-pivot-pill" type="button" disabled={zipDownloading} onclick={() => onPivotImages(pivotCharacter.title)}>
              <iconify-icon icon="lucide:images" aria-hidden="true"></iconify-icon>
              <span>搜立绘/音频素材</span>
            </button>
          {/if}
          <button class="character-pivot-pill" type="button" disabled={zipDownloading} onclick={() => onPivotCategory(pivotCharacter.title)}>
            <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
            <span>按分类打包 ZIP</span>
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

    {#if status === 'idle'}
      <div class="search-idle-hint">
        <div class="search-idle-head">
          <iconify-icon icon={assetsMode ? 'lucide:images' : 'lucide:book-open'} aria-hidden="true"></iconify-icon>
          <div class="search-idle-copy">
            <strong>{assetsMode ? '搜索并批量打包 Wiki 素材' : '搜索卡拉彼丘 Wiki 词条'}</strong>
            <p>{assetsMode ? '支持在线试听音频、预览高清立绘，并跨页勾选多个文件打包为 ZIP。' : '支持角色设定、武器数据、地图攻略查询，也可直接点选下方常用入口。'}</p>
          </div>
        </div>
        <div class="scenario-grid">
          {#if assetsMode}
            <button class="scenario-card" type="button" onclick={() => onSuggestion('立绘')}>
              <iconify-icon icon="lucide:image" aria-hidden="true"></iconify-icon>
              <span><strong>角色立绘 / 时装</strong><small>检索角色原画与外观图</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('BGM')}>
              <iconify-icon icon="lucide:music" aria-hidden="true"></iconify-icon>
              <span><strong>背景音乐 BGM</strong><small>在线试听并批量下载音频</small></span>
            </button>
            <button class="scenario-card is-accent" type="button" onclick={() => onSwitchProfile('categoryDownload')}>
              <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>
              <span><strong>按分类整包下载 ZIP</strong><small>切换分类模式打包整类素材</small></span>
            </button>
          {:else}
            <button class="scenario-card" type="button" onclick={() => onSuggestion('超弦体')}>
              <iconify-icon icon="lucide:users" aria-hidden="true"></iconify-icon>
              <span><strong>超弦体角色</strong><small>查看角色档案与技能资料</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('武器')}>
              <iconify-icon icon="lucide:crosshair" aria-hidden="true"></iconify-icon>
              <span><strong>武器数据</strong><small>查询主武器与性能参数</small></span>
            </button>
            <button class="scenario-card" type="button" onclick={() => onSuggestion('地图')}>
              <iconify-icon icon="lucide:map" aria-hidden="true"></iconify-icon>
              <span><strong>地图攻略</strong><small>浏览地图点位与玩法机制</small></span>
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
        title="批量下载"
        info={selectionInfo}
        progress={zipProgress}
        allSelected={pageAllSelected}
        disabled={selectedFilesTotal === 0}
        loading={loadingDetails}
        downloading={zipDownloading}
        concurrency={downloadConcurrency}
        selectedCount={selectedFilesTotal}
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
