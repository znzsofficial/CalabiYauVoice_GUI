<script lang="ts">
  import { t, english, gameName } from '../i18n/locale';
  import { directoryNames } from '../i18n/site';
  const months = 'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'.split(' ');
  function daysText(days: number) { return `${days} day${days === 1 ? '' : 's'}`; }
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
  import { getAvatarAsset, type CharacterCandidate } from './avatars';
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
    CHARACTER_BIRTHDAYS,
    BIRTHDAY_MAP,
    getDaysUntilBirthday,
    getUpcomingBirthdays,
    type CharacterBirthday
  } from './birthdays';
  import { getGameAsset, getItemIcon } from './gameAssets';
  import { createNavMediaLoader, type NavMediaAsset } from './media';
  import { WikiBackoffError } from '../search/wikiRequestScheduler';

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
  let modalCloseEl = $state<HTMLButtonElement | null>(null);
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
    nearestBirthday
      ? (avatarMap[nearestBirthday.birthday.name]
        || avatarMap[`${nearestBirthday.birthday.name}·李`]
        || avatarMap[`${nearestBirthday.birthday.name}·格罗夫`]
        || avatarMap[`${nearestBirthday.birthday.name}·利里`]
        || '')
      : ''
  );

  function getCharacterBirthdayInfo(charName: string): { birthday: CharacterBirthday; days: number; isToday: boolean } | null {
    const b = BIRTHDAY_MAP[charName] || BIRTHDAY_MAP[charName.split('·')[0]];
    if (!b) return null;
    const days = getDaysUntilBirthday(b);
    return { birthday: b, days, isToday: days === 0 };
  }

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

  function handleModalTrap(e: KeyboardEvent): void {
    if (e.key === 'Tab') {
      const modalEl = e.currentTarget as HTMLElement | null;
      if (!modalEl) return;
      const focusables = modalEl.querySelectorAll<HTMLElement>(
        'button:not([disabled]), [href], input:not([disabled]), [tabindex]:not([tabindex="-1"])'
      );
      if (focusables.length === 0) return;
      const first = focusables[0];
      const last = focusables[focusables.length - 1];
      if (e.shiftKey) {
        if (document.activeElement === first) {
          e.preventDefault();
          last.focus();
        }
      } else {
        if (document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    }
  }

  function showWallpaperToast(msg: string): void {
    wallpaperToast = msg;
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => {
      wallpaperToast = null;
    }, 2200);
  }

  // 游戏内 4 大阵营主题配置（仅保留阵营识别色与状态色）
  const factionThemes: Record<string, { color: string; badge: string; icon: string; slogan: string }> = {
    '欧泊': { color: 'var(--faction-opal)', badge: '欧泊阵营', icon: 'lucide:shield', slogan: '维护治安的官方秩序防卫军' },
    '剪刀手': { color: 'var(--faction-scissors)', badge: '剪刀手阵营', icon: 'lucide:scissors', slogan: '追求平权的超弦同盟' },
    '乌尔比诺': { color: 'var(--faction-urbino)', badge: '乌尔比诺商会', icon: 'lucide:crown', slogan: '掌控巴布洛核心科技的商业财阀' },
    '晶源体': { color: 'var(--faction-crystalline)', badge: '晶源感染生物', icon: 'lucide:biohazard', slogan: '生化感染模式中的母体与变异体' }
  };

  // 专属主武器与使用者对应表（根据 Wiki 权威 SMW 数据）
  const PRIMARY_WEAPON_OWNERS: Record<string, string> = {
    '北极星': '星绘',
    '警探': '米雪儿·李',
    '卫冕': '奥黛丽·格罗夫',
    '夜镰': '玛拉',
    '审判官': '信',
    '幻霜': '伊薇特',
    '彩绘': '玛德蕾娜·利里',
    '影袭': '拉薇',
    '枫鸣': '千代',
    '校准仪': '蕾欧娜',
    '欺诈师': '加拉蒂亚·利里',
    '潮音': '汐',
    '独舞': '芙拉薇娅',
    '破晓': '令',
    '空境': '心夏',
    '绝对执行': '忧雾',
    '绽放': '珐格兰丝',
    '自由意志': '白墨',
    '谢幕曲': '香奈美',
    '逆焰': '明',
    '隼': '梅瑞狄斯',
    '雨晦': '诺诺',
    '鸣火': '艾卡',
    '齿锋': '绯莎',
    '静风': '通用',
    '伏闪': '通用'
  };

  function getWeaponOwnerDisplay(weaponName: string): { name: string; avatarKey: string } | null {
    const full = PRIMARY_WEAPON_OWNERS[weaponName];
    if (!full) return null;
    if (full === '通用') return { name: full, avatarKey: '' };
    return { name: full.split('·')[0], avatarKey: full };
  }

  function getGroupMedia(section: string, children: NavItem[], characters: CharacterCandidate[]): NavMediaAsset[] {
    if (section !== '武器' && section !== '地图') return [];

    const kind = section === '武器' ? 'weapons' : 'maps';
    const assets: NavMediaAsset[] = [];
    const ownerNames = new Set<string>();
    for (const child of children) {
      if (!child.url?.startsWith('https://wiki.biligame.com/klbq/') || child.children.length > 0) continue;
      assets.push(getGameAsset(kind, child.title));
      const owner = kind === 'weapons' ? getWeaponOwnerDisplay(child.title) : null;
      if (owner?.avatarKey) {
        ownerNames.add(owner.avatarKey);
        ownerNames.add(owner.name);
      }
    }
    assets.push(...characters.filter(item => ownerNames.has(item.title)).map(getAvatarAsset));
    return assets;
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

  function getSubgroupIcon(title: string): string {
    if (title === '弦溯战线模式') return 'lucide:compass';
    if (title.includes('步枪') || title.includes('狙击') || title.includes('枪')) return 'lucide:crosshair';
    if (title.includes('近战') || title.includes('刀')) return 'lucide:sword';
    if (title.includes('战术') || title.includes('道具') || title.includes('雷')) return 'lucide:bomb';
    if (title.includes('爆破')) return 'lucide:flame';
    if (title.includes('乱斗') || title.includes('冲突')) return 'lucide:swords';
    if (title.includes('团竞') || title.includes('推进')) return 'lucide:flag';
    if (title.includes('感染')) return 'lucide:biohazard';
    if (title.includes('争夺')) return 'lucide:target';
    if (title.includes('筛选') || title.includes('表')) return 'lucide:filter';
    if (title.includes('链接') || title.includes('官网')) return 'lucide:link-2';
    if (title.includes('宝箱') || title.includes('工具') || title.includes('模拟器')) return 'lucide:box';
    if (title.includes('移动端')) return 'lucide:smartphone';
    if (title.includes('培养') || title.includes('誓约') || title.includes('印迹')) return 'lucide:heart';
    if (title.includes('账号') || title.includes('好友') || title.includes('成就')) return 'lucide:user';
    if (title.includes('分享') || title.includes('卡组')) return 'lucide:share-2';
    if (title.includes('延伸') || title.includes('BGM') || title.includes('壁纸') || title.includes('表情')) return 'lucide:sparkles';
    if (title.includes('随笔') || title.includes('梗') || title.includes('Tips')) return 'lucide:book-open';
    if (title.includes('装饰') || title.includes('基板') || title.includes('勋章') || title.includes('外观')) return 'lucide:gem';
    if (title.includes('赛事') || title.includes('杯')) return 'lucide:trophy';
    return 'lucide:folder-git-2';
  }

  const sectionThemes: Record<string, { icon: string; tag: string }> = {
    '首页': { icon: 'lucide:compass', tag: '门户与常用' },
    '角色': { icon: 'lucide:users', tag: '超弦体与阵营' },
    '武器': { icon: 'lucide:crosshair', tag: '枪械与战术' },
    '地图': { icon: 'lucide:map', tag: '对战场景' },
    '玩法': { icon: 'lucide:gamepad-2', tag: '模式与系统' },
    '其他': { icon: 'lucide:sparkles', tag: '社区与资料' }
  };

  function getPortalSub(title: string): string {
    if (title === '首页') return '官方百科主站';
    if (title === '往期公告') return '版本维护更新';
    if (title === '往期活动') return '限时主题归档';
    if (title === '投稿作品') return '同人创作者馆';
    if (title === 'WIKI反馈版') return '勘误纠错反馈';
    return '官方直达';
  }

  function getCollectionIcon(title: string): string {
    if (title === '猫娘的百宝箱') return 'lucide:box';
    if (title === '常用链接') return 'lucide:globe';
    if (isFilterToolsGroup(title)) return 'lucide:filter';
    return 'lucide:layers';
  }

  function getCollectionDesc(title: string): string {
    if (title === '猫娘的百宝箱') return 'GuGuTalk、卡牌生成器、重构模拟等 8 款同人工具';
    if (title === '常用链接') return 'PC国服/国际服官网、移动端预约与官方B站';
    if (isFilterToolsGroup(title)) return '时装、武器外观、晶源感染卡牌与弦溯图鉴';
    return '分类快捷合集';
  }

  function getModalDataForGroup(groupTitle: string): CollectionModalData | null {
    if (groupTitle === '猫娘的百宝箱') return CATGIRL_TOOLBOX_MODAL;
    if (groupTitle === '常用链接') return OFFICIAL_CHANNELS_MODAL;
    if (isFilterToolsGroup(groupTitle)) return filterToolsModal;
    if (groupTitle === '游戏延伸') return GAME_EXTENSIONS_MODAL;
    return null;
  }

  interface QuickShortcut {
    title: string;
    desc: string;
    url: string;
    icon: string;
  }

  // 高频直达快捷条（已去重，不再与首页 3 张分类合集卡重复）
  const quickShortcuts: QuickShortcut[] = [
    {
      title: '角色时装投票',
      desc: '超弦体时装人气投票与排行榜',
      url: 'https://wiki.biligame.com/klbq/%E8%A7%92%E8%89%B2%E6%97%B6%E8%A3%85%E6%8A%95%E7%A5%A8',
      icon: 'lucide:heart-handshake'
    },
    {
      title: '主武器理论数据表',
      desc: '全武器伤害、射速与衰减倍率比对',
      url: 'https://wiki.biligame.com/klbq/%E4%B8%BB%E6%AD%A6%E5%99%A8%E7%90%86%E8%AE%BA%E6%95%B0%E6%8D%AE%E8%A1%A8',
      icon: 'lucide:file-bar-chart'
    },
    {
      title: '对战地图一览',
      desc: '爆破、乱斗、团竞等全模式作战场景',
      url: 'https://wiki.biligame.com/klbq/%E5%9C%B0%E5%9B%BE',
      icon: 'lucide:map-pin'
    },
    {
      title: '福利兑换码',
      desc: '官方最新晶核、基板与礼包兑换码',
      url: 'https://wiki.biligame.com/klbq/%E5%85%91%E6%8D%A2%E7%A0%81',
      icon: 'lucide:gift'
    },
    {
      title: '武器外观筛选',
      desc: '各枪械金色/紫色皮肤展示图鉴',
      url: 'https://wiki.biligame.com/klbq/%E6%AD%A6%E5%99%A8%E5%A4%96%E8%A7%82%E7%AD%9B%E9%80%89',
      icon: 'lucide:palette'
    }
  ];

  const quickSearchTags = [
    '角色时装投票',
    '星绘',
    '奥黛丽',
    '北极星',
    '主武器理论数据表',
    '爆破模式',
    '兑换码',
    '壁纸',
    '生化卡牌生成器'
  ];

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
    } else if (e.key === 'Escape') {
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
    if (modalOpen) {
      void tick().then(() => modalCloseEl?.focus());
    }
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
            <!-- ── 首页分区专属：门户枢纽与精选合集 ── -->
            {#if isHomeSection}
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
                              onclick={(e) => openCollectionModal(modalData, e.currentTarget as HTMLElement)}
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
                                onclick={() => toggleHomeGroupExpand(group.title)}
                              >
                                <span>{isExpanded ? $t('siteLess') : ($english ? `Show all (+${hiddenCount})` : `展开全部 (+${hiddenCount})`)}</span>
                                <iconify-icon icon={isExpanded ? 'lucide:chevron-up' : 'lucide:chevron-down'}></iconify-icon>
                              </button>
                            {:else if modalData}
                              <button
                                class="home-coll-more-btn"
                                type="button"
                                onclick={(e) => openCollectionModal(modalData, e.currentTarget as HTMLElement)}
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

            <!-- ── 角色分区专属的阵营图鉴展板 (保留 4 大阵营识别色与官方头像) ── -->
            {:else if isCharacterSection}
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

            {:else}
              <!-- ── 非角色分区的通用展示 ── -->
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
                                onclick={(e) => openCollectionModal(modalData, e.currentTarget as HTMLElement)}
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
                        {#if section.title === '地图'}
                          <div class="map-cards-grid" {@attach observeMedia(getGroupMedia(section.title, group.children, characterCandidates))}>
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
                          <div class="subgroup-tag-cloud" {@attach observeMedia(getGroupMedia(section.title, group.children, characterCandidates))}>
                            {#each group.children as child (child.title)}
                              {@const isWeaponSection = section.title === '武器'}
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
  <div
    class="wallpaper-modal-backdrop"
    onclick={(e) => { if (e.target === e.currentTarget) closeWallpaperModal(); }}
    onkeydown={(e) => { if (e.key === 'Escape') closeWallpaperModal(); handleModalTrap(e); }}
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
          bind:this={modalCloseEl}
          class="modal-close-btn"
          type="button"
          onclick={closeWallpaperModal}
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
            onerror={handleWallpaperImageError}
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
            onclick={toggleWallpaper}
          >
            <iconify-icon icon={wallpaperActive ? 'lucide:eye-off' : 'lucide:eye'}></iconify-icon>
            <span>{wallpaperActive ? $t('siteHideWp') : $t('siteShowWp')}</span>
          </button>
          <button
            class="btn outline wp-action-btn"
            type="button"
            disabled={changingWallpaper}
            onclick={rollWallpaper}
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
{/if}

<!-- ── 聚合合集弹窗 (猫娘百宝箱 / 官方渠道 / 图鉴工具 / 游戏延伸) ── -->
{#if activeCollectionModal}
  <div
    class="collection-modal-backdrop"
    onclick={(e) => { if (e.target === e.currentTarget) closeCollectionModal(); }}
    onkeydown={(e) => { if (e.key === 'Escape') closeCollectionModal(); handleModalTrap(e); }}
    role="dialog"
    aria-modal="true"
    aria-label={navTitle(activeCollectionModal.title)}
    tabindex="-1"
  >
    <div class="collection-modal-content">
      <div class="coll-modal-header">
        <div class="coll-modal-title-wrap">
          <div class="coll-modal-icon-badge">
            <iconify-icon icon={activeCollectionModal.icon}></iconify-icon>
          </div>
          <div class="coll-modal-text-group">
            <div class="coll-modal-title-row">
              <h3 class="coll-modal-title">{navTitle(activeCollectionModal.title)}</h3>
              <span class="coll-modal-count-badge">{activeCollectionModal.items.length} {$english ? 'links' : '个入口'}</span>
            </div>
            <p class="coll-modal-subtitle">{navTitle(activeCollectionModal.subtitle)}</p>
          </div>
        </div>
        <button
          bind:this={modalCloseEl}
          class="modal-close-btn"
          type="button"
          onclick={closeCollectionModal}
          aria-label={$t('siteClose')}
        >
          <iconify-icon icon="lucide:x"></iconify-icon>
        </button>
      </div>

      <div class="coll-modal-body">
        <div class="coll-tools-grid">
          {#each activeCollectionModal.items as tool, toolIdx (tool.title)}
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

      {#if activeCollectionModal.footerTip || activeCollectionModal.wikiUrl}
        <div class="coll-modal-footer">
          <span class="coll-footer-tip">{navTitle(activeCollectionModal.footerTip || '')}</span>
          {#if activeCollectionModal.wikiUrl}
            <a
              class="coll-wiki-link"
              href={activeCollectionModal.wikiUrl}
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
{/if}

<!-- ── 全角色生日日历弹窗 ── -->
{#if birthdayModalOpen}
  <div
    class="collection-modal-backdrop"
    onclick={(e) => { if (e.target === e.currentTarget) closeBirthdayModal(); }}
    onkeydown={(e) => { if (e.key === 'Escape') closeBirthdayModal(); handleModalTrap(e); }}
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
          bind:this={modalCloseEl}
          class="modal-close-btn"
          type="button"
          onclick={closeBirthdayModal}
          aria-label={$t('siteClose')}
        >
          <iconify-icon icon="lucide:x"></iconify-icon>
        </button>
      </div>

      <div class="coll-modal-body bday-modal-body">
        {#if nearestBirthday}
          <div class="bday-highlight-card">
            <div class="bday-hl-badge">
              <iconify-icon icon="lucide:sparkles"></iconify-icon>
              <span>{$t('siteUpcoming')}</span>
            </div>
            <div class="bday-hl-content">
              <div class="bday-hl-avatar-wrap">
                {#if avatarMap[nearestBirthday.birthday.name] || avatarMap[`${nearestBirthday.birthday.name}·李`] || avatarMap[`${nearestBirthday.birthday.name}·格罗夫`] || avatarMap[`${nearestBirthday.birthday.name}·利里`]}
                  <img
                    class="bday-hl-avatar"
                    src={avatarMap[nearestBirthday.birthday.name] || avatarMap[`${nearestBirthday.birthday.name}·李`] || avatarMap[`${nearestBirthday.birthday.name}·格罗夫`] || avatarMap[`${nearestBirthday.birthday.name}·利里`]}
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
                <span class="month-num">{$english ? months[month - 1] : `${month} 月`}</span>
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
                    {@const avatar = avatarMap[b.name] || avatarMap[`${b.name}·李`] || avatarMap[`${b.name}·格罗夫`] || avatarMap[`${b.name}·利里`]}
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
