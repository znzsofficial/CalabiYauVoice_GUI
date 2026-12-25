<script lang="ts">
  import type { Snippet } from 'svelte';
  import type { Attachment } from 'svelte/attachments';
  import { t, english } from '../i18n/locale';
  import type { CharacterCandidate } from './avatars';
  import { getItemIcon } from './gameAssets';
  import type { NavMediaAsset } from './media';
  import { getGroupMedia, getSubgroupIcon, getWeaponOwnerDisplay } from './navCatalogMeta';
  import type { NavItem } from './sidebar';
  import type { CollectionModalData } from './toolboxes';

  interface Props {
    sectionTitle: string;
    directItems: NavItem[];
    groupItems: NavItem[];
    characterCandidates: CharacterCandidate[];
    mediaUrls: Record<NavMediaAsset['kind'], Record<string, string>>;
    navTitle: (title: string) => string;
    highlightedTitle: Snippet<[string]>;
    observeMedia: (assets: NavMediaAsset[]) => Attachment;
    getModalDataForGroup: (groupTitle: string) => CollectionModalData | null;
    onOpenCollectionModal: (data: CollectionModalData, trigger?: HTMLElement) => void;
  }

  let {
    sectionTitle,
    directItems,
    groupItems,
    characterCandidates,
    mediaUrls,
    navTitle,
    highlightedTitle,
    observeMedia,
    getModalDataForGroup,
    onOpenCollectionModal
  }: Props = $props();

  const avatarMap = $derived(mediaUrls.avatars);
</script>

{#if directItems.length > 0}
  <div class="tier-block direct-links-block">
    <div class="tier-label">
      <iconify-icon icon="lucide:compass" class="tier-icon"></iconify-icon>
      <span>{$t('siteShortcuts')}</span>
    </div>
    <div class="direct-chips-grid">
      {#each directItems as item (item.title)}
        {#if item.url}
          <a
            class="nav-link-pill core-pill"
            href={item.url}
            target="_blank"
            rel="noopener noreferrer"
            title={navTitle(item.title)}
          >
            <span class="core-pill-icon-box">
              <iconify-icon icon={getItemIcon(item.title)} class="chip-item-icon"></iconify-icon>
            </span>
            <span class="pill-label">{@render highlightedTitle(item.title)}</span>
            <iconify-icon icon="lucide:arrow-up-right" class="pill-arrow"></iconify-icon>
          </a>
        {:else}
          <span class="nav-link-pill pill-plain">
            <span class="core-pill-icon-box">
              <iconify-icon icon={getItemIcon(item.title)} class="chip-item-icon"></iconify-icon>
            </span>
            <span class="pill-label">{@render highlightedTitle(item.title)}</span>
          </span>
        {/if}
      {/each}
    </div>
  </div>
{/if}

<!-- L2 分类子卡片合集 (Sub-groups) -->
{#if groupItems.length > 0}
  <div class="tier-block groups-block">
    <div class="tier-label">
      <iconify-icon icon="lucide:layers" class="tier-icon"></iconify-icon>
      <span>{$t('siteCollections')}</span>
    </div>

    <div class="subgroups-grid">
      {#each groupItems as group (group.title)}
        <div class="subgroup-card">
          <div class="subgroup-card-header">
            <div class="subgroup-card-title-wrap">
              <span class="subgroup-title-indicator">
                <iconify-icon icon={getSubgroupIcon(group.title)} class="subgroup-dot-icon"></iconify-icon>
              </span>
              <strong class="subgroup-card-title">{@render highlightedTitle(group.title)}</strong>
              <span class="subgroup-count-badge">{group.children.length}</span>
            </div>

            <div class="subgroup-header-actions">
              {#if getModalDataForGroup(group.title)}
                {@const modalData = getModalDataForGroup(group.title)!}
                <button
                  class="subgroup-action-btn"
                  type="button"
                  onclick={(e) => onOpenCollectionModal(modalData, e.currentTarget as HTMLElement)}
                  title={($english ? `View all in ${navTitle(group.title)}` : `以弹窗全览 ${group.title}`)}
                  aria-label={($english ? `View all in ${navTitle(group.title)}` : `以弹窗全览 ${group.title}`)}
                >
                  <iconify-icon icon="lucide:layout-grid"></iconify-icon>
                </button>
              {/if}

              {#if group.url}
                <a
                  class="subgroup-action-btn"
                  href={group.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  title={($english ? `Open ${navTitle(group.title)} on the Wiki` : `前往 ${group.title} 原页面`)}
                  aria-label={($english ? `Open ${navTitle(group.title)} on the Wiki` : `前往 ${group.title} 原页面`)}
                >
                  <iconify-icon icon="lucide:arrow-up-right"></iconify-icon>
                </a>
              {/if}
            </div>
          </div>

          <!-- L3 地图视觉画廊 / 武器战术臂章 / 紧凑词条链接项 -->
          {#if sectionTitle === '地图'}
            <div class="map-cards-grid" {@attach observeMedia(getGroupMedia(sectionTitle, group.children, characterCandidates))}>
              {#each group.children as child (child.title)}
                {@const mapImg = mediaUrls.maps[child.title]}
                {#if child.url}
                  <a
                    class="map-visual-card"
                    class:has-art={!!mapImg}
                    href={child.url}
                    target="_blank"
                    rel="noopener noreferrer"
                    title={navTitle(child.title)}
                  >
                    {#if mapImg}
                      <img
                        class="map-card-img"
                        src={mapImg}
                        alt=""
                        loading="lazy"
                        decoding="async"
                        referrerpolicy="no-referrer"
                      >
                    {:else}
                      <div class="map-card-placeholder" aria-hidden="true">
                        <iconify-icon icon="lucide:map" class="map-placeholder-icon"></iconify-icon>
                      </div>
                    {/if}
                    <div class="map-card-scrim" aria-hidden="true"></div>
                    <div class="map-card-caption">
                      <span class="map-card-title">{@render highlightedTitle(child.title)}</span>
                      <iconify-icon icon="lucide:arrow-up-right" class="map-card-arrow" aria-hidden="true"></iconify-icon>
                    </div>
                  </a>
                {:else}
                  <div class="map-visual-card map-card-plain" class:has-art={!!mapImg}>
                    {#if mapImg}
                      <img
                        class="map-card-img"
                        src={mapImg}
                        alt=""
                        loading="lazy"
                        decoding="async"
                        referrerpolicy="no-referrer"
                      >
                    {:else}
                      <div class="map-card-placeholder" aria-hidden="true">
                        <iconify-icon icon="lucide:map" class="map-placeholder-icon"></iconify-icon>
                      </div>
                    {/if}
                    <div class="map-card-scrim" aria-hidden="true"></div>
                    <div class="map-card-caption">
                      <span class="map-card-title">{@render highlightedTitle(child.title)}</span>
                    </div>
                  </div>
                {/if}
              {/each}
            </div>
          {:else}
            <div class="subgroup-tag-cloud" {@attach observeMedia(getGroupMedia(sectionTitle, group.children, characterCandidates))}>
              {#each group.children as child (child.title)}
                {@const isWeaponSection = sectionTitle === '武器'}
                {@const weaponOwner = isWeaponSection ? getWeaponOwnerDisplay(child.title) : null}
                {@const weaponImg = isWeaponSection ? mediaUrls.weapons[child.title] : null}
                {#if child.url}
                  <a
                    class="subgroup-tag-chip"
                    class:is-weapon-chip={isWeaponSection && (!!weaponOwner || !!weaponImg)}
                    href={child.url}
                    target="_blank"
                    rel="noopener noreferrer"
                    title={$english ? (weaponOwner ? `${navTitle(child.title)} used by ${navTitle(weaponOwner.name)}` : navTitle(child.title)) : weaponOwner ? `${navTitle(child.title)}（使用者：${navTitle(weaponOwner.name)}）` : child.title}
                  >
                    {#if weaponImg}
                      <span class="weapon-silhouette-tray" aria-hidden="true">
                        <img class="weapon-icon-render" src={weaponImg} alt="" loading="lazy" decoding="async" referrerpolicy="no-referrer">
                      </span>
                    {:else}
                      <iconify-icon icon={getItemIcon(child.title)} class="chip-prefix-icon"></iconify-icon>
                    {/if}
                    <span class="tag-chip-title">{@render highlightedTitle(child.title)}</span>
                    {#if weaponOwner}
                      <span class="weapon-owner-badge">
                        {#if weaponOwner.avatarKey && (avatarMap[weaponOwner.avatarKey] || avatarMap[weaponOwner.name])}
                          <img
                            class="owner-avatar-tiny"
                            src={avatarMap[weaponOwner.avatarKey] || avatarMap[weaponOwner.name]}
                            alt=""
                            loading="lazy"
                            decoding="async"
                            referrerpolicy="no-referrer"
                          >
                        {/if}
                        <span class="owner-name">{navTitle(weaponOwner.name)}</span>
                      </span>
                    {/if}
                  </a>
                {:else}
                  <span class="subgroup-tag-chip tag-plain" class:is-weapon-chip={isWeaponSection && !!weaponImg}>
                    {#if weaponImg}
                      <span class="weapon-silhouette-tray" aria-hidden="true">
                        <img class="weapon-icon-render" src={weaponImg} alt="" loading="lazy" decoding="async" referrerpolicy="no-referrer">
                      </span>
                    {:else}
                      <iconify-icon icon={getItemIcon(child.title)} class="chip-prefix-icon"></iconify-icon>
                    {/if}
                    <span class="tag-chip-title">{@render highlightedTitle(child.title)}</span>
                  </span>
                {/if}
              {/each}
            </div>
          {/if}
        </div>
      {/each}
    </div>
  </div>
{/if}
