<script lang="ts">
  import { t, english } from './i18n/locale';
  type ExportOption = {
    title: string;
    rows: number;
    columns: number;
    description?: string;
    download: () => void;
  };

  let { options, note, disabled = false }: {
    options: ExportOption[];
    note?: string;
    disabled?: boolean;
  } = $props();

  const panelId = $props.id();
  let panel: HTMLDivElement;
  const unavailable = $derived(disabled || !options.some(option => option.rows > 0));

  function position(event: MouseEvent & { currentTarget: HTMLButtonElement }) {
    // Native popovers escape the dialog's clipped scroll area and handle Escape independently.
    const { top, right } = event.currentTarget.getBoundingClientRect();
    const margin = 10;
    const width = Math.min(360, window.innerWidth - margin * 2);
    panel.style.left = Math.max(margin, Math.min(right, window.innerWidth - margin) - width) + 'px';
    panel.style.bottom = Math.max(margin, window.innerHeight - top + 6) + 'px';
    panel.style.maxHeight = Math.max(0, top - margin - 6) + 'px';
  }
</script>

<svelte:window onresize={() => panel.hidePopover?.()} />

<button class="bd-export-btn" type="button" popovertarget={panelId} disabled={unavailable} onclick={position}>
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
    <path d="M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5" />
  </svg>
  {$t('export')}
  <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
    <path d="m6 9 6 6 6-6" />
  </svg>
</button>

<div id={panelId} popover="auto" class="csv-panel" bind:this={panel} role="group" aria-label={$t('exportScope')}>
  {#each options as option (option.title)}
    <button type="button" disabled={unavailable || !option.rows} onclick={() => {
      panel.hidePopover();
      option.download();
    }}>
      <span class="csv-label">
        <strong>{option.title}</strong>
        <span>{$english ? `${option.rows} ${option.rows === 1 ? "row" : "rows"}, ${option.columns} ${option.columns === 1 ? "column" : "columns"}` : `${option.rows} 行，${option.columns} 列`}</span>
      </span>
      {#if option.description}<span class="csv-description">{option.description}</span>{/if}
    </button>
  {/each}
  {#if note}<p>{note}</p>{/if}
</div>

<style>
  .bd-export-btn, .csv-panel button {
    min-height: 40px;
    border-radius: 8px;
    background: var(--card);
    color: var(--foreground);
    font: inherit;
    cursor: pointer;
  }
  .bd-export-btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    border: 1px solid var(--border);
    padding: 0 10px;
    white-space: nowrap;
  }
  .bd-export-btn:hover:not(:disabled), .csv-panel button:hover:not(:disabled) {
    background: var(--surface-hover);
    border-color: var(--border-strong);
  }
  button:disabled { opacity: .45; cursor: default }
  button:focus-visible { outline: 2px solid var(--ring); outline-offset: 1px }
  .csv-panel {
    position: fixed;
    inset: auto;
    margin: 0;
    box-sizing: border-box;
    width: min(360px, 100vw - 20px);
    overflow-y: auto;
    overscroll-behavior: contain;
    padding: 6px;
    background: var(--card);
    color: var(--foreground);
    border: 1px solid var(--border-strong);
    border-radius: 12px;
    box-shadow: 0 6px 18px oklch(0 0 0 / .15);
    font-size: 13px;
    font-variant-numeric: tabular-nums;
  }
  .csv-panel button {
    display: block;
    width: 100%;
    padding: 10px;
    text-align: left;
    border: none;
  }
  .csv-label { display: flex; flex-wrap: wrap; align-items: baseline; justify-content: space-between; gap: 4px }
  .csv-label span { color: var(--brand-accent-ink) }
  .csv-description, .csv-panel p { display: block; color: var(--muted-foreground); line-height: 1.55; overflow-wrap: anywhere }
  .csv-description { margin-top: 4px }
  .csv-panel p { margin: 0 10px; padding: 10px 0 4px; border-top: 1px solid var(--border); font-size: 12px }
</style>
