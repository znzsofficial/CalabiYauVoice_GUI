<script lang="ts">
  import { t, english } from '../i18n/locale';
  import { handleModalTrap } from './navCatalogMeta';
  import type { CollectionModalData } from './toolboxes';

  interface Props {
    modal: CollectionModalData;
    navTitle: (title: string) => string;
    onClose: () => void;
  }

  let { modal, navTitle, onClose }: Props = $props();

  let closeBtnEl = $state<HTMLButtonElement | null>(null);

  $effect(() => {
    void modal;
    closeBtnEl?.focus();
  });
</script>

<div
  class="collection-modal-backdrop"
  onclick={(e) => { if (e.target === e.currentTarget) onClose(); }}
  onkeydown={handleModalTrap}
  role="dialog"
  aria-modal="true"
  aria-label={navTitle(modal.title)}
  tabindex="-1"
>
  <div class="collection-modal-content">
    <div class="coll-modal-header">
      <div class="coll-modal-title-wrap">
        <div class="coll-modal-icon-badge">
          <iconify-icon icon={modal.icon}></iconify-icon>
        </div>
        <div class="coll-modal-text-group">
          <div class="coll-modal-title-row">
            <h3 class="coll-modal-title">{navTitle(modal.title)}</h3>
            <span class="coll-modal-count-badge">{modal.items.length} {$english ? 'links' : '个入口'}</span>
          </div>
          <p class="coll-modal-subtitle">{navTitle(modal.subtitle)}</p>
        </div>
      </div>
      <button
        bind:this={closeBtnEl}
        class="modal-close-btn"
        type="button"
        onclick={onClose}
        aria-label={$t('siteClose')}
      >
        <iconify-icon icon="lucide:x"></iconify-icon>
      </button>
    </div>

    <div class="coll-modal-body">
      <div class="coll-tools-grid">
        {#each modal.items as tool, toolIdx (tool.title)}
          <a
            class="coll-tool-card"
            href={tool.url}
            target="_blank"
            rel="noopener noreferrer"
            style="--tool-index: {toolIdx};"
          >
            <div class="coll-tool-icon-box">
              <iconify-icon icon={tool.icon}></iconify-icon>
            </div>
            <div class="coll-tool-info">
              <div class="coll-tool-title-row">
                <strong class="coll-tool-title">{navTitle(tool.title)}</strong>
                <span class="coll-tool-tag">{navTitle(tool.tag)}</span>
              </div>
              {#if tool.desc}
                <p class="coll-tool-desc">{navTitle(tool.desc)}</p>
              {/if}
            </div>
            <div class="coll-tool-arrow-wrap">
              <iconify-icon icon="lucide:arrow-up-right"></iconify-icon>
            </div>
          </a>
        {/each}
      </div>
    </div>

    {#if modal.footerTip || modal.wikiUrl}
      <div class="coll-modal-footer">
        <span class="coll-footer-tip">{navTitle(modal.footerTip || '')}</span>
        {#if modal.wikiUrl}
          <a
            class="coll-wiki-link"
            href={modal.wikiUrl}
            target="_blank"
            rel="noopener noreferrer"
          >
            <span>{$t('siteGuide')}</span>
            <iconify-icon icon="lucide:external-link"></iconify-icon>
          </a>
        {/if}
      </div>
    {/if}
  </div>
</div>
