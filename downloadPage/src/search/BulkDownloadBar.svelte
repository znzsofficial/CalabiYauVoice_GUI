<script lang="ts">
  import { t } from '../i18n/locale';
  let {
    title = '',
    info = '',
    progress = '',
    allSelected = false,
    disabled = false,
    loading = false,
    downloading = false,
    concurrency = 4,
    selectedCount = 0,
    downloadLabel,
    downloadingLabel,
    variant = 'bar' as 'bar' | 'rail',
    includeSubcats = false,
    showIncludeSubcats = false,
    clearAllEnabled = false,
    onToggleAll = () => {},
    onClearAll = () => {},
    onDownload = () => {},
    onCancel = () => {},
    onConcurrencyChange = (_value: number) => {},
    onToggleIncludeSubcats = () => {},
  }: {
    title?: string;
    info?: string;
    progress?: string;
    allSelected?: boolean;
    disabled?: boolean;
    loading?: boolean;
    downloading?: boolean;
    concurrency?: number;
    selectedCount?: number;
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

  let mobileDocked = $derived(selectedCount > 0 || clearAllEnabled || downloading);

  function handleConcurrencyChange(event: Event): void {
    onConcurrencyChange(Number((event.currentTarget as HTMLInputElement).value));
  }
</script>

<div class:rail={variant === 'rail'} class:mobile-docked={mobileDocked} class:is-downloading={downloading} class="bulk-download-bar">
  {#if downloading}
    <div class="bulk-progress-track" aria-hidden="true">
      <span class="bulk-progress-bar"></span>
    </div>
  {/if}
  <div class="bulk-download-info">
    <div class="bulk-download-head">
      <strong>{title}</strong>
      {#if downloading}
        <span class="bulk-downloading-badge" role="status">
          <span class="suggest-spinner" aria-hidden="true"></span>
          <span>{downloadingLabel ?? $t('assetCreatingZip')}</span>
        </span>
      {/if}
    </div>
    <span class="bulk-info-text" class:is-loading={loading} role={loading ? 'status' : undefined}>
      {#if loading}<span class="suggest-spinner" aria-hidden="true"></span>{/if}
      <span>{info}</span>
    </span>
    {#if progress}<span class="bulk-progress-text" role="status">{progress}</span>{/if}
  </div>
  <div class="bulk-download-actions">
    <div class="bulk-selection-actions">
      <button class="btn outline" type="button" disabled={downloading || loading} onclick={onToggleAll}>{allSelected ? $t('assetDeselectPage') : $t('assetSelectPage')}</button>
      {#if clearAllEnabled}
        <button class="btn outline" type="button" disabled={downloading || disabled} onclick={onClearAll}>{$t('assetClearAll')}</button>
      {/if}
    </div>
    {#if showIncludeSubcats}
      <label class="include-subcats">
        <input type="checkbox" checked={includeSubcats} disabled={downloading} onchange={onToggleIncludeSubcats}>
        <span>{$t('assetIncludeSubcategories')}</span>
      </label>
    {/if}
    <label class="concurrency-control">
      <span>{$t('assetConcurrentDownloads')}</span>
      {#if variant === 'rail'}
        <div class="concurrency-slider-wrap">
          <input value={concurrency} type="range" min="1" max="16" step="1" aria-label={$t('assetConcurrentDownloads')} disabled={downloading} oninput={handleConcurrencyChange}>
          <span class="concurrency-value">{concurrency}</span>
        </div>
      {:else}
        <input value={concurrency} type="number" min="1" max="16" step="1" aria-label={$t('assetConcurrentDownloads')} disabled={downloading} onchange={handleConcurrencyChange}>
      {/if}
    </label>
    <div class="bulk-primary-action">
      {#if downloading}
        <button class="btn outline search-action" type="button" onclick={onCancel}>{$t('assetCancel')}</button>
      {:else}
        <button class="btn primary search-action" type="button" disabled={disabled} onclick={onDownload}>
          <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>{downloadLabel ?? $t('assetDownloadZip')}
        </button>
      {/if}
    </div>
  </div>
</div>

<style>
  .bulk-download-bar {
    position: relative;
    overflow: hidden;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 14px;
    padding: 12px 16px;
    border: 1px solid var(--border);
    border-radius: var(--radius-lg);
    background-color: var(--card);
    color: var(--card-foreground);
    margin-bottom: 12px;
  }

  .bulk-download-bar:focus-within {
    border-color: var(--border-strong);
  }

  .bulk-progress-track {
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    height: 2px;
    background: var(--brand-accent-soft);
    overflow: hidden;
  }

  .bulk-progress-bar {
    display: block;
    width: 40%;
    height: 100%;
    background: var(--brand-accent);
    animation: bulkSlide 1.3s ease-in-out infinite;
  }

  @keyframes bulkSlide {
    0% { transform: translateX(-100%); }
    100% { transform: translateX(300%); }
  }

  .bulk-download-info {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
    font-size: 0.8125rem;
    min-width: 0;
  }

  .bulk-download-head {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
  }

  .bulk-download-info strong {
    font-size: 0.875rem;
    white-space: nowrap;
  }

  .bulk-downloading-badge {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 2px 8px;
    border-radius: 999px;
    background: var(--brand-accent-soft);
    color: var(--brand-accent-ink);
    font-size: 0.75rem;
    font-weight: 600;
    white-space: nowrap;
  }

  .bulk-info-text,
  .bulk-progress-text {
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }

  .bulk-info-text.is-loading {
    display: inline-flex;
    align-items: center;
    gap: 6px;
  }

  .bulk-progress-text {
    color: var(--brand-accent-ink);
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

  .bulk-primary-action {
    display: flex;
  }

  .bulk-primary-action .btn {
    width: 100%;
  }

  .include-subcats {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    min-height: 32px;
    color: var(--muted-foreground);
    font-size: 0.8125rem;
    user-select: none;
    cursor: pointer;
  }

  .include-subcats input {
    width: 16px;
    height: 16px;
    accent-color: var(--brand-accent);
  }

  .include-subcats input:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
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
    font-size: 0.8125rem;
  }

  .concurrency-control input[type="number"] {
    width: 58px;
    height: 34px;
    border: 1px solid var(--border);
    border-radius: var(--radius-md);
    background: var(--card);
    color: var(--foreground);
    padding: 0 8px;
    font: inherit;
    font-variant-numeric: tabular-nums;
    transition: border-color 0.15s ease;
  }

  .concurrency-control input[type="number"]:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
    border-color: var(--ring);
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

  .bulk-download-bar.rail .bulk-info-text,
  .bulk-download-bar.rail .bulk-progress-text {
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
    gap: 4px;
  }

  .concurrency-slider-wrap {
    display: flex;
    align-items: center;
    gap: 10px;
    min-height: 28px;
  }

  .concurrency-slider-wrap input[type="range"] {
    flex: 1;
    min-width: 0;
    width: auto;
    height: 24px;
    padding: 0;
    margin: 0;
    border: 0;
    background: transparent;
    accent-color: var(--brand-accent);
    cursor: pointer;
  }

  .concurrency-slider-wrap input[type="range"]:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
    border-radius: var(--radius-sm);
  }

  .concurrency-value {
    min-width: 22px;
    text-align: right;
    color: var(--foreground);
    font-size: 0.8125rem;
    font-weight: 600;
    font-variant-numeric: tabular-nums;
  }

  @media (max-width: 900px) {
    .bulk-download-bar.mobile-docked {
      position: fixed;
      left: 0;
      right: 0;
      bottom: 0;
      z-index: var(--z-dock, 55);
      margin: 0;
      border-left: 0;
      border-right: 0;
      border-bottom: 0;
      border-radius: var(--radius-lg) var(--radius-lg) 0 0;
      box-shadow: 0 -8px 24px -10px oklch(0 0 0 / 0.18);
      padding: 10px 14px max(10px, env(safe-area-inset-bottom));
      gap: 8px;
    }

    .bulk-download-bar.mobile-docked .bulk-download-info {
      flex-direction: row;
      align-items: center;
      justify-content: space-between;
      gap: 6px 10px;
    }

    .bulk-download-bar.mobile-docked .bulk-download-actions {
      flex-direction: row;
      align-items: center;
      justify-content: space-between;
      gap: 8px;
    }

    .bulk-download-bar.mobile-docked .concurrency-control {
      display: none;
    }

    .bulk-download-bar.mobile-docked .bulk-selection-actions {
      gap: 6px;
    }

    .bulk-download-bar.mobile-docked .bulk-selection-actions .btn {
      flex: 0 0 auto;
      min-height: 36px;
      padding: 0 10px;
      font-size: 0.75rem;
    }

    .bulk-download-bar.mobile-docked .bulk-primary-action {
      margin-left: auto;
    }

    .bulk-download-bar.mobile-docked .bulk-primary-action .btn {
      height: 38px;
      padding: 0 14px;
      font-size: 0.8125rem;
    }
  }

  @media (max-width: 640px) {
    .bulk-download-bar:not(.mobile-docked) {
      flex-direction: column;
      align-items: stretch;
      gap: 10px;
      padding: 12px;
    }

    .bulk-download-bar:not(.mobile-docked) .bulk-download-info {
      flex-direction: column;
      align-items: flex-start;
      gap: 4px;
    }

    .bulk-download-bar:not(.mobile-docked) .bulk-download-actions {
      flex-wrap: wrap;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .bulk-progress-bar {
      animation: none;
      width: 100%;
      opacity: 0.5;
    }
  }
</style>
