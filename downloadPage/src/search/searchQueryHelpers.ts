import { formatFileSize, WIKI_BASE } from './searchApi';
import type { WikiSearchItem } from './searchApi';
import type { NamespaceOption, ProfileValue, SearchResult } from './searchTypes';
import { categoryDisplayName, toError } from './utils';

export const NS_PRIMARY: NamespaceOption[] = [
  { id: 0, name: '条目' }, { id: 6, name: '文件' }, { id: 14, name: '分类' },
  { id: 10, name: '模板' }, { id: 828, name: '模块' }, { id: 4, name: '项目' }, { id: 2, name: '用户' }
];

export const NS_EXTENDED: NamespaceOption[] = [
  { id: 0, name: '条目' }, { id: 1, name: '讨论' }, { id: 2, name: '用户' }, { id: 3, name: '用户讨论' },
  { id: 4, name: '卡拉彼丘' }, { id: 5, name: '卡拉彼丘讨论' }, { id: 6, name: '文件' }, { id: 7, name: '文件讨论' },
  { id: 8, name: 'MediaWiki' }, { id: 9, name: 'MediaWiki讨论' }, { id: 10, name: '模板' }, { id: 11, name: '模板讨论' },
  { id: 12, name: '帮助' }, { id: 13, name: '帮助讨论' }, { id: 14, name: '分类' }, { id: 15, name: '分类讨论' },
  { id: 102, name: '属性' }, { id: 103, name: '属性讨论' }, { id: 106, name: '表单' }, { id: 107, name: '表单讨论' },
  { id: 108, name: '概念' }, { id: 109, name: '概念讨论' }, { id: 112, name: 'smw/schema' }, { id: 113, name: 'smw/schema talk' },
  { id: 114, name: 'Rule' }, { id: 115, name: 'Rule talk' }, { id: 274, name: 'Widget' }, { id: 275, name: 'Widget talk' },
  { id: 828, name: '模块' }, { id: 829, name: '模块讨论' }, { id: 2300, name: 'Topic' }
];

export const PROFILE_NS_MAP: Record<'default' | 'images' | 'all', number[]> = {
  default: [0],
  images: [6],
  all: NS_EXTENDED.map(ns => ns.id)
};

export const NS_NAME_MAP: Record<number, string> = Object.fromEntries(NS_EXTENDED.map(ns => [ns.id, ns.name]));

export function normalizeCategoryTitle(value: string): string {
  const name = categoryDisplayName(value.trim()).replace(/_/g, ' ').trim();
  return name ? `Category:${name}` : '';
}

export function isCategorySearchProfile(value: ProfileValue): value is 'voiceCategory' | 'categoryDownload' {
  return value === 'voiceCategory' || value === 'categoryDownload';
}

export function isBuiltinSearchProfile(value: ProfileValue): value is 'default' | 'images' | 'all' {
  return value === 'default' || value === 'images' || value === 'all';
}

export function clampDownloadConcurrency(value: unknown): number {
  return Math.max(1, Math.min(16, Math.floor(Number(value) || 1)));
}

export function categoryFilesCacheKey(category: string, audioOnly: boolean): string {
  return `${audioOnly ? 'audio' : 'all'}:${category}`;
}

export function buildSearchQuery(value: string, prefix: string): string {
  const q = value.trim();
  if (!q) return '';
  if (q.startsWith('intitle:') || q.startsWith('insource:')) return q;
  return prefix + q;
}

export function resolveActiveNSParam(activeProfile: ProfileValue, selectedNS: number[]): string {
  if (activeProfile === 'advanced') {
    const ns = selectedNS.filter(id => id >= 0);
    return ns.length > 0 ? ns.join('|') : '0';
  }
  if (isCategorySearchProfile(activeProfile)) return '14';
  return isBuiltinSearchProfile(activeProfile) ? PROFILE_NS_MAP[activeProfile].join('|') : '0';
}

export function subcategoryErrorMessage(error: unknown, english = false): string {
  const failure = toError(error);
  if (english) return failure.name === 'AbortError' ? 'Subcategory request timed out' : 'Could not load subcategories';
  if (failure.name === 'AbortError') return '加载子分类超时，请稍后重试';
  return failure.message || '加载子分类失败';
}

export function normalizeSearchResult(item: WikiSearchItem, index: number): SearchResult {
  const date = new Date(item.timestamp);
  return {
    ...item,
    categories: [],
    url: WIKI_BASE + encodeURIComponent(item.title.replace(/ /g, '_')),
    nsName: NS_NAME_MAP[item.ns] || '',
    dateStr: Number.isFinite(date.getTime())
      ? `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
      : '',
    pageSizeKB: item.size ? formatFileSize(item.size) : '',
    fileSize: '',
    wordCountStr: item.wordcount ? item.wordcount.toLocaleString() : '',
    delay: `${index * 0.03}s`
  };
}

export function paginationPages(page: number, total: number): Array<number | '...'> {
  if (total <= 1) return [];
  const output: Array<number | '...'> = [];
  const start = Math.max(1, page - 2);
  const end = Math.min(total, page + 2);
  if (start > 1) {
    output.push(1);
    if (start > 2) output.push('...');
  }
  for (let item = start; item <= end; item++) output.push(item);
  if (end < total) {
    if (end < total - 1) output.push('...');
    output.push(total);
  }
  return output;
}
