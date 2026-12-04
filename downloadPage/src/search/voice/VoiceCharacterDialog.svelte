<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { fetchVoicePageParsetree, resolveAudioUrl, type CategoryPage, type VoiceLine } from '../searchApi';
  import { parseVoiceSections, type VoiceSectionGroup } from './voiceParser';
  import { toError } from '../utils';
  import { downloadFailuresText, downloadUrlWithRetry, generateZip, saveZip } from '../download';
  import {
    buildVoiceZipEntries, getAudio, getText, langLabels, mergeMp3Buffers, mergeMp3BuffersToWav,
    mp3BufferToWavBlob, voiceLanguages, type AudioExportFormat, type FolderMode, type LangKey,
    type MergeMode, type NamingMode, type SubtitleFormat, type SubtitleMode, type WavBitDepth,
  } from './voiceDownload';
  import { toggleVoiceSelection, type VoiceSectionSelections } from './voiceSelection';
  import AudioPlayButton from './AudioPlayButton.svelte';

  type Status = 'loading' | 'ready' | 'empty' | 'error';

  let {
    character,
    initialSection = 0,
    initialLineIndex,
    highlightQuery = '',
    onClose = () => {}
  }: {
    character: CategoryPage;
    initialSection?: number;
    initialLineIndex?: number;
    highlightQuery?: string;
    onClose?: () => void;
  } = $props();

  let dialogRef: HTMLDialogElement;
  let status = $state<Status>('loading');
  let errorMessage = $state('');
  let sectionGroups = $state<VoiceSectionGroup[]>([]);
  let activeSectionIdx = $state(0);
  let voiceLines = $derived(sectionGroups[activeSectionIdx]?.lines ?? []);
  let searchQuery = $state('');
  let filterHasAudio = $state('all' as 'all' | LangKey);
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
  let activeTab = $state({} as Record<number, LangKey>);
  let downloading = $state(false);
  let downloadProgress = $state('');
  let downloadConcurrency = $state(4);
  let downloadAbortController = $state(null) as AbortController | null;
  let highlightedLineIndex = $state(undefined) as number | undefined;
  const metadataController = new AbortController();

  const langShort: Record<LangKey, string> = { cn: '中', jp: '日', en: '英' };

  let totalSelectedLines = $derived(
    Object.values(sectionSelections).reduce((sum, selection) => sum + (selection?.size ?? 0), 0)
  );

  let zipPlan = $derived({
    fileName: `${character.title}-语音-${new Date().toISOString().slice(0, 10)}.zip`,
    ...buildVoiceZipEntries(sectionGroups, sectionSelections, downloadLangs, {
      characterTitle: character.title, mergeMode, exportFormat, folderMode, namingMode, namingTemplate,
      subtitleMode, subtitleFormat, exportDetailFiles,
    }),
  });
  let totalAudioFileCount = $derived(zipPlan.clipCount);

  interface ZipPreviewRow {
    key: string;
    depth: number;
    kind: 'zip' | 'folder' | 'file';
    name: string;
    count?: number;
  }

  let zipPreviewRows = $derived.by(() => {
    const rows: ZipPreviewRow[] = [];
    const { fileName, audioFiles, textFiles } = zipPlan;
    if (audioFiles.length === 0) return rows;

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
    metadataController.abort();
    downloadAbortController?.abort();
  }
  function handleClose(): void {
    abortDialogWork();
    if (dialogRef?.open) dialogRef.close();
    else onClose();
  }
  function getVoicePageTitle(charName: string): string { return `${charName}/语音台词`; }

  function getTabLang(index: number): LangKey {
    return activeTab[index] || defaultLangForLine(voiceLines[index]);
  }
  function setTabLang(index: number, lang: LangKey): void { activeTab = { ...activeTab, [index]: lang }; }
  function defaultLangForLine(line: VoiceLine): LangKey {
    if (getText(line, 'cn')) return 'cn';
    if (getText(line, 'jp')) return 'jp';
    if (getText(line, 'en')) return 'en';
    return 'cn';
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
  function hasAnyAudio(line: VoiceLine): boolean {
    for (const lang of downloadLangs) if (getAudio(line, lang)) return true;
    return false;
  }

  async function downloadOneAudio(
    audioName: string,
    signal: AbortSignal,
  ): Promise<{ ok: true; blob: Blob } | { ok: false; error: string }> {
    // resolveAudioUrl already rewrites to same-origin /api/file-download
    const url = resolveAudioUrl(audioName);
    try {
      const blob = await downloadUrlWithRetry(url, { signal });
      return { ok: true, blob };
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return { ok: false, error: '已取消' };
      return { ok: false, error: toError(err).message || '下载失败' };
    }
  }

  async function downloadOneAudioBuf(
    audioName: string,
    signal: AbortSignal,
  ): Promise<{ ok: true; buf: ArrayBuffer } | { ok: false; error: string }> {
    const result = await downloadOneAudio(audioName, signal);
    if (!result.ok) return result;
    return { ok: true, buf: await result.blob.arrayBuffer() };
  }

  function cancelDownload(): void {
    downloadAbortController?.abort();
    downloadProgress = '正在取消...';
  }

  async function handleDownload(): Promise<void> {
    const { fileName, audioFiles, textFiles, clipCount } = zipPlan;
    if (clipCount === 0 || downloading) return;
    downloading = true;
    downloadProgress = '准备下载...';
    const controller = new AbortController();
    downloadAbortController = controller;
    const signal = controller.signal;
    const failures: Array<{ name: string; error: string; category: string }> = [];

    try {
      const limit = Math.max(1, Math.min(12, downloadConcurrency));
      const zip = await generateZip();
      let finished = 0;
      let completedMessage: string;

      if (mergeMode !== 'none') {
        const mergedFiles = audioFiles.map(file => ({ ...file, chunks: [] as ArrayBuffer[] }));
        const tasks = mergedFiles.flatMap(({ clips, chunks }) => clips.map(clip => ({ clip, chunks })));
        for (let i = 0; i < clipCount; i += limit) {
          if (signal.aborted) throw new Error('已取消下载');
          const batch = tasks.slice(i, i + limit);
          const results = await Promise.all(batch.map(async ({ clip, chunks }) => {
            const result = await downloadOneAudioBuf(clip.audioName, signal);
            return { clip, chunks, result };
          }));
          if (signal.aborted) throw new Error('已取消下载');
          for (const { clip, chunks, result } of results) {
            if (result.ok) {
              chunks.push(result.buf);
            } else {
              failures.push({ name: clip.audioName, error: result.error, category: clip.line.category });
            }
          }
          downloadProgress = `正在下载 ${Math.min(i + limit, clipCount)}/${clipCount}${failures.length ? `，失败 ${failures.length}` : ''}`;
        }

        let mergedClipCount = 0;
        for (const { path, lang, chunks } of mergedFiles) {
          if (signal.aborted) throw new Error('已取消下载');
          if (chunks.length === 0) continue;
          const language = lang ? ` ${langLabels[lang]}` : '';
          mergedClipCount += chunks.length;
          if (exportFormat === 'wav') {
            downloadProgress = language ? `正在解码并合并${language} WAV...` : '正在解码并合并为 WAV...';
            const mergedWav = await mergeMp3BuffersToWav(chunks, wavBitDepth);
            if (signal.aborted) throw new Error('已取消下载');
            zip.file(path, mergedWav);
          } else {
            downloadProgress = `正在合并${language} MP3...`;
            const merged = mergeMp3Buffers(chunks);
            zip.file(path, new Blob([merged as BlobPart], { type: 'audio/mpeg' }));
          }
          chunks.length = 0;
          finished += 1;
        }
        const modeLabel = mergeMode === 'all' ? '全部合并' : '按语言合并';
        completedMessage = `${modeLabel} ${finished} 个文件（${mergedClipCount} 段）`;
      } else {
        for (let i = 0; i < audioFiles.length; i += limit) {
          if (signal.aborted) throw new Error('已取消下载');
          const batch = audioFiles.slice(i, i + limit);
          await Promise.all(batch.map(async ({ path, clips: [clip] }, index) => {
            const result = await downloadOneAudio(clip.audioName, signal);
            if (signal.aborted) return;
            if (!result.ok) {
              failures.push({ name: clip.audioName, error: result.error, category: clip.line.category });
              return;
            }
            let blob = result.blob;
            if (exportFormat === 'wav') {
              try {
                downloadProgress = `正在转码 WAV ${i + index + 1}/${clipCount}`;
                blob = await mp3BufferToWavBlob(await blob.arrayBuffer(), wavBitDepth);
              } catch (err) {
                failures.push({ name: clip.audioName, error: toError(err).message || 'WAV 转码失败', category: clip.line.category });
                return;
              }
            }
            if (signal.aborted) return;
            zip.file(path, blob);
            finished += 1;
          }));
          if (signal.aborted) throw new Error('已取消下载');
          downloadProgress = `正在下载 ${Math.min(i + limit, clipCount)}/${clipCount}${failures.length ? `，失败 ${failures.length}` : ''}`;
        }
        completedMessage = `已打包 ${finished} 个文件`;
      }

      if (signal.aborted) throw new Error('已取消下载');
      if (finished === 0) {
        downloadProgress = `下载失败：${failures.length} 个文件均无法获取`;
        return;
      }

      for (const { path, text } of textFiles) zip.file(path, text);
      if (failures.length > 0) zip.file('_download_failed.txt', downloadFailuresText(failures));
      downloadProgress = '正在生成 ZIP...';
      await saveZip(zip, fileName, signal);
      if (signal.aborted) throw new Error('已取消下载');
      downloadProgress = failures.length > 0 ? `${completedMessage}，${failures.length} 个失败` : completedMessage;
    } catch (err) {
      downloadProgress = signal.aborted ? '已取消下载' : toError(err).message || '下载失败';
    } finally {
      downloading = false;
      downloadAbortController = null;
    }
  }

  async function scrollToLine(index: number | undefined): Promise<void> {
    if (index == null) return;
    highlightedLineIndex = index;
    // Ensure target row is visible even if highlightQuery filters it out.
    if (searchQuery.trim()) {
      const line = voiceLines[index];
      if (line && !lineMatchesSearch(line, searchQuery.trim().toLowerCase())) {
        searchQuery = '';
      }
    }
    await tick();
    let target = dialogRef?.querySelector(`[data-voice-line="${index}"]`);
    if (!target) {
      await tick();
      target = dialogRef?.querySelector(`[data-voice-line="${index}"]`);
    }
    if (!target && searchQuery) {
      searchQuery = '';
      await tick();
      target = dialogRef?.querySelector(`[data-voice-line="${index}"]`);
    }
    target?.scrollIntoView({ block: 'center', behavior: 'smooth' });
    setTimeout(() => {
      if (highlightedLineIndex === index) highlightedLineIndex = undefined;
    }, 1800);
  }

  function lineSearchText(line: VoiceLine): string {
    return [
      line.category,
      getText(line, 'cn'), getText(line, 'jp'), getText(line, 'en'),
      getAudio(line, 'cn'), getAudio(line, 'jp'), getAudio(line, 'en')
    ].join('\n').toLowerCase();
  }

  function lineMatchesSearch(line: VoiceLine, q: string): boolean {
    if (filterHasAudio !== 'all' && !getAudio(line, filterHasAudio)) return false;
    if (q) return lineSearchText(line).includes(q);
    return true;
  }

  let groupedVoiceLines = $derived.by(() => {
    const q = searchQuery.trim().toLowerCase();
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
  let visibleSelectable = $derived(
    groupedVoiceLines.flatMap(g => g.lines.map(l => l.globalIndex)).filter(i => hasAnyAudio(voiceLines[i]))
  );
  let allVisibleSelected = $derived(
    visibleSelectable.length > 0 && visibleSelectable.every(i => selectedIndices.has(i))
  );

  onMount(() => {
    dialogRef?.showModal();
    void loadMetadata();
    return abortDialogWork;
  });

  async function loadMetadata(): Promise<void> {
    try {
      const pageTitle = getVoicePageTitle(character.title);
      const parsetree = await fetchVoicePageParsetree(pageTitle, metadataController.signal);
      if (metadataController.signal.aborted) return;
      if (!parsetree) {
        status = 'empty';
        return;
      }

      sectionGroups = parseVoiceSections(parsetree);
      if (!sectionGroups.some(group => group.lines.length > 0)) {
        throw new Error('未解析到语音台词数据');
      }
      activeSectionIdx = Math.max(0, Math.min(initialSection, sectionGroups.length - 1));
      if (highlightQuery) searchQuery = highlightQuery;
      status = 'ready';
      await scrollToLine(initialLineIndex);
    } catch (err) {
      if (metadataController.signal.aborted) return;
      status = 'error';
      errorMessage = toError(err).message || '加载语音台词失败';
    }
  }
</script>

<dialog
  class="voice-dialog"
  data-search-tour="character-dialog"
  data-search-tour-error={status === 'error' ? errorMessage : undefined}
  aria-busy={status === 'loading'}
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
        {character.title}
        <span class="badge voice-dialog-badge">语音字幕</span>
      </h2>
      <button class="btn outline" onclick={handleClose}>
        <iconify-icon icon="lucide:x" style="margin-right:4px;font-size:1rem;"></iconify-icon>返回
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
          <div class="voice-sidebar-cols">
          <div class="voice-sidebar-section">
            <div class="voice-sidebar-heading">导出</div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">语言</span>
              <div class="chip-group">
                {#each voiceLanguages as lang (lang)}
                  <button class:active={downloadLangs.has(lang)} class="chip chip-sm" disabled={downloading} onclick={() => toggleLang(lang)}>
                    {langLabels[lang]}
                  </button>
                {/each}
              </div>
            </div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">音频组织</span>
              <div class="chip-group voice-sidebar-chips-vert">
                <button class:active={mergeMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'none'}>逐条文件</button>
                <button class:active={mergeMode === 'byLang'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'byLang'}>每语言合成一条</button>
                <button class:active={mergeMode === 'all'} class="chip chip-sm" disabled={downloading} onclick={() => mergeMode = 'all'}>全部合成一条</button>
              </div>
            </div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">格式</span>
              <div class="chip-group">
                <button class:active={exportFormat === 'mp3'} class="chip chip-sm" disabled={downloading} onclick={() => exportFormat = 'mp3'}>MP3</button>
                <button class:active={exportFormat === 'wav'} class="chip chip-sm" disabled={downloading} onclick={() => exportFormat = 'wav'}>WAV</button>
              </div>
            </div>
            {#if exportFormat === 'wav'}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">位深</span>
                <div class="chip-group">
                  <button class:active={wavBitDepth === 16} class="chip chip-sm" disabled={downloading} onclick={() => wavBitDepth = 16}>16-bit</button>
                  <button class:active={wavBitDepth === 24} class="chip chip-sm" disabled={downloading} onclick={() => wavBitDepth = 24}>24-bit</button>
                </div>
              </div>
            {/if}
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">并发 {downloadConcurrency}</span>
              <input class="voice-concurrency" type="range" min="1" max="12" bind:value={downloadConcurrency} disabled={downloading}>
            </div>
          </div>

          <div class="voice-sidebar-section">
            <div class="voice-sidebar-heading">字幕</div>
            <div class="voice-sidebar-row">
              <span class="voice-sidebar-label">模式</span>
              <div class="chip-group voice-sidebar-chips-vert">
                <button class:active={subtitleMode === 'merged'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'merged'}>每语言一份</button>
                <button class:active={subtitleMode === 'perLine'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'perLine'}>每句一份</button>
                <button class:active={subtitleMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleMode = 'none'}>不导出</button>
              </div>
            </div>
            {#if subtitleMode !== 'none'}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">内容</span>
                <div class="chip-group">
                  <button class:active={subtitleFormat === 'full'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleFormat = 'full'}>含分类</button>
                  <button class:active={subtitleFormat === 'plain'} class="chip chip-sm" disabled={downloading} onclick={() => subtitleFormat = 'plain'}>纯文本</button>
                </div>
              </div>
              <label class="voice-toggle">
                <input type="checkbox" bind:checked={exportDetailFiles} disabled={downloading}>
                <span class="voice-toggle-track"><span class="voice-toggle-thumb"></span></span>
                <span class="voice-toggle-label">导出详情文件</span>
              </label>
            {/if}
          </div>
          </div>

          {#if mergeMode === 'none'}
            <div class="voice-sidebar-section">
              <div class="voice-sidebar-heading">文件</div>
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">命名</span>
                <div class="chip-group">
                  <button class:active={namingMode === 'both'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'both'}>分类_台词</button>
                  <button class:active={namingMode === 'category'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'category'}>分类_编号</button>
                  <button class:active={namingMode === 'subtitle'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'subtitle'}>仅台词</button>
                  <button class:active={namingMode === 'original'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'original'}>原始文件名</button>
                  <button class:active={namingMode === 'template'} class="chip chip-sm" disabled={downloading} onclick={() => namingMode = 'template'}>自定义模板</button>
                </div>
              </div>
              {#if namingMode === 'template'}
                <div class="voice-sidebar-row">
                  <input class="voice-template-input" type="text" bind:value={namingTemplate} spellcheck="false" autocomplete="off" placeholder={'{category}_{text}'} disabled={downloading}>
                  <p class="voice-sidebar-hint">{'{category} · {text} · {lang} · {index} · {original}'}</p>
                </div>
              {/if}
              <div class="voice-sidebar-row">
                <span class="voice-sidebar-label">目录</span>
                <div class="chip-group">
                  <button class:active={folderMode === 'none'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'none'}>不建目录</button>
                  <button class:active={folderMode === 'lang'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'lang'}>按语言</button>
                  <button class:active={folderMode === 'category'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'category'}>按分类</button>
                  <button class:active={folderMode === 'chapter'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'chapter'}>按章节</button>
                  <button class:active={folderMode === 'both'} class="chip chip-sm" disabled={downloading} onclick={() => folderMode = 'both'}>语言 / 分类</button>
                </div>
              </div>
            </div>
          {/if}

          <div class="voice-sidebar-section zip-preview-section">
            <div class="zip-preview">
              <div class="zip-preview-head">
                <iconify-icon icon="lucide:archive"></iconify-icon>
                <span>压缩包预览</span>
                {#if zipPlan.audioFiles.length > 0}
                  <span class="zip-preview-meta">{zipPlan.audioFiles.length} 音频 · {zipPlan.textFiles.length} 附属</span>
                {/if}
              </div>
              {#if zipPreviewRows.length === 0}
                <div class="zip-preview-empty">暂无文件预览</div>
              {:else}
                <div class="zip-preview-tree">
                  {#each zipPreviewRows as row (row.key)}
                    <div class="zip-preview-row" class:zip-root={row.kind === 'zip'} class:sample={row.kind === 'file' && row.depth > 0} style="padding-left: {6 + row.depth * 12}px;">
                      <iconify-icon icon={row.kind === 'zip' ? 'lucide:file-archive' : row.kind === 'folder' ? 'lucide:folder' : row.name.endsWith('.txt') ? 'lucide:file-text' : 'lucide:file'}></iconify-icon>
                      <span class="zip-preview-name">{row.name}</span>
                      {#if row.count && row.count > 1}<span class="zip-preview-count">×{row.count}</span>{/if}
                    </div>
                  {/each}
                </div>
              {/if}
            </div>
          </div>
        </aside>
      {/if}

      <!-- Main -->
      <div class="voice-main">
        {#if sectionGroups.length > 1 && status === 'ready'}
          <div class="voice-section-tabs">
            {#each sectionGroups as group, i (i)}
              {@const selectedCount = sectionSelections[i]?.size ?? 0}
              <button class:active={activeSectionIdx === i} class="voice-section-tab" onclick={() => activeSectionIdx = i}>
                <iconify-icon icon="lucide:hash" style="font-size:0.7rem;opacity:0.5;"></iconify-icon>
                {group.title}
                {#if selectedCount > 0}
                  <span class="voice-tab-badge">{selectedCount}</span>
                {/if}
              </button>
            {/each}
          </div>
        {/if}

        <div class="voice-dialog-body">
          {#if status === 'ready' && voiceLines.length > 0}
            <div class="voice-search-bar">
              <div class="voice-search-input-wrap">
                <iconify-icon icon="lucide:search" class="voice-search-icon"></iconify-icon>
                <input class="voice-search-input" type="text" placeholder="搜索台词、分类或文件名..." bind:value={searchQuery} />
                {#if searchQuery}
                  <button class="voice-search-clear" onclick={() => searchQuery = ''} aria-label="清除">
                    <iconify-icon icon="lucide:x"></iconify-icon>
                  </button>
                {/if}
              </div>
              <div class="voice-filter-chips">
                <iconify-icon icon="lucide:filter" style="font-size:0.7rem;color:var(--muted-foreground);margin-right:2px;"></iconify-icon>
                <button class:active={filterHasAudio === 'all'} class="chip chip-sm" onclick={() => filterHasAudio = 'all'}>全部</button>
                {#each voiceLanguages as lang (lang)}
                  <button class:active={filterHasAudio === lang} class="chip chip-sm" onclick={() => filterHasAudio = filterHasAudio === lang ? 'all' : lang}>
                    {langLabels[lang]}
                  </button>
                {/each}
              </div>
              {#if searchQuery || filterHasAudio !== 'all'}
                <span class="voice-search-info">                匹配 {voiceMatchedCount} / {voiceLines.length} 条</span>
              {/if}
            </div>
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
            </div>
          {:else if voiceLines.length === 0}
            <div class="voice-placeholder">
              <iconify-icon icon="lucide:mic-off"></iconify-icon>
              <p>{sectionGroups.length > 0 ? '该章节暂无语音台词数据' : '暂无语音台词数据'}</p>
            </div>
          {:else if groupedVoiceLines.length === 0}
            <div class="voice-placeholder">
              <iconify-icon icon="lucide:search-x"></iconify-icon>
              <p>无匹配结果</p>
            </div>
          {:else}
            {#each groupedVoiceLines as group, i (i)}
              {@const groupSelectable = group.lines.map(l => l.globalIndex).filter(gi => hasAnyAudio(voiceLines[gi]))}
              {@const groupAllSelected = groupSelectable.length > 0 && groupSelectable.every(gi => selectedIndices.has(gi))}
              <div class="voice-group">
                <button class="voice-group-label" disabled={downloading || groupSelectable.length === 0} onclick={() => toggleSelection(groupSelectable)}>
                  <iconify-icon icon={groupAllSelected ? 'lucide:folder-check' : 'lucide:folder'}></iconify-icon>
                  {group.category}
                  <span class="voice-group-count">{group.lines.length}</span>
                </button>
                {#each group.lines as { line, globalIndex } (globalIndex)}
                  {@const activeLang = getTabLang(globalIndex)}
                  {@const lineHasAudio = hasAnyAudio(line)}
                  <div class:selected={selectedIndices.has(globalIndex)} class:voice-line-muted={!lineHasAudio} class:voice-line-highlighted={highlightedLineIndex === globalIndex} class="voice-line" data-voice-line={globalIndex}>
                    {#if lineHasAudio}
                      <button class="voice-line-check" data-search-tour="voice-line" disabled={downloading} onclick={() => toggleSelection([globalIndex])} aria-label="选择" aria-pressed={selectedIndices.has(globalIndex)}>
                        <iconify-icon icon={selectedIndices.has(globalIndex) ? 'lucide:check-square' : 'lucide:square'}></iconify-icon>
                      </button>
                    {:else}
                      <span class="voice-line-check voice-line-check-disabled" title="无可下载音频">
                        <iconify-icon icon="lucide:circle-slash"></iconify-icon>
                      </span>
                    {/if}
                    <div class="voice-line-tabs">
                      {#each voiceLanguages as lang (lang)}
                        {@const text = getText(line, lang)}
                        {#if text || lang === 'cn'}
                          <button class:active={activeLang === lang} class="voice-tab" onclick={() => setTabLang(globalIndex, lang)} title={langLabels[lang]}>
                            {langShort[lang]}
                          </button>
                        {:else}
                          <span class="voice-tab voice-tab-empty">{langShort[lang]}</span>
                        {/if}
                      {/each}
                    </div>
                    <div class="voice-line-text">
                      {#if getText(line, activeLang)}
                        {getText(line, activeLang)}
                      {:else}
                        <span class="text-muted">（无文本）</span>
                      {/if}
                    </div>
                    <AudioPlayButton src={resolvePlaySrc(line, activeLang)} />
                  </div>
                {/each}
              </div>
            {/each}
          {/if}
        </div>

        {#if status === 'ready' && voiceLines.length > 0}
          <div class="voice-footer">
            <button class="btn outline" disabled={downloading || visibleSelectable.length === 0} onclick={() => toggleSelection(visibleSelectable)}>
              <iconify-icon icon={allVisibleSelected ? 'lucide:square' : 'lucide:check-square'} style="margin-right:4px;font-size:0.9rem;"></iconify-icon>
              {allVisibleSelected ? '取消全选' : '全选'}
            </button>
            <span class="voice-footer-info">
              {#if totalSelectedLines === 0}
                未选择台词
              {:else if mergeMode === 'byLang'}
                {totalSelectedLines} 条 · 按语言合并 · {totalAudioFileCount} 段 · {exportFormat === 'wav' ? `WAV ${wavBitDepth}-bit` : 'MP3'}
              {:else if mergeMode === 'all'}
                {totalSelectedLines} 条 · 全部合并 · {totalAudioFileCount} 段 · {exportFormat === 'wav' ? `WAV ${wavBitDepth}-bit` : 'MP3'}
              {:else}
                {totalSelectedLines} 条 · {totalAudioFileCount} 个{exportFormat === 'wav' ? ` WAV ${wavBitDepth}-bit` : ' 文件'}
              {/if}
              {#if downloadProgress}<span class="voice-footer-progress"> · {downloadProgress}</span>{/if}
            </span>
            {#if downloading}
              <button class="btn outline search-action" type="button" onclick={cancelDownload}>取消</button>
            {:else}
              <button class="btn primary search-action" type="button" data-search-tour="voice-download" disabled={totalAudioFileCount === 0} onclick={handleDownload}>
                <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>
                下载
              </button>
            {/if}
          </div>
        {/if}
      </div>
    </div>
  </div>
</dialog>
