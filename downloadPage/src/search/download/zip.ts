import { downloadBlob } from './blob';
import { uniqueFileName } from './names';
import { downloadFailuresText, downloadFilesInParallel, type DownloadFailure, type DownloadProgress } from './queue';
import type { CategoryFile } from '../searchApi';

export async function generateZip() {
  const { default: JSZip } = await import('jszip');
  return new JSZip();
}

export async function saveZip(
  zip: Awaited<ReturnType<typeof generateZip>>,
  fileName: string,
  signal: AbortSignal,
): Promise<void> {
  if (signal.aborted) throw new Error('已取消下载');
  const content = await zip.generateAsync({ type: 'blob' });
  if (signal.aborted) throw new Error('已取消下载');
  downloadBlob(content, fileName);
}

export async function downloadFilesZip(files: CategoryFile[], options: {
  english?: boolean;
  fileName: string;
  concurrency: number;
  signal: AbortSignal;
  preferDirect?: boolean;
  missing?: DownloadFailure[];
  onProgress: (progress: DownloadProgress) => void;
  onPacking: () => void;
}): Promise<{ downloaded: number; failed: number }> {
  if (options.signal.aborted) throw new Error('已取消下载');
  const missing = options.missing ?? [];
  if (files.length === 0 && options.english) throw new Error(missing.length ? `No files to download. Missing or unverified: ${missing.length}.` : 'No files to download');
  if (files.length === 0) throw new Error(missing.length ? `没有可下载文件，${missing.length} 项未找到或未确认` : '没有可下载文件');
  const zip = await generateZip();
  const downloaded = await downloadFilesInParallel(files, options.concurrency, options.onProgress, {
    signal: options.signal, preferDirect: options.preferDirect,
  });
  if (options.signal.aborted) throw new Error('已取消下载');

  const transferFailures = downloaded.filter(file => !file.ok);
  const failures = [...missing, ...transferFailures];
  const successCount = downloaded.length - transferFailures.length;
  if (successCount === 0) throw new Error(options.english ? `Download failed. Items not included: ${failures.length}.` : `下载失败：${failures.length} 项无法打包。${transferFailures[0]?.error || failures[0]?.error || ''}`);
  const usedNames = new Set<string>();
  for (const file of downloaded) if (file.ok) zip.file(uniqueFileName(file.name, usedNames), file.blob);
  if (failures.length > 0) zip.file(uniqueFileName('_download_failed.txt', usedNames), downloadFailuresText(failures, options.english));
  options.onPacking();
  await saveZip(zip, options.fileName, options.signal);
  return { downloaded: successCount, failed: failures.length };
}
