<script lang="ts">
  import { gameName } from '../../i18n/locale';
  import { transfer } from '../../i18n/transfer';
  import { t, english } from '../../i18n/locale';
  const audioLanguages = $derived($english ? { cn: 'Chinese', jp: 'Japanese', en: 'English' } : langLabels);
  import { onMount, tick } from 'svelte';
  import { resolveAudioUrl, type CategoryPage, type VoiceLine } from '../searchApi';
  import { loadVoiceSections, refreshStaleVoiceSections } from './voiceData';
  import type { VoiceSectionGroup } from './voiceParser';
  import { prefersReducedMotion, toError } from '../utils';
  import { downloadCancelledText, downloadFailuresText, generateZip, saveZip } from '../download';
  import {
    buildVoiceSubtitleExport, buildVoiceZipEntries, getAudio, getText, langLabels, mergeMp3Buffers, mergeMp3BuffersToWav,
    mp3BufferToWavBlob, saveVoiceSubtitleExport, voiceLanguages, type AudioExportFormat, type FolderMode,
    type LangKey, type MergeMode, type NamingMode, type SubtitleFormat, type SubtitleMode, type WavBitDepth,
  } from './voiceDownload';
  import { downloadVoiceAudio } from './voiceAudioRequests';
  import { findVoiceIndexMatch, resolveVoiceIndexHit, type VoiceIndexHit, type VoiceIndexPosition } from './voiceIndexTypes';
  import { toggleVoiceSelection, type VoiceSectionSelections } from './voiceSelection';
  import AudioPlayButton from './AudioPlayButton.svelte';

  type Status = 'loading' | 'ready' | 'empty' | 'error';

  let {
    character,
    initialHit,
    onClose = () => {}
  }: {
    character: CategoryPage;
    initialHit?: VoiceIndexHit;
    onClose?: () => void;
  } = $props();

  let dialogRef: HTMLDialogElement;
  let status = $state<Status>('loading');
  let errorMessage = $state('');
  let sectionGroups = $state<VoiceSectionGroup[]>([]);
  let activeSectionIdx = $state(0);
  let voiceLines = $derived(sectionGroups[activeSectionIdx]?.lines ?? []);
  const INITIAL_LINE_LIMIT = 80;
  let searchQuery = $state('');
  let debouncedSearchQuery = $state('');
  let visibleLineLimit = $state(INITIAL_LINE_LIMIT);
  let filterLanguage = $state('all' as 'all' | LangKey);
  let subtitleMode = $state<SubtitleMode>('merged');
  let subtitleFormat = $state<SubtitleFormat>('full');
  let folderMode = $state<FolderMode>('none');
  let mergeMode = $state<MergeMode>('none');
  let exportFormat = $state('mp3' as AudioExportFormat);
  let wavBitDepth = $state(16 as WavBitDepth);
  let sectionSelections = $state<VoiceSectionSelections>({});
  let selectedIndices = $derived(sectionSelections[activeSectionIdx] ?? new Set<number>());
  let downloadLangs = $state(new Set<LangKey>(voiceLanguages));
  let namingMode = $state<NamingMode>('both');
  let namingTemplate = $state('{category}_{text}');
  let exportDetailFiles = $state(false);
  let activeTab = $state<Record<string, LangKey>>({});
  let downloading = $state(false);
  let downloadProgress = $state('');
  let downloadConcurrency = $state(4);
  let downloadAbortController = $state(null) as AbortController | null;
  let highlightedLine = $state<VoiceIndexPosition | undefined>(undefined);
  let indexedHitMissing = $state(false);
  let highlightTimer: ReturnType<typeof setTimeout> | undefined;
  let metadataController: AbortController | undefined;
  let metadataLoading = $state(false);
  let metadataStale = $state(false);
  let sidebarOpen = $state(true);
  let closed = false;

  const langShort: Record<LangKey, string> = $derived($english ? { cn: 'CN', jp: 'JP', en: 'EN' } : { cn: '中', jp: '日', en: '英' });
  const hitLanguages: Partial<Record<VoiceIndexHit['matchField'], LangKey>> = { cnText: 'cn', jpText: 'jp', enText: 'en' };
  const subtitleModeSummary: Record<SubtitleMode, string> = $derived($english ? { merged: 'By language', perLine: 'By line', none: 'No subtitles' } : { merged: '每语言一份', perLine: '每句一份', none: '不导出字幕' });

  const audioFormatLabel = $derived(exportFormat === 'wav' ? `WAV ${wavBitDepth}-bit` : 'MP3');
  let sidebarSummary = $derived.by(() => {
    const langs = voiceLanguages.filter(lang => downloadLangs.has(lang)).map(lang => langShort[lang]).join('/');
    return [langs, audioFormatLabel, subtitleModeSummary[subtitleMode]].filter(Boolean);
  });

  let totalSelectedLines = $derived(
    Object.values(sectionSelections).reduce((sum, selection) => sum + (selection?.size ?? 0), 0)
  );

  let exportSettings = $derived({
    characterTitle: character.title, mergeMode, exportFormat, folderMode, namingMode, namingTemplate,
    subtitleMode, subtitleFormat, exportDetailFiles,
  });
  let zipPlan = $derived({
    fileName: `${character.title}-语音-${new Date().toISOString().slice(0, 10)}.zip`,
    ...buildVoiceZipEntries(sectionGroups, sectionSelections, downloadLangs, exportSettings),
  });
  const selectedClipCount = $derived(zipPlan.clipCount);
  let previewSubtitles = $derived(
    selectedClipCount === 0 && totalSelectedLines > 0
      ? buildVoiceSubtitleExport(sectionGroups, sectionSelections, downloadLangs, exportSettings)
      : null
  );
  let subtitleSummary = $derived.by((): { count: number; format: 'txt' | 'zip' } | null => {
    if (totalSelectedLines === 0) return null;
    if (previewSubtitles) return { count: previewSubtitles.textFiles.length, format: previewSubtitles.format };
    if (subtitleMode === 'none' && !exportDetailFiles) return null;

    let count = 0;
    let hasFolder = false;
    const mergedLangsWithText = new Set<LangKey>();
    for (const [sectionIndex, section] of sectionGroups.entries()) {
      const selected = sectionSelections[sectionIndex];
      if (!selected || selected.size === 0) continue;
      for (const index of selected) {
        const line = section.lines[index];
        if (!line) continue;
        let lineHasAnyText = false;
        for (const lang of downloadLangs) {
          if (!getText(line, lang)) continue;
          lineHasAnyText = true;
          if (subtitleMode === 'merged') mergedLangsWithText.add(lang);
          else if (subtitleMode === 'perLine') {
            count += 1;
            if (folderMode !== 'none') hasFolder = true;
          }
        }
        if (exportDetailFiles && lineHasAnyText) {
          count += 1;
          if (folderMode !== 'none') hasFolder = true;
        }
      }
    }
    if (subtitleMode === 'merged') {
      count += mergedLangsWithText.size;
      if (mergedLangsWithText.size > 0 && (folderMode === 'lang' || folderMode === 'both')) hasFolder = true;
    }
    if (count === 0) return null;
    return { count, format: count === 1 && !hasFolder ? 'txt' : 'zip' };
  });

  interface ZipPreviewRow {
    key: string;
    depth: number;
    kind: 'zip' | 'folder' | 'file';
    name: string;
    count?: number;
  }

  let zipPreviewRows = $derived.by(() => {
    const rows: ZipPreviewRow[] = [];
    const { fileName, textFiles } = previewSubtitles ?? zipPlan;
    const { audioFiles } = zipPlan;
    if (audioFiles.length === 0 && textFiles.length === 0) return rows;
    if (previewSubtitles?.format === 'txt') return [{ key: 'txt', depth: 0, kind: 'file' as const, name: fileName }];

    const folders = new Map<string, { sample: string; count: number }>();
    const rootFiles: string[] = [];
    for (const { path } of [...audioFiles, ...textFiles]) {
      const nameStart = path.lastIndexOf('/') + 1;
      const parent = path.slice(0, nameStart);
      const sample = path.slice(nameStart);
      if (!parent) {
        rootFiles.push(sample);
        continue;
      }
      const hit = folders.get(parent);
      if (hit) hit.count += 1;
      else folders.set(parent, { sample, count: 1 });
    }

    rows.push({ key: 'zip', depth: 0, kind: 'zip', name: fileName });
    rootFiles.forEach((name, fi) => rows.push({ key: `r-${fi}`, depth: 0, kind: 'file', name }));

    const sortedFolders = [...folders.entries()].sort((a, b) => a[0].localeCompare(b[0], 'zh-CN'));
    const MAX_FOLDERS = 6;
    sortedFolders.slice(0, MAX_FOLDERS).forEach(([parent, info], fi) => {
      const depth = parent.split('/').filter(Boolean).length;
      rows.push({ key: `f-${fi}`, depth, kind: 'folder', name: parent, count: info.count });
      rows.push({ key: `s-${fi}`, depth: depth + 1, kind: 'file', name: info.sample });
    });
    if (sortedFolders.length > MAX_FOLDERS) {
      rows.push({ key: 'more', depth: 1, kind: 'folder', name: `…另有 ${sortedFolders.length - MAX_FOLDERS} 个目录` });
    }
    return rows;
  });

  function closeOnBackdrop(event: MouseEvent): void {
    if (event.target === dialogRef) handleClose();
  }
  function abortDialogWork(): void {
    closed = true;
    metadataController?.abort();
    metadataController = undefined;
    downloadAbortController?.abort();
    downloadAbortController = null;
    clearTimeout(highlightTimer);
  }
  function handleClose(): void {
    abortDialogWork();
    if (dialogRef?.open) dialogRef.close();
    else onClose();
  }
  function getTabLang(index: number): LangKey {
    return activeTab[`${activeSectionIdx}:${index}`] || defaultLangForLine(voiceLines[index]);
  }
  function setTabLang(index: number, lang: LangKey): void {
    activeTab[`${activeSectionIdx}:${index}`] = lang;
  }
  function defaultLangForLine(line: VoiceLine): LangKey {
    return voiceLanguages.find(lang => getText(line, lang)) ?? voiceLanguages.find(lang => getAudio(line, lang)) ?? 'cn';
  }

  function resolvePlaySrc(line: VoiceLine, lang: LangKey): string {
    const fn = getAudio(line, lang);
    return fn ? resolveAudioUrl(fn) : '';
  }

  function toggleSelection(selectable: number[]): void {
    if (downloading || selectable.length === 0) return;
    sectionSelections[activeSectionIdx] = toggleVoiceSelection(selectedIndices, selectable);
  }
  function toggleLang(lang: LangKey): void {
    if (downloading) return;
    const next = new Set(downloadLangs);
    if (next.has(lang)) {
      if (next.size <= 1) return;
      next.delete(lang);
    } else {
      next.add(lang);
    }
    downloadLangs = next;
  }
  function hasExportableContent(line: VoiceLine): boolean {
    for (const lang of downloadLangs) if (getAudio(line, lang) || getText(line, lang)) return true;
    return false;
  }

  function cancelDownload(): void {
    if (!downloadAbortController) return;
    downloadAbortController.abort();
    downloadProgress = ($english ? 'Canceling…' : '正在取消...');
  }

  async function handleDownload(onlySubtitles = false): Promise<void> {
    const subtitles = onlySubtitles
      ? (previewSubtitles ?? buildVoiceSubtitleExport(sectionGroups, sectionSelections, downloadLangs, exportSettings))
      : null;
    if (closed || downloading || metadataLoading || (onlySubtitles ? !subtitles : selectedClipCount === 0)) return;
    downloading = true;
    downloadProgress = subtitles ? ($english ? 'Exporting subtitles…' : '正在导出字幕...') : ($english ? 'Preparing download…' : '准备下载...');
    const controller = new AbortController();
    downloadAbortController = controller;
    const signal = controller.signal;
    let transferred = 0;

    try {
      if (subtitles) {
        await saveVoiceSubtitleExport(subtitles, signal);
        if (downloadAbortController === controller) downloadProgress = `${$english ? "Exported" : "已导出"} ${subtitles.textFiles.length}${$english ? " subtitle files" : " 个字幕文件"}`;
        return;
      }
      await downloadAudioZip(zipPlan, controller, count => transferred = count);
    } catch (err) {
      if (downloadAbortController === controller) downloadProgress = signal.aborted ? downloadCancelledText(transferred) : toError(err).message || ($english ? 'Download failed' : '下载失败');
    } finally {
      if (downloadAbortController === controller) {
        downloading = false;
        downloadAbortController = null;
      }
    }
  }

  async function downloadAudioZip(plan: typeof zipPlan, controller: AbortController, onDownloaded: (count: number) => void): Promise<void> {
    const signal = controller.signal;
    const isCurrent = () => downloadAbortController === controller && !signal.aborted;
    const { fileName, audioFiles, textFiles, clipCount } = plan;
    const limit = Math.max(1, Math.min(12, downloadConcurrency));
    const names = audioFiles.flatMap(file => file.clips.map(clip => clip.audioName));
    const results = await downloadVoiceAudio(names, limit, signal, ({ finished, total, failed }) => {
      if (!isCurrent()) return;
      onDownloaded(finished - failed);
      downloadProgress = $transfer.downloading(finished, total, failed);
    }, () => { if (isCurrent()) downloadProgress = ($english ? 'Looking up audio files…' : '正在查询音频地址...'); });
    const zip = await generateZip();
    const failures: Array<{ name: string; error: string; category: string }> = [];
    let clipIndex = 0;
    let finished = 0;
    let mergedClipCount = 0;

    const AudioCtx = mergeMode === 'none' && exportFormat === 'wav'
      ? (window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext)
      : undefined;
    const sharedAudioCtx = AudioCtx ? new AudioCtx() : undefined;

    try {
      for (const { path, lang, clips } of audioFiles) {
        signal.throwIfAborted();
        if (mergeMode === 'none') {
          const [clip] = clips;
          const result = results[clipIndex++];
          if (!result.ok) {
            failures.push({ name: clip.audioName, error: result.error, category: clip.line.category });
            continue;
          }
          let blob = result.blob;
          if (exportFormat === 'wav') {
            try {
              downloadProgress = `${$english ? "Converting WAV" : "正在转码 WAV"} ${clipIndex}/${clipCount}`;
              blob = await mp3BufferToWavBlob(await result.blob.arrayBuffer(), wavBitDepth, sharedAudioCtx);
            } catch (err) {
              failures.push({ name: clip.audioName, error: toError(err).message || 'WAV 转码失败', category: clip.line.category });
              continue;
            }
          }
          signal.throwIfAborted();
          zip.file(path, blob);
          finished += 1;
          continue;
        }

        const chunks: ArrayBuffer[] = [];
        for (const clip of clips) {
          signal.throwIfAborted();
          const result = results[clipIndex++];
          if (result.ok) chunks.push(await result.blob.arrayBuffer());
          else failures.push({ name: clip.audioName, error: result.error, category: clip.line.category });
        }
        if (chunks.length === 0) continue;
        signal.throwIfAborted();
        const language = lang ? ` ${audioLanguages[lang]}` : '';
        downloadProgress = exportFormat === 'wav' ? `${$english ? "Decoding and merging" : "正在解码并合并"}${language} WAV...` : `${$english ? "Merging" : "正在合并"}${language} MP3...`;
        const merged = exportFormat === 'wav'
          ? await mergeMp3BuffersToWav(chunks, wavBitDepth, signal)
          : new Blob([mergeMp3Buffers(chunks) as BlobPart], { type: 'audio/mpeg' });
        signal.throwIfAborted();
        zip.file(path, merged);
        mergedClipCount += chunks.length;
        finished += 1;
      }
    } finally {
      await sharedAudioCtx?.close().catch(() => {});
    }

    signal.throwIfAborted();
    if (finished === 0) throw new Error(`下载失败：${failures.length} 个文件均无法获取。${failures[0]?.error || ''}`);
    for (const { path, text } of textFiles) zip.file(path, text);
    if (failures.length > 0) zip.file('_download_failed.txt', downloadFailuresText(failures));
    downloadProgress = '正在生成 ZIP...';
    await saveZip(zip, fileName, signal);
    const modeLabel = mergeMode === 'all' ? '全部合并' : '按语言合并';
    const completed = mergeMode === 'none' ? `已打包 ${finished} 个文件` : `${modeLabel} ${finished} 个文件（${mergedClipCount} 段）`;
    if (downloadAbortController === controller) downloadProgress = failures.length > 0 ? `${completed}，${failures.length} 个失败` : completed;
  }

  async function scrollToLine(position: VoiceIndexPosition, controller: AbortController): Promise<void> {
    if (activeSectionIdx === position.sectionIndex && position.lineIndex >= visibleLineLimit) {
      visibleLineLimit = Infinity;
    }
    highlightedLine = position;
    await tick();
    if (controller.signal.aborted || metadataController !== controller) return;
    if (activeSectionIdx === position.sectionIndex) {
      dialogRef?.querySelector(`[data-voice-line="${position.lineIndex}"]`)?.scrollIntoView({
        block: 'center',
        behavior: prefersReducedMotion() ? 'auto' : 'smooth',
      });
    }
    highlightTimer = setTimeout(() => { highlightedLine = undefined; }, 1800);
  }

  let searchDebounceTimer: ReturnType<typeof setTimeout> | undefined;
  $effect(() => {
    const q = searchQuery.trim();
    clearTimeout(searchDebounceTimer);
    if (!q) {
      debouncedSearchQuery = '';
      return;
    }
    if (q === debouncedSearchQuery) return;
    searchDebounceTimer = setTimeout(() => { debouncedSearchQuery = q; }, 120);
    return () => clearTimeout(searchDebounceTimer);
  });

  function selectSection(index: number): void {
    if (activeSectionIdx === index) return;
    activeSectionIdx = index;
    visibleLineLimit = INITIAL_LINE_LIMIT;
  }

  function lineMatchesSearch(line: VoiceLine, q: string): boolean {
    if (filterLanguage !== 'all' && !getAudio(line, filterLanguage) && !getText(line, filterLanguage)) return false;
    return !q || !!findVoiceIndexMatch(line, q) || voiceLanguages.some(lang => getAudio(line, lang).toLowerCase().includes(q));
  }

  let groupedVoiceLines = $derived.by(() => {
    const q = debouncedSearchQuery.toLowerCase();
    const groups: Array<{ category: string; lines: Array<{ line: VoiceLine; globalIndex: number }> }> = [];
    let current: typeof groups[0] | null = null;
    for (const [i, line] of voiceLines.entries()) {
      if (!lineMatchesSearch(line, q)) continue;
      if (!current || current.category !== line.category) {
        current = { category: line.category, lines: [] };
        groups.push(current);
      }
      current.lines.push({ line, globalIndex: i });
    }
    return groups;
  });

  let voiceMatchedCount = $derived(
    groupedVoiceLines.reduce((sum, g) => sum + g.lines.length, 0)
  );
  let renderedVoiceView = $derived.by(() => {
    const limit = (debouncedSearchQuery || filterLanguage !== 'all') ? Infinity : visibleLineLimit;
    if (limit === Infinity || voiceMatchedCount <= limit) {
      return {
        groups: groupedVoiceLines.map(group => ({ ...group, allLines: group.lines })),
        hiddenCount: 0,
      };
    }
    const groups: Array<{
      category: string;
      lines: Array<{ line: VoiceLine; globalIndex: number }>;
      allLines: Array<{ line: VoiceLine; globalIndex: number }>;
    }> = [];
    let rendered = 0;
    for (const group of groupedVoiceLines) {
      if (rendered >= limit) break;
      const remaining = limit - rendered;
      if (group.lines.length <= remaining) {
        groups.push({ category: group.category, lines: group.lines, allLines: group.lines });
        rendered += group.lines.length;
      } else {
        groups.push({ category: group.category, lines: group.lines.slice(0, remaining), allLines: group.lines });
        rendered += remaining;
      }
    }
    return { groups, hiddenCount: Math.max(0, voiceMatchedCount - rendered) };
  });
  let visibleSelectable = $derived(
    groupedVoiceLines.flatMap(g => g.lines.filter(({ line }) => hasExportableContent(line)).map(l => l.globalIndex))
  );
  let allVisibleSelected = $derived(
    visibleSelectable.length > 0 && visibleSelectable.every(i => selectedIndices.has(i))
  );

  onMount(() => {
    const mq = typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia('(max-width: 768px)')
      : null;
    if (mq) sidebarOpen = !mq.matches;
    const onMediaChange = (event: MediaQueryListEvent) => {
      sidebarOpen = !event.matches;
    };
    mq?.addEventListener?.('change', onMediaChange);
    dialogRef?.showModal();
    void loadMetadata();
    return () => {
      mq?.removeEventListener?.('change', onMediaChange);
      abortDialogWork();
    };
  });

  async function loadMetadata(fresh = false): Promise<void> {
    if (closed || downloading || metadataLoading) return;
    metadataController?.abort();
    const controller = new AbortController();
    metadataController = controller;
    metadataLoading = true;
    if (status !== 'ready') status = 'loading';
    errorMessage = '';
    try {
      const { sections, stale } = await loadVoiceSections(character.title, controller.signal, { fresh });
      if (controller.signal.aborted || metadataController !== controller) return;
      metadataStale = stale;
      if (fresh && stale && sectionGroups.length) return;
      const hit = initialHit;
      const position = hit ? resolveVoiceIndexHit(sections, hit) : undefined;
      if (hit) {
        searchQuery = hit.query;
        debouncedSearchQuery = hit.query.trim();
        indexedHitMissing = !position;
      }
      if (sections.length === 0) {
        sectionGroups = [];
        status = 'empty';
        return;
      }

      if (fresh) {
        activeSectionIdx = 0;
        visibleLineLimit = INITIAL_LINE_LIMIT;
        sectionSelections = {};
        activeTab = {};
      }
      sectionGroups = sections;
      status = 'ready';
      if (hit && position) {
        activeSectionIdx = position.sectionIndex;
        const lang = hitLanguages[hit.matchField];
        if (lang) setTabLang(position.lineIndex, lang);
        await scrollToLine(position, controller);
      }
      if (!fresh) void refreshStaleVoiceSections(character.title, controller.signal);
    } catch (err) {
      if (controller.signal.aborted || metadataController !== controller) return;
      if (sectionGroups.length === 0) status = 'error';
      const error = toError(err);
      errorMessage = error.name === 'AbortError' ? '加载语音台词超时，请重试' : error.message || '加载语音台词失败';
    } finally {
      if (metadataController === controller) metadataLoading = false;
    }
  }
</script>

<dialog
  class="voice-dialog"
  data-search-tour="character-dialog"
  data-search-tour-error={status === 'error' ? errorMessage : undefined}
  aria-busy={metadataLoading}
  bind:this={dialogRef}
  onclick={closeOnBackdrop}
  oncancel={abortDialogWork}
  onclose={() => {
    abortDialogWork();
    onClose();
  }}
>
  <div class="voice-dialog-inner">
    <div class="voice-dialog-header">
      <h2 class="voice-dialog-title" data-search-tour="voice-title">
        {#if character.thumbnail}
          <img class="voice-dialog-avatar" src={character.thumbnail} alt="">
        {/if}
        <iconify-icon icon="lucide:volume-2"></iconify-icon>
        {$gameName(character.title)}
        <span class="badge voice-dialog-badge">{$t('assetVoiceAndSubtitles')}</span>
      </h2>
      <button class="btn outline" type="button" onclick={handleClose}>
        <iconify-icon icon="lucide:x" aria-hidden="true"></iconify-icon>{$english ? "Back" : "返回"}
      </button>
    </div>

    {#if status === 'loading'}
      <div class="voice-section-tabs voice-section-tabs-loading">
        {#each Array(4) as _, i (i)}
          <span class="skeleton-line voice-section-tab-skel"></span>
        {/each}
      </div>
    {/if}

    <div class="voice-dialog-content">
      <!-- Sidebar -->
      {#if status === 'ready'}
        <aside class="voice-sidebar">
          <details class="voice-sidebar-disclosure" bind:open={sidebarOpen}>
            <summary class="voice-sidebar-summary">
              <span class="voice-sidebar-summary-title">
                <iconify-icon icon="lucide:sliders-horizontal" aria-hidden="true"></iconify-icon>
                <span>{$t('assetExportAndSubtitleSettings')}</span>
              </span>
              <span class="voice-sidebar-summary-meta">{#each sidebarSummary as field}<span>{field}</span>{/each}</span>
              <iconify-icon class="voice-sidebar-chevron" icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
            </summary>
            <div class="voice-sidebar-body">
          <div class="voice-sidebar-cols">
          <div class="voice-sidebar-section">
            <div class="voice-sidebar-heading">{$t('assetExport')}</div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">{$t('assetLanguage')}</span>
              <div class="chip-group">
                {#each voiceLanguages as lang (lang)}
                  <button type="button" class:active={downloadLangs.has(lang)} aria-pressed={downloadLangs.has(lang)} class="chip chip-sm" disabled={downloading} onclick={() => toggleLang(lang)}>
                    {audioLanguages[lang]}
                  </button>
                {/each}
              </div>
            </div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">{$t('assetAudioLayout')}</span>
              <div class="chip-group voice-sidebar-chips-vert">
                <button type="button" class:active={mergeMode === 'none'} aria-pressed={mergeMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'none'}>{$t('assetSeparateFiles')}</button>
                <button type="button" class:active={mergeMode === 'byLang'} aria-pressed={mergeMode === 'byLang'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'byLang'}>{$t('assetMergeByLanguage')}</button>
                <button type="button" class:active={mergeMode === 'all'} aria-pressed={mergeMode === 'all'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'all'}>{$t('assetMergeAll')}</button>
              </div>
            </div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">{$t('assetFormat')}</span>
              <div class="chip-group">
                <button type="button" class:active={exportFormat === 'mp3'} aria-pressed={exportFormat === 'mp3'} class="chip chip-sm" disabled={downloading} onclick={() => exportFormat = 'mp3'}>MP3</button>
                <button type="button" class:active={exportFormat === 'wav'} aria-pressed={exportFormat === 'wav'} class="chip chip-sm" disabled={downloading} onclick={() => exportFormat = 'wav'}>WAV</button>
              </div>
            </div>
            {#if exportFormat === 'wav'}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">{$t('assetBitDepth')}</span>
                <div class="chip-group">
                  <button type="button" class:active={wavBitDepth === 16} aria-pressed={wavBitDepth === 16} class="chip chip-sm" disabled={downloading} onclick={() => wavBitDepth = 16}>16-bit</button>
                  <button type="button" class:active={wavBitDepth === 24} aria-pressed={wavBitDepth === 24} class="chip chip-sm" disabled={downloading} onclick={() => wavBitDepth = 24}>24-bit</button>
                </div>
              </div>
            {/if}
            <div class="voice-sidebar-row">
              <label class="voice-sidebar-label" for="voice-concurrency-range">{$english ? "Concurrency" : "并发"} <span class="voice-concurrency-num">{downloadConcurrency}</span></label>
              <input id="voice-concurrency-range" class="voice-concurrency" type="range" min="1" max="12" bind:value={downloadConcurrency} disabled={downloading}>
            </div>
          </div>

          <div class="voice-sidebar-section">
            <div class="voice-sidebar-heading">{$t('assetSubtitles')}</div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">{$t('assetMode')}</span>
              <div class="chip-group voice-sidebar-chips-vert">
                <button type="button" class:active={subtitleMode === 'merged'} aria-pressed={subtitleMode === 'merged'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'merged'}>{$t('assetOnePerLanguage')}</button>
                <button type="button" class:active={subtitleMode === 'perLine'} aria-pressed={subtitleMode === 'perLine'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'perLine'}>{$t('assetOnePerLine')}</button>
                <button type="button" class:active={subtitleMode === 'none'} aria-pressed={subtitleMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'none'}>{$t('assetOff')}</button>
              </div>
            </div>
            {#if subtitleMode !== 'none'}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">{$t('assetContent')}</span>
                <div class="chip-group">
                  <button type="button" class:active={subtitleFormat === 'full'} aria-pressed={subtitleFormat === 'full'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleFormat = 'full'}>{$t('assetIncludeCategory')}</button>
                  <button type="button" class:active={subtitleFormat === 'plain'} aria-pressed={subtitleFormat === 'plain'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleFormat = 'plain'}>{$t('assetPlainText')}</button>
                </div>
              </div>
            {/if}
            <label class="voice-toggle">
              <input type="checkbox" bind:checked={exportDetailFiles} disabled={downloading}>
              <span class="voice-toggle-track"><span class="voice-toggle-thumb"></span></span>
              <span class="voice-toggle-label">{$t('assetExportDetails')}</span>
            </label>
          </div>
          </div>

          <div class="voice-sidebar-section">
            <div class="voice-sidebar-heading">{$t('assetFiles')}</div>
            {#if mergeMode === 'none'}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">{$t('assetNaming')}</span>
                <div class="chip-group">
                  <button type="button" class:active={namingMode === 'both'} aria-pressed={namingMode === 'both'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'both'}>{$t('assetCategoryLine')}</button>
                  <button type="button" class:active={namingMode === 'category'} aria-pressed={namingMode === 'category'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'category'}>{$t('assetCategoryNumber')}</button>
                  <button type="button" class:active={namingMode === 'subtitle'} aria-pressed={namingMode === 'subtitle'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'subtitle'}>{$t('assetLineOnly')}</button>
                  <button type="button" class:active={namingMode === 'original'} aria-pressed={namingMode === 'original'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'original'}>{$t('assetOriginalFileName')}</button>
                  <button type="button" class:active={namingMode === 'template'} aria-pressed={namingMode === 'template'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'template'}>{$t('assetCustomTemplate')}</button>
                </div>
              </div>
              {#if namingMode === 'template'}
                <div class="voice-sidebar-row">
                  <input class="voice-template-input" type="text" aria-label={$t('assetCustomFileNameTemplate')} bind:value={namingTemplate} spellcheck="false" autocomplete="off" placeholder={'{category}_{text}'} disabled={downloading}>
                  <p class="voice-sidebar-hint metadata-row">{#each ['{category}', '{text}', '{lang}', '{index}', '{original}'] as token}<code>{token}</code>{/each}</p>
                </div>
              {/if}
            {/if}
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">{$t('assetFolders')}</span>
              <div class="chip-group">
                <button type="button" class:active={folderMode === 'none'} aria-pressed={folderMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'none'}>{$t('assetNoFolders')}</button>
                <button type="button" class:active={folderMode === 'lang'} aria-pressed={folderMode === 'lang'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'lang'}>{$t('assetByLanguage')}</button>
                <button type="button" class:active={folderMode === 'category'} aria-pressed={folderMode === 'category'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'category'}>{$t('assetByCategory')}</button>
                <button type="button" class:active={folderMode === 'chapter'} aria-pressed={folderMode === 'chapter'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'chapter'}>{$t('assetByChapter')}</button>
                <button type="button" class:active={folderMode === 'both'} aria-pressed={folderMode === 'both'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'both'}>{$t('assetLanguageCategory')}</button>
              </div>
            </div>
          </div>

          <div class="voice-sidebar-section zip-preview-section">
            <div class="zip-preview">
              <div class="zip-preview-head">
                <iconify-icon icon={previewSubtitles?.format === 'txt' ? 'lucide:file-text' : 'lucide:archive'} aria-hidden="true"></iconify-icon>
                <span>{previewSubtitles ? $t('assetSubtitlePreview') : $t('assetArchivePreview')}</span>
                {#if previewSubtitles}
                  <span class="zip-preview-meta">{$english ? `Subtitles: ${previewSubtitles.textFiles.length}` : `${previewSubtitles.textFiles.length} 个字幕文件`}</span>
                {:else if zipPlan.audioFiles.length > 0}
                  <span class="zip-preview-meta metadata-row">
                    <span>{$english ? 'Audio' : '音频'} {zipPlan.audioFiles.length}</span>
                    <span>{$english ? 'Other files' : '附属文件'} {zipPlan.textFiles.length}</span>
                  </span>
                {/if}
              </div>
              {#if zipPreviewRows.length === 0}
                <div class="zip-preview-empty">{$t('assetNoPreview')}</div>
              {:else}
                <div class="zip-preview-tree">
                  {#each zipPreviewRows as row (row.key)}
                    <div class="zip-preview-row" class:zip-root={row.kind === 'zip'} class:sample={row.kind === 'file' && row.depth > 0} style="padding-left: {6 + row.depth * 12}px;">
                      <iconify-icon icon={row.kind === 'zip' ? 'lucide:file-archive' : row.kind === 'folder' ? 'lucide:folder' : row.name.endsWith('.txt') ? 'lucide:file-text' : 'lucide:file'} aria-hidden="true"></iconify-icon>
                      <span class="zip-preview-name">{row.name}</span>
                      {#if row.count && row.count > 1}<span class="zip-preview-count">×{row.count}</span>{/if}
                    </div>
                  {/each}
                </div>
              {/if}
            </div>
          </div>
            </div>
          </details>
        </aside>
      {/if}

      <!-- Main -->
      <div class="voice-main">
        {#if sectionGroups.length > 1 && status === 'ready'}
          <div class="voice-section-tabs" role="tablist" aria-label={$t('assetChapters')}>
            {#each sectionGroups as group, i (i)}
              {@const selectedCount = sectionSelections[i]?.size ?? 0}
              <button type="button" role="tab" aria-selected={activeSectionIdx === i} class:active={activeSectionIdx === i} class="voice-section-tab" onclick={() => selectSection(i)}>
                <iconify-icon icon="lucide:hash" aria-hidden="true"></iconify-icon>
                {group.title}
                {#if selectedCount > 0}
                  <span class="voice-tab-badge">{selectedCount}</span>
                {/if}
              </button>
            {/each}
          </div>
        {/if}

        {#if status === 'ready' && (voiceLines.length > 0 || indexedHitMissing)}
          <div class="voice-search-bar">
            <div class="voice-search-input-wrap">
              <iconify-icon icon="lucide:search" class="voice-search-icon" aria-hidden="true"></iconify-icon>
              <input class="voice-search-input" type="text" aria-label={$t('assetSearchLinesCategoriesOrFiles')} placeholder={$t('assetSearchLinesCategoriesOrFileNames')} bind:value={searchQuery} />
              {#if searchQuery}
                <button type="button" class="voice-search-clear" onclick={() => searchQuery = ''} aria-label={$t('assetClearQuery')}>
                  <iconify-icon icon="lucide:x" aria-hidden="true"></iconify-icon>
                </button>
              {/if}
            </div>
            <div class="voice-search-controls">
              <div class="voice-filter-chips" role="group" aria-label={$t('assetFilterByLanguage')}>
                <iconify-icon icon="lucide:filter" class="voice-filter-icon" aria-hidden="true"></iconify-icon>
                <button type="button" class:active={filterLanguage === 'all'} aria-pressed={filterLanguage === 'all'} class="chip chip-sm" onclick={() => filterLanguage = 'all'}>{$t('assetAll')}</button>
                {#each voiceLanguages as lang (lang)}
                  <button type="button" class:active={filterLanguage === lang} aria-pressed={filterLanguage === lang} class="chip chip-sm" onclick={() => filterLanguage = filterLanguage === lang ? 'all' : lang}>
                    {audioLanguages[lang]}
                  </button>
                {/each}
              </div>
              {#if searchQuery || filterLanguage !== 'all'}
                <span class="voice-search-info">{$english ? `Matches: ${voiceMatchedCount} / ${voiceLines.length}` : `匹配 ${voiceMatchedCount} / ${voiceLines.length} 条`}</span>
              {/if}
            </div>
          </div>
        {/if}

        <div class="voice-dialog-body">

          {#if indexedHitMissing}
            <p class="voice-sidebar-hint" role="status">{$t('assetThisIndexedLineIsNoLonger')}</p>
          {/if}
          {#if status === 'ready' && (metadataStale || errorMessage)}
            <p class="voice-sidebar-hint" role="status">{errorMessage || $t('assetShowingSavedVoiceLines')}
              <button class="btn outline search-action" type="button" disabled={metadataLoading || downloading} onclick={() => loadMetadata(true)}>{$t('assetRetry')}</button>
            </p>
          {/if}

          {#if status === 'loading'}
            <div class="voice-loading">
              {#each Array(8) as _, i (i)}
                <div class="voice-line-skeleton">
                  <span class="skeleton-line" style="width:16px;"></span>
                  <span class="skeleton-line" style="width:48px;"></span>
                  <span class="skeleton-line" style="width:100%;"></span>
                </div>
              {/each}
            </div>
          {:else if status === 'error'}
            <div class="voice-placeholder">
              <iconify-icon icon="lucide:alert-circle"></iconify-icon>
              <p>{errorMessage}</p>
              <button class="btn outline search-action" type="button" onclick={() => loadMetadata(true)}>{$t('assetRetry')}</button>
            </div>
          {:else if voiceLines.length === 0}
            <div class="voice-placeholder">
              <iconify-icon icon="lucide:mic-off"></iconify-icon>
              <p>{sectionGroups.length > 0 ? $t('assetNoVoiceLinesInThisChapter') : $t('assetNoVoiceLinesAvailable')}</p>
            </div>
          {:else if groupedVoiceLines.length === 0}
            <div class="voice-placeholder">
              <iconify-icon icon="lucide:search-x"></iconify-icon>
              <p>{$t('assetNoMatches')}</p>
            </div>
          {:else}
            {#each renderedVoiceView.groups as group, i (i)}
              {@const groupSelectable = group.allLines.filter(({ line }) => hasExportableContent(line)).map(l => l.globalIndex)}
              {@const groupAllSelected = groupSelectable.length > 0 && groupSelectable.every(gi => selectedIndices.has(gi))}
              <div class="voice-group">
                <button class="voice-group-label" disabled={downloading || groupSelectable.length === 0} onclick={() => toggleSelection(groupSelectable)}>
                  <iconify-icon icon={groupAllSelected ? 'lucide:folder-check' : 'lucide:folder'}></iconify-icon>
                  {group.category}
                  <span class="voice-group-count">{group.allLines.length}</span>
                </button>
                {#each group.lines as { line, globalIndex } (globalIndex)}
                  {@const activeLang = getTabLang(globalIndex)}
                  {@const selectable = hasExportableContent(line)}
                  <div class:selected={selectedIndices.has(globalIndex)} class:voice-line-muted={!selectable} class:voice-line-highlighted={highlightedLine?.sectionIndex === activeSectionIdx && highlightedLine.lineIndex === globalIndex} class="voice-line" data-voice-line={globalIndex}>
                    {#if selectable}
                      <button class="voice-line-check" data-search-tour="voice-line" disabled={downloading} onclick={() => toggleSelection([globalIndex])} aria-label={$t('assetSelect')} aria-pressed={selectedIndices.has(globalIndex)}>
                        <iconify-icon icon={selectedIndices.has(globalIndex) ? 'lucide:check-square' : 'lucide:square'}></iconify-icon>
                      </button>
                    {:else}
                      <span class="voice-line-check voice-line-check-disabled" title={$t('assetNoAudioOrSubtitlesInThis')}>
                        <iconify-icon icon="lucide:circle-slash"></iconify-icon>
                      </span>
                    {/if}
                    <div class="voice-line-tabs" role="group" aria-label={$t('assetSwitchLanguage')}>
                      {#each voiceLanguages as lang (lang)}
                        {@const text = getText(line, lang)}
                        {#if text || getAudio(line, lang) || lang === 'cn'}
                          <button type="button" class:active={activeLang === lang} aria-pressed={activeLang === lang} class="voice-tab" onclick={() => setTabLang(globalIndex, lang)} aria-label={$english ? `Switch to ${audioLanguages[lang]}` : `切换为${audioLanguages[lang]}`} title={audioLanguages[lang]}>
                            {langShort[lang]}
                          </button>
                        {:else}
                          <span class="voice-tab voice-tab-empty" aria-hidden="true">{langShort[lang]}</span>
                        {/if}
                      {/each}
                    </div>
                    <div class="voice-line-text">
                      {#if getText(line, activeLang)}
                        {getText(line, activeLang)}
                      {:else}
                        <span class="text-muted">{$t('assetNoText')}</span>
                      {/if}
                    </div>
                    <AudioPlayButton src={resolvePlaySrc(line, activeLang)} label={`${group.category} ${audioLanguages[activeLang]}`} />
                  </div>
                {/each}
              </div>
            {/each}
            {#if renderedVoiceView.hiddenCount > 0}
              <div class="voice-show-more">
                <button class="btn outline" type="button" onclick={() => visibleLineLimit = Infinity}>
                  <iconify-icon icon="lucide:chevrons-down" aria-hidden="true"></iconify-icon>
                  <span>显示其余 {renderedVoiceView.hiddenCount} 条台词</span>
                </button>
              </div>
            {/if}
          {/if}
        </div>

        {#if status === 'ready' && (voiceLines.length > 0 || totalSelectedLines > 0)}
          <div class="voice-footer">
            <button class="btn outline" type="button" disabled={downloading || visibleSelectable.length === 0} onclick={() => toggleSelection(visibleSelectable)}>
              <iconify-icon icon={allVisibleSelected ? 'lucide:square' : 'lucide:check-square'} aria-hidden="true"></iconify-icon>
              {allVisibleSelected ? $t('assetDeselectAll') : $t('assetSelectAll')}
            </button>
            <span class="voice-footer-info">
              {#if totalSelectedLines === 0}
                <span>{$english ? 'No lines selected' : '未选择台词'}</span>
              {:else}
                <strong>{$english ? `Lines: ${totalSelectedLines}` : `已选 ${totalSelectedLines} 条台词`}</strong>
                {#if selectedClipCount}
                  {#if mergeMode !== 'none'}
                    <span>{$english ? `Clips: ${selectedClipCount}` : `${selectedClipCount} 段音频`}</span>
                  {/if}
                  <span>{$english ? `Audio files: ${zipPlan.audioFiles.length}` : `${zipPlan.audioFiles.length} 个音频文件`}</span>
                  {#if mergeMode === 'byLang'}
                    <span>{$english ? 'Merge by language' : '按语言合并'}</span>
                  {:else if mergeMode === 'all'}
                    <span>{$english ? 'Merge all' : '全部合并'}</span>
                  {:else}
                    <span>{$english ? 'Separate files' : '分别导出'}</span>
                  {/if}
                  <span>{audioFormatLabel}</span>
                {:else}
                  <span>{$english ? 'No audio available' : '无可下载音频'}</span>
                {/if}
              {/if}
              {#if subtitleSummary}
                <span>{$english ? `Subtitle files: ${subtitleSummary.count}` : `${subtitleSummary.count} 个字幕文件`} {subtitleSummary.format.toUpperCase()}</span>
              {/if}
              <span class="voice-footer-progress" role="status">{downloadProgress || ''}</span>
            </span>
            {#if downloading}
              <button class="btn outline search-action" type="button" onclick={cancelDownload}>{$t('assetCancel')}</button>
            {:else}
              <button class="btn outline search-action" type="button" disabled={!subtitleSummary} onclick={() => handleDownload(true)}>
                {$english ? 'Subtitles only' : '仅下载字幕'}
              </button>
              <button class="btn primary search-action" type="button" data-search-tour="voice-download" disabled={selectedClipCount === 0} onclick={() => handleDownload()}>
                <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>
                {$english ? 'Download voice ZIP' : '下载语音 ZIP'}
              </button>
            {/if}
          </div>
        {/if}
      </div>
    </div>
  </div>
</dialog>

<style>
  .voice-show-more {
    display: flex;
    justify-content: center;
    padding: 12px 0 4px;
  }

  .voice-show-more .btn {
    min-height: 36px;
    font-size: 0.8125rem;
    font-variant-numeric: tabular-nums;
  }

  @media (max-width: 520px) {
    .voice-footer { flex-wrap: wrap; }
    .voice-footer-info { order: 1; flex: 1 0 100%; }
  }
</style>
