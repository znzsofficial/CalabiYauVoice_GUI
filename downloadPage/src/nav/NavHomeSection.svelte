<script lang="ts">
  import type { Snippet } from 'svelte';
  import { t, english } from '../i18n/locale';
  import { getItemIcon } from './gameAssets';
  import { getCollectionDesc, getCollectionIcon, getPortalSub } from './navCatalogMeta';
  import type { NavItem } from './sidebar';
  import type { CollectionModalData } from './toolboxes';

  interface Props {
    directItems: NavItem[];
    groupItems: NavItem[];
    filterActive: boolean;
    expandedHomeGroups: Record<string, boolean>;
    navTitle: (title: string) => string;
    highlightedTitle: Snippet<[string]>;
    getModalDataForGroup: (groupTitle: string) => CollectionModalData | null;
    onOpenCollectionModal: (data: CollectionModalData, trigger?: HTMLElement) => void;
    onToggleHomeGroupExpand: (title: string) => void;
  }

  let {
    directItems,
    groupItems,
    filterActive,
    expandedHomeGroups,
    navTitle,
    highlightedTitle,
    getModalDataForGroup,
    onOpenCollectionModal,
    onToggleHomeGroupExpand
  }: Props = $props();
</script>

<!-- 1. 官方门户核心入口 -->
{#if directItems.length > 0}
  <div class="tier-block home-portal-block">
    <div class="tier-label">
      <iconify-icon icon="lucide:compass" class="tier-icon"></iconify-icon>
      <span>{$t('sitePortals')}</span>
    </div>
    <div class="home-portal-grid">
      {#each directItems as item (item.title)}
        <a
          class="home-portal-card"
          href={item.url}
          target="_blank"
          rel="noopener noreferrer"
          title={navTitle(item.title)}
        >
          <div class="home-portal-icon-box">
            <iconify-icon icon={getItemIcon(item.title)}></iconify-icon>
          </div>
          <div class="home-portal-texts">
            <strong class="home-portal-title">{@render highlightedTitle(item.title)}</strong>
            <span class="home-portal-sub">{navTitle(getPortalSub(item.title))}</span>
          </div>
          <iconify-icon icon="lucide:arrow-up-right" class="home-portal-arrow"></iconify-icon>
        </a>
      {/each}
    </div>
  </div>
{/if}

<!-- 2. 精选分类合集矩阵（支持内联展开/收起，也可打开全览弹窗） -->
{#if groupItems.length > 0}
  <div class="tier-block home-collections-block">
    <div class="tier-label">
      <iconify-icon icon="lucide:layout-grid" class="tier-icon"></iconify-icon>
      <span>{$t('siteFeatured')}</span>
    </div>
    <div class="home-collections-grid">
      {#each groupItems as group (group.title)}
        {@const modalData = getModalDataForGroup(group.title)}
        {@const hiddenCount = Math.max(0, group.children.length - 4)}
        {@const useInlineExpand = hiddenCount > 0 && hiddenCount <= 6}
        {@const isExpanded = !!expandedHomeGroups[group.title] || filterActive}
        {@const visibleChildren = isExpanded || hiddenCount === 0 ? group.children : group.children.slice(0, 4)}
        <div class="home-collection-card">
          <div class="home-coll-header">
            <div class="home-coll-title-row">
              <div class="home-coll-icon-box">
                <iconify-icon icon={getCollectionIcon(group.title)}></iconify-icon>
              </div>
              <div class="home-coll-title-wrap">
                <div class="home-coll-title-line">
                  <strong class="home-coll-title">{@render highlightedTitle(group.title)}</strong>
                  <span class="home-coll-count">{group.children.length} {$english ? 'items' : '项'}</span>
                </div>
                <span class="home-coll-desc">{navTitle(getCollectionDesc(group.title))}</span>
              </div>
            </div>
            {#if modalData}
              <button
                class="home-coll-expand-btn"
                type="button"
                onclick={(e) => onOpenCollectionModal(modalData, e.currentTarget as HTMLElement)}
                title={($english ? `Details for ${navTitle(group.title)}` : `以弹窗查看 ${group.title} 详细说明`)}
              >
                <iconify-icon icon="lucide:layout-grid"></iconify-icon>
                <span>{$t('siteOverview')}</span>
              </button>
            {/if}
          </div>

          <div class="home-coll-pills">
            {#each visibleChildren as child (child.title)}
              <a
                class="home-coll-pill"
                href={child.url}
                target="_blank"
                rel="noopener noreferrer"
                title={navTitle(child.title)}
              >
                <span class="home-coll-pill-text">{@render highlightedTitle(child.title)}</span>
                <iconify-icon icon="lucide:arrow-up-right" class="pill-mini-arrow"></iconify-icon>
              </a>
            {/each}
            {#if !filterActive && hiddenCount > 0}
              {#if useInlineExpand}
                <button
                  class="home-coll-more-btn"
                  type="button"
                  aria-expanded={isExpanded}
                  onclick={() => onToggleHomeGroupExpand(group.title)}
                >
                  <span>{isExpanded ? $t('siteLess') : ($english ? `Show all (+${hiddenCount})` : `展开全部 (+${hiddenCount})`)}</span>
                  <iconify-icon icon={isExpanded ? 'lucide:chevron-up' : 'lucide:chevron-down'}></iconify-icon>
                </button>
              {:else if modalData}
                <button
                  class="home-coll-more-btn"
                  type="button"
                  onclick={(e) => onOpenCollectionModal(modalData, e.currentTarget as HTMLElement)}
                >
                  <span>{$english ? 'View all' : '查看全部'} ({group.children.length})</span>
                  <iconify-icon icon="lucide:chevron-right"></iconify-icon>
                </button>
              {/if}
            {/if}
          </div>
        </div>
      {/each}
    </div>
  </div>
{/if}
