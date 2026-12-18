<script lang="ts">
  import { english } from '../../i18n/locale';
  import { t, gameName } from '../../i18n/locale';
  import { onDestroy, onMount } from 'svelte';
  import type { CategoryPage } from '../searchApi';
  import NoticeCard from '../NoticeCard.svelte';
  import { buildVoiceSearchIndexMap } from '../voice/voiceIndexBuilder';
  import { loadVoiceIndexCache, saveVoiceIndexCache } from '../voice/voiceIndexStore';
  import {
    findVoiceIndexMatch, VOICE_INDEX_TTL_MS, type VoiceIndexFailure, type VoiceIndexHit, type VoiceIndexSections,
  } from '../voice/voiceIndexTypes';
  import { readVoiceCatalog, refreshVoiceCatalog } from '../voice/voiceData';
  import { resolveSearchAlias, searchLocalAliases } from '../../nav/searchAliases';
  import { lazyDialog } from '../lazyDialog';
  import { toError } from '../utils';

  type VoiceCharacterDialogComponent = typeof import('../voice/VoiceCharacterDialog.svelte').default;
  type VoiceSearchResult = VoiceIndexHit & { character: CategoryPage };

  let { query = '' }: { query?: string } = $props();

  const initialCatalog = readVoiceCatalog();
  let voiceCharacters = $state(initialCatalog.characters);
  let voiceIndexReady = $state(false);
  let voiceIndexLoading = $state(false);
  let voiceIndexError = $state('');
  let voiceIndexFromCache = $state(false);
  let voiceIndexBuiltAt = $state(0);
  let voiceIndexDone = $state(0);
  let voiceIndexTotal = $state(0);
  let voiceSearchIndex = $state(new Map<string, VoiceIndexSections>());
  let voiceStaleTitles = $state(new Set<string>());
  let voiceIndexFailures = $state([]) as VoiceIndexFailure[];
  let voiceFailedListOpen = $state(false);
  let voiceSearchQuery = $state('');
  let voiceDialogOpen = $state(false);
  let voiceDialogCharacter = $state(null) as CategoryPage | null;
  let voiceDialogHit = $state<VoiceIndexHit | undefined>(undefined);
  let voiceDialogRequest = $state(0);
  let VoiceCharacterDialogComp = $state<VoiceCharacterDialogComponent | null>(null);
  const loadVoiceCharacterDialog = lazyDialog(() => import('../voice/VoiceCharacterDialog.svelte'));
  let voiceDialogLoadFailed = $state(false);
  let indexAbortController: AbortController | null = null;
  let catalogRefresh: AbortController | undefined;
  let catalogRefreshTimer: ReturnType<typeof setTimeout> | undefined;
  let catalogUpdatedAt = initialCatalog.updatedAt;
  let disposed = false;
  /** 首次构建是否已启动：用于区分「还没轮到」与「已取消/失败」 */
  let voiceIndexAttempted = $state(false);
  const VOICE_HIT_LIMIT = 30;

  let voiceIndexFailed = $derived(voiceIndexFailures.length);
  let voiceFailedTitles = $derived(new Set(voiceIndexFailures.map(item => item.title)));
  let voiceIndexNoVoice = $derived.by(() => {
    let count = 0;
    for (const sections of voiceSearchIndex.values()) {
      if (sections.length === 0) count += 1;
    }
    return count;
  });
  let voiceIndexPending = $derived.by(() => {
    if (voiceCharacters.length === 0) return 0;
    let count = 0;
    for (const c of voiceCharacters) {
      if ((!voiceSearchIndex.has(c.title) || voiceStaleTitles.has(c.title)) && !voiceFailedTitles.has(c.title)) count += 1;
    }
    return count;
  });
  let voiceIndexBuiltLabel = $derived(formatBuiltAt(voiceIndexBuiltAt));

  let voiceDebounceTimer: ReturnType<typeof setTimeout>;
  $effect(() => {
    const q = query.trim();
    clearTimeout(voiceDebounceTimer);
    if (!q) {
      voiceSearchQuery = '';
      return;
    }
    voiceDebounceTimer = setTimeout(() => { voiceSearchQuery = q; }, 150);
    return () => clearTimeout(voiceDebounceTimer);
  });

  function matchCharactersWithAliases(
    characters: CategoryPage[],
    rawQuery: string,
  ): { matched: Set<CategoryPage>; aliasHints: Map<string, string> } {
    const q = rawQuery.trim().toLowerCase();
    const matched = new Set<CategoryPage>();
    const aliasHints = new Map<string, string>();
    if (!q) return { matched, aliasHints };

    for (const c of characters) {
      if (c.title.toLowerCase().includes(q)) matched.add(c);
    }

    const targetToAlias = new Map<string, string>();
    const resolved = resolveSearchAlias(rawQuery);
    if (resolved) {
      for (const target of [resolved.primary, ...resolved.alternates]) {
        const key = target.toLowerCase();
        if (!targetToAlias.has(key)) targetToAlias.set(key, resolved.from);
      }
    }
    for (const hit of searchLocalAliases(rawQuery, 12)) {
      const key = hit.canonical.toLowerCase();
      if (!targetToAlias.has(key)) targetToAlias.set(key, hit.matchedAlias);
    }

    if (targetToAlias.size > 0) {
      for (const c of characters) {
        if (matched.has(c)) continue;
        const lowerTitle = c.title.toLowerCase();
        const baseTitle = lowerTitle.split('·')[0];
        const alias = targetToAlias.get(lowerTitle) ?? targetToAlias.get(baseTitle);
        if (alias) {
          matched.add(c);
          aliasHints.set(c.title, alias);
        }
      }
    }

    return { matched, aliasHints };
  }

  let voiceFilterResult = $derived.by((): {
    characters: CategoryPage[];
    aliasHints: Map<string, string>;
    hits: VoiceSearchResult[] | null;
    hitTotal: number;
  } => {
    const q = voiceSearchQuery.toLowerCase();
    if (!q) return { characters: voiceCharacters, aliasHints: new Map(), hits: null, hitTotal: 0 };

    const { matched: matchedChars, aliasHints } = matchCharactersWithAliases(voiceCharacters, voiceSearchQuery);
    if (!voiceIndexReady && voiceSearchIndex.size === 0) {
      return { characters: [...matchedChars], aliasHints, hits: null, hitTotal: 0 };
    }

    const hits: VoiceSearchResult[] = [];
    for (const c of voiceCharacters) {
      const sections = voiceSearchIndex.get(c.title);
      if (!sections) continue;
      for (let si = 0; si < sections.length; si++) {
        const sec = sections[si];
        if (sec.title.toLowerCase().includes(q)) matchedChars.add(c);
        for (let li = 0; li < sec.lines.length; li++) {
          const line = sec.lines[li];
          const matchField = findVoiceIndexMatch(line, q);
          if (matchField) {
            matchedChars.add(c);
            hits.push({ character: c, sectionIndex: si, sectionTitle: sec.title, lineIndex: li, line, matchField, query: voiceSearchQuery });
          }
        }
      }
    }
    return { characters: [...matchedChars], aliasHints, hits: hits.slice(0, VOICE_HIT_LIMIT), hitTotal: hits.length };
  });

  onMount(() => {
    void restoreVoiceIndex();
    scheduleCatalogRefresh();
  });

  onDestroy(() => {
    disposed = true;
    pauseCatalogRefresh();
    indexAbortController?.abort();
    indexAbortController = null;
  });

  function formatBuiltAt(ts: number): string {
    if (!ts) return '';
    try {
      return new Date(ts).toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' });
    } catch {
      return '';
    }
  }

  function publishIndex(
    idx: Map<string, VoiceIndexSections>,
    failures: VoiceIndexFailure[],
    staleTitles = new Set<string>(),
  ): void {
    voiceSearchIndex = new Map(idx);
    voiceIndexFailures = failures.map(item => ({ ...item }));
    voiceStaleTitles = staleTitles;
  }

  async function persistIndex(idx: Map<string, VoiceIndexSections>, failures: VoiceIndexFailure[], controller: AbortController): Promise<void> {
    const builtAt = Date.now();
    voiceIndexBuiltAt = builtAt;
    await saveVoiceIndexCache({
      characterTitles: voiceCharacters.map(c => c.title),
      index: idx,
      failed: failures,
      builtAt,
    }, () => indexAbortController === controller && !controller.signal.aborted);
  }

  function missingTitles(chars: CategoryPage[], idx: Map<string, VoiceIndexSections>, failures: VoiceIndexFailure[]): string[] {
    const failed = new Set(failures.map(item => item.title));
    return chars.filter(c => (!idx.has(c.title) || voiceStaleTitles.has(c.title)) && !failed.has(c.title)).map(c => c.title);
  }

  function applyCachedIndex(chars: CategoryPage[], record: NonNullable<Awaited<ReturnType<typeof loadVoiceIndexCache>>>): boolean {
    const titleSet = new Set(chars.map(c => c.title));
    const cachedTitles = new Set(record.characterTitles);
    let overlap = 0;
    for (const title of cachedTitles) if (titleSet.has(title)) overlap += 1;
    if (overlap === 0 || overlap < Math.min(cachedTitles.size, titleSet.size) * 0.5) return false;

    const idx = new Map(record.index.filter(([title]) => titleSet.has(title)));
    const failures = record.failed
      .filter(item => titleSet.has(item.title))
      .map(item => ({ ...item }));
    publishIndex(idx, failures);
    voiceIndexBuiltAt = record.builtAt;
    voiceIndexFromCache = true;
    voiceIndexReady = true;
    return true;
  }

  async function restoreVoiceIndex(): Promise<void> {
    const cached = await loadVoiceIndexCache();
    if (!disposed && cached && !voiceIndexAttempted) applyCachedIndex(voiceCharacters, cached);
  }

  function pauseCatalogRefresh(): void {
    clearTimeout(catalogRefreshTimer);
    catalogRefreshTimer = undefined;
    catalogRefresh?.abort();
    catalogRefresh = undefined;
  }

  function scheduleCatalogRefresh(): void {
    if (disposed || catalogRefresh || catalogRefreshTimer !== undefined || voiceDialogOpen || voiceIndexLoading ||
      Date.now() - catalogUpdatedAt < VOICE_INDEX_TTL_MS) return;
    catalogRefreshTimer = setTimeout(async () => {
      catalogRefreshTimer = undefined;
      const controller = new AbortController();
      catalogRefresh = controller;
      try {
        const next = await refreshVoiceCatalog(controller.signal);
        if (controller.signal.aborted) return;
        catalogUpdatedAt = next.updatedAt;
        voiceCharacters = next.characters;
      } catch {
        // Keep the shipped or last successful catalog when Wiki cannot refresh it.
      } finally {
        if (catalogRefresh === controller) catalogRefresh = undefined;
      }
    }, 30_000);
  }

  async function runIndexBuild(
    chars: CategoryPage[],
    options: {
      keepExisting?: boolean;
      revalidateAll?: boolean;
      fresh?: boolean;
      onlyTitles?: string[];
    },
  ): Promise<void> {
    if (disposed) return;
    pauseCatalogRefresh();
    // Supersede any in-flight build instead of rejecting while loading.
    indexAbortController?.abort();
    const controller = new AbortController();
    indexAbortController = controller;
    voiceIndexLoading = true;
    voiceIndexAttempted = true;
    voiceIndexError = '';
    voiceIndexDone = 0;
    voiceIndexTotal = 0;
    try {
      const result = await buildVoiceSearchIndexMap(chars, {
        baseIndex: options.keepExisting ? voiceSearchIndex : undefined,
        baseStaleTitles: options.keepExisting ? voiceStaleTitles : undefined,
        baseFailures: options.keepExisting ? voiceIndexFailures : undefined,
        onlyTitles: options.onlyTitles,
        revalidateAll: options.revalidateAll,
        fresh: options.fresh,
        readEdgeCache: true,
        signal: controller.signal,
        onProgress: progress => {
          if (controller.signal.aborted || indexAbortController !== controller) return;
          voiceIndexDone = progress.done;
          voiceIndexTotal = progress.total;
          publishIndex(progress.index, progress.failures, progress.staleTitles);
        },
      });
      if (controller.signal.aborted || indexAbortController !== controller) return;
      // The builder's last progress event already published this exact result.
      if (result.failures.length > 0 && result.failures.length <= 8) voiceFailedListOpen = true;
      voiceIndexReady = result.index.size > 0;
      voiceIndexError = result.stopped ?? (!voiceIndexReady ? result.failures[0]?.error ?? '' : '');
      if (result.updated > 0) {
        const confirmed = new Map([...result.index].filter(([title]) => !result.staleTitles.has(title)));
        voiceIndexFromCache = false;
        await persistIndex(confirmed, result.failures, controller);
      }
    } catch (err) {
      if (controller.signal.aborted || indexAbortController !== controller) return;
      const error = toError(err);
      voiceIndexError = error.name === 'AbortError' ? '建立索引超时' : error.message || '建立索引失败';
    } finally {
      // Only the active controller may clear loading (avoids racing a newer build).
      if (indexAbortController === controller) {
        indexAbortController = null;
        voiceIndexLoading = false;
        if (!voiceIndexError) scheduleCatalogRefresh();
      }
    }
  }

  function cancelIndexBuild(): void {
    const controller = indexAbortController;
    indexAbortController = null;
    controller?.abort();
    voiceIndexLoading = false;
    scheduleCatalogRefresh();
  }

  function retryFailedVoiceIndex(): void {
    if (voiceCharacters.length === 0 || voiceIndexFailures.length === 0) return;
    runIndexBuild(voiceCharacters, {
      keepExisting: true,
      onlyTitles: voiceIndexFailures.map(item => item.title),
      fresh: true,
    });
  }

  function retryOneFailedVoiceIndex(title: string): void {
    if (voiceCharacters.length === 0) return;
    if (!voiceFailedTitles.has(title)) return;
    runIndexBuild(voiceCharacters, { keepExisting: true, onlyTitles: [title], fresh: true });
  }

  function indexMissingCharacters(): void {
    if (voiceCharacters.length === 0 || voiceIndexPending === 0) return;
    const titles = missingTitles(voiceCharacters, voiceSearchIndex, voiceIndexFailures);
    if (titles.length === 0) return;
    runIndexBuild(voiceCharacters, { keepExisting: true, onlyTitles: titles, fresh: !!voiceIndexError });
  }

  /** 索引未完成时的续跑入口：优先补缺失，其次重试失败项 */
  function resumeIndexBuild(): void {
    if (voiceCharacters.length === 0) return;
    if (voiceIndexPending > 0) {
      indexMissingCharacters();
      return;
    }
    retryFailedVoiceIndex();
  }

  function rebuildVoiceIndex(): void {
    if (voiceCharacters.length === 0) return;
    runIndexBuild(voiceCharacters, { keepExisting: true, revalidateAll: true });
  }

  export async function prepareVoiceDialog(): Promise<void> {
    VoiceCharacterDialogComp ??= await loadVoiceCharacterDialog();
  }

  function openVoiceDialog(character: CategoryPage, hit?: VoiceIndexHit): void {
    voiceDialogLoadFailed = false;
    pauseCatalogRefresh();
    voiceDialogCharacter = character;
    voiceDialogHit = hit;
    const request = ++voiceDialogRequest;
    voiceDialogOpen = true;
    if (!VoiceCharacterDialogComp) {
      void prepareVoiceDialog().catch(() => {
        if (disposed || request !== voiceDialogRequest) return;
        closeVoiceDialog(request);
        voiceDialogLoadFailed = true;
      });
    }
  }

  function closeVoiceDialog(request: number): void {
    if (request !== voiceDialogRequest) return;
    voiceDialogOpen = false;
    scheduleCatalogRefresh();
  }

  function characterIndexState(title: string): 'failed' | 'no-voice' | 'ready' | 'pending' {
    if (voiceFailedTitles.has(title)) return 'failed';
    if (voiceStaleTitles.has(title)) return 'pending';
    const sections = voiceSearchIndex.get(title);
    if (sections === undefined) return 'pending';
    if (sections.length === 0) return 'no-voice';
    return 'ready';
  }
</script>

<div class="voice-char-section" data-search-tour="character-list-region">
  {#if voiceDialogLoadFailed}<p class="dialog-load-error" role="alert">{$t('assetCouldNotOpenAgentDetailsRefresh')}</p>{/if}
  {#if voiceCharacters.length > 0}
    <div class="voice-workbench">
      <section class="voice-character-pane">
        <div class="voice-pane-header">
          <strong data-search-tour="character-list">{$t('assetAgentList')}</strong>
          <span>{voiceFilterResult.characters.length} / {voiceCharacters.length}</span>
        </div>
        {#if voiceFilterResult.characters.length > 0}
          <div class="voice-char-grid">
            {#each voiceFilterResult.characters as character (character.pageid)}
              {@const state = characterIndexState(character.title)}
              {@const aliasHint = voiceFilterResult.aliasHints.get(character.title)}
              <button aria-label={`${$gameName(character.title)} ${$t('assetVoiceAndSubtitles')}`} data-search-tour={state === 'no-voice' ? undefined : 'character'} class:is-failed={state === 'failed'} class:is-no-voice={state === 'no-voice'} class:is-pending={state === 'pending' && voiceIndexAttempted} class="voice-char-item" onclick={() => openVoiceDialog(character)}>
                <div class="voice-char-avatar">
                  {#if character.thumbnail}
                    <img src={character.thumbnail} alt="" loading="lazy" decoding="async" width="48" height="48">
                  {:else}
                    <span class="hero-avatar-fallback">{character.title.charAt(0)}</span>
                  {/if}
                  {#if state === 'failed'}
                    <span class="voice-char-badge failed" title={$t('assetIndexFailed')}>!</span>
                  {:else if state === 'no-voice'}
                    <span class="voice-char-badge muted" title={$t('assetNoVoiceLines')}>–</span>
                  {:else if state === 'pending' && voiceIndexAttempted}
                    <span class="voice-char-badge pending" title={$t('assetIndexingBadge')}>…</span>
                  {/if}
                </div>
                <span class="voice-char-name">{$gameName(character.title)}</span>
                {#if aliasHint}
                  <span class="voice-char-alias" title={$english ? `Matched alias: ${aliasHint}` : `别名匹配：${aliasHint}`}>{$english ? 'Alias: ' : '别名：'}{aliasHint}</span>
                {/if}
              </button>
            {/each}
          </div>
        {:else if voiceSearchQuery && !voiceIndexReady && !voiceIndexLoading}
          <div class="voice-pane-empty voice-pane-empty-bridge">
            <div class="voice-pane-empty-copy">
              <iconify-icon icon="lucide:text-search" aria-hidden="true"></iconify-icon>
              <div>
                <strong>{$t('assetNoAgentFoundSearchVoiceLines')}</strong>
                <p>{$english ? `Search Chinese, Japanese and English voice lines for “${voiceSearchQuery}”.` : `启用台词搜索后，可直接在全角色中、日、英语音台词里查找「${voiceSearchQuery}」。`}</p>
              </div>
            </div>
            <button class="btn primary search-action" type="button" onclick={resumeIndexBuild}>
              <iconify-icon icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
              <span>{$t('assetEnableVoiceSearch')}</span>
            </button>
          </div>
        {:else}
          <div class="voice-pane-empty">
            <iconify-icon icon="lucide:users-round"></iconify-icon>
            <span>{$t('assetNoMatchingAgents')}</span>
          </div>
        {/if}
      </section>

      <aside class={`voice-hit-pane ${voiceSearchQuery === query.trim() && (voiceFilterResult.hits?.length || 0) > 0 ? 'has-query' : ''}`}>
        <div class="voice-pane-header">
          <strong>{$t('assetSearchVoiceLines')}</strong>
          {#if voiceSearchQuery && voiceSearchQuery === query.trim() && voiceFilterResult.hits}
            <span>
              {voiceFilterResult.hitTotal > VOICE_HIT_LIMIT
                ? `前 ${voiceFilterResult.hits.length} / ${voiceFilterResult.hitTotal}`
                : voiceFilterResult.hits.length}
            </span>
          {/if}
        </div>
        {#if voiceSearchQuery === query.trim() && voiceFilterResult.hits && voiceFilterResult.hits.length > 0}
          <div class="voice-search-hits">
            {#each voiceFilterResult.hits as hit (hit.character.pageid + '-' + hit.sectionIndex + '-' + hit.lineIndex)}
              <button class="voice-hit-item" onclick={() => openVoiceDialog(hit.character, hit)}>
                <div class="voice-hit-avatar">
                  {#if hit.character.thumbnail}
                    <img src={hit.character.thumbnail} alt="" loading="lazy" decoding="async" width="34" height="34">
                  {:else}
                    <span class="hero-avatar-fallback">{hit.character.title.charAt(0)}</span>
                  {/if}
                </div>
                <div class="voice-hit-body">
                  <span class="voice-hit-name">{$gameName(hit.character.title)}</span>
                  {#if hit.sectionTitle}
                    <span class="voice-hit-section">{hit.sectionTitle}</span>
                  {/if}
                  <span class="voice-hit-text">{hit.line[hit.matchField]}</span>
                </div>
                <iconify-icon icon="lucide:chevron-right" class="voice-hit-arrow"></iconify-icon>
              </button>
            {/each}
          </div>
          {#if voiceFilterResult.hitTotal > VOICE_HIT_LIMIT}
            <NoticeCard icon="lucide:list-filter" tone="muted" title={`显示前 ${VOICE_HIT_LIMIT} 条`} desc={`共 ${voiceFilterResult.hitTotal} 条匹配台词`} />
          {/if}
        {:else if voiceSearchQuery && voiceSearchQuery === query.trim() && voiceIndexReady}
          <div class="voice-pane-empty">
            <iconify-icon icon="lucide:search-x"></iconify-icon>
            <span>{voiceIndexPending || voiceIndexFailed || voiceIndexError ? $t('assetNoMatchesInIndexedLines') : $t('assetNoMatchingLines')}</span>
          </div>
        {/if}

        {#if voiceIndexLoading}
          <NoticeCard tone="loading" title={voiceIndexFromCache || voiceIndexReady ? $t('assetUpdatingIndex') : $t('assetIndexingVoiceLines')} desc={`已同步 ${voiceIndexDone}/${voiceIndexTotal || '…'} 个角色数据`}>
            {#snippet iconSnippet()}<span class="suggest-spinner"></span>{/snippet}
            {#snippet actions()}
              <button class="btn outline" type="button" onclick={cancelIndexBuild}>{$t('assetCancel')}</button>
            {/snippet}
          </NoticeCard>
        {:else if voiceIndexReady}
          <div class="notice-card tone-success" role="status">
            <div class="notice-card-head">
              <span class="notice-card-icon success" aria-hidden="true">
                <iconify-icon icon={voiceIndexFromCache ? 'lucide:database' : 'lucide:check-circle-2'}></iconify-icon>
              </span>
              <span class="notice-card-copy">
                <strong class="notice-card-title">{voiceIndexPending || voiceIndexFailed || voiceIndexError ? $t('assetPartialVoiceIndex') : voiceIndexFromCache ? $t('assetLocalIndexLoaded') : $t('assetVoiceIndexReady')}</strong>
                <small class="notice-card-desc metadata-row">
                  <span>{$english ? `Indexed agents: ${voiceSearchIndex.size}` : `已索引 ${voiceSearchIndex.size} 个角色`}</span>
                  {#if voiceIndexBuiltLabel}<span>{voiceIndexBuiltLabel}</span>{/if}
                  {#if voiceIndexPending > 0}<span>{$english ? 'Pending' : '未索引'} {voiceIndexPending}</span>{/if}
                </small>
              </span>
              <button
                class="btn outline notice-refresh-btn"
                type="button"
                onclick={rebuildVoiceIndex}
                aria-label={$t('assetRebuildVoiceIndex')}
                title={$t('assetRefreshAllVoiceLines')}
              >
                <iconify-icon icon="lucide:refresh-cw" aria-hidden="true"></iconify-icon>
                <span>{$t('assetRefresh')}</span>
              </button>
            </div>
            {#if voiceIndexPending > 0}
              <div class="notice-card-actions">
                <button class="btn outline" type="button" onclick={indexMissingCharacters}>
                  <iconify-icon icon="lucide:list-plus" aria-hidden="true"></iconify-icon>
                  {$english ? `Index remaining agents (${voiceIndexPending})` : `补齐待查台词（${voiceIndexPending}）`}
                </button>
              </div>
            {/if}
          </div>

          {#if voiceIndexError}
            <NoticeCard icon="lucide:alert-circle" tone="error" role="alert" title={$t('assetPartialIndex')} desc={voiceIndexError} />
          {/if}

          {#if voiceIndexFailed > 0}
            <NoticeCard icon="lucide:alert-circle" tone="error" role="alert" title={`${voiceIndexFailed} 个角色索引失败`} desc={$english ? 'Retry individual agents or all failed requests.' : '网络异常或上游限制，可逐个或批量重试'}>
              {#snippet actions()}
                <button class="btn outline" type="button" onclick={retryFailedVoiceIndex}>{$t('assetRetryFailedItems')}</button>
                <button class="btn outline" type="button" onclick={() => voiceFailedListOpen = !voiceFailedListOpen}>
                  {voiceFailedListOpen ? $t('assetHideList') : $t('assetViewFailures')}
                </button>
              {/snippet}
              {#if voiceFailedListOpen}
                <ul class="voice-failed-list">
                  {#each voiceIndexFailures as item (item.title)}
                    <li class="voice-failed-item">
                      <div class="voice-failed-meta">
                        <strong>{item.title}</strong>
                        <small>{item.error}</small>
                        {#if item.attempts > 1}<small>{$english ? `Attempts: ${item.attempts}` : `已尝试 ${item.attempts} 次`}</small>{/if}
                      </div>
                      <button class="btn outline" type="button" onclick={() => retryOneFailedVoiceIndex(item.title)}>{$t('assetRetry')}</button>
                    </li>
                  {/each}
                </ul>
              {/if}
            </NoticeCard>
          {/if}

          {#if voiceIndexNoVoice > 0}
            <NoticeCard icon="lucide:mic-off" tone="warn" title={`${voiceIndexNoVoice} 个角色暂无语音`} desc={$english ? 'No searchable voice pages are available for these agents.' : '这些角色目前没有可检索的台词页'} />
          {/if}
        {:else if voiceCharacters.length > 0 && voiceIndexAttempted}
          <!-- 未就绪且未在构建：取消后的死态 / 首次构建失败，都给出重启入口 -->
          <NoticeCard
            icon={voiceIndexError ? 'lucide:alert-circle' : 'lucide:database-zap'}
            tone={voiceIndexError ? 'error' : 'muted'}
            role={voiceIndexError ? 'alert' : 'status'}
            title={voiceIndexError ? $t('assetIndexingFailed') : $t('assetPartialVoiceIndex')}
            desc={voiceIndexError || $t('assetIndexingIncompleteCachedEntriesAreAvailable')}
          >
            {#snippet actions()}
              <button class="btn outline" type="button" onclick={resumeIndexBuild}>
                {voiceIndexError ? $t('assetRetryIndexing') : $t('assetResumeIndexing')}
              </button>
            {/snippet}
          </NoticeCard>
        {:else if voiceCharacters.length > 0}
          <NoticeCard icon="lucide:text-search" tone="muted" title={$t('assetVoiceLinesNotLoaded')} desc={$english ? 'Find voice lines across agents.' : '跨角色查找台词与出处。'}>
            {#snippet actions()}<button class="btn outline" type="button" onclick={resumeIndexBuild}>{$t('assetEnableVoiceIndex')}</button>{/snippet}
          </NoticeCard>
        {/if}
      </aside>
    </div>
  {:else}
    <div class="empty-state">
      <div class="empty-icon" aria-hidden="true">
        <iconify-icon icon="lucide:users"></iconify-icon>
      </div>
      <p class="text-muted">{$t('assetNoAgentsAvailable')}</p>
    </div>
  {/if}
</div>

{#if voiceDialogOpen && voiceDialogCharacter && VoiceCharacterDialogComp}
  {@const request = voiceDialogRequest}
  {#key request}
    <VoiceCharacterDialogComp character={voiceDialogCharacter} initialHit={voiceDialogHit} onClose={() => closeVoiceDialog(request)} />
  {/key}
{/if}
