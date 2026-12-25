<script lang="ts">
  import type { Snippet } from 'svelte';
  import type { Attachment } from 'svelte/attachments';
  import { t, english } from '../i18n/locale';
  import { getAvatarAsset } from './avatars';
  import { getItemIcon } from './gameAssets';
  import type { NavMediaAsset } from './media';
  import { daysText, factionThemes, getCharacterBirthdayInfo } from './navCatalogMeta';
  import type { NavItem } from './sidebar';

  interface Props {
    directItems: NavItem[];
    groupItems: NavItem[];
    avatarMap: Record<string, string>;
    navTitle: (title: string) => string;
    highlightedTitle: Snippet<[string]>;
    observeMedia: (assets: NavMediaAsset[]) => Attachment;
  }

  let {
    directItems,
    groupItems,
    avatarMap,
    navTitle,
    highlightedTitle,
    observeMedia
  }: Props = $props();
</script>

{#each groupItems as factionGroup (factionGroup.title)}
  {@const factionInfo = factionThemes[factionGroup.title] || { color: 'var(--muted-foreground)', badge: factionGroup.title, icon: 'lucide:users', slogan: '' }}
  <div class="faction-gallery-block" style="--faction-color: {factionInfo.color};" {@attach observeMedia(factionGroup.children.map(getAvatarAsset))}>
    <iconify-icon icon={factionInfo.icon} class="faction-watermark-icon" aria-hidden="true"></iconify-icon>
    <div class="faction-header-row">
      <div class="faction-title-pill">
        <iconify-icon icon={factionInfo.icon}></iconify-icon>
        <span>{@render highlightedTitle(factionGroup.title)}</span>
        <span class="faction-count-badge">{factionGroup.children.length}</span>
      </div>
      <span class="faction-header-rule" aria-hidden="true"></span>
      {#if factionInfo.slogan}
        <span class="faction-slogan-text">{navTitle(factionInfo.slogan)}</span>
      {/if}
    </div>

    <div class="character-avatars-grid">
      {#each factionGroup.children as charItem (charItem.title)}
        {@const avatarUrl = avatarMap[charItem.title]}
        {@const bInfo = getCharacterBirthdayInfo(charItem.title)}
        {@const hasBdayFlag = !!(bInfo?.isToday || (bInfo && bInfo.days <= 7))}
        <a
          class="char-avatar-card"
          class:birthday-today={bInfo?.isToday}
          class:birthday-near={bInfo && !bInfo.isToday && bInfo.days <= 7}
          href={charItem.url || `https://wiki.biligame.com/klbq/${encodeURIComponent(charItem.title)}`}
          target="_blank"
          rel="noopener noreferrer"
          title={$english ? (bInfo ? `${navTitle(charItem.title)}: birthday on ${bInfo.birthday.dateText} ${bInfo.isToday ? '(today)' : 'in ' + daysText(bInfo.days)}` : `View ${navTitle(charItem.title)}`) : bInfo ? `${charItem.title}（生日：${bInfo.birthday.dateText}${bInfo.isToday ? '，今天生日！' : `，还有${bInfo.days}天`}）` : `查看 ${charItem.title} 角色资料`}
        >
          {#if bInfo?.isToday}
            <span class="char-bday-flag today" title={$t('siteToday')}>🎂 {$english ? 'Today' : '今天'}</span>
          {:else if bInfo && bInfo.days <= 7}
            <span class="char-bday-flag near" title={($english ? `Birthday in ${daysText(bInfo.days)}` : `${bInfo.days}天后生日`)}>🎂 {bInfo.days}{$english ? 'd' : '天'}</span>
          {/if}
          {#if !hasBdayFlag}
            <iconify-icon icon="lucide:arrow-up-right" class="char-corner-arrow" aria-hidden="true"></iconify-icon>
          {/if}

          <div class="char-avatar-frame">
            <div class="char-avatar-inner">
              {#if avatarUrl}
                <img
                  class="char-avatar-img"
                  src={avatarUrl}
                  alt={navTitle(charItem.title)}
                  loading="lazy"
                  decoding="async"
                  referrerpolicy="no-referrer"
                >
              {:else}
                <div class="char-avatar-placeholder" aria-hidden="true">
                  <span>{navTitle(charItem.title).slice(0, 1)}</span>
                </div>
              {/if}
            </div>
          </div>
          <span class="char-name-label">{@render highlightedTitle(charItem.title)}</span>
        </a>
      {/each}
    </div>
  </div>
{/each}

<!-- 角色分区的常规快捷工具 (如角色筛选、时装投票等) -->
{#if directItems.length > 0}
  <div class="tier-block direct-links-block">
    <div class="tier-label">
      <iconify-icon icon="lucide:sparkles" class="tier-icon"></iconify-icon>
      <span>{$t('siteAgents')}</span>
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
