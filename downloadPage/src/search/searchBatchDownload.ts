import {
  downloadFailuresText,
  downloadFilesInParallel,
  generateZip,
  saveZip,
  uniqueFileName,
  type DownloadFailure,
} from './download';
import { fetchCategoryMembers } from './searchApi';
import type { CategoryFileListing } from './searchApi';
import {
  categoryFilesCacheKey,
  normalizeCategoryTitle,
  subcategoryErrorMessage,
} from './searchQueryHelpers';
import { categoryDisplayName, safeFileName } from './utils';
import { WikiBackoffError } from './wikiRequestScheduler';

export interface ExpandCategoriesOptions {
  roots: string[];
  signal: AbortSignal;
  english: boolean;
  failures: DownloadFailure[];
  getCachedSubcats: (category: string) => string[] | undefined;
  getPriorError: (category: string) => string | undefined;
  onSubcatsLoaded: (category: string, subcats: string[], error?: string) => void;
  onProgress: (done: number, total: number, name: string) => void;
}

export async function expandCategoriesWithSubcats(options: ExpandCategoriesOptions): Promise<string[]> {
  const { roots, signal, english, failures, getCachedSubcats, getPriorError, onSubcatsLoaded, onProgress } = options;
  const ordered: string[] = [];
  const seen = new Set<string>();
  const queue = roots.map(normalizeCategoryTitle).filter(Boolean);
  let scanned = 0;
  let blocked = false;

  while (queue.length > 0) {
    signal.throwIfAborted();
    const category = queue.shift()!;
    if (seen.has(category)) continue;
    seen.add(category);
    ordered.push(category);
    scanned += 1;
    onProgress(scanned, Math.max(scanned + queue.length, ordered.length), categoryDisplayName(category));

    let subcats = getCachedSubcats(category);
    const priorError = getPriorError(category);
    if (!subcats || priorError) {
      const name = `${categoryDisplayName(category)}${english ? ' subcategories' : '的子分类'}`;
      if (blocked) {
        failures.push({ name, error: english ? 'Rate limited; subcategories not checked' : '受上游限制，未检查子分类' });
      } else {
        const listing = await fetchCategoryMembers(category, 14, 'subcat', signal, !!priorError);
        signal.throwIfAborted();
        const next = listing.items.map(item => item.title);
        if (listing.error) {
          const message = subcategoryErrorMessage(listing.error, english);
          failures.push({ name, error: message });
          subcats = [...new Set([...(subcats ?? []), ...next])];
          onSubcatsLoaded(category, subcats, message);
          blocked = listing.error instanceof WikiBackoffError;
        } else {
          subcats = next;
          onSubcatsLoaded(category, subcats);
        }
      }
    }
    for (const sub of subcats ?? []) {
      const normalized = normalizeCategoryTitle(sub);
      if (normalized && !seen.has(normalized)) queue.push(normalized);
    }
  }
  return ordered;
}

export interface PackCategoriesZipOptions {
  rootCategories: string[];
  includeSubcats: boolean;
  audioOnly: boolean;
  concurrency: number;
  english: boolean;
  signal: AbortSignal;
  getCachedSubcats: (category: string) => string[] | undefined;
  getPriorSubcatError: (category: string) => string | undefined;
  onSubcatsLoaded: (category: string, subcats: string[], error?: string) => void;
  getCachedFiles: (cacheKey: string) => CategoryFileListing | undefined;
  fetchFiles: (category: string, audioOnly: boolean, signal: AbortSignal) => Promise<CategoryFileListing>;
  onStatus: (text: string) => void;
  onDownloadedCount: (count: number) => void;
}

export async function packCategoriesZip(
  options: PackCategoriesZipOptions
): Promise<{ totalFiles: number; failures: DownloadFailure[] }> {
  const {
    rootCategories,
    includeSubcats,
    audioOnly,
    concurrency,
    english,
    signal,
    getCachedSubcats,
    getPriorSubcatError,
    onSubcatsLoaded,
    getCachedFiles,
    fetchFiles,
    onStatus,
    onDownloadedCount,
  } = options;

  let totalFiles = 0;
  let currentDownloaded = 0;
  const allFailures: DownloadFailure[] = [];

  const categories = includeSubcats
    ? await expandCategoriesWithSubcats({
      roots: rootCategories,
      signal,
      english,
      failures: allFailures,
      getCachedSubcats,
      getPriorError: getPriorSubcatError,
      onSubcatsLoaded,
      onProgress: (done, total, name) => {
        if (!signal.aborted) {
          onStatus(`${english ? 'Expanding subcategories' : '展开子分类'} ${done}/${total}${english ? ': ' : '：'}${name}`);
        }
      },
    })
    : [...new Set(rootCategories.map(normalizeCategoryTitle).filter(Boolean))];

  if (signal.aborted) throw new Error('已取消下载');
  if (categories.length === 0) throw new Error(english ? 'No categories to download' : '没有可打包的分类');

  onStatus(`${english ? 'Preparing ZIP' : '准备打包'} ${categories.length}${english ? ' categories' : ' 个分类'}`);
  const zip = await generateZip();
  const seenFileUrls = new Set<string>();
  const folderNames = new Set<string>();
  let blocked: WikiBackoffError | undefined;

  for (const [index, category] of categories.entries()) {
    signal.throwIfAborted();
    const displayName = categoryDisplayName(category);
    currentDownloaded = 0;
    onDownloadedCount(totalFiles);
    onStatus(`${english ? 'Loading' : '正在读取'} ${displayName} (${index + 1}/${categories.length})`);
    const cached = getCachedFiles(categoryFilesCacheKey(category, audioOnly));
    if (blocked && !cached) {
      allFailures.push({ name: displayName, error: english ? 'Rate limited; category files not loaded' : '受上游限制，未读取分类文件' });
      continue;
    }
    const listing = cached ?? await fetchFiles(category, audioOnly, signal);
    signal.throwIfAborted();
    if (listing.error) {
      allFailures.push({
        name: displayName,
        error: english ? (listing.error.name === 'AbortError' ? 'Category request timed out' : 'Incomplete category listing')
          : `分类文件不完整：${listing.error.name === 'AbortError' ? '请求超时' : listing.error.message}`
      });
      if (listing.error instanceof WikiBackoffError) blocked = listing.error;
    }
    allFailures.push(...listing.missing.map(name => ({ name, category: displayName, error: english ? 'File URL not found' : '未找到文件地址' })));
    const uniqueFiles = listing.items.filter(file => {
      if (seenFileUrls.has(file.url)) return false;
      seenFileUrls.add(file.url);
      return true;
    });
    if (uniqueFiles.length === 0) continue;

    const folder = zip.folder(uniqueFileName(safeFileName(displayName), folderNames));
    const downloaded = await downloadFilesInParallel(uniqueFiles, concurrency, progress => {
      if (signal.aborted) return;
      currentDownloaded = progress.finished - progress.failed;
      onDownloadedCount(totalFiles + currentDownloaded);
      onStatus(
        english
          ? `Downloading ${displayName} ${progress.finished}/${progress.total}${progress.failed ? `, failed: ${progress.failed}` : ''} (category ${index + 1}/${categories.length})`
          : `正在下载 ${displayName} ${progress.finished}/${progress.total}${progress.failed ? `，失败 ${progress.failed}` : ''}（分类 ${index + 1}/${categories.length}）`
      );
    }, {
      signal,
      preferDirect: true,
    });
    if (signal.aborted) throw new Error('已取消下载');
    const usedNames = new Set<string>();
    for (const file of downloaded) {
      if (file.ok) {
        folder?.file(uniqueFileName(file.name, usedNames), file.blob);
        totalFiles += 1;
      } else {
        allFailures.push({ name: file.name, error: file.error, category: displayName });
      }
    }
    currentDownloaded = 0;
    onDownloadedCount(totalFiles);
  }

  if (totalFiles === 0) {
    if (allFailures.length > 0) throw new Error(english ? `No files to pack. Incomplete items: ${allFailures.length}.` : `没有可打包文件，${allFailures.length} 项未完成。${allFailures[0].error}`);
    throw new Error(
      audioOnly
        ? (english ? 'No downloadable audio in the selected categories' : '选中分类里没有可下载音频')
        : (english ? 'No downloadable files in the selected categories' : '选中分类里没有可下载文件')
    );
  }
  if (allFailures.length > 0) zip.file('_download_failed.txt', downloadFailuresText(allFailures, english));
  onStatus(english ? 'Creating ZIP…' : '正在生成 ZIP');
  const archivePrefix = audioOnly ? 'klbq-voice-categories' : 'klbq-categories';
  await saveZip(zip, `${archivePrefix}-${new Date().toISOString().slice(0, 10)}.zip`, signal);
  return { totalFiles, failures: allFailures };
}
