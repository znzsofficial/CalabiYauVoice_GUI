import { ensureProxyDownloadUrl, httpErrorMessage, type CategoryFile } from '../searchApi';
import { abortError } from '../wikiRequestScheduler';

export type DownloadProgress = { finished: number; total: number; failed: number; currentName?: string };
export type DownloadedFile = { ok: true; index: number; name: string; blob: Blob } | { ok: false; index: number; name: string; error: string };
export type DownloadRetryOptions = { retries?: number; signal?: AbortSignal };
export type FileQueueOptions = DownloadRetryOptions & { preferDirect?: boolean };

type DownloadErrorBody = { error?: string; upstreamStatus?: number; errorCode?: string };
type DownloadJob = { blocked?: DownloadHttpError };

// Category ZIP exports run one queue per category under the same job signal.
const downloadJobs = new WeakMap<AbortSignal, DownloadJob>();

function isPolicyStatus(status?: number): boolean {
  return status === 403 || status === 429 || status === 567;
}

class DownloadHttpError extends Error {
  constructor(
    readonly status: number,
    readonly retryAfter: string | null,
    readonly upstreamStatus?: number,
    readonly errorCode?: string,
    detail?: string,
  ) {
    const effectiveStatus = upstreamStatus ?? status;
    super(detail || (effectiveStatus === 567 ? 'Wiki 访问被风控拦截，请稍后再试' : httpErrorMessage(effectiveStatus)));
    this.name = 'DownloadHttpError';
    if (this.policyBlocked) {
      const upstream = upstreamStatus !== undefined && upstreamStatus !== status ? `，上游 HTTP ${upstreamStatus}` : '';
      this.message += `（HTTP ${status}${upstream}）`;
    }
  }

  get policyBlocked(): boolean {
    return isPolicyStatus(this.status) || isPolicyStatus(this.upstreamStatus) ||
      this.errorCode === 'wiki_upstream_cooldown' || this.errorCode === 'wiki_upstream_busy';
  }

  get retryable(): boolean {
    return !this.policyBlocked && (this.upstreamStatus ?? this.status) >= 500;
  }
}

async function downloadHttpError(response: Response, job?: DownloadJob): Promise<DownloadHttpError> {
  const retryAfter = response.headers.get('Retry-After');
  const rawError = new DownloadHttpError(response.status, retryAfter);
  // A visible policy status stops other workers immediately, even if the body is still arriving.
  if (job && rawError.policyBlocked) job.blocked ??= rawError;
  if (!response.headers.get('Content-Type')?.toLowerCase().includes('application/json')) {
    void response.body?.cancel().catch(() => {});
    return rawError;
  }

  const body: DownloadErrorBody | null = await response.json().catch(() => null);
  const upstreamStatus = typeof body?.upstreamStatus === 'number' ? body.upstreamStatus : undefined;
  const errorCode = typeof body?.errorCode === 'string' ? body.errorCode : undefined;
  const detail = typeof body?.error === 'string' ? body.error.trim() : undefined;
  const error = new DownloadHttpError(response.status, retryAfter, upstreamStatus, errorCode, detail);
  if (job && error.policyBlocked && (!job.blocked || job.blocked === rawError)) job.blocked = error;
  return error;
}

function delay(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) {
      reject(abortError());
      return;
    }
    const timer = setTimeout(() => {
      signal?.removeEventListener('abort', abort);
      resolve();
    }, ms);
    function abort() {
      clearTimeout(timer);
      reject(abortError());
    }
    signal?.addEventListener('abort', abort, { once: true });
  });
}

export async function downloadUrlWithRetry(url: string, options: DownloadRetryOptions = {}, expectedSize?: number): Promise<Blob> {
  return downloadWithRetry(url, options, expectedSize);
}

async function downloadWithRetry(url: string, options: DownloadRetryOptions, expectedSize?: number, job?: DownloadJob): Promise<Blob> {
  const retries = options.retries ?? 2;
  const signal = options.signal;
  for (let attempt = 0; ; attempt++) {
    if (attempt > 0) await delay(300 * attempt, signal);
    if (signal?.aborted) throw abortError();
    if (job?.blocked) throw job.blocked;
    try {
      const response = await fetch(url, { signal });
      if (!response.ok) throw await downloadHttpError(response, job);
      const blob = await response.blob();
      if (signal?.aborted) throw abortError();
      if (blob.size === 0) throw new Error('空文件');
      if (expectedSize && blob.size !== expectedSize) throw new Error('文件大小与 Wiki 记录不符');
      return blob;
    } catch (error) {
      if (signal?.aborted) throw abortError();
      if (error instanceof DOMException && error.name === 'AbortError') throw error;
      if (error instanceof DownloadHttpError && !error.retryable) throw error;
      if (job?.blocked) throw job.blocked;
      if (!Number.isFinite(retries) || attempt + 1 > retries) throw error;
    }
  }
}

function isMediaCdnUrl(url: string): boolean {
  try {
    const parsed = new URL(url);
    return parsed.origin === 'https://patchwiki.biligame.com' && !parsed.username && !parsed.password;
  } catch {
    return false;
  }
}

async function downloadFile(file: CategoryFile, options: FileQueueOptions, job: DownloadJob): Promise<Blob> {
  if (options.preferDirect && isMediaCdnUrl(file.url)) {
    const controller = new AbortController();
    const abort = () => controller.abort();
    const timer = setTimeout(abort, 20_000);
    options.signal?.addEventListener('abort', abort, { once: true });
    try {
      if (options.signal?.aborted) abort();
      return await downloadWithRetry(file.url, { signal: controller.signal, retries: 0 }, file.size, job);
    } catch (error) {
      if (options.signal?.aborted) throw error;
      if (error instanceof DownloadHttpError && error.policyBlocked) throw error;
      // Browsers may be unable to read a CDN response; the existing proxy is the fallback.
    } finally {
      clearTimeout(timer);
      options.signal?.removeEventListener('abort', abort);
    }
  }
  return downloadWithRetry(ensureProxyDownloadUrl(file.url), options, options.preferDirect ? file.size : undefined, job);
}

async function downloadOneFile(file: CategoryFile, index: number, options: FileQueueOptions, job: DownloadJob): Promise<DownloadedFile> {
  try {
    const blob = await downloadFile(file, options, job);
    return { ok: true, index, name: file.name, blob };
  } catch (error) {
    const message = error instanceof DOMException && error.name === 'AbortError'
      ? '已取消'
      : error instanceof Error ? error.message : '下载失败';
    return { ok: false, index, name: file.name, error: message };
  }
}

export async function downloadFilesInParallel(
  files: CategoryFile[],
  concurrency: number,
  onProgress: (progress: DownloadProgress) => void,
  options: FileQueueOptions = {}
): Promise<DownloadedFile[]> {
  const output: DownloadedFile[] = new Array(files.length);
  const signal = options.signal;
  const job: DownloadJob = (signal && downloadJobs.get(signal)) ?? {};
  if (signal) downloadJobs.set(signal, job);
  let nextIndex = 0;
  let finished = 0;
  let failed = 0;

  function record(result: DownloadedFile): void {
    output[result.index] = result;
    finished += 1;
    if (!result.ok) failed += 1;
    onProgress({ finished, total: files.length, failed, currentName: result.name });
  }

  async function worker(): Promise<void> {
    while (nextIndex < files.length && !signal?.aborted && !job.blocked) {
      const index = nextIndex++;
      record(await downloadOneFile(files[index], index, options, job));
    }
  }

  await Promise.all(Array.from({ length: Math.min(concurrency, files.length) }, () => worker()));
  if (job.blocked) {
    const error = `受上游限制，未开始下载：${job.blocked.message}`;
    while (nextIndex < files.length && !signal?.aborted) {
      const index = nextIndex++;
      record({ ok: false, index, name: files[index].name, error });
    }
  }
  return output.filter(Boolean);
}

export function downloadFailuresText(failures: Array<{ name: string; error: string; category?: string }>): string {
  return [
    '以下文件下载失败：',
    '',
    ...failures.map(file => `- ${file.category ? `[${file.category}] ` : ''}${file.name}: ${file.error}`),
    ''
  ].join('\n');
}
