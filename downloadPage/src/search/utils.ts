export function toError(error: unknown): Error {
  return error instanceof Error ? error : new Error(String(error));
}

export function formatFileSize(bytes: number, fallback = ''): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return fallback;
  const units = ['B', 'KB', 'MB', 'GB'];
  let size = bytes;
  let unitIndex = 0;
  while (size >= 1024 && unitIndex < units.length - 1) {
    size /= 1024;
    unitIndex += 1;
  }
  return `${size.toFixed(unitIndex === 0 ? 0 : 1)} ${units[unitIndex]}`;
}

const WIKI_FILE_NAMESPACE = /^(?:File|文件|檔案|档案|Image|图像|圖像): */i;

export function stripFileNamespace(title: string): string {
  return title.replace(WIKI_FILE_NAMESPACE, '');
}

export function safeFileName(name: string): string {
  const clean = name.replace(/[\\/:*?"<>|\u0000-\u001f\u007f]/g, '_');
  return !clean || clean === '.' || clean === '..' ? 'file' : clean;
}

export function fileNameFromTitle(title: string): string {
  return safeFileName(stripFileNamespace(title));
}

export function esc(value: unknown): string {
  return String(value || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#039;');
}

export function highlightMatch(text: string, q: string): string {
  const safeText = esc(text);
  const words = q.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').split(/\s+/).filter(Boolean);
  if (words.length === 0) return safeText;
  return safeText.replace(new RegExp(`(${words.join('|')})`, 'gi'), '<mark class="match-mark">$1</mark>');
}

export function categoryDisplayName(category: string): string {
  return category.replace(/^(Category:|分类:)/, '');
}

export function prefersReducedMotion(): boolean {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function'
    && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}
