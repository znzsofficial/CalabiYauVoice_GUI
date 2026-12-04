<script lang="ts">
  let {
    title = '',
    info = '',
    progress = '',
    allSelected = false,
    disabled = false,
    downloading = false,
    concurrency = 4,
    downloadLabel = '下载 ZIP',
    downloadingLabel = '打包中...',
    variant = 'bar' as 'bar' | 'rail',
    includeSubcats = false,
    showIncludeSubcats = false,
    clearAllEnabled = false,
    onToggleAll = () => {},
    onClearAll = () => {},
    onDownload = () => {},
    onCancel = () => {},
    onConcurrencyChange = (value: number) => {},
    onToggleIncludeSubcats = () => {},
  }: {
    title?: string;
    info?: string;
    progress?: string;
    allSelected?: boolean;
    disabled?: boolean;
    downloading?: boolean;
    concurrency?: number;
    downloadLabel?: string;
    downloadingLabel?: string;
    variant?: 'bar' | 'rail';
    includeSubcats?: boolean;
    showIncludeSubcats?: boolean;
    clearAllEnabled?: boolean;
    onToggleAll?: () => void;
    onClearAll?: () => void;
    onDownload?: () => void;
    onCancel?: () => void;
    onConcurrencyChange?: (value: number) => void;
    onToggleIncludeSubcats?: () => void;
  } = $props();

  function handleConcurrencyChange(event: Event): void {
    onConcurrencyChange(Number((event.currentTarget as HTMLInputElement).value));
  }
</script>

<div class:rail={variant === 'rail'} class="bulk-download-bar">
  <div class="bulk-download-info">
    <strong>{title}</strong>
    <span>{info}</span>
    {#if progress}<span>{progress}</span>{/if}
  </div>
  <div class="bulk-download-actions">
    <div class="bulk-selection-actions">
      <button class="btn outline" type="button" disabled={downloading} onclick={onToggleAll}>{allSelected ? '取消全选本页' : '全选本页'}</button>
      {#if clearAllEnabled}
        <button class="btn outline" type="button" disabled={downloading || disabled} onclick={onClearAll}>清空全部</button>
      {/if}
    </div>
    {#if showIncludeSubcats}
      <label class="include-subcats">
        <input type="checkbox" checked={includeSubcats} disabled={downloading} onchange={onToggleIncludeSubcats}>
        <span>含子分类</span>
      </label>
    {/if}
    <label class="concurrency-control">
      <span>同时下载数</span>
      {#if variant === 'rail'}
        <div class="concurrency-slider-wrap">
          <input value={concurrency} type="range" min="1" max="16" step="1" disabled={downloading} oninput={handleConcurrencyChange}>
          <strong>{concurrency}</strong>
        </div>
      {:else}
        <input value={concurrency} type="number" min="1" max="16" step="1" disabled={downloading} onchange={handleConcurrencyChange}>
      {/if}
    </label>
    {#if downloading}
      <button class="btn outline search-action" type="button" onclick={onCancel}>取消</button>
    {:else}
      <button class="btn primary search-action" type="button" disabled={disabled} onclick={onDownload}>
        <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>{downloadLabel}
      </button>
    {/if}
  </div>
</div>

<style>
  .bulk-download-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 14px;
    padding: 12px 16px;
    border: 1px solid var(--border);
    border-radius: var(--radius);
    background-color: var(--card);
    color: var(--card-foreground);
    margin-bottom: 12px;
  }

  .bulk-download-bar:focus-within {
    border-color: var(--search-field-border);
  }

  .bulk-download-info {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
    font-size: 0.8125rem;
    min-width: 0;
  }

  .bulk-download-info strong {
    font-size: 0.875rem;
    white-space: nowrap;
  }

  .bulk-download-info span {
    color: var(--search-secondary-text);
    white-space: nowrap;
  }

  .bulk-download-actions {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-shrink: 0;
    flex-wrap: wrap;
  }

  .bulk-selection-actions {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
  }

  .include-subcats {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    color: var(--muted-foreground);
    font-size: 13px;
    user-select: none;
    cursor: pointer;
  }

  .include-subcats input {
    width: 14px;
    height: 14px;
    accent-color: var(--primary);
  }

  .include-subcats:has(input:disabled) {
    opacity: 0.55;
    cursor: not-allowed;
  }

  .concurrency-control {
    display: flex;
    align-items: center;
    gap: 6px;
    color: var(--muted-foreground);
    font-size: 13px;
  }

  .concurrency-control input {
    width: 58px;
    height: 34px;
    border: 1px solid var(--border);
    border-radius: 8px;
    background: var(--background);
    color: inherit;
    padding: 0 8px;
    font: inherit;
    transition: border-color 0.15s, box-shadow 0.2s;
  }

  .concurrency-control input:focus {
    outline: none;
    border-color: var(--ring);
    box-shadow: 0 0 0 3px color-mix(in srgb, var(--ring) 15%, transparent);
  }

  .bulk-download-bar.rail {
    flex-direction: column;
    align-items: stretch;
    gap: 12px;
    margin-bottom: 0;
  }

  .bulk-download-bar.rail .bulk-download-info {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .bulk-download-bar.rail .bulk-download-info span {
    white-space: normal;
  }

  .bulk-download-bar.rail .bulk-download-actions {
    flex-direction: column;
    align-items: stretch;
  }

  .rail .bulk-selection-actions .btn {
    flex: 1 0 auto;
  }

  .bulk-download-bar.rail .concurrency-control {
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
  }

  .concurrency-slider-wrap {
    display: flex;
    align-items: center;
    gap: 10px;
  }

  .concurrency-slider-wrap input[type="range"] {
    flex: 1;
    min-width: 0;
    width: auto;
    height: 4px;
    padding: 0;
    border: 0;
    border-radius: 999px;
    background: var(--border);
    accent-color: var(--primary);
  }

  .concurrency-slider-wrap strong {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 28px;
    height: 24px;
    border: 1px solid var(--border);
    border-radius: 6px;
    background: var(--background);
    color: var(--foreground);
    font-size: 0.75rem;
    font-weight: 600;
  }

  @media (max-width: 640px) {
    .bulk-download-bar {
      flex-direction: column;
      align-items: stretch;
      gap: 10px;
      padding: 12px;
    }

    .bulk-download-info {
      flex-direction: column;
      align-items: flex-start;
      gap: 4px;
    }

    .bulk-download-actions {
      flex-wrap: wrap;
    }
  }
</style>
