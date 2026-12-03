import { downloadBlob } from './blob';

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
