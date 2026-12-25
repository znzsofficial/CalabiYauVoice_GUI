<script lang="ts">
  import { onMount } from 'svelte';
  import { t, english } from '../i18n/locale';
  import { CHARACTER_BIRTHDAYS, getDaysUntilBirthday, type BirthdayCountdown } from './birthdays';
  import { daysText, handleModalTrap, MONTH_NAMES_EN, resolveBirthdayAvatar } from './navCatalogMeta';

  interface Props {
    nearestBirthday: BirthdayCountdown | null;
    avatarMap: Record<string, string>;
    navTitle: (title: string) => string;
    onClose: () => void;
  }

  let { nearestBirthday, avatarMap, navTitle, onClose }: Props = $props();

  let closeBtnEl = $state<HTMLButtonElement | null>(null);

  onMount(() => {
    closeBtnEl?.focus();
  });
</script>

<div
  class="collection-modal-backdrop"
  onclick={(e) => { if (e.target === e.currentTarget) onClose(); }}
  onkeydown={handleModalTrap}
  role="dialog"
  aria-modal="true"
  aria-label={$t('siteBirthdays')}
  tabindex="-1"
>
  <div class="collection-modal-content bday-modal-content">
    <div class="coll-modal-header">
      <div class="coll-modal-title-wrap">
        <div class="coll-modal-icon-badge bday-modal-icon">
          <iconify-icon icon="lucide:cake"></iconify-icon>
        </div>
        <div class="coll-modal-text-group">
          <div class="coll-modal-title-row">
            <h3 class="coll-modal-title">{$t('siteBirthdays')}</h3>
            <span class="coll-modal-count-badge">{CHARACTER_BIRTHDAYS.length} {$english ? 'agents' : '位角色'}</span>
          </div>
          <p class="coll-modal-subtitle">{$t('siteBirthdayIntro')}</p>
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

    <div class="coll-modal-body bday-modal-body">
      {#if nearestBirthday}
        {@const nearestAvatar = resolveBirthdayAvatar(avatarMap, nearestBirthday.birthday.name)}
        <div class="bday-highlight-card">
          <div class="bday-hl-badge">
            <iconify-icon icon="lucide:sparkles"></iconify-icon>
            <span>{$t('siteUpcoming')}</span>
          </div>
          <div class="bday-hl-content">
            <div class="bday-hl-avatar-wrap">
              {#if nearestAvatar}
                <img
                  class="bday-hl-avatar"
                  src={nearestAvatar}
                  alt={navTitle(nearestBirthday.birthday.name)}
                >
              {:else}
                <div class="bday-hl-avatar placeholder">
                  {navTitle(nearestBirthday.birthday.name).slice(0, 1)}
                </div>
              {/if}
            </div>
            <div class="bday-hl-info">
              <div class="bday-hl-name-row">
                <span class="bday-hl-name">{navTitle(nearestBirthday.birthday.name)}</span>
                <span class="bday-hl-date">{nearestBirthday.birthday.dateText}</span>
              </div>
              <div class="bday-hl-status">
                {#if nearestBirthday.isToday}
                  {#if $english}🎉 <strong>Happy birthday, {navTitle(nearestBirthday.birthday.name)}!</strong> Read the birthday story in game or on the Wiki.{:else}🎉 <strong>今天就是生日！</strong> 祝 {nearestBirthday.birthday.name} 生日快乐，去游戏内或 Wiki 查看生日特别剧情吧~{/if}
                {:else}
                  {#if $english}<strong>{daysText(nearestBirthday.daysRemaining)}</strong> until the birthday{:else}距离生日还有 <strong>{nearestBirthday.daysRemaining}</strong> 天 ({nearestBirthday.statusText}){/if}
                {/if}
              </div>
            </div>
          </div>
        </div>
      {/if}

      <div class="bday-months-grid">
        {#each Array.from({ length: 12 }, (_, i) => i + 1) as month (month)}
          {@const monthBirthdays = CHARACTER_BIRTHDAYS.filter(b => b.month === month)}
          <div class="bday-month-card" class:has-birthdays={monthBirthdays.length > 0}>
            <div class="bday-month-header">
              <span class="month-num">{$english ? MONTH_NAMES_EN[month - 1] : `${month} 月`}</span>
              <span class="month-count">{monthBirthdays.length}{$english ? '' : ' 位'}</span>
            </div>
            <div class="bday-month-list">
              {#if monthBirthdays.length === 0}
                <span class="month-empty-hint">{$t('siteNoBirthday')}</span>
              {:else}
                {#each monthBirthdays as b (b.name)}
                  {@const days = getDaysUntilBirthday(b)}
                  {@const isToday = days === 0}
                  {@const isNear = days > 0 && days <= 14}
                  {@const avatar = resolveBirthdayAvatar(avatarMap, b.name)}
                  <div class="bday-item-pill" class:is-today={isToday} class:is-near={isNear}>
                    {#if avatar}
                      <img class="bday-item-avatar" src={avatar} alt="" loading="lazy">
                    {:else}
                      <span class="bday-item-avatar placeholder">{navTitle(b.name).slice(0, 1)}</span>
                    {/if}
                    <span class="bday-item-name">{navTitle(b.name)}</span>
                    <span class="bday-item-date">{$english ? b.dateText : `${b.month}月${b.day}日`}</span>
                    {#if isToday}
                      <span class="bday-status-pill today">{$t('siteTodayShort')}</span>
                    {:else if isNear}
                      <span class="bday-status-pill near">{$english ? `In ${daysText(days)}` : `${days}天后`}</span>
                    {/if}
                  </div>
                {/each}
              {/if}
            </div>
          </div>
        {/each}
      </div>
    </div>
  </div>
</div>
