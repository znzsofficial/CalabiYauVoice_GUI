<script lang="ts">
  import { t, english, gameName } from '../i18n/locale';
  import { directoryNames } from '../i18n/site';
  function navTitle(title: string) {
    return $english ? directoryNames.get(title) ?? $gameName(title) : title;
  }
  import LanguagePicker from '../i18n/LanguagePicker.svelte';
  import { onMount, tick, untrack } from 'svelte';
  import type { Attachment } from 'svelte/attachments';
  import { fetchNavSections, readCachedNavSections, type NavItem, type NavSection } from './sidebar';
  import {
    discardWallpaper,
    extractWallpaperTint,
    getRandomWallpaper,
    isWallpaperEnabled,
    proxiedWallpaperUrl,
    readCurrentWallpaper,
    saveCurrentWallpaper,
    setWallpaperEnabled,
    type WallpaperInfo
  } from './wallpaper';
  import { getAvatarAsset } from './avatars';
  import {
    CATGIRL_TOOLBOX_MODAL,
    OFFICIAL_CHANNELS_MODAL,
    getFilterToolsModal,
    isFilterToolsGroup,
    GAME_EXTENSIONS_MODAL,
    type CollectionModalData
  } from './toolboxes';
  import { highlightNavTitle, matchNavTitle } from './searchAliases';
  import {
    BIRTHDAY_MAP,
    getUpcomingBirthdays
  } from './birthdays';
  import { createNavMediaLoader, type NavMediaAsset } from './media';
  import { WikiBackoffError } from '../search/wikiRequestScheduler';
  import {
    daysText,
    quickSearchTags,
    quickShortcuts,
    resolveBirthdayAvatar,
    sectionThemes
  } from './navCatalogMeta';
  import WallpaperModal from './WallpaperModal.svelte';
  import CollectionModal from './CollectionModal.svelte';
  import BirthdayModal from './BirthdayModal.svelte';
  import NavHomeSection from './NavHomeSection.svelte';
  import NavCharacterSection from './NavCharacterSection.svelte';
  import NavGenericSection from './NavGenericSection.svelte';

  const cachedDirectory = readCachedNavSections();
  let sections = $state<NavSection[]>(cachedDirectory?.sections || []);
  let loading = $state(!cachedDirectory);
  let loadError = $state<string | null>(null);
  let refreshError = $state<string | null>(null);
  let filter = $state(typeof location === 'undefined' ? '' : (new URLSearchParams(location.search).get('q') ?? '').trim());
  let activeTab = $state<'all' | string>('all');
  let searchInputEl = $state<HTMLInputElement | null>(null);
  let tabsTrackEl = $state<HTMLDivElement | null>(null);
  let tabIndicator = $state({ x: 0, w: 0, visible: false, animate: false });
  let modalTriggerEl = $state<HTMLElement | null>(null);
  let navReloading = $state(false);
  let navRequest: AbortController | null = null;
  let expandedHomeGroups = $state<Record<string, boolean>>({});

  const mediaUrls = $state<Record<NavMediaAsset['kind'], Record<string, string>>>({ avatars: {}, weapons: {}, maps: {} });
  const avatarMap = mediaUrls.avatars;
  let mediaLoader: ReturnType<typeof createNavMediaLoader> | undefined;
  let mediaObserver: IntersectionObserver | undefined;
  const observedMedia = new Map<Element, NavMediaAsset[]>();
  const characterCandidates = $derived(
    sections.find(section => section.title === '角色')?.items.flatMap(item => item.children.length ? item.children : [item]) || []
  );

  // 弹窗状态
  const filterToolsModal = $derived(getFilterToolsModal(
    sections.find(section => section.title === '首页')?.items.find(item => isFilterToolsGroup(item.title))?.children
  ));
  let activeCollectionModal = $state<CollectionModalData | null>(null);
  let birthdayModalOpen = $state(false);

  // 角色生日计算
  const upcomingBirthdays = $derived(getUpcomingBirthdays(3));
  const nearestBirthday = $derived(upcomingBirthdays[0] || null);
  const nearestBirthdayAvatar = $derived(
    nearestBirthday ? resolveBirthdayAvatar(avatarMap, nearestBirthday.birthday.name) : ''
  );

  // 滚动位置
  let scrollY = $state(0);
  const showScrollTop = $derived(scrollY > 350);
  const tabsDockFloating = $derived(scrollY > 180);

  function scrollToTop(): void {
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    window.scrollTo({ top: 0, behavior: reduce ? 'auto' : 'smooth' });
  }

  // Dock 滚轮拦截：转发纵向滚动给页面，防止内容滚出视口
  function handleDockWheel(event: WheelEvent): void {
    const scroller = event.currentTarget as HTMLElement;
    const isHorizontal = Math.abs(event.deltaX) > Math.abs(event.deltaY);
    const hasHorizontalOverflow = scroller.scrollWidth > scroller.clientWidth + 1;
    if (isHorizontal && hasHorizontalOverflow) {
      return;
    }
    event.preventDefault();
    window.scrollBy({ top: event.deltaY, behavior: 'auto' });
  }

  // 壁纸与提示
  let currentWallpaper = $state<WallpaperInfo | null>(readCurrentWallpaper());
  let previousWallpaper = $state<WallpaperInfo | null>(null);
  let wallpaperTransitioning = $state(false);
  let wallpaperImage = $state<HTMLImageElement | null>(null);
  let wallpaperActive = $state(isWallpaperEnabled());
  let wallpaperTint = $state<string | null>(null);
  let wallpaperHoverPreview = $state(false);
  let changingWallpaper = $state(false);
  let wallpaperModalOpen = $state(false);
  let wallpaperLoadError = $state('');
  let wallpaperToast = $state<string | null>(null);
  let toastTimer: number | null = null;
  let wallpaperAnimation: number | undefined;
  let wallpaperRequest: { controller: AbortController; explicit: boolean } | null = null;

  const hasWallpaper = $derived(wallpaperActive && !!currentWallpaper);
  const modalOpen = $derived(activeCollectionModal !== null || wallpaperModalOpen || birthdayModalOpen);

  function openCollectionModal(data: CollectionModalData, trigger?: HTMLElement): void {
    modalTriggerEl = trigger || (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    activeCollectionModal = data;
  }

  function closeCollectionModal(): void {
    activeCollectionModal = null;
    requestAnimationFrame(() => modalTriggerEl?.focus());
  }

  function openBirthdayModal(trigger?: HTMLElement): void {
    modalTriggerEl = trigger || (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    birthdayModalOpen = true;
  }

  function closeBirthdayModal(): void {
    birthdayModalOpen = false;
    requestAnimationFrame(() => modalTriggerEl?.focus());
  }

  function openWallpaperModal(trigger?: HTMLElement): void {
    modalTriggerEl = trigger || (document.activeElement instanceof HTMLElement ? document.activeElement : null);
    wallpaperModalOpen = true;
  }

  function handleMobileWallpaperClick(trigger?: HTMLElement): void {
    if (!currentWallpaper && !wallpaperRequest) {
      void loadWallpaper(false);
    }
    openWallpaperModal(trigger);
  }

  function closeWallpaperModal(): void {
    wallpaperModalOpen = false;
    requestAnimationFrame(() => modalTriggerEl?.focus());
  }

  function toggleHomeGroupExpand(title: string): void {
    expandedHomeGroups[title] = !expandedHomeGroups[title];
  }

  function showWallpaperToast(msg: string): void {
    wallpaperToast = msg;
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => {
      wallpaperToast = null;
    }, 2200);
  }

  function observeMedia(assets: NavMediaAsset[]): Attachment {
    return node => {
      if (assets.length === 0 || typeof IntersectionObserver === 'undefined') return;
      mediaObserver ??= new IntersectionObserver(entries => {
        for (const entry of entries) {
          const group = observedMedia.get(entry.target);
          if (!group) continue;
          if (entry.isIntersecting) mediaLoader?.request(group);
          else mediaLoader?.release(group);
        }
      });
      observedMedia.set(node, assets);
      mediaObserver.observe(node);
      return () => {
        mediaObserver?.unobserve(node);
        observedMedia.delete(node);
        mediaLoader?.release(assets);
      };
    };
  }

  function getModalDataForGroup(groupTitle: string): CollectionModalData | null {
    if (groupTitle === '猫娘的百宝箱') return CATGIRL_TOOLBOX_MODAL;
    if (groupTitle === '常用链接') return OFFICIAL_CHANNELS_MODAL;
    if (isFilterToolsGroup(groupTitle)) return filterToolsModal;
    if (groupTitle === '游戏延伸') return GAME_EXTENSIONS_MODAL;
    return null;
  }

  const filterActive = $derived(filter.trim().length > 0);

  function matchesQuery(title: string): boolean {
    if (!filterActive) return true;
    return matchNavTitle(title, filter) || ($english && matchNavTitle(navTitle(title), filter));
  }

  // 统计分区总条目
  function countSectionTotal(section: NavSection): number {
    return section.items.reduce((acc, item) => acc + (item.children.length > 0 ? item.children.length : 1), 0);
  }

  const allEntriesCount = $derived(
    sections.reduce((acc, s) => acc + countSectionTotal(s), 0)
  );

  // 过滤后的分区列表
  const displaySections = $derived.by(() => {
    let base = sections;
    if (activeTab !== 'all' && !filterActive) {
      base = sections.filter(s => s.title === activeTab);
    }

    if (!filterActive) return base;

    const results: NavSection[] = [];
    for (const section of sections) {
      const matchedItems: NavItem[] = [];
      for (const item of section.items) {
        if (item.children.length > 0) {
          const matchedChildren = item.children.filter(c => matchesQuery(c.title));
          if (matchesQuery(item.title) || matchedChildren.length > 0) {
            matchedItems.push({
              ...item,
              children: matchesQuery(item.title) ? item.children : matchedChildren
            });
          }
        } else if (matchesQuery(item.title)) {
          matchedItems.push(item);
        }
      }
      if (matchedItems.length > 0) {
        results.push({ ...section, items: matchedItems });
      }
    }
    return results;
  });

  const totalMatchesCount = $derived.by(() => {
    if (!filterActive) return allEntriesCount;
    return displaySections.reduce((acc, s) => acc + countSectionTotal(s), 0);
  });

  async function preloadWallpaperImage(url: string, signal: AbortSignal): Promise<void> {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.referrerPolicy = 'no-referrer';
    img.src = proxiedWallpaperUrl(url);
    await img.decode();
    signal.throwIfAborted();
  }

  function handleWallpaperImageError(event: Event): void {
    const wallpaper = currentWallpaper;
    const image = event.currentTarget as HTMLImageElement;
    if (!wallpaper || image.getAttribute('src') !== proxiedWallpaperUrl(wallpaper.url)) return;
    discardWallpaper(wallpaper);
    currentWallpaper = previousWallpaper;
    previousWallpaper = null;
    clearTimeout(wallpaperAnimation);
    wallpaperTransitioning = false;
    wallpaperHoverPreview = false;
    if (currentWallpaper) saveCurrentWallpaper(currentWallpaper);
    wallpaperLoadError = $t('siteWpImage');
  }

  async function loadWallpaper(explicit: boolean): Promise<void> {
    wallpaperRequest?.controller.abort();
    const request = { controller: new AbortController(), explicit };
    const { signal } = request.controller;
    wallpaperRequest = request;
    wallpaperLoadError = '';
    if (explicit) changingWallpaper = true;
    let next: WallpaperInfo | undefined;
    try {
      next = await getRandomWallpaper(explicit, currentWallpaper, signal);
      if (signal.aborted) return;
      if (currentWallpaper?.url !== next.url) await preloadWallpaperImage(next.url, signal);
      if (signal.aborted) return;
      saveCurrentWallpaper(next);
      clearTimeout(wallpaperAnimation);
      wallpaperHoverPreview = false;
      if (currentWallpaper && currentWallpaper.url !== next.url) {
        previousWallpaper = currentWallpaper;
        wallpaperTransitioning = true;
        wallpaperAnimation = window.setTimeout(() => {
          previousWallpaper = null;
          wallpaperTransitioning = false;
        }, 480);
      } else {
        previousWallpaper = null;
        wallpaperTransitioning = false;
      }
      currentWallpaper = next;
      if (explicit) showWallpaperToast(($english ? `Wallpaper: ${next.title}` : `已换壁纸：${next.title}`));
    } catch (error) {
      if (signal.aborted) return;
      if (next) discardWallpaper(next);
      wallpaperLoadError = error instanceof WikiBackoffError ? error.message
        : currentWallpaper ? $t('siteWpKept') : $t('siteWpFailed');
      if (explicit && !wallpaperModalOpen) showWallpaperToast(wallpaperLoadError);
    } finally {
      if (wallpaperRequest === request) wallpaperRequest = null;
      if (explicit && !signal.aborted) {
        changingWallpaper = false;
      }
    }
  }

  function rollWallpaper(): void {
    if (!changingWallpaper) void loadWallpaper(true);
  }

  // 切换壁纸开启状态
  function toggleWallpaper(): void {
    wallpaperActive = !wallpaperActive;
    setWallpaperEnabled(wallpaperActive);
    if (wallpaperActive && !currentWallpaper && !wallpaperRequest) {
      void loadWallpaper(false);
    } else if (!wallpaperActive && wallpaperRequest && !wallpaperRequest.explicit) {
      wallpaperRequest.controller.abort();
      wallpaperRequest = null;
    }
  }

  async function loadNavigation(explicit = false): Promise<void> {
    if (navReloading) return;
    navRequest?.abort();
    const request = new AbortController();
    navRequest = request;
    const hasDirectory = sections.length > 0;
    loading = !hasDirectory;
    navReloading = explicit && hasDirectory;
    loadError = null;
    try {
      const next = await fetchNavSections(request.signal, explicit);
      if (request.signal.aborted) return;
      sections = next;
      if (activeTab !== 'all' && !sections.some(section => section.title === activeTab)) activeTab = 'all';
      refreshError = null;
      if (explicit && hasDirectory) showWallpaperToast($t('siteUpdated'));
    } catch (error) {
      if (request.signal.aborted) return;
      const message = error instanceof Error ? error.message : String(error);
      if (hasDirectory) refreshError = message;
      else loadError = message;
    } finally {
      if (navRequest === request && !request.signal.aborted) {
        navRequest = null;
        loading = false;
        navReloading = false;
      }
    }
  }

  function handleKeydown(e: KeyboardEvent): void {
    const isInputFocused = ['INPUT', 'TEXTAREA'].includes(document.activeElement?.tagName || '');
    if (e.key === '/' && !isInputFocused && !modalOpen) {
      e.preventDefault();
      searchInputEl?.focus();
    } else if (e.key === 'Escape' && !e.defaultPrevented) {
      if (activeCollectionModal) {
        closeCollectionModal();
      } else if (wallpaperModalOpen) {
        closeWallpaperModal();
      } else if (birthdayModalOpen) {
        closeBirthdayModal();
      } else if (filterActive) {
        filter = '';
      }
    }
  }

  function applyTag(tag: string): void {
    filter = filter.trim() === tag ? '' : tag;
    activeTab = 'all';
    searchInputEl?.focus();
  }

  onMount(() => {
    const mediaLifetime = new AbortController();
    mediaLoader = createNavMediaLoader(mediaLifetime.signal, (kind, title, url) => {
      mediaUrls[kind][title] = url;
    });
    if (nearestBirthday) {
      const bdayName = nearestBirthday.birthday.name;
      const candidate = characterCandidates.find(
        item => item.title === bdayName || item.title.split('·')[0] === bdayName
      ) ?? { title: bdayName };
      mediaLoader.request([getAvatarAsset(candidate)]);
    }
    const directory = !cachedDirectory || cachedDirectory.stale ? loadNavigation() : Promise.resolve();
    void directory.then(() => {
      if (!mediaLifetime.signal.aborted && wallpaperActive && !currentWallpaper && !wallpaperRequest) void loadWallpaper(false);
    });
    return () => {
      navRequest?.abort();
      wallpaperRequest?.controller.abort();
      mediaLifetime.abort();
      mediaObserver?.disconnect();
      observedMedia.clear();
      clearTimeout(wallpaperAnimation);
      if (toastTimer) clearTimeout(toastTimer);
      document.body.style.overflow = '';
      const host = document.getElementById('nav-app');
      host?.style.removeProperty('--wp-tint');
      delete host?.dataset.wpTint;
    };
  });

  $effect(() => {
    document.body.style.overflow = modalOpen ? 'hidden' : '';
  });

  $effect(() => {
    if (!birthdayModalOpen) return;
    const assets = characterCandidates.filter(item => BIRTHDAY_MAP[item.title]).map(getAvatarAsset);
    mediaLoader?.request(assets);
    return () => mediaLoader?.release(assets);
  });

  function measureTabIndicator(opts?: { scroll?: boolean }): void {
    const prev = untrack(() => tabIndicator);
    const hide = () => {
      if (prev.visible) {
        tabIndicator = { ...prev, visible: false };
      }
    };
    const track = tabsTrackEl;
    if (!track || filterActive) {
      hide();
      return;
    }
    const active = track.querySelector<HTMLElement>('.category-tab.active');
    if (!active) {
      hide();
      return;
    }
    const x = active.offsetLeft;
    const w = active.offsetWidth;
    if (prev.visible && prev.x === x && prev.w === w) return;
    tabIndicator = { x, w, visible: true, animate: prev.visible };
    if (opts?.scroll) {
      const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      active.scrollIntoView({
        inline: 'nearest',
        block: 'nearest',
        behavior: prev.visible && !reduce ? 'smooth' : 'instant'
      });
    }
  }

  $effect(() => {
    void activeTab;
    void filterActive;
    void sections.length;
    void loading;
    void tabsTrackEl;
    void tick().then(() => measureTabIndicator({ scroll: true }));
  });

  $effect(() => {
    const wp = currentWallpaper;
    const image = wallpaperImage;
    if (!wp?.url || !image || !wallpaperActive) {
      wallpaperTint = null;
      return;
    }
    let cancelled = false;
    void extractWallpaperTint(wp.url, image).then(tint => {
      if (!cancelled) wallpaperTint = tint;
    });
    return () => {
      cancelled = true;
    };
  });

  $effect(() => {
    const host = document.getElementById('nav-app');
    if (!host) return;
    if (wallpaperTint && wallpaperActive) {
      host.style.setProperty('--wp-tint', wallpaperTint);
      host.dataset.wpTint = '1';
    } else {
      host.style.removeProperty('--wp-tint');
      delete host.dataset.wpTint;
    }
  });

  $effect(() => {
    const track = tabsTrackEl;
    if (!track) return;
    const scroller = track.parentElement;
    const ro = new ResizeObserver(() => measureTabIndicator());
    ro.observe(track);
    if (scroller) ro.observe(scroller);
    const onResize = () => measureTabIndicator();
    window.addEventListener('resize', onResize);
    return () => {
      ro.disconnect();
      window.removeEventListener('resize', onResize);
    };
  });
</script>

<svelte:window onkeydown={handleKeydown} onscroll={() => scrollY = window.scrollY} />

{#snippet highlightedTitle(title: string)}
  {#if !filterActive}
    {navTitle(title)}
  {:else}
    {#each highlightNavTitle(navTitle(title), filter) as part, i (`${i}-${part.hit}-${part.text}`)}
      {#if part.hit}<mark class="nav-hit">{part.text}</mark>{:else}{part.text}{/if}
    {/each}
  {/if}
{/snippet}

<!-- ── 随机全屏壁纸背景层 (零闪烁双层交叉淡入) ── -->
{#if hasWallpaper && currentWallpaper}
  <div class="wallpaper-background-layer" aria-hidden="true">
    {#if previousWallpaper}
      <img
        class="wallpaper-img wallpaper-img-prev"
        src={proxiedWallpaperUrl(previousWallpaper.url)}
        alt=""
        loading="eager"
        crossorigin="anonymous"
        referrerpolicy="no-referrer"
      >
    {/if}
    {#key currentWallpaper.url}
      <img
        bind:this={wallpaperImage}
        class="wallpaper-img wallpaper-img-current"
        class:entering={wallpaperTransitioning}
        src={proxiedWallpaperUrl(currentWallpaper.url)}
        alt=""
        loading="eager"
        crossorigin="anonymous"
        referrerpolicy="no-referrer"
        onerror={handleWallpaperImageError}
      >
    {/key}
    <div class="wallpaper-scrim-gradient"></div>
  </div>
{/if}

<!-- ── 顶部 Sticky Header ── -->
<header class="header" class:has-wallpaper={hasWallpaper}>
  <div class="header-content">
    <a href="/" class="header-back" aria-label={$t('siteHome')} title={$t('siteHomeTitle')}>
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6"/></svg>
    </a>

    <h1 class="header-title">
      <img src="/icon.svg" alt="" class="header-logo">
      <span class="header-title-text">{$t('nav')}</span>
    </h1>

    <div class="header-actions">
      <LanguagePicker/>
      <!-- 桌面端壁纸控制胶囊 -->
      <div class="wallpaper-controls-pill">
        <button
          class="wp-ctrl-btn roll-btn"
          class:spinning={changingWallpaper}
          type="button"
          disabled={changingWallpaper}
          onclick={rollWallpaper}
          title={$t('siteRandom')}
          aria-label={$t('siteRandom')}
        >
          <iconify-icon icon="lucide:dice-5"></iconify-icon>
          <span class="btn-text-desktop">{$t('wallpaper')}</span>
        </button>

        {#if currentWallpaper}
          <div class="wallpaper-info-container">
            <button
              class="wp-ctrl-btn info-btn"
              type="button"
              onclick={(e) => openWallpaperModal(e.currentTarget as HTMLElement)}
              onpointerenter={(e) => { if (e.pointerType === 'mouse') wallpaperHoverPreview = true; }}
              title={($english ? `View full screen: ${currentWallpaper.title}` : `全屏预览：${currentWallpaper.title}`)}
              aria-label={($english ? `Preview ${currentWallpaper.title}` : `预览当前壁纸：${currentWallpaper.title}`)}
            >
              <iconify-icon icon="lucide:image"></iconify-icon>
              <span class="wp-title-truncate">{currentWallpaper.title}</span>
            </button>
            <div class="wp-hover-preview-card" role="tooltip">
              <div class="wp-hover-preview-thumb">
                {#if wallpaperHoverPreview}
                  <img src={proxiedWallpaperUrl(currentWallpaper.url)} alt="" crossorigin="anonymous" referrerpolicy="no-referrer" />
                {/if}
              </div>
              <div class="wp-hover-preview-meta">
                <span class="wp-hover-title">{currentWallpaper.title}</span>
                <span class="wp-hover-hint">
                  <iconify-icon icon="lucide:maximize-2"></iconify-icon>
                  <span>{$t('sitePreview')}</span>
                </span>
              </div>
            </div>
          </div>
        {/if}

        <button
          class="wp-ctrl-btn toggle-btn"
          class:active={wallpaperActive}
          type="button"
          aria-pressed={wallpaperActive}
          onclick={toggleWallpaper}
          title={wallpaperActive ? $t('siteHide') : $t('siteShow')}
          aria-label={wallpaperActive ? $t('siteHide') : $t('siteShow')}
        >
          <iconify-icon icon={wallpaperActive ? 'lucide:eye' : 'lucide:eye-off'}></iconify-icon>
        </button>
      </div>

      <!-- 移动端单图标壁纸入口 -->
      <button
        class="header-link wp-mobile-btn"
        class:active={wallpaperActive}
        type="button"
        onclick={(e) => handleMobileWallpaperClick(e.currentTarget as HTMLElement)}
        title={$t('siteSettings')}
        aria-label={$t('siteSettings')}
      >
        <iconify-icon icon="lucide:image" class="ext-icon"></iconify-icon>
      </button>

      {#if !loading && sections.length > 0}
        <button
          class="header-link refresh-nav-btn"
          class:refreshing={navReloading}
          type="button"
          disabled={navReloading}
          onclick={() => loadNavigation(true)}
          title={$t('siteReload')}
          aria-label={$t('siteReloadLabel')}
        >
          <iconify-icon icon="lucide:refresh-cw" class="ext-icon" class:spinning={navReloading}></iconify-icon>
          <span class="btn-text-desktop">{$t('refresh')}</span>
        </button>
      {/if}

      <a class="header-link search-jump" href="/search/" title={$t('siteSearch')} aria-label={$t('siteSearchLabel')}>
        <iconify-icon icon="lucide:search" class="ext-icon"></iconify-icon>
        <span class="btn-text-desktop">{$t('find')}</span>
      </a>

      <a class="header-link" href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer" title={$t('siteBwiki')} aria-label={$t('siteBwikiLabel')}>
        <span class="btn-text-desktop">BWiki</span>
        <iconify-icon icon="lucide:external-link" class="ext-icon"></iconify-icon>
      </a>
    </div>
  </div>
</header>

<main class="nav-main" class:has-wallpaper={hasWallpaper}>
  <!-- ── 顶部搜索区 ── -->
  <section class="nav-hero-search">
    <div class="search-bar-wrap">
      <iconify-icon icon="lucide:search" class="search-bar-icon"></iconify-icon>
      <input
        bind:this={searchInputEl}
        class="search-bar-input"
        type="search"
        placeholder={$t('navHint')}
        bind:value={filter}
        aria-label={$t('siteDirectory')}
      >
      {#if filterActive}
        <button class="search-bar-clear" type="button" onclick={() => filter = ''} aria-label={$t('clear')}>
          <iconify-icon icon="lucide:x"></iconify-icon>
        </button>
      {:else}
        <span class="search-shortcut" title={$t('siteSlash')}>/</span>
      {/if}
    </div>

    <!-- 热搜推荐快速点击标签 -->
    <div class="quick-tags-wrap" aria-label={$t('siteSuggestions')}>
      <span class="quick-tags-label"><iconify-icon icon="lucide:sparkle"></iconify-icon>{$t('trending')}</span>
      <div class="quick-tags-list">
        {#each quickSearchTags as tag (tag)}
          <button
            class="quick-tag-chip"
            class:active={filter.trim() === navTitle(tag)}
            type="button"
            aria-pressed={filter.trim() === navTitle(tag)}
            onclick={() => applyTag(navTitle(tag))}
          >
            {navTitle(tag)}
          </button>
        {/each}
      </div>
    </div>

    <!-- 安静单行生日状态与直达入口 -->
    {#if nearestBirthday && !filterActive}
      <button
        class="birthday-inline-bar"
        class:is-today={nearestBirthday.isToday}
        type="button"
        onclick={(e) => openBirthdayModal(e.currentTarget as HTMLElement)}
      >
        <span class="bday-inline-icon" class:has-portrait={!!nearestBirthdayAvatar} aria-hidden="true">
          {#if nearestBirthdayAvatar}
            <img
              class="bday-inline-portrait"
              src={nearestBirthdayAvatar}
              alt=""
              decoding="async"
              referrerpolicy="no-referrer"
            >
          {:else}
            <iconify-icon icon="lucide:cake"></iconify-icon>
          {/if}
        </span>
        <span class="bday-inline-body">
          {#if nearestBirthday.isToday}
            <strong class="bday-inline-title">{#if $english}Happy birthday, {navTitle(nearestBirthday.birthday.name)}!{:else}今天是 {nearestBirthday.birthday.name} 的生日！{/if}</strong>
            <span class="bday-inline-note">{#if $english}Read the birthday story in game or on the Wiki.{:else}祝 {nearestBirthday.birthday.name} 生日快乐！去游戏内或 Wiki 查看生日特别剧情吧~{/if}</span>
          {:else}
            <span class="bday-inline-prefix">{$t('siteBirthday')}</span>
            <strong class="bday-inline-title">{navTitle(nearestBirthday.birthday.name)}</strong>
            <span class="bday-inline-date">{nearestBirthday.birthday.dateText}</span>
            <span class="bday-countdown-badge">{$english ? `In ${daysText(nearestBirthday.daysRemaining)}` : nearestBirthday.statusText}</span>
          {/if}
        </span>
        <span class="bday-inline-cta">
          <span>{$t('siteCalendar')}</span>
          <iconify-icon icon="lucide:chevron-right"></iconify-icon>
        </span>
      </button>
    {/if}
  </section>

  <!-- ── 高频直达快捷条（已去重，不再与首页合集卡重复） ── -->
  {#if !filterActive}
    <section class="quick-shortcuts-section" aria-label={$t('siteLinksLabel')}>
      <span class="quick-shortcuts-label">
        <iconify-icon icon="lucide:zap"></iconify-icon>
        <span>{$t('sitePopular')}</span>
      </span>
      <div class="quick-shortcuts-list">
        {#each quickShortcuts as tool (tool.title)}
          <a
            class="quick-shortcut-link"
            href={tool.url}
            target="_blank"
            rel="noopener noreferrer"
            title={navTitle(tool.desc)}
          >
            <iconify-icon icon={tool.icon} class="quick-shortcut-icon"></iconify-icon>
            <span class="quick-shortcut-title">{navTitle(tool.title)}</span>
            <iconify-icon icon="lucide:arrow-up-right" class="quick-shortcut-arrow"></iconify-icon>
          </a>
        {/each}
      </div>
    </section>
  {/if}

  {#if refreshError !== null}
    <div class="nav-refresh-error" role="alert">
      <div class="nav-refresh-error-msg">
        <iconify-icon icon="lucide:alert-circle" class="nav-refresh-error-icon"></iconify-icon>
        <p><strong>{$t('siteRefreshFail')}</strong> {$english ? '' : refreshError}</p>
      </div>
      <button class="btn outline nav-refresh-retry-btn" type="button" onclick={() => loadNavigation(true)} disabled={navReloading}>
        <iconify-icon icon="lucide:refresh-cw" class:spinning={navReloading}></iconify-icon>
        <span>{navReloading ? $t('siteRefreshing') : $t('siteRetry')}</span>
      </button>
    </div>
  {/if}

  <!-- ── 分区切换标签栏 (Segmented Scroller) ── -->
  {#if !loading && sections.length > 0}
    <nav class="category-tabs-bar" aria-label={$t('siteSwitch')}>
      <div class="category-tabs-scroller" class:is-floating={tabsDockFloating} onwheel={handleDockWheel}>
        <div class="category-tabs-track" role="tablist" aria-label={$t('siteCategories')} bind:this={tabsTrackEl}>
          <span
            class="category-tab-indicator"
            class:ready={tabIndicator.visible}
            class:animate={tabIndicator.animate}
            style="--tab-x: {tabIndicator.x}px; --tab-w: {tabIndicator.w}px;"
            aria-hidden="true"
          ></span>
          <button
            class="category-tab"
            class:active={activeTab === 'all' && !filterActive}
            type="button"
            role="tab"
            aria-selected={activeTab === 'all' && !filterActive}
            onclick={() => { activeTab = 'all'; filter = ''; }}
          >
            <iconify-icon icon="lucide:layout-grid" class="tab-icon"></iconify-icon>
            <span class="tab-title">{$t('siteAll')}</span>
            <span class="tab-count">{allEntriesCount}</span>
          </button>

          {#each sections as section (section.title)}
            {@const theme = sectionThemes[section.title] || { icon: 'lucide:folder', tag: '' }}
            {@const count = countSectionTotal(section)}
            <button
              class="category-tab"
              class:active={activeTab === section.title && !filterActive}
              type="button"
              role="tab"
              aria-selected={activeTab === section.title && !filterActive}
              onclick={() => { activeTab = section.title; filter = ''; }}
            >
              <iconify-icon icon={theme.icon} class="tab-icon"></iconify-icon>
              <span class="tab-title">{navTitle(section.title)}</span>
              <span class="tab-count">{count}</span>
            </button>
          {/each}
        </div>
      </div>

      {#if filterActive}
        <div class="filter-status-banner">
          <div class="filter-status-left">
            <span>{#if $english}Matches <strong>{totalMatchesCount}</strong>{:else}找到 <strong>{totalMatchesCount}</strong> 个匹配入口{/if}</span>
            <a class="filter-search-link" href={`/search/?q=${encodeURIComponent(filter.trim())}`}>
              <iconify-icon icon="lucide:search"></iconify-icon>
              <span>{#if $english}Search the Wiki for “{filter.trim()}”{:else}在全文搜索中检索「{filter.trim()}」{/if}</span>
              <iconify-icon icon="lucide:arrow-right" class="link-arrow"></iconify-icon>
            </a>
          </div>
          <button class="filter-reset-btn" type="button" onclick={() => filter = ''}>{$t('siteReset')}</button>
        </div>
      {/if}
    </nav>
  {/if}

  <!-- ── 核心内容状态展现 ── -->
  {#if loading}
    <div class="nav-skeleton-wrap" aria-hidden="true">
      <div class="skeleton-tabs-bar">
        <div class="skeleton-tabs-pill">
          {#each [88, 64, 68, 68, 64, 64] as w, i (i)}
            <div class="skeleton-box skeleton-tab-item" style="width: {w}px;"></div>
          {/each}
        </div>
      </div>
      <div class="sections-container">
        {#each [0, 1, 2] as idx (idx)}
          <div class="section-card skeleton-section">
            <div class="skeleton-header">
              <div class="skeleton-box" style="width: 34px; height: 34px; border-radius: 8px;"></div>
              <div class="skeleton-box" style="width: 136px; height: 22px;"></div>
            </div>
            <div class="skeleton-chips">
              {#each [0, 1, 2, 3, 4, 5, 6, 7] as chip (chip)}
                <div class="skeleton-box" style="width: 118px; height: 38px; border-radius: 10px;"></div>
              {/each}
            </div>
          </div>
        {/each}
      </div>
    </div>
  {:else if loadError !== null}
    <div class="nav-state-card error-state">
      <div class="state-icon-wrap error-icon">
        <iconify-icon icon="lucide:alert-triangle"></iconify-icon>
      </div>
      <h2>{$t('siteLoadFailed')}</h2>
      {#if loadError}<p>{$english ? 'Check your connection and try again.' : loadError}</p>{/if}
      <button class="btn primary state-action-btn" type="button" onclick={() => loadNavigation(true)}>
        <iconify-icon icon="lucide:refresh-cw"></iconify-icon>
        <span>{$t('siteLoad')}</span>
      </button>
    </div>
  {:else if displaySections.length === 0}
    <div class="nav-state-card empty-state">
      <div class="state-icon-wrap empty-icon">
        <iconify-icon icon="lucide:search-x"></iconify-icon>
      </div>
      <h2>{$t('siteNone')}</h2>
      <p>{#if $english}No titles contain “<strong>{filter.trim()}</strong>”. Try a full search for skills, voice lines or page content.{:else}没有找到标题包含「<strong>{filter.trim()}</strong>」的目录，可能是游戏内的技能名、语音台词或详细正文{/if}</p>
      <div class="empty-state-actions">
        <a class="btn primary state-action-btn" href={`/search/?q=${encodeURIComponent(filter.trim())}`}>
          <iconify-icon icon="lucide:search"></iconify-icon>
          <span>{#if $english}Search the Wiki for “{filter.trim()}”{:else}在全文搜索中检索「{filter.trim()}」{/if}</span>
          <iconify-icon icon="lucide:arrow-right"></iconify-icon>
        </a>
        <button class="btn outline state-action-btn" type="button" onclick={() => filter = ''}>
          <iconify-icon icon="lucide:rotate-ccw"></iconify-icon>
          <span>{$t('siteClear')}</span>
        </button>
      </div>
    </div>
  {:else}
    <!-- 各大主题无框分区块 -->
    <div class="sections-container">
      {#each displaySections as section, sectionIdx (section.title)}
        {@const theme = sectionThemes[section.title] || { icon: 'lucide:folder', tag: '资料' }}
        {@const isHomeSection = section.title === '首页'}
        {@const isCharacterSection = section.title === '角色'}
        {@const directItems = section.items.filter(item => item.children.length === 0)}
        {@const groupItems = section.items.filter(item => item.children.length > 0)}
        {@const sectionCount = countSectionTotal(section)}
        {@const canonicalIdx = sections.findIndex(s => s.title === section.title)}
        {@const sectionCode = String((canonicalIdx >= 0 ? canonicalIdx : sectionIdx) + 1).padStart(2, '0')}

        <section class="section-card" style="--card-index: {sectionIdx};">
          <!-- 分区标题行 -->
          <div class="section-card-header">
            <span class="section-index-code" aria-hidden="true">{sectionCode}</span>
            <div class="section-badge-icon">
              <iconify-icon icon={theme.icon}></iconify-icon>
            </div>
            <div class="section-title-wrap">
              <div class="section-title-row">
                <h2 class="section-title">{@render highlightedTitle(section.title)}</h2>
                <span class="section-total-badge">{sectionCount} {$english ? 'pages' : '条目'}</span>
              </div>
              <span class="section-subtitle">{navTitle(theme.tag)}</span>
            </div>
            <span class="section-header-rule" aria-hidden="true"></span>
          </div>

          <div class="section-card-body">
            {#if isHomeSection}
              <NavHomeSection
                {directItems}
                {groupItems}
                {filterActive}
                {expandedHomeGroups}
                {navTitle}
                {highlightedTitle}
                {getModalDataForGroup}
                onOpenCollectionModal={openCollectionModal}
                onToggleHomeGroupExpand={toggleHomeGroupExpand}
              />
            {:else if isCharacterSection}
              <NavCharacterSection
                {directItems}
                {groupItems}
                {avatarMap}
                {navTitle}
                {highlightedTitle}
                {observeMedia}
              />
            {:else}
              <NavGenericSection
                sectionTitle={section.title}
                {directItems}
                {groupItems}
                {characterCandidates}
                {mediaUrls}
                {navTitle}
                {highlightedTitle}
                {observeMedia}
                {getModalDataForGroup}
                onOpenCollectionModal={openCollectionModal}
              />
            {/if}
          </div>
        </section>
      {/each}
    </div>
  {/if}
</main>

<footer class="footer" class:has-wallpaper={hasWallpaper}>
  <p>数据实时同步自 <a href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer">卡拉彼丘 BWiki</a> 侧边栏导航</p>
</footer>

<!-- ── 壁纸全屏大图预览 Modal ── -->
{#if wallpaperModalOpen}
  <WallpaperModal
    {currentWallpaper}
    {wallpaperActive}
    {changingWallpaper}
    {wallpaperLoadError}
    onClose={closeWallpaperModal}
    onToggleWallpaper={toggleWallpaper}
    onRollWallpaper={rollWallpaper}
    onImageError={handleWallpaperImageError}
  />
{/if}

<!-- ── 聚合合集弹窗 (猫娘百宝箱 / 官方渠道 / 图鉴工具 / 游戏延伸) ── -->
{#if activeCollectionModal}
  <CollectionModal
    modal={activeCollectionModal}
    {navTitle}
    onClose={closeCollectionModal}
  />
{/if}

<!-- ── 全角色生日日历弹窗 ── -->
{#if birthdayModalOpen}
  <BirthdayModal
    {nearestBirthday}
    {avatarMap}
    {navTitle}
    onClose={closeBirthdayModal}
  />
{/if}

<!-- ── 浮动返回顶部按钮 ── -->
{#if showScrollTop}
  <button
    class="floating-top-btn"
    type="button"
    onclick={scrollToTop}
    title={$t('siteTop')}
    aria-label={$t('siteTop')}
  >
    <iconify-icon icon="lucide:arrow-up"></iconify-icon>
  </button>
{/if}

<!-- ── 壁纸切换浮动微提示 ── -->
{#if wallpaperToast}
  <div class="wallpaper-toast-pill" role="status" aria-live="polite">
    <iconify-icon icon="lucide:sparkles" class="toast-sparkle"></iconify-icon>
    <span>{wallpaperToast}</span>
  </div>
{/if}
