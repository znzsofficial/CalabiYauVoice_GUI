<script module lang="ts">
  import { fetchWithTimeout } from './searchApi';
  import { categoryDisplayName } from './utils';

  function normalizeCategoryTitle(value: string): string {
    const name = categoryDisplayName(value.trim()).replace(/_/g, ' ').trim();
    return name ? `Category:${name}` : '';
  }

  export async function findNestedCategoryResults(titles: string[], signal: AbortSignal): Promise<ReadonlySet<string>> {
    if (titles.length < 2) return new Set();
    const params = new URLSearchParams({
      action: 'query', prop: 'categories', titles: titles.join('|'), clcategories: titles.join('|'),
      cllimit: 'max', format: 'json', formatversion: '2',
    });
    // At most 20 × 20 direct relationships on one page fit in a single reply.
    const data = await (await fetchWithTimeout(`/api/wiki?${params}`, 8000, signal)).json() as {
      continue?: object;
      query?: { pages?: Array<{ title: string; missing?: boolean; categories?: Array<{ title: string }> }> };
    };
    signal.throwIfAborted();
    if (data.continue || !Array.isArray(data.query?.pages)) throw new Error('分类关系返回不完整');
    const pages = new Map(data.query.pages.filter(page => !page.missing)
      .map(page => [normalizeCategoryTitle(page.title), page]));
    const requested = new Map(titles.map(title => [normalizeCategoryTitle(title), title]));
    if ([...requested.keys()].some(title => !pages.has(title))) {
      throw new Error('分类关系返回不完整');
    }

    const children = new Map<string, string[]>();
    const hasParent = new Set<string>();
    for (const [key, title] of requested) {
      for (const category of pages.get(key)?.categories ?? []) {
        const parent = requested.get(normalizeCategoryTitle(category.title));
        if (!parent || parent === title) continue;
        const siblings = children.get(parent) ?? [];
        siblings.push(title);
        children.set(parent, siblings);
        hasParent.add(title);
      }
    }

    // Hide only categories reachable from another result that remains visible.
    // A closed loop with no visible ancestor stays in the list.
    const queue = titles.filter(title => !hasParent.has(title));
    const nested = new Set<string>();
    for (const parent of queue) {
      for (const title of children.get(parent) ?? []) {
        if (nested.has(title)) continue;
        nested.add(title);
        queue.push(title);
      }
    }
    return nested;
  }
</script>

<script lang="ts">
  import { onMount } from 'svelte';
  import CategoryFileDialog from './CategoryFileDialog.svelte';
  import Lightbox from './Lightbox.svelte';
  import Pagination from './Pagination.svelte';
  import SearchResults from './SearchResults.svelte';
  import {
    downloadBlob, downloadFailuresText, downloadFilesInParallel, downloadFilesZip, fileNameFromTitle, generateZip,
    saveZip, uniqueFileName,
  } from './download';
  import {
    apiErrorMessage, ensureProxyDownloadUrl, fetchCategoryFiles, fetchCategoryMembers,
    fetchPrefixSuggestions, formatFileSize, httpErrorMessage, hydrateSearchResultMetadata,
    mediaFileNameFromUrl, searchWiki, WIKI_BASE,
  } from './searchApi';
  import type { CategoryFile, FileAsset, Suggestion, WikiSearchItem } from './searchApi';
  import type {
    CategoryTree, NamespaceOption, ProfileValue, ResultSelection, SearchResult, SortValue, Status,
  } from './searchTypes';
  import { toError } from './utils';
  import { isAliasSearchEnabled, resolveSearchAlias, setAliasSearchEnabled, type SearchAliasResolution } from '../nav/searchAliases';
  import SearchFilters from './SearchFilters.svelte';
  import { SEARCH_TASKS, initialSearchProfile, searchGuide, searchTask, searchTourSteps } from './searchExperience';
  import SearchBox from './SearchBox.svelte';
  import SearchTour from './SearchTour.svelte';
  import VoiceSubtitlePanel from './panels/VoiceSubtitlePanel.svelte';
  import WikiSearchPanel from './panels/WikiSearchPanel.svelte';
  import CategoryDownloadPanel from './panels/CategoryDownloadPanel.svelte';
  import ExactFileDownloadPanel from './panels/ExactFileDownloadPanel.svelte';

  const PAGE_SIZE = 20;
  const SUGGEST_LIMIT = 8;
  const TOUR_SEEN_KEY = 'calabiyau.search.tour.v1';
  const NS_PRIMARY: NamespaceOption[] = [
    { id: 0, name: '条目' }, { id: 6, name: '文件' }, { id: 14, name: '分类' },
    { id: 10, name: '模板' }, { id: 828, name: '模块' }, { id: 4, name: '项目' }, { id: 2, name: '用户' }
  ];
  const NS_EXTENDED: NamespaceOption[] = [
    { id: 0, name: '条目' }, { id: 1, name: '讨论' }, { id: 2, name: '用户' }, { id: 3, name: '用户讨论' },
    { id: 4, name: '卡拉彼丘' }, { id: 5, name: '卡拉彼丘讨论' }, { id: 6, name: '文件' }, { id: 7, name: '文件讨论' },
    { id: 8, name: 'MediaWiki' }, { id: 9, name: 'MediaWiki讨论' }, { id: 10, name: '模板' }, { id: 11, name: '模板讨论' },
    { id: 12, name: '帮助' }, { id: 13, name: '帮助讨论' }, { id: 14, name: '分类' }, { id: 15, name: '分类讨论' },
    { id: 102, name: '属性' }, { id: 103, name: '属性讨论' }, { id: 106, name: '表单' }, { id: 107, name: '表单讨论' },
    { id: 108, name: '概念' }, { id: 109, name: '概念讨论' }, { id: 112, name: 'smw/schema' }, { id: 113, name: 'smw/schema talk' },
    { id: 114, name: 'Rule' }, { id: 115, name: 'Rule talk' }, { id: 274, name: 'Widget' }, { id: 275, name: 'Widget talk' },
    { id: 828, name: '模块' }, { id: 829, name: '模块讨论' }, { id: 2300, name: 'Topic' }
  ];
  const PROFILE_NS_MAP: Record<'default' | 'images' | 'all', number[]> = { default: [0], images: [6], all: NS_EXTENDED.map(ns => ns.id) };

  const nsNameMap: Record<number, string> = Object.fromEntries(NS_EXTENDED.map(ns => [ns.id, ns.name]));
  type SubmittedSearch = { query: string; requestQuery: string };

  const initialParams = new URLSearchParams(typeof location === 'undefined' ? '' : location.search);
  const initialQuery = initialParams.get('q') ?? '';
  let inputValue = $state(initialQuery);
  let exactFileNames = $state('');
  let exactDownloading = $state(false);
  let submittedSearch = $state<SubmittedSearch | null>(null);
  let query = $derived(submittedSearch?.query ?? '');
  let activeProfile = $state<ProfileValue>(initialSearchProfile(initialParams));
  let guide = $derived(searchGuide(activeProfile));
  let searchMain: HTMLElement | undefined = $state();
  let tourOpen = $state(false);
  let selectedNS = $state([0]) as number[];
  let nsExpanded = $state(false);
  let activeSort = $state('relevance' as SortValue);
  let currentPage = $state(1);
  let totalHits = $state(0);
  let searchModePrefix = $state('');
  let searchRequestId = 0;
  let aliasNotice = $state(null) as SearchAliasResolution | null;
  let aliasSearchEnabled = $state(true);
  let searchAbortController = $state(null) as AbortController | null;
  let status = $state('idle' as Status);
  let errorMessage = $state('');
  let fileDetailsStatus = $state<'idle' | 'loading' | 'error'>('idle');
  let results = $state([]) as SearchResult[];
  let resultSuggestion = $state('');
  let selectedFiles = $state(new Set<string>());
  /** Keep file assets for cross-page download (title -> asset). */
  let selectedFileAssets = $state({} as Record<string, FileAsset>);
  let selectedCategoryResults = $state(new Set<string>());
  let zipDownloading = $state(false);
  let zipProgress = $state('');
  let zipAbortController = $state(null) as AbortController | null;
  let downloadConcurrency = $state(4);
  let lightboxSrc = $state('');
  let lightboxOpen = $state(false);
  let lightboxDownloading = $state(false);
  let lightboxImages = $state([]) as string[];
  let lightboxIndex = $state(-1);
  let categoryDownloading = $state(false);
  let categoryAbortController = $state(null) as AbortController | null;
  let categoryStatusText = $state('');
  let categoryShowAllResults = $state(true);
  let categoryGroupingLoading = $state(false);
  let categoryGroupingError = $state('');
  let categoryGroupingController: AbortController | null = null;
  let nestedCategoryResults = $state<ReadonlySet<string> | null>(null);
  let categoryIncludeSubcats = $state(false);
  let categoryAllResults = $state([]) as SearchResult[];
  let categoryViewController: AbortController | null = null;
  let expandedCategories = $state(new Set<string>());
  let expandedRootCategories = $state(new Set<string>());
  let categorySubcats = $state<Partial<Record<string, string[]>>>({});
  let categorySubcatLoading = $state(new Set<string>());
  let categorySubcatErrors = $state<Partial<Record<string, string>>>({});
  let categoryFilesCache = $state({}) as Record<string, CategoryFile[]>;
  let categoryFileDialogOpen = $state(false);
  let categoryFileDialogTitle = $state('');
  let categoryFileDialogFiles = $state([]) as CategoryFile[];
  let categoryFileDialogLoading = $state(false);
  let categoryFileDialogError = $state('');
  let categoryFileDialogController: AbortController | null = null;
  let categoryFilesInFlight = new Map<string, {
    promise: Promise<CategoryFile[]>;
    controller: AbortController;
    waiters: number;
  }>();
  let nsList = $derived(nsExpanded ? NS_EXTENDED : NS_PRIMARY);
  let totalPages = $derived(Math.ceil(totalHits / PAGE_SIZE));
  let pages = $derived(paginationPages(currentPage, totalPages));
  let fileResults = $derived(results.filter(result => result.ns === 6 && result.file));
  let selectedFilesOnPage = $derived(fileResults.filter(result => selectedFiles.has(result.title)).length);
  let selectedFilesTotal = $derived(selectedFiles.size);
  let fileSelectionEnabled = $derived(activeProfile === 'images' && (fileResults.length > 0 || selectedFilesTotal > 0));
  let categorySearchActive = $derived(isCategorySearchProfile(activeProfile));
  let categoryResults = $derived(results.filter(result => result.ns === 14));
  let selectedCategoriesOnPage = $derived(categoryResults.filter(result => selectedCategoryResults.has(result.title)).length);
  let selectedCategoriesTotal = $derived(selectedCategoryResults.size);
  let categorySelectionEnabled = $derived(categorySearchActive && (categoryResults.length > 0 || selectedCategoriesTotal > 0));
  let voiceSubtitleActive = $derived(activeProfile === 'voiceSubtitle');
  let downloadBusy = $derived(zipDownloading || categoryDownloading || exactDownloading);
  let fileSelection: ResultSelection | undefined = $derived(fileSelectionEnabled ? {
    selected: selectedFiles,
    disabled: downloadBusy,
    onToggle: toggleFileSelection,
  } : undefined);
  let categoryTree: CategoryTree = $derived({
    selection: {
      selected: selectedCategoryResults,
      disabled: downloadBusy,
      onToggle: toggleCategoryResultSelection,
    },
    expanded: expandedCategories,
    expandedRoots: expandedRootCategories,
    keyForTitle: normalizeCategoryTitle,
    children: title => categorySubcats[normalizeCategoryTitle(title)],
    loading: title => categorySubcatLoading.has(normalizeCategoryTitle(title)),
    error: title => categorySubcatErrors[normalizeCategoryTitle(title)],
    onToggleExpanded: toggleCategoryExpanded,
    onToggleRootExpanded: title => toggleCategoryExpanded(title, true),
    onOpenFiles: openCategoryFileDialog,
    onRetrySubcats: ensureCategorySubcats,
  });

  onMount(() => {
    aliasSearchEnabled = isAliasSearchEnabled();
    setProfile(activeProfile);
    if (!initialQuery.trim() && !initialParams.has('mode')) {
      try { tourOpen = localStorage.getItem(TOUR_SEEN_KEY) !== '1'; } catch { /* Help remains available manually. */ }
    }
    return () => {
      abortActiveSearch();
      resetCategoryView();
      for (const entry of categoryFilesInFlight.values()) entry.controller.abort();
      zipAbortController?.abort();
      categoryAbortController?.abort();
    };
  });

  function dismissTour(): void {
    tourOpen = false;
    try { localStorage.setItem(TOUR_SEEN_KEY, '1'); } catch { /* Storage may be disabled. */ }
  }

  function toggleAliasSearch(): void {
    aliasSearchEnabled = !aliasSearchEnabled;
    setAliasSearchEnabled(aliasSearchEnabled);
    if (!aliasSearchEnabled) aliasNotice = null;
  }

  function abortActiveSearch(): void {
    searchAbortController?.abort();
    searchAbortController = null;
    searchRequestId++;
  }

  function clearSelections(): void {
    selectedFiles = new Set();
    selectedFileAssets = {};
    selectedCategoryResults = new Set();
  }

  function setProfile(value: ProfileValue): void {
    if (downloadBusy) return;
    activeProfile = value;
    searchModePrefix = '';
    if (value === 'voiceSubtitle') {
      selectedNS = [0];
      nsExpanded = false;
    } else if (value !== 'advanced' && value !== 'exactFiles') {
      selectedNS = isCategorySearchProfile(value) ? [14] : [...PROFILE_NS_MAP[value]];
      nsExpanded = false;
    }
    if (value === 'voiceSubtitle' || value === 'exactFiles' || !inputValue.trim()) resetSearch();
    else submitSearch(inputValue);
  }

  function isCategorySearchProfile(value: ProfileValue): value is 'voiceCategory' | 'categoryDownload' {
    return value === 'voiceCategory' || value === 'categoryDownload';
  }

  function isBuiltinSearchProfile(value: ProfileValue): value is 'default' | 'images' | 'all' {
    return value === 'default' || value === 'images' || value === 'all';
  }

  function setSort(value: SortValue): void {
    if (downloadBusy || voiceSubtitleActive) return;
    activeSort = value;
    currentPage = 1;
    clearSelections();
    void doSearch();
  }

  function normalizeDownloadConcurrency(): void {
    downloadConcurrency = Math.max(1, Math.min(16, Math.floor(Number(downloadConcurrency) || 1)));
  }

  function setDownloadConcurrency(value: number): void {
    downloadConcurrency = value;
    normalizeDownloadConcurrency();
  }

  function categoryFilesCacheKey(category: string, audioOnly: boolean): string {
    return `${audioOnly ? 'audio' : 'all'}:${category}`;
  }

  function toggleNamespace(id: number): void {
    if (downloadBusy) return;
    selectedNS = selectedNS.includes(id) ? selectedNS.filter(item => item !== id) : [...selectedNS, id];
    currentPage = 1;
    clearSelections();
    void doSearch();
  }

  function toggleAllNamespaces(): void {
    if (downloadBusy) return;
    const allChecked = nsList.every(ns => selectedNS.includes(ns.id));
    selectedNS = allChecked
      ? selectedNS.filter(id => !nsList.some(ns => ns.id === id))
      : Array.from(new Set([...selectedNS, ...nsList.map(ns => ns.id)]));
    currentPage = 1;
    clearSelections();
    void doSearch();
  }

  function buildSearchQuery(value: string, prefix: string): string {
    const q = value.trim();
    if (!q) return '';
    if (q.startsWith('intitle:') || q.startsWith('insource:')) return q;
    return prefix + q;
  }

  function getActiveNSParam(): string {
    if (activeProfile === 'advanced') {
      const ns = selectedNS.filter(id => id >= 0);
      return ns.length > 0 ? ns.join('|') : '0';
    }
    if (categorySearchActive) return '14';
    return isBuiltinSearchProfile(activeProfile) ? PROFILE_NS_MAP[activeProfile].join('|') : '0';
  }

  function clearSearch(): void {
    if (downloadBusy) return;
    inputValue = '';
    resetSearch();
  }

  function resetSearch(): void {
    abortActiveSearch();
    resetCategoryView();
    submittedSearch = null;
    status = 'idle';
    currentPage = 1;
    totalHits = 0;
    results = [];
    resultSuggestion = '';
    errorMessage = '';
    aliasNotice = null;
    resetSearchSelection();
  }

  function fetchSearchSuggestions(value: string, modePrefix: string, signal?: AbortSignal): Promise<Suggestion[]> {
    return fetchPrefixSuggestions({
      search: buildSearchQuery(value, modePrefix),
      limit: SUGGEST_LIMIT,
      namespace: getActiveNSParam(),
      nsNameMap,
      signal,
    });
  }

  function resetSearchSelection(): void {
    clearSelections();
    categoryAllResults = [];
    categoryStatusText = '';
  }

  function resetCategoryView(): void {
    categoryViewController?.abort();
    categoryViewController = null;
    categoryGroupingController?.abort();
    categoryGroupingController = null;
    categoryGroupingLoading = false;
    categoryGroupingError = '';
    nestedCategoryResults = null;
    categoryShowAllResults = true;
    expandedCategories = new Set();
    expandedRootCategories = new Set();
    categorySubcatLoading = new Set();
    categorySubcatErrors = {};
    closeCategoryFileDialog();
  }

  function submitSearch(value: string, skipAlias = false): void {
    const term = value.trim();
    if (voiceSubtitleActive || activeProfile === 'exactFiles' || downloadBusy || !term) return;
    // 别名联想开启且整词命中时，以主词条搜索，其余展开项做相关推荐。
    const alias = aliasSearchEnabled && !skipAlias ? resolveSearchAlias(term) : null;
    inputValue = value;
    // Paging and retries reuse these parameters while the input is being edited.
    submittedSearch = { query: term, requestQuery: buildSearchQuery(alias?.primary ?? term, searchModePrefix) };
    aliasNotice = alias;
    currentPage = 1;
    resetSearchSelection();
    void doSearch();
  }

  /** 别名提示条中的词条已是正式名称，直接搜索，不再做二次别名解析 */
  function searchCanonical(term: string): void {
    submitSearch(term, true);
  }

  async function doSearch(): Promise<void> {
    const submitted = submittedSearch;
    if (!submitted) return;
    const requestProfile = activeProfile;
    const requestCategorySearchActive = isCategorySearchProfile(requestProfile);
    const requestNamespace = getActiveNSParam();
    const requestSort = activeSort;
    const requestPage = currentPage;
    searchAbortController?.abort();
    resetCategoryView();
    if (requestCategorySearchActive) categoryViewController = new AbortController();
    const controller = new AbortController();
    searchAbortController = controller;
    const requestId = ++searchRequestId;
    const signal = controller.signal;
    const isCurrent = () => requestId === searchRequestId && activeProfile === requestProfile && !signal.aborted;
    status = 'loading';
    fileDetailsStatus = 'idle';
    errorMessage = '';
    resultSuggestion = '';

    try {
      const data = await searchWiki({
        search: submitted.requestQuery,
        limit: PAGE_SIZE,
        offset: (requestPage - 1) * PAGE_SIZE,
        namespace: requestNamespace,
        sort: requestSort,
        signal,
      });
      if (!isCurrent()) return;
      const apiErr = apiErrorMessage(data);
      if (apiErr) throw new Error(apiErr);

      const search: WikiSearchItem[] = data.query?.search || [];
      const info = data.query?.searchinfo || {};
      totalHits = info.totalhits || 0;
      resultSuggestion = info.suggestion || '';
      if (search.length === 0) {
        results = [];
        categoryAllResults = [];
        status = 'empty';
        return;
      }

      const nextResults = search.map(normalizeResult);
      if (requestCategorySearchActive) {
        categoryAllResults = nextResults;
        results = nextResults;
        status = 'ready';
        return;
      }

      // Titles and paging are ready; the visible file controls still require a verified asset URL.
      categoryAllResults = [];
      results = nextResults;
      if (requestProfile === 'images') fileDetailsStatus = 'loading';
      status = 'ready';
      await hydrateSearchResultMetadata(search, metadata => {
        if (!isCurrent()) return;
        fileDetailsStatus = 'idle';
        const nextAssets = { ...selectedFileAssets };
        results = results.map(result => {
          const extra = metadata.get(result.title);
          if (!extra) return result;
          if (extra.file && selectedFiles.has(result.title)) nextAssets[result.title] = extra.file;
          return { ...result, ...extra, fileSize: extra.file?.size ? formatFileSize(extra.file.size) : result.fileSize };
        });
        selectedFileAssets = nextAssets;
      }, signal).catch(err => {
        if (!isCurrent()) return;
        if (requestProfile === 'images') fileDetailsStatus = 'error';
        console.warn('[SearchApp] hydrateSearchResultMetadata failed:', err);
      });
    } catch (err) {
      if (!isCurrent()) return;
      const error = toError(err);
      status = 'error';
      errorMessage = error.name === 'AbortError'
        ? '搜索请求超时，请稍后重试'
        : error.message || '搜索出错，请稍后重试';
    } finally {
      if (searchAbortController === controller) searchAbortController = null;
    }
  }

  function subcategoryErrorMessage(error: unknown): string {
    const failure = toError(error);
    if (failure.name === 'AbortError') return '加载子分类超时，请稍后重试';
    return failure.message || '加载子分类失败';
  }

  async function setCategoryShowAllResults(value: boolean): Promise<void> {
    if (downloadBusy || status !== 'ready' || !categoryViewController || !categorySearchActive) return;
    if (value) {
      categoryGroupingController?.abort();
      categoryGroupingController = null;
      categoryGroupingLoading = false;
      categoryGroupingError = '';
      categoryShowAllResults = true;
      results = categoryAllResults;
      return;
    }
    if (categoryGroupingLoading || !categoryShowAllResults) return;
    if (!nestedCategoryResults) {
      const controller = new AbortController();
      categoryGroupingController = controller;
      categoryGroupingError = '';
      categoryGroupingLoading = true;
      try {
        const titles = categoryAllResults.filter(item => item.ns === 14).map(item => item.title);
        const nested = await findNestedCategoryResults(titles, controller.signal);
        if (controller.signal.aborted) return;
        nestedCategoryResults = nested;
      } catch (error) {
        if (!controller.signal.aborted) {
          const failure = toError(error);
          categoryGroupingError = failure.name === 'AbortError'
            ? '分类关系查询超时，请重试' : `无法核对分类关系：${failure.message}`;
        }
        return;
      } finally {
        if (categoryGroupingController === controller) {
          categoryGroupingLoading = false;
          categoryGroupingController = null;
        }
      }
    }
    categoryShowAllResults = false;
    results = categoryAllResults.filter(item => !nestedCategoryResults?.has(item.title));
  }

  function normalizeResult(item: WikiSearchItem, index: number): SearchResult {
    const date = new Date(item.timestamp);
    return {
      ...item,
      categories: [],
      url: WIKI_BASE + encodeURIComponent(item.title.replace(/ /g, '_')),
      nsName: nsNameMap[item.ns] || '',
      dateStr: `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`,
      pageSizeKB: item.size ? formatFileSize(item.size) : '',
      fileSize: '',
      wordCountStr: item.wordcount ? item.wordcount.toLocaleString() : '',
      delay: `${index * 0.03}s`
    };
  }

  function toggleFileSelection(title: string): void {
    if (downloadBusy) return;
    const next = new Set(selectedFiles);
    const nextAssets = { ...selectedFileAssets };
    if (next.has(title)) {
      next.delete(title);
      delete nextAssets[title];
    } else {
      next.add(title);
      const asset = fileResults.find(result => result.title === title)?.file;
      if (asset) nextAssets[title] = asset;
    }
    selectedFiles = next;
    selectedFileAssets = nextAssets;
  }

  function setAllFileSelection(selected: boolean): void {
    if (downloadBusy) return;
    const next = new Set(selectedFiles);
    const nextAssets = { ...selectedFileAssets };
    if (selected) {
      for (const result of fileResults) {
        next.add(result.title);
        if (result.file) nextAssets[result.title] = result.file;
      }
    } else {
      for (const result of fileResults) {
        next.delete(result.title);
        delete nextAssets[result.title];
      }
    }
    selectedFiles = next;
    selectedFileAssets = nextAssets;
  }

  function toggleCategoryResultSelection(title: string): void {
    if (downloadBusy || status !== 'ready' || !categorySearchActive) return;
    const next = new Set(selectedCategoryResults);
    if (next.has(title)) next.delete(title);
    else next.add(title);
    selectedCategoryResults = next;
  }

  function setAllCategoryResultSelection(selected: boolean): void {
    if (downloadBusy || status !== 'ready' || !categorySearchActive) return;
    // Toggle only the current page; keep selections from other pages.
    const next = new Set(selectedCategoryResults);
    if (selected) {
      for (const result of categoryResults) next.add(result.title);
    } else {
      for (const result of categoryResults) next.delete(result.title);
    }
    selectedCategoryResults = next;
  }

  function toggleCategoryExpanded(title: string, root = false): void {
    if (status !== 'ready' || !categorySearchActive) return;
    const next = new Set(root ? expandedRootCategories : expandedCategories);
    const opening = !next.delete(title);
    if (opening) next.add(title);
    if (root) expandedRootCategories = next;
    else expandedCategories = next;
    if (opening) void ensureCategorySubcats(title);
  }

  async function ensureCategorySubcats(title: string): Promise<void> {
    const view = categoryViewController;
    if (!view || status !== 'ready' || !categorySearchActive) return;
    const category = normalizeCategoryTitle(title);
    if (!category || categorySubcatLoading.has(category) || categorySubcats[category] !== undefined) return;
    categorySubcatLoading = new Set([...categorySubcatLoading, category]);
    const nextErrors = { ...categorySubcatErrors };
    delete nextErrors[category];
    categorySubcatErrors = nextErrors;
    try {
      const subcats = await fetchCategoryMembers(category, 14, 'subcat', view.signal);
      if (view.signal.aborted) return;
      categorySubcats = { ...categorySubcats, [category]: subcats };
    } catch (error) {
      if (!view.signal.aborted) {
        categorySubcatErrors = { ...categorySubcatErrors, [category]: subcategoryErrorMessage(error) };
      }
    } finally {
      if (!view.signal.aborted) {
        const done = new Set(categorySubcatLoading);
        done.delete(category);
        categorySubcatLoading = done;
      }
    }
  }

  async function openCategoryFileDialog(category: string): Promise<void> {
    if (status !== 'ready' || !categorySearchActive || !categoryViewController) return;
    closeCategoryFileDialog();
    categoryFileDialogOpen = true;
    categoryFileDialogTitle = category;
    const audioOnly = activeProfile === 'voiceCategory';
    const normalized = normalizeCategoryTitle(category);
    const cacheKey = categoryFilesCacheKey(normalized, audioOnly);
    const cached = categoryFilesCache[cacheKey];
    categoryFileDialogFiles = cached ?? [];
    categoryFileDialogError = '';
    categoryFileDialogLoading = cached === undefined;
    if (cached) return;
    const controller = new AbortController();
    categoryFileDialogController = controller;
    try {
      const files = await getCategoryFilesCached(normalized, audioOnly, controller.signal);
      if (!controller.signal.aborted) categoryFileDialogFiles = files;
    } catch (error) {
      if (!controller.signal.aborted) categoryFileDialogError = toError(error).message || '加载分类文件失败';
    } finally {
      if (categoryFileDialogController === controller) {
        categoryFileDialogController = null;
        categoryFileDialogLoading = false;
      }
    }
  }

  async function getCategoryFilesCached(category: string, audioOnly: boolean, signal: AbortSignal): Promise<CategoryFile[]> {
    signal.throwIfAborted();
    const normalized = normalizeCategoryTitle(category);
    const cacheKey = categoryFilesCacheKey(normalized, audioOnly);
    const cached = categoryFilesCache[cacheKey];
    if (cached) return cached;

    let entry = categoryFilesInFlight.get(cacheKey);
    if (!entry || entry.controller.signal.aborted) {
      const controller = new AbortController();
      const promise = fetchCategoryFiles(normalized, audioOnly, controller.signal)
        .then(files => {
          controller.signal.throwIfAborted();
          categoryFilesCache = { ...categoryFilesCache, [cacheKey]: files };
          return files;
        })
        .finally(() => {
          if (categoryFilesInFlight.get(cacheKey)?.controller === controller) categoryFilesInFlight.delete(cacheKey);
        });
      entry = { promise, controller, waiters: 0 };
      categoryFilesInFlight.set(cacheKey, entry);
    }

    entry.waiters += 1;
    let removeAbortListener: (() => void) | undefined;
    const cancelled = new Promise<never>((_, reject) => {
      const onAbort = () => reject(signal.reason);
      signal.addEventListener('abort', onAbort, { once: true });
      removeAbortListener = () => signal.removeEventListener('abort', onAbort);
      if (signal.aborted) onAbort();
    });
    try {
      const files = await Promise.race([entry.promise, cancelled]);
      signal.throwIfAborted();
      return files;
    } finally {
      removeAbortListener?.();
      entry.waiters -= 1;
      if (entry.waiters === 0 && !categoryFilesCache[cacheKey]) entry.controller.abort();
    }
  }

  function closeCategoryFileDialog(): void {
    categoryFileDialogController?.abort();
    categoryFileDialogController = null;
    categoryFileDialogOpen = false;
    categoryFileDialogTitle = '';
    categoryFileDialogFiles = [];
    categoryFileDialogError = '';
    categoryFileDialogLoading = false;
  }

  async function downloadSelectedFilesZip(): Promise<void> {
    const files = [...selectedFiles].flatMap(title => {
      const asset = selectedFileAssets[title] || fileResults.find(result => result.title === title)?.file;
      return asset ? [{ name: fileNameFromTitle(title), url: asset.url, mime: asset.mime, size: asset.size }] : [];
    });
    if (files.length === 0 || zipDownloading) return;

    zipDownloading = true;
    const controller = new AbortController();
    zipAbortController = controller;
    zipProgress = `准备打包 0/${files.length}`;
    try {
      const result = await downloadFilesZip(files, {
        fileName: `klbq-files-${new Date().toISOString().slice(0, 10)}.zip`,
        concurrency: downloadConcurrency,
        signal: controller.signal,
        onProgress: ({ finished, total, failed }) => {
          zipProgress = failed > 0 ? `正在下载 ${finished}/${total}，失败 ${failed}` : `正在下载 ${finished}/${total}`;
        },
        onPacking: () => zipProgress = '正在生成 ZIP',
      });
      zipProgress = result.failed > 0 ? `已打包 ${result.downloaded} 个文件，${result.failed} 个失败` : '';
    } catch (error) {
      zipProgress = toError(error).message || '打包失败';
    } finally {
      zipDownloading = false;
      zipAbortController = null;
    }
  }

  function cancelSelectedFilesZip(): void {
    zipAbortController?.abort();
    zipProgress = '正在取消...';
  }

  async function expandCategoriesWithSubcats(
    roots: string[],
    signal: AbortSignal,
    onProgress: (done: number, total: number, name: string) => void,
  ): Promise<string[]> {
    const ordered: string[] = [];
    const seen = new Set<string>();
    const queue = roots.map(normalizeCategoryTitle).filter(Boolean);
    let scanned = 0;
    while (queue.length > 0) {
      signal.throwIfAborted();
      const category = queue.shift()!;
      if (seen.has(category)) continue;
      seen.add(category);
      ordered.push(category);
      scanned += 1;
      onProgress(scanned, Math.max(scanned + queue.length, ordered.length), categoryDisplayName(category));

      let subcats = categorySubcats[category];
      if (!subcats) {
        subcats = await fetchCategoryMembers(category, 14, 'subcat', signal);
        signal.throwIfAborted();
        categorySubcats = { ...categorySubcats, [category]: subcats };
      }
      for (const sub of subcats) {
        const normalized = normalizeCategoryTitle(sub);
        if (normalized && !seen.has(normalized)) queue.push(normalized);
      }
    }
    return ordered;
  }

  async function downloadSelectedCategoriesZip(): Promise<void> {
    // Cross-page selections are stored in selectedCategoryResults (titles only).
    const rootCategories = [...selectedCategoryResults];
    if (rootCategories.length === 0 || downloadBusy || status !== 'ready' || !categorySearchActive) return;
    if (categoryGroupingLoading) void setCategoryShowAllResults(true);

    categoryDownloading = true;
    const controller = new AbortController();
    categoryAbortController = controller;
    categoryStatusText = categoryIncludeSubcats
      ? `展开子分类 0/${rootCategories.length}`
      : `准备分类 0/${rootCategories.length}`;
    const audioOnly = activeProfile === 'voiceCategory';
    try {
      const categories = categoryIncludeSubcats
        ? await expandCategoriesWithSubcats(rootCategories, controller.signal, (done, total, name) => {
          categoryStatusText = `展开子分类 ${done}/${total} · ${name}`;
        })
        : [...new Set(rootCategories.map(normalizeCategoryTitle).filter(Boolean))];
      if (controller.signal.aborted) throw new Error('已取消下载');
      if (categories.length === 0) throw new Error('没有可打包的分类');

      categoryStatusText = `准备打包 ${categories.length} 个分类`;
      const zip = await generateZip();
      let totalFiles = 0;
      const seenFileUrls = new Set<string>();
      const allFailures: Array<{ name: string; error: string; category?: string }> = [];
      for (const [index, category] of categories.entries()) {
        if (controller.signal.aborted) throw new Error('已取消下载');
        const displayName = categoryDisplayName(category);
        categoryStatusText = `正在读取 ${displayName} (${index + 1}/${categories.length})`;
        const files = await getCategoryFilesCached(category, audioOnly, controller.signal);
        if (controller.signal.aborted) throw new Error('已取消下载');
        const uniqueFiles = files.filter(file => {
          if (seenFileUrls.has(file.url)) return false;
          seenFileUrls.add(file.url);
          return true;
        });
        if (uniqueFiles.length === 0) continue;
        const folder = zip.folder(fileNameFromTitle(displayName));
        const downloaded = await downloadFilesInParallel(uniqueFiles, downloadConcurrency, progress => {
          categoryStatusText = progress.failed > 0
            ? `正在下载 ${displayName} ${progress.finished}/${progress.total}，失败 ${progress.failed}（分类 ${index + 1}/${categories.length}）`
            : `正在下载 ${displayName} ${progress.finished}/${progress.total}（分类 ${index + 1}/${categories.length}）`;
        }, {
          signal: controller.signal
        });
        if (controller.signal.aborted) throw new Error('已取消下载');
        const usedNames = new Set<string>();
        for (const file of downloaded) {
          if (file.ok) {
            folder?.file(uniqueFileName(file.name, usedNames), file.blob);
            totalFiles += 1;
          } else {
            allFailures.push({ name: file.name, error: file.error, category: displayName });
          }
        }
      }
      if (totalFiles === 0) {
        if (allFailures.length > 0) throw new Error(`下载失败：${allFailures.length} 个文件均无法获取。${allFailures[0].error}`);
        throw new Error(audioOnly ? '选中分类里没有可下载音频' : '选中分类里没有可下载文件');
      }
      if (allFailures.length > 0) zip.file('_download_failed.txt', downloadFailuresText(allFailures));
      categoryStatusText = '正在生成 ZIP';
      const archivePrefix = audioOnly ? 'klbq-voice-categories' : 'klbq-categories';
      await saveZip(zip, `${archivePrefix}-${new Date().toISOString().slice(0, 10)}.zip`, controller.signal);
      categoryStatusText = allFailures.length > 0 ? `已打包 ${totalFiles} 个文件，${allFailures.length} 个失败` : `已打包 ${totalFiles} 个文件`;
    } catch (error) {
      categoryStatusText = controller.signal.aborted ? '已取消下载' : toError(error).message || '分类打包失败';
    } finally {
      categoryDownloading = false;
      categoryAbortController = null;
    }
  }

  function cancelSelectedCategoriesZip(): void {
    categoryAbortController?.abort();
    categoryStatusText = '正在取消...';
  }

  function paginationPages(page: number, total: number): Array<number | '...'> {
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

  function goPage(page: number): void {
    if (downloadBusy) return;
    const nextPage = Math.max(1, Math.min(page, totalPages || 1));
    if (nextPage === currentPage) return;
    currentPage = nextPage;
    // Keep cross-page selections; only the visible page changes.
    void doSearch();
    document.getElementById('results')?.scrollIntoView({ behavior: 'smooth' });
  }

  function clearAllSelections(): void {
    if (downloadBusy) return;
    clearSelections();
  }

  function openLightbox(src: string): void {
    // 图片 profile 下在结果序列内打开，支持 ‹ › 翻页；其它入口（如分类弹窗预览）退化为单张
    const list = activeProfile === 'images'
      ? results.filter(result => result.image).map(result => result.image!.full)
      : [];
    const index = list.indexOf(src);
    lightboxImages = index >= 0 ? list : [src];
    lightboxIndex = index >= 0 ? index : 0;
    lightboxSrc = src;
    lightboxOpen = true;
    document.body.style.overflow = 'hidden';
  }

  function lightboxPrev(): void {
    if (lightboxIndex > 0) {
      lightboxIndex -= 1;
      lightboxSrc = lightboxImages[lightboxIndex];
    }
  }

  function lightboxNext(): void {
    if (lightboxIndex < lightboxImages.length - 1) {
      lightboxIndex += 1;
      lightboxSrc = lightboxImages[lightboxIndex];
    }
  }

  function closeLightbox(): void {
    lightboxOpen = false;
    lightboxSrc = '';
    lightboxImages = [];
    lightboxIndex = -1;
    document.body.style.overflow = '';
  }

  async function downloadLightboxImage(): Promise<void> {
    if (!lightboxSrc || lightboxDownloading) return;

    lightboxDownloading = true;
    const fetchUrl = ensureProxyDownloadUrl(lightboxSrc, 'image-download');
    try {
      const response = await fetch(fetchUrl);
      if (!response.ok) throw new Error(httpErrorMessage(response.status));

      const blob = await response.blob();
      downloadBlob(blob, mediaFileNameFromUrl(lightboxSrc, 'wiki-image'));
    } catch {
      open(lightboxSrc, '_blank', 'noopener,noreferrer');
    } finally {
      lightboxDownloading = false;
    }
  }

</script>

{#snippet resultPagination()}
  {#if pages.length > 0 && status === 'ready'}
    <Pagination {pages} {currentPage} {totalPages} onGoPage={goPage} />
  {/if}
{/snippet}

<header class="header">
  <div class="header-content">
    <a href="/" class="header-back" aria-label="返回下载页"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6"/></svg></a>
    <h1 class="header-title"><img src="/icon.svg" alt="" class="header-logo">卡拉彼丘搜索</h1>
    <div class="header-actions">
      <a class="header-link" href="/nav/" title="前往全站 Wiki 导航目录">
        <iconify-icon icon="lucide:compass" class="ext-icon"></iconify-icon>
        <span>Wiki 导航</span>
      </a>
      <a class="header-link header-source" href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer" aria-label="访问原站" title="前往哔哩哔哩卡拉彼丘官方BWiki">
        <span>访问原站</span>
        <iconify-icon icon="lucide:external-link" class="ext-icon" aria-hidden="true"></iconify-icon>
      </a>
    </div>
  </div>
</header>

<main bind:this={searchMain} class="main">
  <div class="search-controls-shell">
    <nav class="search-task-nav" aria-label="搜索模块">
      {#each SEARCH_TASKS as task (task.profile)}
        {@const active = searchTask(activeProfile) === task.profile}
        <button type="button" class:task-active={active} aria-pressed={active} data-search-tour={active ? 'task' : undefined} disabled={downloadBusy} onclick={() => { if (activeProfile !== task.profile) setProfile(task.profile); }}>
          <iconify-icon icon={task.icon} aria-hidden="true"></iconify-icon><span>{task.title}</span>
        </button>
      {/each}
    </nav>
    <div class="search-task-intro">
      <p>{guide.description}</p>
      <button class="search-tool" type="button" aria-haspopup="dialog" onclick={() => tourOpen = true}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 0 1 5 0c0 1.6-2.5 2-2.5 4M12 17h.01"/></svg>
        使用指引
      </button>
    </div>
    {#if activeProfile !== 'exactFiles'}
      <SearchBox
        bind:value={inputValue}
        bind:modePrefix={searchModePrefix}
        {voiceSubtitleActive}
        suggestionScope={`${activeProfile}:${getActiveNSParam()}`}
        placeholder={guide.placeholder}
        showSearchMode={activeProfile === 'advanced'}
        disabled={downloadBusy}
        {status}
        fetchSuggestions={fetchSearchSuggestions}
        onSubmit={submitSearch}
        onClear={clearSearch}
      />
      {#if !inputValue.trim()}
        <div class="search-task-examples"><span>快捷搜索：</span>{#each guide.examples as example (example)}<button type="button" disabled={downloadBusy} onclick={() => { if (voiceSubtitleActive) inputValue = example; else submitSearch(example); }}>{example}<iconify-icon icon="lucide:arrow-up-left" aria-hidden="true"></iconify-icon></button>{/each}</div>
      {/if}
    {/if}
    <SearchFilters
      {activeProfile}
      {activeSort}
      {selectedNS}
      {nsList}
      {nsExpanded}
      {aliasSearchEnabled}
      disabled={downloadBusy}
      onSetProfile={setProfile}
      onSetSort={setSort}
      onToggleAliasSearch={toggleAliasSearch}
      onToggleNS={toggleNamespace}
      onToggleAllNS={toggleAllNamespaces}
      onToggleNSExpanded={() => { if (!downloadBusy) nsExpanded = !nsExpanded; }}
    />
  </div>

  {#if voiceSubtitleActive}
    <VoiceSubtitlePanel query={inputValue} />
  {:else if activeProfile === 'exactFiles'}
    <ExactFileDownloadPanel concurrency={downloadConcurrency} bind:text={exactFileNames} bind:downloading={exactDownloading} />
  {:else if categorySearchActive}
    <CategoryDownloadPanel
      audioOnly={activeProfile === 'voiceCategory'}
      {status}
      categoryCount={categoryResults.length}
      allCategoryCount={categoryAllResults.length}
      {categoryShowAllResults}
      {categoryGroupingLoading}
      {categoryGroupingError}
      {categoryIncludeSubcats}
      {categorySelectionEnabled}
      {selectedCategoriesOnPage}
      {selectedCategoriesTotal}
      {categoryStatusText}
      {categoryDownloading}
      {downloadConcurrency}
      {aliasNotice}
      onSearchTerm={searchCanonical}
      onSelectPage={setAllCategoryResultSelection}
      onClearAllSelections={clearAllSelections}
      onDownloadCategories={downloadSelectedCategoriesZip}
      onCancelCategories={cancelSelectedCategoriesZip}
      onConcurrencyChange={setDownloadConcurrency}
      onSetCategoryShowAllResults={setCategoryShowAllResults}
      onToggleIncludeSubcats={() => {
        if (!downloadBusy) categoryIncludeSubcats = !categoryIncludeSubcats;
      }}
    >
      <SearchResults {status} {query} {errorMessage} {results} {categoryTree} onRetry={doSearch} />
      {@render resultPagination()}
    </CategoryDownloadPanel>
  {:else}
    <WikiSearchPanel
      assetsMode={activeProfile === 'images'}
      {status}
      {resultSuggestion}
      {totalHits}
      {fileSelectionEnabled}
      {fileDetailsStatus}
      fileCount={fileResults.length}
      {selectedFilesOnPage}
      {selectedFilesTotal}
      {zipProgress}
      {zipDownloading}
      {downloadConcurrency}
      {aliasNotice}
      onSuggestion={submitSearch}
      onSearchTerm={searchCanonical}
      onSelectPage={setAllFileSelection}
      onClearAllSelections={clearAllSelections}
      onDownloadFiles={downloadSelectedFilesZip}
      onRetry={doSearch}
      onCancelFiles={cancelSelectedFilesZip}
      onConcurrencyChange={setDownloadConcurrency}
    >
      <SearchResults
        {status}
        {query}
        {errorMessage}
        {results}
        {fileSelection}
        onRetry={doSearch}
        onOpenLightbox={openLightbox}
        suggestion={resultSuggestion ? { text: resultSuggestion, select: submitSearch } : undefined}
      />
      {@render resultPagination()}
    </WikiSearchPanel>
  {/if}
</main>

{#if tourOpen && searchMain}
  <SearchTour scope={searchMain} steps={searchTourSteps(activeProfile)} onDismiss={dismissTour} />
{/if}

<footer class="footer"><p>数据来源：<a href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer">卡拉彼丘 Wiki<iconify-icon icon="lucide:external-link" aria-hidden="true"></iconify-icon></a></p></footer>

{#if lightboxOpen}
  <Lightbox src={lightboxSrc} downloading={lightboxDownloading} hasPrev={lightboxIndex > 0} hasNext={lightboxIndex < lightboxImages.length - 1} counter={lightboxImages.length > 1 ? `${lightboxIndex + 1} / ${lightboxImages.length}` : ''} onPrev={lightboxPrev} onNext={lightboxNext} onClose={closeLightbox} onDownload={downloadLightboxImage} />
{/if}

  {#if categoryFileDialogOpen}
    <CategoryFileDialog
      title={categoryDisplayName(categoryFileDialogTitle)}
      subtitle={activeProfile === 'voiceCategory' ? '音频文件' : '分类文件'}
      emptyMessage={activeProfile === 'voiceCategory' ? '该分类下没有可下载音频（可能不是语音分类，或音频未挂到此分类）' : '分类内没有可显示文件'}
      files={categoryFileDialogFiles}
      loading={categoryFileDialogLoading}
      error={categoryFileDialogError}
      onClose={closeCategoryFileDialog}
      onPreview={openLightbox}
      onRetry={() => openCategoryFileDialog(categoryFileDialogTitle)}
    />
  {/if}
