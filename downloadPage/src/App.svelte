<script lang="ts">
  import { t, english } from './i18n/locale';
  import LanguagePicker from './i18n/LanguagePicker.svelte';
  import { onMount } from 'svelte';
  import { toError, formatFileSize as _formatFileSize } from './search/utils';
  import BalanceDialog from './BalanceDialog.svelte';
  import WeaponDialog from './WeaponDialog.svelte';
  let weapons: WeaponDialog;
  import { createBalanceDataLoader, createBalanceSettingsLoader, reconcileBalanceFilters } from './balanceRequests';
  import { supportsBalanceScore } from './balanceSeasons';
  import type {
    BalanceOption, BalanceStatus, SortField, BalanceSettings, BalanceResult, CompareData
  } from './balanceView';

  const formatFileSize = (bytes: number) => _formatFileSize(bytes, '');

  type ReleaseInfo = { versionName?: string; version?: string; versionCode?: number; apkUrl?: string; apkSize?: number | string; publishedAt?: string; changelog?: string[] };
  type LatestInfo = ReleaseInfo & { changelogEn?: string[]; body?: string; releases?: ReleaseInfo[] };
  type HistoryRelease = { versionName: string; apkUrl: string; apkSize: string; publishedAt: string };

  const fallbackApk = '/downloads/CalabiYauVoice-latest.apk';
  const qqGroupId = '1037289201';
  const qqGroupName = 'Kanami开发计划';
  const qqGroupAvatar = `https://p.qlogo.cn/gh/${qqGroupId}/${qqGroupId}/100`;

  const bentoNavPortraits = [124, 128, 131, 125] as const;
  const bentoFactions = [
    { id: 'pus', name: '欧泊', en: 'P.U.S.' },
    { id: 'scissors', name: '剪刀手', en: 'The Scissors' },
    { id: 'urbino', name: '乌尔比诺', en: 'Urbino' },
    { id: 'crystal', name: '晶源体', en: 'Crystalline' },
  ] as const;

  let versionName = $state<string | null>(null);
  let publishedAt = $state('-');
  let releaseError = $state<'timeout' | 'failed' | null>(null);
  let apkSize = $state<string | null>(null);
  let sizeTimedOut = $state(false);
  let apkUrl = $state(fallbackApk);

  let loadFailed = $state(false);
  let changelog: string[] | null = $state(null);
  let changelogEn = $state<string[]>([]);
  let historyReleases = $state([] as HistoryRelease[]);
  let copied = $state(false);
  let githubStars = $state(0);
  let qqGroupCopied = $state(false);

  const isVersionLoading = $derived(versionName === null);
  const versionLabel = $derived(versionName ? (/^v/i.test(versionName) ? versionName : `v${versionName}`)
    : isVersionLoading ? $t('siteLoading') : releaseError ? $t('siteLatest') : $t('siteUnknownVersion'));
  const sizeLabel = $derived(apkSize ?? $t('siteMeasuring'));
  const dateLabel = $derived(publishedAt || (releaseError === 'timeout' ? $t('siteTimeout')
    : releaseError ? $t('siteFailed') : $t('siteUndated')));
  const statusText = $derived(releaseError === 'timeout' ? $t('siteReleaseTimeout') : $t('siteReleaseFailed'));
  const cleanedChangelog = $derived(($english && changelogEn.length ? changelogEn : changelog ?? []).filter(Boolean).slice(0, 8).map(item => String(item).replace(/^[-*•]\s*/, '')));

  let layoutWrapperRef: HTMLDivElement | null = $state(null);
  let historyDialogRef: HTMLDialogElement | null = $state(null);
  let balanceDialogRef: HTMLDialogElement | null = $state(null);
  let balanceStatus: BalanceStatus = $state('idle');
  let balanceError = $state('');
  let settings = $state(null) as BalanceSettings | null;
  let settingsLoading = $state(false);
  let settingsStale = $state(false);
  let characterMap = $state({}) as Record<number, BalanceOption>;
  let positionMap = $state({}) as Record<string, BalanceOption>;
  let selectedModeCode = $state('');
  let selectedMapCode = $state('');
  let selectedSeasonCode = $state('');
  let selectedSeason2Code = $state('');
  let selectedRankCodes = $state([]) as string[];
  let balanceResult = $state(null) as BalanceResult | null;
  let compareData = $state(null) as CompareData | null;
  let comparisonMalformed = $state(false);
  let showAttackers = $state(false);
  let sortField: SortField = $state('winRate');
  let sortDesc = $state(true);
  let activeNoticeTab = $state<'notice' | 'about'>('notice');

  const balanceDataLoader = createBalanceDataLoader(fetchBalanceJson, update => {
    balanceResult = update.snapshot?.result ?? null;
    compareData = update.snapshot?.compare ?? null;
    comparisonMalformed = update.snapshot?.comparisonMalformed ?? false;
    if (update.status === 'error') {
      const error = toError(update.error);
      balanceError = error.name === 'AbortError' ? '查询官网接口超时，请检查网络或使用客户端查看。' : error.message || '查询失败，请稍后重试';
    } else {
      balanceError = '';
    }
    balanceStatus = update.status;
  });

  const balanceSettingsLoader = createBalanceSettingsLoader(fetchBalanceJson, update => {
    settingsLoading = update.status === 'loading';
    if (!balanceDialogRef?.open) return;
    if (update.status === 'loading') {
      if (!settings) {
        balanceStatus = 'loading';
        balanceError = '';
      }
      return;
    }
    if (update.status === 'error') {
      const error = toError(update.error);
      balanceStatus = 'error';
      balanceError = error.name === 'AbortError' ? '连接官网接口超时，请检查网络或使用客户端查看。' : error.message || '加载失败，请稍后重试';
      return;
    }
    settingsStale = update.status === 'stale';
    const nextSettings = update.settings;
    const selection = reconcileBalanceFilters(nextSettings, currentBalanceFilters());
    selectedModeCode = selection.mode;
    selectedMapCode = selection.map;
    selectedSeasonCode = selection.season1;
    selectedSeason2Code = selection.season2;
    selectedRankCodes = selection.rank;
    characterMap = Object.fromEntries(nextSettings.characters.map(item => [Number(item.code), item] as const)
      .filter(([id]) => Number.isSafeInteger(id) && id > 0));
    positionMap = Object.fromEntries(nextSettings.positions.map(item => [item.code, item] as const));
    settings = nextSettings;
  });

  $effect(() => {
    const dialog = balanceDialogRef;
    if (!dialog) return;
    const onClose = () => {
      if (dialog.open) return;
      cancelBalanceRequests();
      if (balanceStatus === 'loading') balanceStatus = 'idle';
    };
    dialog.addEventListener('close', onClose);
    return () => {
      dialog.removeEventListener('close', onClose);
      cancelBalanceRequests();
    };
  });

  function resolveUrl(url: string | null | undefined): string {
    if (!url) return fallbackApk;
    if (url.startsWith('http://') || url.startsWith('https://')) return url;
    if (url.startsWith('/')) return url;
    return `/${url}`;
  }

  function fetchWithTimeout(url: string, options: RequestInit = {}, timeoutMs = 10000): Promise<Response> {
    return requestWithTimeout(url, options, timeoutMs, response => response);
  }

  function fetchBalanceJson<T>(url: string, options: RequestInit): Promise<T> {
    return requestWithTimeout(url, options, 10000, response => response.json() as Promise<T>);
  }

  async function requestWithTimeout<T>(
    url: string, options: RequestInit, timeoutMs: number, read: (response: Response) => T | Promise<T>,
  ): Promise<T> {
    const controller = new AbortController();
    const abort = () => controller.abort();
    if (options.signal?.aborted) abort();
    options.signal?.addEventListener('abort', abort, { once: true });
    const timer = setTimeout(abort, timeoutMs);
    try {
      const resp = await fetch(url, { ...options, signal: controller.signal });
      if (!resp.ok) throw new Error(`服务器返回 ${resp.status} (${resp.statusText || '错误'})`);
      return await read(resp);
    } catch (err) {
      const error = toError(err);
      if (error.name === 'AbortError') throw error;
      if (error.message.includes('fetch') || error.message.includes('Network') || error.message.includes('Load failed')) {
        if (!navigator.onLine) throw new Error('网络已断开，请检查网络连接');
        throw new Error('无法连接到服务器，可能是网络问题或服务器暂时不可用');
      }
      throw error;
    } finally {
      clearTimeout(timer);
      options.signal?.removeEventListener('abort', abort);
    }
  }

  async function measureApkSize(url: string, knownSize?: number): Promise<void> {
    if (typeof knownSize === 'number' && Number.isFinite(knownSize) && knownSize > 0) {
      apkSize = formatFileSize(knownSize);
      return;
    }
    try {
      const response = await fetchWithTimeout(url, { method: 'HEAD', cache: 'no-store' }, 8000);
      apkSize = formatFileSize(Number(response.headers.get('content-length')));
    } catch (error) {
      const err = toError(error);
      sizeTimedOut = err.name === 'AbortError';
      apkSize = '';
    }
  }

  function parseHistoryReleases(info: LatestInfo, currentVersion: string): HistoryRelease[] {
    const items = Array.isArray(info.releases) ? info.releases : [];
    return items.flatMap(item => {
      const name = item.versionName || item.version || '';
      if (!name || name === currentVersion || !item.apkUrl) return [];
      const size = Number(item.apkSize);
      return [{
        versionName: name,
        apkUrl: resolveUrl(item.apkUrl),
        apkSize: formatFileSize(size),
        publishedAt: item.publishedAt || '',
      }];
    });
  }

  async function loadLatestInfo(): Promise<void> {
    try {
      const response = await fetchWithTimeout('/downloads/latest.json', { cache: 'no-store' }, 8000);
      const info = await response.json() as LatestInfo;
      const nextApkUrl = resolveUrl(info.apkUrl);
      const nextVersion = info.versionName || info.version || '';
      apkUrl = nextApkUrl;
      versionName = nextVersion;
      publishedAt = info.publishedAt || '';
      loadFailed = false;
      changelog = Array.isArray(info.changelog) ? info.changelog : String(info.body || '').split('\n');
      changelogEn = Array.isArray(info.changelogEn) ? info.changelogEn : [];
      historyReleases = parseHistoryReleases(info, nextVersion);
      await measureApkSize(nextApkUrl, Number(info.apkSize));
    } catch (error) {
      const err = toError(error);
      versionName = '';
      publishedAt = '';
      releaseError = err.name === 'AbortError' ? 'timeout' : 'failed';
      apkSize = '';
      apkUrl = fallbackApk;
      historyReleases = [];
      loadFailed = true;
      changelog = [];
      await measureApkSize(fallbackApk);
    }
  }

  async function copyDownloadLink(): Promise<void> {
    const url = new URL(apkUrl, location.origin).href;
    try {
      await navigator.clipboard.writeText(url);
      copied = true;
      setTimeout(() => copied = false, 1500);
    } catch {
      prompt($t('siteManual'), url);
    }
  }

  function currentBalanceFilters() {
    return {
      mode: selectedModeCode, map: selectedMapCode, rank: selectedRankCodes,
      season1: selectedSeasonCode, season2: selectedSeason2Code,
    };
  }

  async function openBalance(): Promise<void> {
    if (!balanceDialogRef || balanceDialogRef.open) return;
    cancelBalanceRequests();
    balanceDialogRef.showModal();
    await loadBalanceSettings();
  }

  function cancelBalanceRequests(): void {
    balanceSettingsLoader.cancel();
    settingsLoading = false;
    balanceDataLoader.cancel();
  }

  async function loadBalanceSettings(refresh = false): Promise<void> {
    if (await balanceSettingsLoader.load(refresh)) await loadBalanceData(refresh);
  }

  async function loadBalanceData(refresh = false): Promise<void> {
    if (!balanceDialogRef?.open || !settings || !selectedModeCode || !selectedSeasonCode) return;
    if (sortField === 'score' && !supportsBalanceScore(selectedSeasonCode)) {
      sortField = 'winRate';
      sortDesc = true;
    }
    await balanceDataLoader.load(currentBalanceFilters(), refresh);
  }

  function handleSetBalanceSelect(kind: 'mode' | 'season' | 'season2', code: string): void {
    if (kind === 'mode') selectedModeCode = code;
    if (kind === 'season') {
      selectedSeasonCode = code;
      if (selectedSeason2Code === selectedSeasonCode) selectedSeason2Code = '';
    }
    if (kind === 'season2') selectedSeason2Code = code;
    loadBalanceData();
  }

  function handleToggleMap(code: string): void {
    selectedMapCode = selectedMapCode === code ? '' : code;
    loadBalanceData();
  }

  function handleToggleRank(code: string): void {
    selectedRankCodes = selectedRankCodes.includes(code) ? selectedRankCodes.filter(item => item !== code) : [...selectedRankCodes, code];
    loadBalanceData();
  }

  function handleSetSort(field: SortField): void {
    if (sortField === field) { sortDesc = !sortDesc; } else { sortField = field; sortDesc = true; }
  }

  function handleResetBalanceFilters(): void {
    selectedMapCode = '';
    selectedRankCodes = [];
    loadBalanceData();
  }

  function handleSwapBalanceSeasons(): void {
    if (!selectedSeason2Code) return;
    [selectedSeasonCode, selectedSeason2Code] = [selectedSeason2Code, selectedSeasonCode];
    loadBalanceData();
  }

  function handleRetry(): void {
    if (settings) void loadBalanceData(true);
    else void loadBalanceSettings();
  }

  async function loadGithubStars(): Promise<void> {
    try {
      const cached = Number(localStorage.getItem('calabiyau.home.stars'));
      if (Number.isFinite(cached) && cached > 0) githubStars = cached;
    } catch {}
    try {
      const resp = await fetch('/api/github-stars');
      if (!resp.ok) return;
      const data = await resp.json() as { stars?: number };
      if (typeof data.stars === 'number' && data.stars > 0) {
        githubStars = data.stars;
        try { localStorage.setItem('calabiyau.home.stars', String(data.stars)); } catch {}
      }
    } catch {
      // silently ignore
    }
  }

  async function copyQqGroupId(): Promise<void> {
    try {
      await navigator.clipboard.writeText(qqGroupId);
      qqGroupCopied = true;
      setTimeout(() => qqGroupCopied = false, 1500);
    } catch {
      const input = document.createElement('input');
      input.value = qqGroupId;
      document.body.appendChild(input);
      input.select();
      document.execCommand('copy');
      document.body.removeChild(input);
      qqGroupCopied = true;
      setTimeout(() => qqGroupCopied = false, 1500);
    }
  }

  $effect(() => {
    const wrapper = layoutWrapperRef;
    if (!wrapper) return;
    const finePointer = window.matchMedia('(hover: hover) and (pointer: fine)');
    const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
    let frame: number | undefined;
    let latest: PointerEvent | undefined;
    const onWrapperMove = (event: PointerEvent) => {
      if (!finePointer.matches || reducedMotion.matches) return;
      latest = event;
      if (frame !== undefined) return;
      frame = requestAnimationFrame(() => {
        frame = undefined;
        if (!latest) return;
        const { clientX, clientY, target } = latest;
        latest = undefined;
        const card = target instanceof Element ? target.closest<HTMLElement>('.bento-card') : null;
        const rect = wrapper.getBoundingClientRect();
        const bounds = card?.getBoundingClientRect();
        wrapper.style.setProperty('--px', `${Math.round(clientX - rect.left)}px`);
        wrapper.style.setProperty('--py', `${Math.round(clientY - rect.top)}px`);
        wrapper.classList.add('pointer-active');
        if (card && bounds) {
          card.style.setProperty('--mx', `${Math.round(clientX - bounds.left)}px`);
          card.style.setProperty('--my', `${Math.round(clientY - bounds.top)}px`);
        }
      });
    };
    const onWrapperLeave = () => {
      if (frame !== undefined) cancelAnimationFrame(frame);
      frame = undefined;
      latest = undefined;
      wrapper.classList.remove('pointer-active');
    };
    wrapper.addEventListener('pointermove', onWrapperMove, { passive: true });
    wrapper.addEventListener('pointerleave', onWrapperLeave, { passive: true });

    reducedMotion.addEventListener('change', onWrapperLeave);

    return () => {
      wrapper.removeEventListener('pointermove', onWrapperMove);
      wrapper.removeEventListener('pointerleave', onWrapperLeave);
      reducedMotion.removeEventListener('change', onWrapperLeave);
      onWrapperLeave();
    };
  });

  onMount(() => {
    loadLatestInfo();
    loadGithubStars();
  });
</script>

<svelte:head>
  <meta property="og:image" content="/icon.svg">
</svelte:head>

<div class="layout-wrapper" bind:this={layoutWrapperRef}>
  <div class="ambient-arc" aria-hidden="true">
    <div class="ambient-orb orb-cyan"></div>
    <div class="ambient-orb orb-opal"></div>
    <div class="ambient-orb orb-warm"></div>
    <div class="ambient-pointer"></div>
    <div class="ambient-grid"></div>
    <div class="ambient-string"></div>
    <div class="ambient-string-secondary"></div>
  </div>

  <header class="header">
    <div class="header-content">
      <a class="header-brand" href="/">
        <span class="brand-mark" aria-hidden="true">
          <img src="/icon.svg" alt="" class="brand-logo">
        </span>
        <span class="header-brand-name">CalabiYauVoice</span>
      </a>

      <LanguagePicker/>
      <nav class="header-nav" aria-label={$t('shortcuts')}>
        <a href="/search/">{$t('search')}</a>
        <a href="/nav/">{$t('nav')}</a>
        <button type="button" onclick={openBalance}>{$t('balance')}</button>
        <button type="button" onclick={() => weapons.open()}>{$t('weapons')}</button>
        <a href="#changelog">{$t('updates')}</a>
      </nav>

      <a class="header-github" href="https://github.com/znzsofficial/CalabiYauVoice_GUI" target="_blank" rel="noopener noreferrer" title={$t('siteRepo')}>
        <iconify-icon icon="lucide:github"></iconify-icon>
        {#if githubStars > 0}
          <iconify-icon icon="lucide:star" class="header-star-icon"></iconify-icon>
          <span class="tabular">{githubStars.toLocaleString()}</span>
        {:else}
          <span>GitHub</span>
        {/if}
      </a>
    </div>
  </header>

  <main class="main-content" id="main-content">
    <section class="hero-section">
      <img class="hero-watermark" src="/icon.svg" alt="" aria-hidden="true" width="380" height="380">
      <div class="hero-lead">
        <div class="hero-status-row">
          <span class="brand-mark brand-mark-lg" aria-hidden="true">
            <img src="/icon.svg" alt="" class="brand-logo">
          </span>
          <span class="hero-status-pill">
            <span class="status-dot" class:is-loading={isVersionLoading} class:is-warn={loadFailed} aria-hidden="true"></span>
            <span class="ver tabular" class:loading-pulse={isVersionLoading}>{versionLabel}</span>
            <span class="pill-sep" aria-hidden="true">·</span>
            <span>Android</span>
          </span>
        </div>

        <h1 class="hero-wordmark">{$t('brand')}</h1>
        <p class="hero-subtitle">
          {$t('intro')}
        </p>

        <div class="hero-meta-line tabular">
          <span class="meta-chip">
            <iconify-icon icon="lucide:calendar" aria-hidden="true"></iconify-icon>
            {dateLabel}{$english ? '' : ' 发布'}
          </span>
          <span class="meta-dot" aria-hidden="true"></span>
          <span class="meta-chip">
            <iconify-icon icon="lucide:hard-drive" aria-hidden="true"></iconify-icon>
            {sizeLabel || (sizeTimedOut ? $t('siteSizeTimeout') : $t('siteUnknown'))}
          </span>
          <span class="meta-dot" aria-hidden="true"></span>
          <span class="meta-chip">
            <iconify-icon icon="lucide:scale" aria-hidden="true"></iconify-icon>
            Apache 2.0
          </span>
        </div>

        <div class="hero-actions">
          <a class="btn primary hero-download-btn" href={apkUrl} download>
            <iconify-icon icon="lucide:download" class="download-icon"></iconify-icon>
            <span>{$t('apk')}</span>
          </a>
          <button type="button" class:copied class="btn outline copy-switch-btn hero-copy-btn" onclick={copyDownloadLink}>
            <span class="copy-default"><iconify-icon icon="lucide:copy"></iconify-icon><span>{$t('copy')}</span></span>
            <span class="copy-success"><iconify-icon icon="lucide:check"></iconify-icon><span>{$t('copied')}</span></span>
          </button>
          <button
            type="button"
            class="hero-archive-link"
            onclick={() => historyDialogRef?.showModal()}
            disabled={historyReleases.length === 0}
          >
            <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>
            <span>{$t('archive')}{#if historyReleases.length > 0}<em class="tabular"> ({historyReleases.length})</em>{/if}</span>
          </button>
        </div>

        {#if loadFailed}
          <p class="hero-fallback-note" role="status">
            <iconify-icon icon="lucide:info" aria-hidden="true"></iconify-icon>
            <span>{statusText}</span>
          </p>
        {/if}
      </div>

      <div class="hero-quick-panel" role="search" aria-label={$t('siteQuick')}>
        <div class="quick-search-block">
          <form class="quick-search-form" action="/search/" method="get">
            <iconify-icon icon="lucide:search" class="quick-search-icon" aria-hidden="true"></iconify-icon>
            <input
              type="search"
              name="q"
              class="quick-search-input"
              placeholder={$t('siteQuickHint')}
              aria-label={$t('siteQuickLabel')}
              autocomplete="off"
            >
            <button type="submit" class="quick-search-submit">{$t('find')}</button>
          </form>
        </div>
      </div>
    </section>

    <nav class="eco-bento" aria-label={$t('tools')}>
      <a class="bento-card bento-featured" href="/search/">
        <div class="bento-head">
          <span class="bento-icon is-accent" aria-hidden="true"><iconify-icon icon="lucide:search"></iconify-icon></span>
          <div class="bento-titles">
            <span class="bento-title">{$t('assets')}</span>
            <span class="bento-sub">{$t('assetsIntro')}</span>
          </div>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </div>
        <div class="bento-strip" aria-hidden="true">
          <span class="bento-tag is-accent">{$t('voices')}</span>
          <span class="bento-tag">{$t('categories')}</span>
          <span class="bento-tag">{$t('art')}</span>
          <span class="bento-tag">{$t('zip')}</span>
        </div>
      </a>

      <a class="bento-card" href="/nav/">
        <div class="bento-head">
          <span class="bento-icon is-opal" aria-hidden="true"><iconify-icon icon="lucide:compass"></iconify-icon></span>
          <div class="bento-titles">
            <span class="bento-title">{$t('nav')}</span>
            <span class="bento-sub">{$t('navIntro')}</span>
          </div>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </div>
        <div class="bento-strip" aria-hidden="true">
          {#each bentoFactions as faction (faction.id)}
            <span class={`faction-pill is-${faction.id}`}>
              <i class="faction-dot"></i>
              <span>{$english ? faction.en : faction.name}</span>
            </span>
          {/each}
          <span class="bento-mini-stack">
            {#each bentoNavPortraits as id (id)}
              <img src={`/balance-avatars/${id}.webp`} alt="" width="22" height="22" loading="lazy" decoding="async">
            {/each}
          </span>
        </div>
      </a>

      <button class="bento-card bento-warm" type="button" onclick={openBalance}>
        <span class="bento-head">
          <span class="bento-icon is-warm" aria-hidden="true"><iconify-icon icon="lucide:chart-no-axes-combined"></iconify-icon></span>
          <span class="bento-titles">
            <span class="bento-title">{$t('balanceTitle')}</span>
            <span class="bento-sub">{$t('balanceIntro')}</span>
          </span>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </span>
        <span class="bento-strip" aria-hidden="true">
          <span class="faction-pill is-atk"><i class="faction-dot"></i><span>{$t('attack')}</span></span>
          <span class="faction-pill is-def"><i class="faction-dot"></i><span>{$t('defense')}</span></span>
          <span class="bento-tag">{$t('seasons')}</span>
        </span>
      </button>
      <button class="bento-card" type="button" onclick={() => weapons.open()}>
        <span class="bento-head">
          <span class="bento-icon is-accent" aria-hidden="true"><iconify-icon icon="lucide:table-2"></iconify-icon></span>
          <span class="bento-titles">
            <span class="bento-title">{$t('weapons')}</span>
            <span class="bento-sub">{$t('weaponIntro')}</span>
          </span>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </span>
        <span class="bento-strip" aria-hidden="true"><span class="bento-tag">DPS</span><span class="bento-tag">TTK</span><span class="bento-tag">{$t('csv')}</span></span>
      </button>
    </nav>

    <section class="release-ledger" id="changelog">
      <div class="ledger-meta">
        <div class="ledger-title-group">
          <h2 class="ledger-heading">{$t('updates')}</h2>
          <div class="ledger-version tabular" class:loading-pulse={isVersionLoading}>{versionLabel}</div>
        </div>
        <button
          class="btn outline ledger-history-btn"
          type="button"
          onclick={() => historyDialogRef?.showModal()}
          disabled={historyReleases.length === 0}
        >
          <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>
          <span>{historyReleases.length > 0 ? `${$english ? "Earlier releases" : "历史版本"} (${historyReleases.length})` : $t('siteEmpty')}</span>
        </button>
      </div>

      <div class="ledger-entries">
        <div class="timeline-container">
          {#if changelog}
            {#if $english && !changelogEn.length && cleanedChangelog.length}<small>Release notes in Chinese</small>{/if}
            {#each cleanedChangelog as item, index (index)}
              <div class="timeline-item">
                <div class="timeline-dot" class:is-first={index === 0}></div>
                <span class="timeline-index tabular" aria-hidden="true">{String(index + 1).padStart(2, '0')}</span>
                <div class="timeline-content">{item}</div>
              </div>
            {:else}
              <p>{releaseError ? $t('siteNotesFailed') : $t('siteNoNotes')}</p>
            {/each}
          {:else}
            <div class="skeleton-timeline">
              <div class="skeleton-line" style="width: 82%;"></div>
              <div class="skeleton-line" style="width: 66%;"></div>
              <div class="skeleton-line" style="width: 74%;"></div>
            </div>
          {/if}
        </div>
      </div>
    </section>

    <section class="community-grid" aria-label={$t('siteCommunity')}>
      <div class="col-left">
        <div class="panel-card qq-group-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:messages-square" aria-hidden="true"></iconify-icon>{$t('siteQq')}</h3>
            <span class="badge">{$t('siteFeedback')}</span>
          </div>
          <div class="card-body">
            <div class="qq-group-row">
              <img class="qq-group-avatar" src={qqGroupAvatar} alt="" loading="lazy" width="52" height="52">
              <div class="qq-group-meta">
                <strong class="qq-group-name">{qqGroupName}</strong>
                <span class="qq-group-id tabular">{$english ? 'ID' : '群号'} {qqGroupId}</span>
              </div>
              <button
                class:copied={qqGroupCopied}
                class="btn outline copy-switch-btn qq-group-copy"
                type="button"
                onclick={copyQqGroupId}
                aria-label={$t('siteCopyId')}
              >
                <span class="copy-default"><iconify-icon icon="lucide:copy"></iconify-icon><span>{$t('siteCopyId')}</span></span>
                <span class="copy-success"><iconify-icon icon="lucide:check"></iconify-icon><span>{$t('copied')}</span></span>
              </button>
            </div>
          </div>
        </div>

        <div class="panel-card tabbed-card">
          <div class="card-tabs" role="tablist" aria-label={$t('siteTips')}>
            <button
              type="button"
              role="tab"
              id="tab-notice"
              aria-selected={activeNoticeTab === 'notice'}
              aria-controls="panel-notice"
              class:active={activeNoticeTab === 'notice'}
              onclick={() => activeNoticeTab = 'notice'}
            >{$t('siteInstall')}</button>
            <button
              type="button"
              role="tab"
              id="tab-about"
              aria-selected={activeNoticeTab === 'about'}
              aria-controls="panel-about"
              class:active={activeNoticeTab === 'about'}
              onclick={() => activeNoticeTab = 'about'}
            >{$t('siteAbout')}</button>
          </div>
          <div class="card-body">
            {#if activeNoticeTab === 'notice'}
              <div class="notice-content text-muted" role="tabpanel" id="panel-notice" aria-labelledby="tab-notice">
                <p>{$t('siteInstallPermission')}</p>
                <p>{$t('siteInstallBrowser')}</p>
              </div>
            {:else}
              <div class="notice-content text-muted" role="tabpanel" id="panel-about" aria-labelledby="tab-about">
                <p>{$t('siteAboutIntro')}</p>
                <p>{$t('siteAboutTeam')}</p>
              </div>
            {/if}
          </div>
        </div>
      </div>

      <div class="col-right">
        <div class="panel-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:github" aria-hidden="true"></iconify-icon>{$t('siteOpenSource')}</h3>
            {#if githubStars > 0}
              <span class="badge star-badge tabular"><iconify-icon icon="lucide:star" aria-hidden="true"></iconify-icon>{githubStars.toLocaleString()}</span>
            {:else}
              <span class="badge">Apache 2.0</span>
            {/if}
          </div>
          <div class="card-body">
            <div class="notice-content text-muted">
              <p>{$t('siteCommunityIntro')}</p>
              <div class="community-actions">
                <a class="btn outline" href="https://github.com/znzsofficial/CalabiYauVoice_GUI" target="_blank" rel="noopener noreferrer">
                  <iconify-icon icon="lucide:code-2" aria-hidden="true"></iconify-icon>{$t('siteRepo')}
                </a>
                <a class="btn outline" href="https://github.com/znzsofficial/CalabiYauVoice_GUI/issues" target="_blank" rel="noopener noreferrer">
                  <iconify-icon icon="lucide:message-square-plus" aria-hidden="true"></iconify-icon>{$t('siteIssues')}
                </a>
              </div>
            </div>
          </div>
        </div>

        <div class="panel-card resource-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:link" aria-hidden="true"></iconify-icon>{$t('siteLinks')}</h3>
          </div>
          <div class="resource-list">
            <a class="resource-row" href="https://wiki.biligame.com/klbq/%E9%A6%96%E9%A1%B5" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:book-open"></iconify-icon></span>
              <span class="resource-text"><strong>{$t('siteWiki')}</strong><small>{$t('siteWikiDesc')}</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://klbq.idreamsky.com/?nav=home" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:globe"></iconify-icon></span>
              <span class="resource-text"><strong>{$t('siteOfficial')}</strong><small>{$t('siteNews')}</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://kc37ot2vpp.feishu.cn/docx/VWj6dYH37oGEOoxv0xYcU7mcnBh" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:image"></iconify-icon></span>
              <span class="resource-text"><strong>{$t('siteArt')}</strong><small>{$t('siteArtDesc')}</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://creatorcenter.idreamsky.com" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:palette"></iconify-icon></span>
              <span class="resource-text"><strong>{$t('siteCreators')}</strong><small>{$t('siteCreatorsDesc')}</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
          </div>
        </div>
      </div>
    </section>
  </main>

  <footer class="footer">
    <p>© 2026 CalabiYauVoice GUI Contributors. Released under the Apache License 2.0.</p>
    <p>{$t('siteDisclaimer')}</p>
  </footer>
</div>

<dialog
  class="history-dialog"
  bind:this={historyDialogRef}
  aria-labelledby="history-dialog-title"
  onclick={(event) => { if (event.target === historyDialogRef) historyDialogRef?.close(); }}
>
  <div class="history-dialog-inner">
    <div class="history-dialog-header">
      <h2 class="history-dialog-title" id="history-dialog-title">
        <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>{$t('siteHistory')}
      </h2>
      <button class="dialog-close-btn" type="button" aria-label={$t('siteCloseHistory')} onclick={() => historyDialogRef?.close()}>
        <iconify-icon icon="lucide:x"></iconify-icon>
      </button>
    </div>
    <div class="history-dialog-body">
      <div class="release-list">
        {#each historyReleases as release (release.versionName)}
          <div class="release-item">
            <div class="release-meta">
              <strong class="tabular">{release.versionName}</strong>
              <small class="tabular">
                <span>{release.publishedAt || $t('siteUndated')}</span>
                <span>{release.apkSize || $t('siteUnknown')}</span>
              </small>
            </div>
            <a class="btn outline release-download" href={release.apkUrl} download>
              <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>{$t('siteDownload')}
            </a>
          </div>
        {/each}
      </div>
    </div>
  </div>
</dialog>

<WeaponDialog bind:this={weapons} />
<BalanceDialog
  bind:dialogRef={balanceDialogRef}
  {settings} {characterMap} {positionMap} {settingsLoading} {settingsStale}
  {selectedModeCode} {selectedMapCode} {selectedSeasonCode} {selectedSeason2Code} {selectedRankCodes}
  {balanceResult} {compareData} {comparisonMalformed} {showAttackers} {sortField} {sortDesc}
  {balanceStatus} {balanceError}
  onSelectMode={(code) => handleSetBalanceSelect('mode', code)}
  onSelectSeason={(code) => handleSetBalanceSelect('season', code)}
  onSelectSeason2={(code) => handleSetBalanceSelect('season2', code)}
  onResetFilters={handleResetBalanceFilters}
  onClearRanks={() => { selectedRankCodes = []; loadBalanceData(); }}
  onSwapSeasons={handleSwapBalanceSeasons}
  onToggleMap={handleToggleMap}
  onToggleRank={handleToggleRank}
  onSetSort={handleSetSort}
  onToggleSide={(v) => showAttackers = v}
  onRetry={handleRetry}
  onRefresh={() => void loadBalanceSettings(true)}
/>

<style>
  :global(html:lang(en)) .hero-wordmark { font-size: clamp(2rem, 6vw, 4.5rem); text-wrap: balance; }
  :global(html:lang(en)) .hero-actions,
  :global(html:lang(en)) .header-content { flex-wrap: wrap; }
</style>
