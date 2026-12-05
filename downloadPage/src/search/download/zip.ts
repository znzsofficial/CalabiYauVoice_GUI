import { downloadBlob } from './blob';
import { uniqueFileName } from './names';
import { downloadFailuresText, downloadFilesInParallel, type DownloadProgress } from './queue';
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
  fileName: string;
  concurrency: number;
  signal: AbortSignal;
  preferDirect?: boolean;
  onProgress: (progress: DownloadProgress) => void;
  onPacking: () => void;
}): Promise<{ downloaded: number; failed: number }> {
  const zip = await generateZip();
  const downloaded = await downloadFilesInParallel(files, options.concurrency, options.onProgress, {
    signal: options.signal, preferDirect: options.preferDirect,
  });
  if (options.signal.aborted) throw new Error('已取消下载');

  const failures = downloaded.filter(file => !file.ok);
  const successCount = downloaded.length - failures.length;
  if (successCount === 0) throw new Error(failures.length > 0 ? `下载失败：${failures.length} 个文件均无法获取。${failures[0].error}` : '没有可下载文件');
  const usedNames = new Set<string>();
  for (const file of downloaded) if (file.ok) zip.file(uniqueFileName(file.name, usedNames), file.blob);
  if (failures.length > 0) zip.file(uniqueFileName('_download_failed.txt', usedNames), downloadFailuresText(failures));
  options.onPacking();
  await saveZip(zip, options.fileName, options.signal);
  return { downloaded: successCount, failed: failures.length };
}
