<script lang="ts">
  import { onDestroy } from 'svelte';
  import { downloadCancelledText, downloadFilesZip } from '../download';
  import { lookupExactFiles, parseFileNames, retainExactFileMatches, type ExactFileMatch } from '../exactFileLookup';
  import { formatFileSize, toError } from '../utils';

  let { concurrency, text = $bindable(), downloading = $bindable() }: {
    concurrency: number; text: string; downloading: boolean;
  } = $props();
  let names = $derived(parseFileNames(text));
  let matches = $state<ExactFileMatch[]>([]);
  let files = $derived(matches.flatMap(match => match.status === 'found' ? [match.file] : []));
  let totalSize = $derived(formatFileSize(files.reduce((sum, file) => sum + (file.size ?? 0), 0)));
  let lookingUp = $state(false);
  let busy = $derived(lookingUp || downloading);
  let error = $state('');
  let status = $state('');
  let request: AbortController | undefined;
  let submittedText: string | undefined;
  const EXAMPLE_FILES = '香奈美角色曲.mp3\n香奈美角色曲伴奏.mp3\n星绘头像.png';

  onDestroy(() => {
    request?.abort();
    request = undefined;
  });

  function clearResult(): void {
    matches = [];
    error = '';
    status = '';
    submittedText = undefined;
  }

  function fillExample(): void {
    if (busy) return;
    text = EXAMPLE_FILES;
    clearResult();
  }

  function lookupError(failure: Error): string {
    return failure.name === 'AbortError' ? '文件查询超时，请重试' : failure.message;
  }

  function fileIcon(match: ExactFileMatch): string {
    const type = match.status === 'found' ? match.file.mime?.split('/')[0] : undefined;
    switch (type) {
      case 'audio': return 'lucide:file-audio';
      case 'image': return 'lucide:file-image';
      case 'video': return 'lucide:file-video';
      default: return 'lucide:file';
    }
  }

  async function lookup(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    if (request || names.length === 0) return;
    const fresh = submittedText === text;
    const previous = fresh ? matches : [];
    const requested = names;
    submittedText = text;
    error = '';
    const controller = new AbortController();
    request = controller;
    lookingUp = true;
    status = `正在查找 ${requested.length} 个文件…`;
    try {
      const result = await lookupExactFiles(requested, controller.signal, fresh);
      if (request !== controller) return;
      if (!controller.signal.aborted) {
        matches = retainExactFileMatches(result.matches, previous);
        if (result.error) error = lookupError(result.error);
      }
      status = controller.signal.aborted ? '已取消查找' : '';
    } catch (failure) {
      if (request !== controller) return;
      status = controller.signal.aborted ? '已取消查找' : '';
      if (!controller.signal.aborted) error = lookupError(toError(failure));
    } finally {
      if (request === controller) {
        request = undefined;
        lookingUp = false;
      }
    }
  }

  async function download(): Promise<void> {
    if (request || files.length === 0) return;
    const controller = new AbortController();
    request = controller;
    downloading = true;
    status = `正在下载 0/${files.length}`;
    let downloaded = 0;
    const missing = matches.flatMap(match => match.status === 'found' ? [] : [{
      name: match.name,
      error: match.status === 'missing' ? '未找到文件' : match.status === 'invalid' ? '文件名无效' : '未完成查询',
    }]);
    try {
      const result = await downloadFilesZip(files, {
        fileName: '卡丘Wiki素材.zip', concurrency, signal: controller.signal, preferDirect: true, missing,
        onProgress: ({ finished, total, failed }) => {
          if (request !== controller || controller.signal.aborted) return;
          downloaded = finished - failed;
          status = `正在下载 ${finished}/${total}${failed ? ` · ${failed} 个失败` : ''}`;
        },
        onPacking: () => { if (request === controller && !controller.signal.aborted) status = '正在生成 ZIP…'; },
      });
      if (request !== controller) return;
      status = `已打包 ${result.downloaded} 个文件${result.failed ? ` · ${result.failed} 项未能打包` : ''}`;
    } catch (failure) {
      if (request === controller) status = controller.signal.aborted ? downloadCancelledText(downloaded) : toError(failure).message;
    } finally {
      if (request === controller) {
        request = undefined;
        downloading = false;
      }
    }
  }
</script>

<section class="exact-files" aria-label="按文件名批量下载">
  <form onsubmit={lookup}>
    <div class="field-header">
      <label class="field-label" for="exact-file-names">文件名清单</label>
      <button class="search-tool" type="button" disabled={busy} onclick={fillExample}>
        <iconify-icon icon="lucide:file-plus-2" aria-hidden="true"></iconify-icon>
        <span>填入示例</span>
      </button>
    </div>
    <div class="file-editor">
      <textarea id="exact-file-names" data-search-tour="exact-file-names" rows="5" spellcheck="false" autocomplete="off" readonly={busy}
        placeholder="例如：香奈美角色曲.mp3，香奈美角色曲伴奏.mp3" bind:value={text} oninput={clearResult}></textarea>
      <div class="editor-footer">
        <span class="file-count">{names.length} 个文件名</span>
        <div class="field-actions">
          <button class="btn search-action {files.length ? 'outline' : 'primary'}" type="submit" disabled={names.length === 0 || busy}>查找文件</button>
          {#if lookingUp}
            <button class="btn outline search-action" type="button" onclick={() => request?.abort()}>取消查找</button>
          {/if}
        </div>
      </div>
    </div>
    <p class="format-hint">支持换行、逗号或顿号分隔，自动忽略 File: / 文件: 前缀</p>
  </form>

  <p class="activity" role="status">{status}</p>
  {#if error}
    <p class="error" role="alert">
      <iconify-icon icon="lucide:alert-circle" aria-hidden="true"></iconify-icon>
      <span>{error}</span>
    </p>
  {/if}

  {#if matches.length > 0}
    <div class="exact-results">
      <div class="result-header" data-search-tour="exact-file-zip">
        <p role="status"><strong>找到 {files.length}/{matches.length}</strong>{#if totalSize}<span class="result-size"> · {totalSize}</span>{/if}</p>
        {#if downloading}
          <button class="btn outline search-action" type="button" onclick={() => request?.abort()}>取消下载</button>
        {:else}
          <button class="btn primary search-action" type="button" disabled={files.length === 0 || lookingUp} onclick={download}>
            <iconify-icon icon="lucide:download" aria-hidden="true"></iconify-icon>下载 ZIP
          </button>
        {/if}
      </div>
      <ul class="file-list" aria-label="文件匹配结果">
        {#each matches as match (match.name)}
          <li>
            <iconify-icon class="file-icon" icon={fileIcon(match)} aria-hidden="true"></iconify-icon>
            <span class="file-name">{match.name}</span>
            {#if match.status === 'found'}
              <span class="file-meta" class:stale={match.stale} aria-label={match.stale ? '沿用缓存' : '已找到'}>{match.stale ? '沿用缓存' : formatFileSize(match.file.size ?? 0, '已找到')}</span>
            {:else if match.status === 'unresolved'}
              <span class="file-meta unresolved">未完成查询</span>
            {:else}
              <span class="file-meta missing">{match.status === 'invalid' ? '文件名无效' : '未找到'}</span>
            {/if}
          </li>
        {/each}
      </ul>
    </div>
  {/if}
</section>

<style>
  .exact-files {
    width: 100%;
    max-width: var(--search-reading-width);
    color: var(--foreground);
  }

  .field-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    margin-bottom: 6px;
  }

  .field-label {
    display: block;
    margin: 0;
    font-size: .875rem;
    font-weight: 600;
  }

  .format-hint {
    margin: 8px 0 0;
    font-size: 0.75rem;
    line-height: 1.5;
    color: var(--search-secondary-text);
  }

  .file-editor {
    background: var(--card);
    border: 1px solid var(--search-field-border);
    border-radius: var(--search-field-radius);
  }

  textarea {
    display: block;
    box-sizing: border-box;
    width: 100%;
    min-height: 7.75rem;
    resize: vertical;
    border: 0;
    border-radius: var(--search-field-radius) var(--search-field-radius) 0 0;
    padding: 12px;
    background: transparent;
    color: var(--foreground);
    font: inherit;
    font-size: 1rem;
    line-height: 1.5;
  }

  textarea::placeholder { color: var(--search-secondary-text); }
  textarea:focus-visible {
    outline: 2px solid var(--search-focus);
    outline-offset: -2px;
  }

  .editor-footer, .result-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 8px 16px;
  }

  .editor-footer {
    padding: 8px 12px;
    border-top: 1px solid var(--border);
    border-radius: 0 0 var(--search-field-radius) var(--search-field-radius);
    background: var(--muted);
  }

  .field-actions {
    display: flex;
    justify-content: flex-end;
    flex-wrap: wrap;
    gap: 8px;
    margin-inline-start: auto;
  }

  .file-count, .result-size, .file-meta, .activity {
    color: var(--search-secondary-text);
    font-size: .8125rem;
    font-variant-numeric: tabular-nums;
  }

  .exact-results { margin-top: 24px; }
  .result-header {
    padding-bottom: 8px;
    border-bottom: 1px solid var(--border);
  }

  .result-header p {
    margin: 0;
    font-size: .9375rem;
    font-variant-numeric: tabular-nums;
  }

  .result-header strong { font-weight: 600; }
  .result-header .btn { margin-inline-start: auto; }
  .file-count, .result-size, .file-meta { white-space: nowrap; }

  .file-list {
    list-style: none;
    padding: 0;
    margin: 0;
  }

  .file-list li {
    display: grid;
    grid-template-columns: 1rem minmax(0, 1fr) auto;
    align-items: baseline;
    column-gap: 8px;
    padding: 10px 0;
    border-bottom: 1px solid var(--border);
    line-height: 1.5;
  }

  .file-icon {
    color: var(--search-secondary-text);
    font-size: 1rem;
  }

  .file-name {
    overflow-wrap: anywhere;
    font-size: .875rem;
  }

  .file-meta.stale,
  .file-meta.unresolved {
    padding: 2px 8px;
    border-radius: 999px;
    background: var(--warn-bg);
    color: var(--warn);
    font-size: 0.75rem;
    font-weight: 500;
  }

  .file-meta.missing {
    padding: 2px 8px;
    border-radius: 999px;
    background: var(--danger-bg);
    color: var(--danger);
    font-size: 0.75rem;
    font-weight: 500;
  }

  .activity { margin: 0; }
  .activity:not(:empty) {
    margin: 12px 0 0;
    overflow-wrap: anywhere;
  }

  .error {
    display: flex;
    align-items: center;
    gap: 8px;
    margin: 12px 0 0;
    padding: 10px 12px;
    border: 1px solid color-mix(in oklch, var(--danger) 35%, transparent);
    border-radius: var(--radius-md);
    background: var(--danger-bg);
    color: var(--danger);
    font-size: 0.8125rem;
    font-weight: 500;
    overflow-wrap: anywhere;
  }

  .error iconify-icon {
    font-size: 1rem;
    flex-shrink: 0;
  }
</style>
