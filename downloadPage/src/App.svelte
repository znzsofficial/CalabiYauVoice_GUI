<script lang="ts">
  import { onMount } from 'svelte';
  import { toError, formatFileSize as _formatFileSize } from './search/utils';
  import BalanceDialog from './BalanceDialog.svelte';
  import { createBalanceDataLoader, createBalanceSettingsLoader, reconcileBalanceFilters } from './balanceRequests';
  import { supportsBalanceScore } from './balanceSeasons';
  import type {
    BalanceOption, BalanceStatus, SortField, BalanceSettings, BalanceResult, CompareData
  } from './balanceView';

  const formatFileSize = (bytes: number) => _formatFileSize(bytes, '未知');

  type ReleaseInfo = { versionName?: string; version?: string; versionCode?: number; apkUrl?: string; apkSize?: number | string; publishedAt?: string; changelog?: string[] };
  type LatestInfo = ReleaseInfo & { changelog?: string[]; body?: string; releases?: ReleaseInfo[] };
  type HistoryRelease = { versionName: string; apkUrl: string; apkSize: string; publishedAt: string };

  const fallbackApk = '/downloads/CalabiYauVoice-latest.apk';
  const qqGroupId = '1037289201';
  const qqGroupName = 'Kanami开发计划';
  const qqGroupAvatar = `https://p.qlogo.cn/gh/${qqGroupId}/${qqGroupId}/100`;

  const rosterCharacters = [
    { id: 146, name: '星绘' },
    { id: 101, name: '米雪儿' },
    { id: 137, name: '香奈美' },
    { id: 132, name: '明' },
    { id: 130, name: '汐' },
    { id: 107, name: '玛德蕾娜' },
    { id: 108, name: '信' },
    { id: 109, name: '令' },
    { id: 110, name: '白墨' },
    { id: 124, name: '心夏' },
    { id: 128, name: '拉薇' },
    { id: 131, name: '伊薇特' },
    { id: 105, name: '奥黛丽' },
    { id: 115, name: '芙拉薇娅' },
    { id: 119, name: '艾卡' },
    { id: 125, name: '千代' },
    { id: 126, name: '诺诺' },
    { id: 205, name: '加拉蒂亚' },
    { id: 112, name: '绯莎' },
    { id: 120, name: '珐格兰丝' },
    { id: 121, name: '忧雾' },
    { id: 122, name: '玛拉' },
    { id: 123, name: '蕾欧娜' },
    { id: 133, name: '梅瑞狄斯' },
  ] as const;
  const ROSTER_PAGE_SIZE = 6;
  const ROSTER_PAGE_COUNT = rosterCharacters.length / ROSTER_PAGE_SIZE;

  const balanceStackPortraits = [107, 108, 122] as const;
  const bentoNavPortraits = [124, 128, 131, 125] as const;
  const bentoBalancePortraits = [101, 105, 130] as const;
  const bentoFactions = [
    { id: 'pus', name: '欧泊' },
    { id: 'scissors', name: '剪刀手' },
    { id: 'urbino', name: '乌尔比诺' },
    { id: 'crystal', name: '晶源体' },
  ] as const;
  const searchShortcuts = [
    { label: '语音台词', href: '/search/?mode=voiceSubtitle' },
    { label: '立绘原画', href: '/search/?mode=images' },
    { label: '分类下载', href: '/search/?mode=categoryDownload' },
    { label: '按文件名', href: '/search/?mode=exactFiles' },
  ] as const;
  const waveformBars = [7, 13, 19, 11, 22, 16, 8, 20, 14, 18, 10, 21, 13, 9, 17, 12, 6, 15] as const;

  let versionName = $state('正在读取...');
  let publishedAt = $state('-');
  let apkSize = $state('正在测量...');
  let apkUrl = $state(fallbackApk);
  let statusText = $state('如果版本信息加载失败，下载按钮仍会使用默认 APK 地址。');
  let loadFailed = $state(false);
  let changelog: string[] | null = $state(null);
  let historyReleases = $state([] as HistoryRelease[]);
  let copied = $state(false);
  let githubStars = $state(0);
  let qqGroupCopied = $state(false);
  let rosterPage = $state(0);
  let activeRosterChar = $state<string | null>(null);

  const visibleRoster = $derived(
    rosterCharacters.slice(rosterPage * ROSTER_PAGE_SIZE, (rosterPage + 1) * ROSTER_PAGE_SIZE)
  );
  const totalBuildCount = $derived(historyReleases.length + 1);
  const isVersionLoading = $derived(versionName === '正在读取...');
  const hasSemanticVersion = $derived(!isVersionLoading && versionName !== '最新版本' && versionName !== '未知版本');
  const versionLabel = $derived(hasSemanticVersion ? (/^v/i.test(versionName) ? versionName : `v${versionName}`) : versionName);
  const cleanedChangelog = $derived((changelog ?? []).filter(Boolean).slice(0, 8).map(item => String(item).replace(/^[-*•]\s*/, '')));
  const latestHighlight = $derived(cleanedChangelog[0] || '');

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
      apkSize = err.name === 'AbortError' ? '测量超时' : '未知';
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
        apkSize: formatFileSize(size) || '未知',
        publishedAt: item.publishedAt || '未标注',
      }];
    });
  }

  async function loadLatestInfo(): Promise<void> {
    try {
      const response = await fetchWithTimeout('/downloads/latest.json', { cache: 'no-store' }, 8000);
      const info = await response.json() as LatestInfo;
      const nextApkUrl = resolveUrl(info.apkUrl);
      const nextVersion = info.versionName || info.version || '未知版本';
      apkUrl = nextApkUrl;
      versionName = nextVersion;
      publishedAt = info.publishedAt || '未标注';
      loadFailed = false;
      statusText = '已获取最新版本信息。';
      changelog = Array.isArray(info.changelog) ? info.changelog : String(info.body || '暂无更新日志').split('\n');
      historyReleases = parseHistoryReleases(info, nextVersion);
      await measureApkSize(nextApkUrl, Number(info.apkSize));
    } catch (error) {
      const err = toError(error);
      versionName = '最新版本';
      publishedAt = err.name === 'AbortError' ? '加载超时' : '读取失败';
      apkSize = '未知';
      apkUrl = fallbackApk;
      historyReleases = [];
      loadFailed = true;
      statusText = err.name === 'AbortError' ? '读取 latest.json 超时，已切换到默认 APK 下载地址。' : '暂时无法读取 latest.json，已切换到默认 APK 下载地址。';
      changelog = ['无法读取在线更新日志，请稍后刷新页面重试。'];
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
      prompt('请手动复制链接：', url);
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

  function cycleRosterPage(): void {
    rosterPage = (rosterPage + 1) % ROSTER_PAGE_COUNT;
    activeRosterChar = null;
  }

  function handleStagePointerMove(event: PointerEvent): void {
    if (event.pointerType === 'touch') return;
    const stage = event.currentTarget as HTMLElement;
    const rect = stage.getBoundingClientRect();
    stage.style.setProperty('--mx', `${Math.round(event.clientX - rect.left)}px`);
    stage.style.setProperty('--my', `${Math.round(event.clientY - rect.top)}px`);
  }

  onMount(() => {
    loadLatestInfo();
    loadGithubStars();
  });
</script>

<svelte:head>
  <meta property="og:image" content="/icon.svg">
</svelte:head>

<div class="layout-wrapper">
  <div class="ambient-arc" aria-hidden="true"></div>

  <header class="header">
    <div class="header-content">
      <a class="header-brand" href="/">
        <span class="brand-mark" aria-hidden="true">
          <img src="/icon.svg" alt="" class="brand-logo">
        </span>
        <span class="header-brand-name">CalabiYauVoice</span>
      </a>

      <nav class="header-nav" aria-label="快捷入口">
        <a href="/search/">资源搜索</a>
        <a href="/nav/">Wiki 导航</a>
        <button type="button" onclick={openBalance}>平衡数据</button>
        <a href="#changelog">更新日志</a>
      </nav>

      <a class="header-github" href="https://github.com/znzsofficial/CalabiYauVoice_GUI" target="_blank" rel="noopener noreferrer" title="GitHub 仓库">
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

        <h1 class="hero-wordmark">卡丘 Wiki 助手</h1>
        <p class="hero-subtitle">
          面向《卡拉彼丘》玩家的开源客户端与在线资料台，整合 Wiki 词条速查、超弦体语音原画检索与官方赛季平衡数据。
        </p>

        <div class="hero-meta-line tabular">
          <span class="meta-chip">
            <iconify-icon icon="lucide:calendar" aria-hidden="true"></iconify-icon>
            {publishedAt} 发布
          </span>
          <span class="meta-dot" aria-hidden="true"></span>
          <span class="meta-chip">
            <iconify-icon icon="lucide:hard-drive" aria-hidden="true"></iconify-icon>
            {apkSize}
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
            <span>立即下载 APK</span>
          </a>
          <button type="button" class:copied class="btn outline copy-switch-btn hero-copy-btn" onclick={copyDownloadLink}>
            <span class="copy-default"><iconify-icon icon="lucide:copy"></iconify-icon><span>复制直链</span></span>
            <span class="copy-success"><iconify-icon icon="lucide:check"></iconify-icon><span>已复制</span></span>
          </button>
          <button
            type="button"
            class="hero-archive-link"
            onclick={() => historyDialogRef?.showModal()}
            disabled={historyReleases.length === 0}
          >
            <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>
            <span>历史归档{#if historyReleases.length > 0}<em class="tabular"> ({historyReleases.length})</em>{/if}</span>
          </button>
        </div>

        {#if loadFailed}
          <p class="hero-fallback-note" role="status">
            <iconify-icon icon="lucide:info" aria-hidden="true"></iconify-icon>
            <span>{statusText}</span>
          </p>
        {/if}
      </div>

      <aside class="hero-stage" aria-label="客户端生态实时预览" onpointermove={handleStagePointerMove}>
        <span class="stage-corner is-tl" aria-hidden="true"></span>
        <span class="stage-corner is-tr" aria-hidden="true"></span>
        <span class="stage-corner is-bl" aria-hidden="true"></span>
        <span class="stage-corner is-br" aria-hidden="true"></span>

        <div class="stage-topbar">
          <div class="stage-window-id">
            <span class="brand-mark brand-mark-xs" aria-hidden="true">
              <img src="/icon.svg" alt="" class="brand-logo">
            </span>
            <span class="stage-title">CalabiYauVoice</span>
            <span class="stage-ver tabular">{versionLabel}</span>
          </div>
          <span class="stage-telemetry-tag">
            <span class="status-dot" class:is-loading={isVersionLoading} class:is-warn={loadFailed} aria-hidden="true"></span>
            ONLINE
          </span>
        </div>

        <div class="stage-body">
          <div class="stage-module stage-roster">
            <div class="stage-module-head">
              <span class="stage-module-title" class:is-readout={activeRosterChar !== null}>
                {#if activeRosterChar}
                  {activeRosterChar} · 查看资料
                {:else}
                  超弦体速览 <span class="stage-roster-page tabular">{rosterPage + 1}/{ROSTER_PAGE_COUNT}</span>
                {/if}
              </span>
              <div class="stage-head-actions">
                <button
                  type="button"
                  class="stage-shuffle-btn"
                  onclick={cycleRosterPage}
                  aria-label="切换下一批超弦体角色"
                >
                  <iconify-icon icon="lucide:refresh-cw" aria-hidden="true"></iconify-icon>
                  <span>换一批</span>
                </button>
                <a class="stage-mini-link" href="/nav/">
                  <span>200+ 词条</span>
                  <iconify-icon icon="lucide:arrow-up-right" aria-hidden="true"></iconify-icon>
                </a>
              </div>
            </div>
            <div class="stage-avatars">
              {#each visibleRoster as char, idx (char.id)}
                <a
                  class="stage-avatar-tile"
                  style={`--tile-i: ${idx};`}
                  href={`/search/?q=${encodeURIComponent(char.name)}`}
                  title={`${char.name} · 查看资料`}
                  aria-label={`查看 ${char.name} 资料`}
                  onmouseenter={() => activeRosterChar = char.name}
                  onmouseleave={() => { if (activeRosterChar === char.name) activeRosterChar = null; }}
                  onfocus={() => activeRosterChar = char.name}
                  onblur={() => { if (activeRosterChar === char.name) activeRosterChar = null; }}
                >
                  <img src={`/balance-avatars/${char.id}.webp`} alt={char.name} width="56" height="56" decoding="async">
                </a>
              {/each}
            </div>
          </div>

          <div class="stage-module stage-search">
            <form class="stage-search-form" action="/search/" method="get">
              <iconify-icon icon="lucide:search" class="stage-search-icon" aria-hidden="true"></iconify-icon>
              <input
                type="search"
                name="q"
                class="stage-search-input"
                placeholder="搜索 Wiki 词条…"
                aria-label="搜索 Wiki 词条"
                autocomplete="off"
              >
              <button type="submit" class="stage-search-submit">搜索</button>
            </form>
            <div class="stage-search-tags" aria-label="快捷检索模式">
              {#each searchShortcuts as chip (chip.href)}
                <a href={chip.href}>{chip.label}</a>
              {/each}
            </div>
          </div>

          <button type="button" class="stage-module stage-balance-btn" onclick={openBalance}>
            <span class="stage-balance-main">
              <span class="stage-avatar-stack" aria-hidden="true">
                {#each balanceStackPortraits as id (id)}
                  <img src={`/balance-avatars/${id}.webp`} alt="" width="30" height="30" decoding="async">
                {/each}
              </span>
              <span class="stage-balance-copy">
                <strong>赛季平衡数据看板</strong>
                <span>攻防胜率 · 选取率 · K/D · 表现分</span>
              </span>
            </span>
            <span class="stage-balance-right" aria-hidden="true">
              <span class="stage-live-pill">LIVE</span>
              <span class="stage-bars">
                <i style="--bar-h: 48%; --bar-d: 0ms;"></i>
                <i style="--bar-h: 88%; --bar-d: 75ms;" class="is-accent"></i>
                <i style="--bar-h: 64%; --bar-d: 150ms;"></i>
                <i style="--bar-h: 96%; --bar-d: 225ms;" class="is-accent"></i>
                <i style="--bar-h: 56%; --bar-d: 300ms;"></i>
              </span>
              <iconify-icon icon="lucide:arrow-up-right" class="stage-balance-arrow"></iconify-icon>
            </span>
          </button>
        </div>

        <a class="stage-foot" href="#changelog">
          <span class="stage-foot-label">最新动态</span>
          <span class="stage-foot-text">{latestHighlight || '正在同步最新版本变更摘要…'}</span>
          <span class="stage-foot-size tabular">{apkSize}</span>
        </a>
      </aside>
    </section>

    <nav class="eco-bento" aria-label="站内在线工具">
      <a class="bento-card bento-featured" href="/search/">
        <div class="bento-head">
          <span class="bento-icon is-accent" aria-hidden="true"><iconify-icon icon="lucide:search"></iconify-icon></span>
          <div class="bento-titles">
            <span class="bento-title">Wiki 资源搜索</span>
            <span class="bento-sub">全站语音、图片、台词与文件的检索和批量打包下载</span>
          </div>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </div>
        <div class="bento-voice-preview" aria-hidden="true">
          <svg class="bento-waveform" viewBox="0 0 90 24" width="90" height="24" fill="none">
            {#each waveformBars as barH, idx (idx)}
              <rect
                class="wf-bar"
                class:is-accent={idx >= 4 && idx <= 11}
                x={idx * 5}
                y={(24 - barH) / 2}
                width="3"
                height={barH}
                rx="1.5"
                style={`--wf-d: ${idx * 35}ms;`}
              />
            {/each}
          </svg>
          <span class="bento-subtitle-snippet">
            <span class="snippet-speaker">星绘</span>
            <span class="snippet-line">「愿星光为你指引前行的方向。」</span>
          </span>
          <span class="snippet-fmt tabular">TXT</span>
        </div>
        <div class="bento-preview-strip" aria-hidden="true">
          <span class="bento-tag is-accent">语音台词</span>
          <span class="bento-tag">分类检索</span>
          <span class="bento-tag">立绘原画</span>
          <span class="bento-tag">ZIP 批量导出</span>
        </div>
      </a>

      <a class="bento-card" href="/nav/">
        <div class="bento-head">
          <span class="bento-icon" aria-hidden="true"><iconify-icon icon="lucide:compass"></iconify-icon></span>
          <div class="bento-titles">
            <span class="bento-title">Wiki 导航</span>
            <span class="bento-sub">200+ 词条分区速查目录，支持角色别名与常用条目直达</span>
          </div>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </div>
        <div class="bento-faction-strip" aria-hidden="true">
          {#each bentoFactions as faction (faction.id)}
            <span class={`faction-pill is-${faction.id}`}>
              <i class="faction-dot"></i>
              <span>{faction.name}</span>
            </span>
          {/each}
        </div>
        <div class="bento-meta-foot tabular" aria-hidden="true">
          <span class="bento-mini-stack">
            {#each bentoNavPortraits as id (id)}
              <img src={`/balance-avatars/${id}.webp`} alt="" width="22" height="22" decoding="async">
            {/each}
          </span>
          <span class="bento-foot-caption">200+ 词条 · 别名直达</span>
        </div>
      </a>

      <button class="bento-card" type="button" onclick={openBalance}>
        <span class="bento-head">
          <span class="bento-icon" aria-hidden="true"><iconify-icon icon="lucide:chart-no-axes-combined"></iconify-icon></span>
          <span class="bento-titles">
            <span class="bento-title">平衡数据看板</span>
            <span class="bento-sub">官方赛季胜率、选取率、K/D 与表现分对比</span>
          </span>
          <span class="bento-arrow" aria-hidden="true">→</span>
        </span>
        <span class="bento-balance-foot" aria-hidden="true">
          <span class="bento-mini-stack">
            {#each bentoBalancePortraits as id (id)}
              <img src={`/balance-avatars/${id}.webp`} alt="" width="22" height="22" decoding="async">
            {/each}
          </span>
          <span class="bento-split-meter">
            <span class="bento-split-labels tabular">
              <span class="is-atk">进攻方</span>
              <span class="is-def">防守方</span>
            </span>
            <span class="bento-split-bar">
              <i class="bento-split-atk"></i>
              <i class="bento-split-def"></i>
            </span>
          </span>
        </span>
      </button>
    </nav>

    <section class="release-ledger" id="changelog">
      <div class="ledger-meta">
        <div class="ledger-badges tabular">
          <span class="ledger-badge is-accent">BUILD · APK</span>
          <span class="ledger-badge">{totalBuildCount} 个构建</span>
        </div>
        <h2 class="ledger-heading">更新日志</h2>
        <div class="ledger-version tabular" class:loading-pulse={isVersionLoading}>{versionLabel}</div>
        <div class="ledger-facts tabular">
          <span>{publishedAt} 发布</span>
          <span class="meta-dot" aria-hidden="true"></span>
          <span>{apkSize}</span>
        </div>
        <button
          class="btn outline ledger-history-btn"
          type="button"
          onclick={() => historyDialogRef?.showModal()}
          disabled={historyReleases.length === 0}
        >
          <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>
          <span>{historyReleases.length > 0 ? `查看 ${historyReleases.length} 个历史版本` : '暂无历史版本'}</span>
        </button>
      </div>

      <div class="ledger-entries">
        <div class="timeline-container">
          {#if changelog}
            {#each cleanedChangelog as item, index (index)}
              <div class="timeline-item">
                <div class="timeline-dot" class:is-first={index === 0}></div>
                <span class="timeline-index tabular" aria-hidden="true">{String(index + 1).padStart(2, '0')}</span>
                <div class="timeline-content">{item}</div>
              </div>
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

    <section class="community-grid" aria-label="交流与开源">
      <div class="col-left">
        <div class="panel-card qq-group-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:messages-square" aria-hidden="true"></iconify-icon>QQ 交流群</h3>
            <span class="badge">反馈交流</span>
          </div>
          <div class="card-body">
            <div class="qq-group-row">
              <img class="qq-group-avatar" src={qqGroupAvatar} alt={`${qqGroupName} 头像`} loading="lazy" width="52" height="52">
              <div class="qq-group-meta">
                <strong class="qq-group-name">{qqGroupName}</strong>
                <span class="qq-group-id tabular">群号 {qqGroupId}</span>
              </div>
              <button
                class:copied={qqGroupCopied}
                class="btn outline copy-switch-btn qq-group-copy"
                type="button"
                onclick={copyQqGroupId}
                aria-label="复制群号"
              >
                <span class="copy-default"><iconify-icon icon="lucide:copy"></iconify-icon><span>复制群号</span></span>
                <span class="copy-success"><iconify-icon icon="lucide:check"></iconify-icon><span>已复制</span></span>
              </button>
            </div>
          </div>
        </div>

        <div class="panel-card tabbed-card">
          <div class="card-tabs" role="tablist" aria-label="使用提示与项目信息">
            <button
              type="button"
              role="tab"
              id="tab-notice"
              aria-selected={activeNoticeTab === 'notice'}
              aria-controls="panel-notice"
              class:active={activeNoticeTab === 'notice'}
              onclick={() => activeNoticeTab = 'notice'}
            >安装提示</button>
            <button
              type="button"
              role="tab"
              id="tab-about"
              aria-selected={activeNoticeTab === 'about'}
              aria-controls="panel-about"
              class:active={activeNoticeTab === 'about'}
              onclick={() => activeNoticeTab = 'about'}
            >关于项目</button>
          </div>
          <div class="card-body">
            {#if activeNoticeTab === 'notice'}
              <div class="notice-content text-muted" role="tabpanel" id="panel-notice" aria-labelledby="tab-notice">
                <p>从浏览器安装 APK 时，Android 可能显示「安装未知应用」的权限提示。</p>
                <p>如果下载未开始，也可在系统浏览器打开 APK 下载链接。</p>
              </div>
            {:else}
              <div class="notice-content text-muted" role="tabpanel" id="panel-about" aria-labelledby="tab-about">
                <p>卡丘 Wiki 助手 (CalabiYauVoice) 是面向《卡拉彼丘》玩家的社区工具客户端，整合了 Wiki 浏览、角色资料、高清语音与美术资源检索等常用功能。</p>
                <p>项目由玩家社区自发维护，基于 Compose Multiplatform 构建。我们始终坚持开源与非营利原则。</p>
              </div>
            {/if}
          </div>
        </div>
      </div>

      <div class="col-right">
        <div class="panel-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:github" aria-hidden="true"></iconify-icon>开源社区</h3>
            {#if githubStars > 0}
              <span class="badge star-badge tabular"><iconify-icon icon="lucide:star" aria-hidden="true"></iconify-icon>{githubStars.toLocaleString()}</span>
            {:else}
              <span class="badge">Apache 2.0</span>
            {/if}
          </div>
          <div class="card-body">
            <div class="notice-content text-muted">
              <p>项目完全开放源代码，所有代码和资源透明可查。我们坚持自由软件精神，致力于建设一个互助、友好的玩家社区环境。</p>
              <div class="community-actions">
                <a class="btn outline" href="https://github.com/znzsofficial/CalabiYauVoice_GUI" target="_blank" rel="noopener noreferrer">
                  <iconify-icon icon="lucide:code-2" aria-hidden="true"></iconify-icon>GitHub 仓库
                </a>
                <a class="btn outline" href="https://github.com/znzsofficial/CalabiYauVoice_GUI/issues" target="_blank" rel="noopener noreferrer">
                  <iconify-icon icon="lucide:message-square-plus" aria-hidden="true"></iconify-icon>反馈问题
                </a>
              </div>
            </div>
          </div>
        </div>

        <div class="panel-card resource-card">
          <div class="card-header">
            <h3 class="card-title"><iconify-icon icon="lucide:link" aria-hidden="true"></iconify-icon>相关资源</h3>
          </div>
          <div class="resource-list">
            <a class="resource-row" href="https://wiki.biligame.com/klbq/%E9%A6%96%E9%A1%B5" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:book-open"></iconify-icon></span>
              <span class="resource-text"><strong>Wiki 首页</strong><small>角色、武器、活动资料</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://klbq.idreamsky.com/?nav=home" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:globe"></iconify-icon></span>
              <span class="resource-text"><strong>游戏官网</strong><small>官方最新公告与信息</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://kc37ot2vpp.feishu.cn/docx/VWj6dYH37oGEOoxv0xYcU7mcnBh" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:image"></iconify-icon></span>
              <span class="resource-text"><strong>高清素材库</strong><small>官方美术素材资源</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
            <a class="resource-row" href="https://creatorcenter.idreamsky.com" target="_blank" rel="noopener noreferrer">
              <span class="resource-icon" aria-hidden="true"><iconify-icon icon="lucide:palette"></iconify-icon></span>
              <span class="resource-text"><strong>创作者中心</strong><small>官方创作者服务平台，获取创作资源与支持</small></span>
              <iconify-icon icon="lucide:external-link" class="resource-ext" aria-hidden="true"></iconify-icon>
            </a>
          </div>
        </div>
      </div>
    </section>
  </main>

  <footer class="footer">
    <p>© 2026 CalabiYauVoice GUI Contributors. Released under the Apache License 2.0.</p>
    <p>本项目为玩家社区工具，非《卡拉彼丘》官方应用；游戏名称、商标与素材版权归其各自权利方所有。</p>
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
        <iconify-icon icon="lucide:archive" aria-hidden="true"></iconify-icon>历史版本归档
      </h2>
      <button class="dialog-close-btn" type="button" aria-label="关闭历史版本" onclick={() => historyDialogRef?.close()}>
        <iconify-icon icon="lucide:x"></iconify-icon>
      </button>
    </div>
    <div class="history-dialog-body">
      <div class="release-list">
        {#each historyReleases as release (release.versionName)}
          <div class="release-item">
            <div class="release-meta">
              <strong class="tabular">{release.versionName}</strong>
              <small class="tabular">{release.publishedAt} · {release.apkSize}</small>
            </div>
            <a class="btn outline release-download" href={release.apkUrl} download>
              <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>下载
            </a>
          </div>
        {/each}
      </div>
    </div>
  </div>
</dialog>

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
