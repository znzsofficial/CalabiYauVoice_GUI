<script lang="ts">
  import { onMount } from 'svelte';
  import { t, english } from '../i18n/locale';
  import { handleModalTrap } from './navCatalogMeta';
  import { proxiedWallpaperUrl, type WallpaperInfo } from './wallpaper';

  interface Props {
    currentWallpaper: WallpaperInfo | null;
    wallpaperActive: boolean;
    changingWallpaper: boolean;
    wallpaperLoadError: string;
    onClose: () => void;
    onToggleWallpaper: () => void;
    onRollWallpaper: () => void;
    onImageError: (event: Event) => void;
  }

  let {
    currentWallpaper,
    wallpaperActive,
    changingWallpaper,
    wallpaperLoadError,
    onClose,
    onToggleWallpaper,
    onRollWallpaper,
    onImageError
  }: Props = $props();

  let closeBtnEl = $state<HTMLButtonElement | null>(null);

  onMount(() => {
    closeBtnEl?.focus();
  });
</script>

<div
  class="wallpaper-modal-backdrop"
  onclick={(e) => { if (e.target === e.currentTarget) onClose(); }}
  onkeydown={handleModalTrap}
  role="dialog"
  aria-modal="true"
  aria-label={$t('sitePreviewLabel')}
  tabindex="-1"
>
  <div class="wallpaper-modal-content">
    <div class="wp-modal-header">
      <div class="wp-modal-title-row">
        <iconify-icon icon="lucide:image"></iconify-icon>
        <h3>{currentWallpaper ? currentWallpaper.title : $t('siteOfficialWp')}</h3>
      </div>
      <button
        bind:this={closeBtnEl}
        class="modal-close-btn"
        type="button"
        onclick={onClose}
        aria-label={$t('siteCloseWp')}
      >
        <iconify-icon icon="lucide:x"></iconify-icon>
      </button>
    </div>

    <div class="wp-modal-img-wrap">
      {#if currentWallpaper}
        <img
          src={proxiedWallpaperUrl(currentWallpaper.url)}
          alt={currentWallpaper.title}
          crossorigin="anonymous"
          referrerpolicy="no-referrer"
          onerror={onImageError}
        >
      {:else}
        <div class="wp-modal-placeholder">
          <iconify-icon icon="lucide:image"></iconify-icon>
          <span role="status">{wallpaperLoadError || $t('siteLoadingWp')}</span>
        </div>
      {/if}
    </div>

    <div class="wp-modal-footer">
      <span class="wp-modal-tip">
        {#if currentWallpaper && wallpaperLoadError}
          <span role="status">{wallpaperLoadError}</span>
        {:else if currentWallpaper?.totalCount && currentWallpaper.totalCount > 0}
          {#if $english}Random selection from {currentWallpaper.totalCount} official wallpapers{:else}从 {currentWallpaper.totalCount} 张官方壁纸中随机选取{/if}
        {:else}
          {$english ? 'Random official wallpaper' : '官方壁纸库随机抽取'}
        {/if}
      </span>
      <div class="wp-modal-actions">
        <button
          class="btn outline wp-action-btn"
          type="button"
          aria-pressed={wallpaperActive}
          onclick={onToggleWallpaper}
        >
          <iconify-icon icon={wallpaperActive ? 'lucide:eye-off' : 'lucide:eye'}></iconify-icon>
          <span>{wallpaperActive ? $t('siteHideWp') : $t('siteShowWp')}</span>
        </button>
        <button
          class="btn outline wp-action-btn"
          type="button"
          disabled={changingWallpaper}
          onclick={onRollWallpaper}
        >
          <iconify-icon icon="lucide:dice-5"></iconify-icon>
          <span>{$t('siteNext')}</span>
        </button>
        {#if currentWallpaper}
          <a
            class="btn primary wp-action-btn"
            href={currentWallpaper.url}
            target="_blank"
            rel="noopener noreferrer"
            download={`${currentWallpaper.title}.png`}
          >
            <iconify-icon icon="lucide:download"></iconify-icon>
            <span>{$t('siteSave')}</span>
          </a>
        {/if}
      </div>
    </div>
  </div>
</div>
