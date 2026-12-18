<script module lang="ts">
  import { fetchWithTimeout, isStaleWikiResponse } from './searchApi';
  import { categoryDisplayName } from './utils';

  function normalizeCategoryTitle(value: string): string {
    const name = categoryDisplayName(value.trim()).replace(/_/g, ' ').trim();
    return name ? `Category:${name}` : '';
  }

  export async function findNestedCategoryResults(titles: string[], signal: AbortSignal, fresh = false): Promise<ReadonlySet<string>> {
    if (titles.length < 2) return new Set();
    const params = new URLSearchParams({
      action: 'query', prop: 'categories', titles: titles.join('|'), clcategories: titles.join('|'),
      cllimit: 'max', format: 'json', formatversion: '2',
    });
    // At most 20 × 20 direct relationships on one page fit in a single reply.
    const response = await fetchWithTimeout(`/api/wiki?${params}`, 8000, signal, fresh);
    const data = await response.json() as {
      continue?: unknown;
      'query-continue'?: unknown;
      query?: { pages?: Array<{ title: string; missing?: boolean; categories?: Array<{ title: string }> }> };
    };
    signal.throwIfAborted();
    if (data?.continue !== undefined || data?.['query-continue'] !== undefined || isStaleWikiResponse(response) ||
      !Array.isArray(data?.query?.pages)) throw new Error('分类关系返回不完整');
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
  import { transfer } from '../i18n/transfer';
  import { english, gameName, t } from '../i18n/locale';
  import LanguagePicker from '../i18n/LanguagePicker.svelte';
  import { onMount } from 'svelte';
  import Pagination from './Pagination.svelte';
  import SearchResults from './SearchResults.svelte';
  import {
    downloadBlob, downloadCancelledText, downloadFailuresText, downloadFilesInParallel, downloadFilesZip, generateZip,
    downloadUrlWithRetry, saveZip, uniqueFileName, type DownloadFailure,
  } from './download';
  import {
    ensureProxyDownloadUrl, fetchCategoryFiles, fetchCategoryMembers,
    fetchPrefixSuggestions, formatFileSize, hydrateSearchResultMetadata,
    mediaFileNameFromUrl, searchWiki, WIKI_BASE,
  } from './searchApi';
  import type { CategoryFile, CategoryFileListing, CategoryPage, FileAsset, SearchCursor, Suggestion, WikiSearchItem } from './searchApi';
  import type {
    CategoryTree, NamespaceOption, ProfileValue, ResultSelection, SearchResult, SortValue, Status,
  } from './searchTypes';
  import { fileNameFromTitle, prefersReducedMotion, safeFileName, toError } from './utils';
  import { WikiBackoffError } from './wikiRequestScheduler';
  import { claimPreview, releasePreview } from './preview';
  import { lightboxSequence, type LightboxImage } from './lightboxImages';
  import { lazyDialog } from './lazyDialog';
  import { isAliasSearchEnabled, resolveSearchAlias, searchLocalAliases, setAliasSearchEnabled, type SearchAliasResolution } from '../nav/searchAliases';
  import SearchFilters from './SearchFilters.svelte';
  import { SEARCH_TASKS, initialSearchProfile, looksLikeFileListInput, searchGuide, searchTask, searchTourSteps } from './searchExperience';
  import SearchBox from './SearchBox.svelte';
  import VoiceSubtitlePanel from './panels/VoiceSubtitlePanel.svelte';
  import WikiSearchPanel from './panels/WikiSearchPanel.svelte';
  import CategoryDownloadPanel from './panels/CategoryDownloadPanel.svelte';
  import ExactFileDownloadPanel from './panels/ExactFileDownloadPanel.svelte';
  import { readVoiceCatalog } from './voice/voiceData';

  type CategoryFileDialogComponent = typeof import('./CategoryFileDialog.svelte').default;
  type LightboxComponent = typeof import('./Lightbox.svelte').default;
  type SearchTourComponent = typeof import('./SearchTour.svelte').default;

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
  type SubmittedSearch = { query: string; requestQuery: string; profile: ProfileValue };
  type SearchScope = { submitted: SubmittedSearch; profile: ProfileValue; namespace: string; sort: SortValue };

  const initialParams = new URLSearchParams(typeof location === 'undefined' ? '' : location.search);
  const initialQuery = initialParams.get('q') ?? '';
  const voiceCatalogCharacters = readVoiceCatalog().characters;
  let inputValue = $state(initialQuery);
  let rawPastedQuery = $state('');
  let exactFileNames = $state('');
  let exactDownloading = $state(false);
  let submittedSearch = $state<SubmittedSearch | null>(null);
  let query = $derived(submittedSearch?.query ?? '');
  let activeProfile = $state<ProfileValue>(initialSearchProfile(initialParams));
  let guide = $derived(searchGuide(activeProfile, $english));
  let searchMain: HTMLElement | undefined = $state();
  let voicePanel: ReturnType<typeof VoiceSubtitlePanel> | undefined = $state();
  let tourOpen = $state(false);
  let CategoryFileDialogComp = $state<CategoryFileDialogComponent | null>(null);
  let LightboxComp = $state<LightboxComponent | null>(null);
  let SearchTourComp = $state<SearchTourComponent | null>(null);
  const loadCategoryFileDialog = lazyDialog(() => import('./CategoryFileDialog.svelte'));
  const loadLightbox = lazyDialog(() => import('./Lightbox.svelte'));
  const loadSearchTour = lazyDialog(() => import('./SearchTour.svelte'));
  let tourLoadFailed = $state(false);
  let selectedNS = $state([0]) as number[];
  let nsExpanded = $state(false);
  let activeSort = $state('relevance' as SortValue);
  let currentPage = $state(1);
  let totalHits = $state(0);
  let totalPages = $state(0);
  let retryPage = 1;
  let confirmedSearch: SearchScope | undefined;
  const confirmedPages = new Map<number, Set<string>>();
  const searchCursors = new Map<number, SearchCursor>();
  let fixedPageOffsets = true;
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
  let lightboxDownloadError = $state('');
  let lightboxDownload: AbortController | undefined;
  let lightboxImages = $state<LightboxImage[]>([]);
  let lightboxIndex = $state(-1);
  let lightboxRequest = 0;
  let previewFailedUrl = $state('');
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
  let categoryFilesCache = $state({}) as Partial<Record<string, CategoryFileListing>>;
  let categoryFileDialogOpen = $state(false);
  let categoryFileDialogTitle = $state('');
  let categoryFileDialogFiles = $state([]) as CategoryFile[];
  let categoryFileDialogLoading = $state(false);
  let categoryFileDialogError = $state('');
  let categoryDialogRequest = 0;
  let categoryDialogLoadFailed = $state(false);
  let categoryFileDialogMissing = $state(0);
  let categoryFileDialogController: AbortController | null = null;
  let categoryFilesInFlight = new Map<string, {
    promise: Promise<CategoryFileListing>;
    controller: AbortController;
    waiters: number;
  }>();
  let nsList = $derived(nsExpanded ? NS_EXTENDED : NS_PRIMARY);
  const suggestionNamespace = $derived(getActiveNSParam());
  let pages = $derived(paginationPages(currentPage, totalPages));
  let fileResults = $derived(results.filter(result => result.ns === 6 && result.file));
  let selectedFilesOnPage = $derived(fileResults.filter(result => selectedFiles.has(result.title)).length);
  let selectedFilesTotal = $derived(selectedFiles.size);
  let fileSelectionEnabled = $derived(
    activeProfile === 'images' && (fileResults.length > 0 || selectedFilesTotal > 0 || (status === 'ready' && fileDetailsStatus === 'loading'))
  );
  let categorySearchActive = $derived(isCategorySearchProfile(activeProfile));
  let categoryResults = $derived(results.filter(result => result.ns === 14));
  let selectedCategoriesOnPage = $derived(categoryResults.filter(result => selectedCategoryResults.has(result.title)).length);
  let selectedCategoriesTotal = $derived(selectedCategoryResults.size);
  let categorySelectionEnabled = $derived(categorySearchActive && (categoryResults.length > 0 || selectedCategoriesTotal > 0));
  let voiceSubtitleActive = $derived(activeProfile === 'voiceSubtitle');
  let downloadBusy = $derived(zipDownloading || categoryDownloading || exactDownloading);
  let fileListIntentText = $derived.by(() => {
    if (voiceSubtitleActive || activeProfile === 'exactFiles') return '';
    const candidate = rawPastedQuery || inputValue;
    return looksLikeFileListInput(candidate) ? candidate.trim() : '';
  });
  let pivotCharacter = $derived.by((): CategoryPage | null => {
    if (voiceSubtitleActive || activeProfile === 'exactFiles') return null;
    const raw = query.trim();
    if (!raw) return null;
    const alias = aliasSearchEnabled ? aliasNotice ?? resolveSearchAlias(raw) : null;
    const candidates = [raw, ...(alias ? [alias.primary, ...alias.alternates] : [])]
      .map(item => item.trim().toLowerCase())
      .filter(Boolean);
    for (const candidate of candidates) {
      for (const character of voiceCatalogCharacters) {
        const lowerTitle = character.title.toLowerCase();
        const baseTitle = lowerTitle.split('·')[0];
        if (candidate === lowerTitle || candidate === baseTitle) return character;
      }
    }
    const tokens = raw.toLowerCase().split(/\s+/).filter(Boolean);
    for (const character of voiceCatalogCharacters) {
      const lowerTitle = character.title.toLowerCase();
      const baseTitle = lowerTitle.split('·')[0];
      if (tokens.includes(lowerTitle) || tokens.includes(baseTitle)) return character;
      if (lowerTitle.length >= 2 && raw.toLowerCase().startsWith(lowerTitle)) return character;
      if (baseTitle.length >= 2 && raw.toLowerCase().startsWith(baseTitle)) return character;
    }
    return null;
  });
  let errorFallback = $derived.by(() => {
    const raw = query.trim();
    if (!raw) return undefined;
    const localHit = aliasSearchEnabled ? searchLocalAliases(raw, 1)[0]?.canonical : undefined;
    const canonical = pivotCharacter?.title || aliasNotice?.primary || localHit;
    const isSimpleTitle = !searchModePrefix && !/\s|[:：]/.test(raw) && raw.length <= 40;
    const directTitle = canonical || (!categorySearchActive && activeProfile !== 'images' && isSimpleTitle ? raw : '');
    const navTerm = canonical || raw;
    return {
      directTitle: directTitle || undefined,
      directUrl: directTitle ? WIKI_BASE + encodeURIComponent(directTitle.replace(/ /g, '_')) : undefined,
      navUrl: `/nav/?q=${encodeURIComponent(navTerm)}`,
      voiceCharacter: pivotCharacter?.title,
      onPivotVoice: pivotCharacter ? pivotToVoice : undefined,
    };
  });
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
    onRetrySubcats: title => ensureCategorySubcats(title, true),
  });

  onMount(() => {
    aliasSearchEnabled = isAliasSearchEnabled();
    setProfile(activeProfile);
    return () => {
      tourOpen = false;
      abortActiveSearch();
      resetCategoryView();
      for (const entry of categoryFilesInFlight.values()) entry.controller.abort();
      zipAbortController?.abort();
      zipAbortController = null;
      categoryAbortController?.abort();
      categoryAbortController = null;
    };
  });

  async function openTour(): Promise<void> {
    if (tourOpen) return;
    tourLoadFailed = false;
    tourOpen = true;
    if (SearchTourComp) return;
    try {
      SearchTourComp = await loadSearchTour();
    } catch {
      if (tourOpen) tourLoadFailed = true;
      tourOpen = false;
    }
  }

  function dismissTour(): void {
    tourOpen = false;
    try { localStorage.setItem(TOUR_SEEN_KEY, '1'); } catch { /* Storage may be disabled. */ }
  }

  function routeToExactFiles(): void {
    if (downloadBusy || !fileListIntentText) return;
    exactFileNames = fileListIntentText;
    rawPastedQuery = '';
    setProfile('exactFiles');
  }

  function pivotToVoice(charName: string): void {
    if (downloadBusy) return;
    rawPastedQuery = '';
    inputValue = charName;
    setProfile('voiceSubtitle');
  }

  function pivotToImages(charName: string): void {
    if (downloadBusy) return;
    rawPastedQuery = '';
    inputValue = charName;
    setProfile('images');
  }

  function pivotToCategory(charName: string): void {
    if (downloadBusy) return;
    rawPastedQuery = '';
    inputValue = charName;
    setProfile('categoryDownload');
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
    tourOpen = false;
    tourLoadFailed = false;
    activeProfile = value;
    searchModePrefix = '';
    rawPastedQuery = '';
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
    if (downloadBusy || voiceSubtitleActive || value === activeSort) return;
    activeSort = value;
    clearSelections();
    void doSearch(false, 1);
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
    clearSelections();
    void doSearch(false, 1);
  }

  function toggleAllNamespaces(): void {
    if (downloadBusy) return;
    const allChecked = nsList.every(ns => selectedNS.includes(ns.id));
    selectedNS = allChecked
      ? selectedNS.filter(id => !nsList.some(ns => ns.id === id))
      : Array.from(new Set([...selectedNS, ...nsList.map(ns => ns.id)]));
    clearSelections();
    void doSearch(false, 1);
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
    rawPastedQuery = '';
    resetSearch();
  }

  function resetSearch(): void {
    abortActiveSearch();
    resetCategoryView();
    closeLightbox();
    confirmedSearch = undefined;
    confirmedPages.clear();
    searchCursors.clear();
    fixedPageOffsets = true;
    submittedSearch = null;
    status = 'idle';
    currentPage = 1;
    totalHits = 0;
    totalPages = 0;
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
    zipProgress = '';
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
    if (!categoryFileDialogOpen) closeLightbox();
    closeCategoryFileDialog();
  }

  function submitSearch(value: string, skipAlias = false): void {
    const term = value.trim();
    if (voiceSubtitleActive || activeProfile === 'exactFiles' || downloadBusy || !term) return;
    rawPastedQuery = '';
    // 别名联想开启且整词命中时，以主词条搜索，其余展开项做相关推荐。
    const alias = aliasSearchEnabled && !skipAlias ? resolveSearchAlias(term) : null;
    inputValue = value;
    // Paging and retries reuse these parameters while the input is being edited.
    const requestQuery = buildSearchQuery(alias?.primary ?? term, searchModePrefix);
    const repeat = submittedSearch?.profile === activeProfile && submittedSearch.query === term && submittedSearch.requestQuery === requestQuery;
    if (!repeat) submittedSearch = { query: term, requestQuery, profile: activeProfile };
    aliasNotice = alias;
    if (!repeat || confirmedSearch?.profile !== activeProfile) resetSearchSelection();
    void doSearch(repeat, 1);
  }

  /** 别名提示条中的词条已是正式名称，直接搜索，不再做二次别名解析 */
  function searchCanonical(term: string): void {
    submitSearch(term, true);
  }

  function retrySearch(): void {
    if (!downloadBusy) void doSearch(true, retryPage);
  }

  async function doSearch(fresh = false, requestPage = currentPage): Promise<void> {
    const submitted = submittedSearch;
    if (!submitted) return;
    const requestProfile = activeProfile;
    const requestCategorySearchActive = isCategorySearchProfile(requestProfile);
    const requestNamespace = getActiveNSParam();
    const requestSort = activeSort;
    const sameSearch = confirmedSearch?.submitted === submitted && confirmedSearch.profile === requestProfile &&
      confirmedSearch.namespace === requestNamespace && confirmedSearch.sort === requestSort;
    if (!sameSearch) {
      confirmedSearch = undefined;
      confirmedPages.clear();
      searchCursors.clear();
      fixedPageOffsets = true;
      results = [];
      categoryAllResults = [];
      totalHits = 0;
      totalPages = 0;
      resultSuggestion = '';
    }
    const previousResults = sameSearch && requestPage === currentPage ? new Map(results.map(row => [row.title, row])) : undefined;
    retryPage = requestPage;
    searchAbortController?.abort();
    resetCategoryView();
    closeLightbox();
    if (requestCategorySearchActive) categoryViewController = new AbortController();
    const controller = new AbortController();
    searchAbortController = controller;
    const requestId = ++searchRequestId;
    const signal = controller.signal;
    const isCurrent = () => requestId === searchRequestId && activeProfile === requestProfile && !signal.aborted;
    status = 'loading';
    fileDetailsStatus = 'idle';
    errorMessage = '';
    try {
      const cursor = searchCursors.get(requestPage);
      const data = await searchWiki({
        search: submitted.requestQuery,
        limit: PAGE_SIZE,
        offset: cursor?.offset ?? (requestPage - 1) * PAGE_SIZE,
        continueToken: cursor?.token,
        namespace: requestNamespace,
        sort: requestSort,
        signal,
        fresh,
      });
      if (!isCurrent()) return;
      if (data.next && (fixedPageOffsets ? data.next.offset !== requestPage * PAGE_SIZE
        : searchCursors.get(requestPage + 1)?.offset !== data.next.offset)) {
        // Short pages can advance by less than PAGE_SIZE. Later page numbers must
        // follow the returned offsets rather than skipping an unvisited range.
        fixedPageOffsets = false;
        for (const page of searchCursors.keys()) if (page > requestPage) searchCursors.delete(page);
        for (const page of confirmedPages.keys()) if (page > requestPage) confirmedPages.delete(page);
      }
      const otherTitles = new Set<string>();
      for (const [page, titles] of confirmedPages) if (page !== requestPage) for (const title of titles) otherTitles.add(title);
      const search = data.query.search.filter(row => !otherTitles.has(row.title));
      const { searchinfo: info } = data.query;
      if (!search.length && (requestPage > 1 || data.query.search.length > 0)) {
        throw new Error('该页没有返回新结果，搜索分页未完成');
      }
      currentPage = requestPage;
      totalHits = info.totalhits;
      if (data.next) searchCursors.set(requestPage + 1, data.next);
      totalPages = !data.next ? requestPage : fixedPageOffsets
        ? Math.max(requestPage + 1, Math.ceil(totalHits / PAGE_SIZE)) : Math.max(...searchCursors.keys());
      resultSuggestion = info.suggestion || '';
      errorMessage = data.pagingError || (search.length < data.query.search.length ? 'Wiki 搜索返回了其他页的重复结果' : '');
      if (search.length === 0) {
        confirmedSearch = undefined;
        confirmedPages.clear();
        results = [];
        categoryAllResults = [];
        status = 'empty';
        return;
      }

      confirmedSearch = { submitted, profile: requestProfile, namespace: requestNamespace, sort: requestSort };
      confirmedPages.set(requestPage, new Set(search.map(row => row.title)));
      const nextResults = search.map((row, index) => {
        const old = previousResults?.get(row.title);
        return { ...normalizeResult(row, index), categories: old?.categories ?? [],
          file: old?.file, image: old?.image, fileSize: old?.fileSize ?? '' };
      });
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
          if ('file' in extra && selectedFiles.has(result.title)) {
            if (extra.file) nextAssets[result.title] = extra.file;
            else delete nextAssets[result.title];
          }
          return { ...result, ...extra, fileSize: 'file' in extra ? formatFileSize(extra.file?.size ?? 0) : result.fileSize };
        });
        selectedFileAssets = nextAssets;
      }, signal, fresh).catch(err => {
        if (!isCurrent()) return;
        if (requestProfile === 'images') fileDetailsStatus = 'error';
        console.warn('[SearchApp] hydrateSearchResultMetadata failed:', err);
      });
    } catch (err) {
      if (!isCurrent()) return;
      const error = toError(err);
      status = results.length > 0 ? 'ready' : 'error';
      if (status === 'ready' && requestProfile === 'images') fileDetailsStatus = 'idle';
      errorMessage = error.name === 'AbortError'
        ? ($english ? 'Search timed out. Try again.' : '搜索请求超时，请稍后重试')
        : error.message || ($english ? 'Search failed. Try again.' : '搜索出错，请稍后重试');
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
      const fresh = !!categoryGroupingError;
      categoryGroupingError = '';
      categoryGroupingLoading = true;
      try {
        const titles = categoryAllResults.filter(item => item.ns === 14).map(item => item.title);
        const nested = await findNestedCategoryResults(titles, controller.signal, fresh);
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
      dateStr: Number.isFinite(date.getTime()) ? `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}` : '',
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

  async function ensureCategorySubcats(title: string, fresh = false): Promise<void> {
    const view = categoryViewController;
    if (!view || status !== 'ready' || !categorySearchActive) return;
    const category = normalizeCategoryTitle(title);
    if (!category || categorySubcatLoading.has(category) || (!fresh && categorySubcats[category] !== undefined)) return;
    categorySubcatLoading = new Set([...categorySubcatLoading, category]);
    try {
      const listing = await fetchCategoryMembers(category, 14, 'subcat', view.signal, fresh);
      if (view.signal.aborted) return;
      const subcats = listing.items.map(item => item.title);
      categorySubcats = { ...categorySubcats, [category]: listing.error
        ? [...new Set([...(categorySubcats[category] ?? []), ...subcats])] : subcats };
      if (listing.error) throw listing.error;
      const nextErrors = { ...categorySubcatErrors };
      delete nextErrors[category];
      categorySubcatErrors = nextErrors;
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

  async function openCategoryFileDialog(category: string, fresh = false): Promise<void> {
    if (status !== 'ready' || !categorySearchActive || !categoryViewController) return;
    if (!CategoryFileDialogComp) {
      const request = ++categoryDialogRequest;
      categoryDialogLoadFailed = false;
      try {
        const component = await loadCategoryFileDialog();
        if (request !== categoryDialogRequest) return;
        CategoryFileDialogComp = component;
      } catch {
        if (request === categoryDialogRequest) categoryDialogLoadFailed = true;
        return;
      }
    }
    if (fresh) categoryFileDialogController?.abort();
    else closeCategoryFileDialog();
    categoryFileDialogOpen = true;
    categoryFileDialogTitle = category;
    const audioOnly = activeProfile === 'voiceCategory';
    const normalized = normalizeCategoryTitle(category);
    const cacheKey = categoryFilesCacheKey(normalized, audioOnly);
    const cached = categoryFilesCache[cacheKey];
    if (!fresh && cached) {
      categoryFileDialogFiles = cached.items;
      categoryFileDialogMissing = cached.missing.length;
      return;
    }
    categoryFileDialogError = '';
    categoryFileDialogLoading = true;
    const controller = new AbortController();
    categoryFileDialogController = controller;
    try {
      const listing = await getCategoryFilesCached(normalized, audioOnly, controller.signal, fresh);
      if (controller.signal.aborted) return;
      categoryFileDialogMissing = listing.missing.length;
      if (listing.error) {
        categoryFileDialogFiles = [...new Map([...categoryFileDialogFiles, ...listing.items].map(file => [file.name, file])).values()];
        categoryFileDialogError = listing.error.name === 'AbortError' ? '加载分类文件超时，请重试' : listing.error.message;
      } else categoryFileDialogFiles = listing.items;
    } catch (error) {
      if (!controller.signal.aborted) categoryFileDialogError = toError(error).message || '加载分类文件失败';
    } finally {
      if (categoryFileDialogController === controller) {
        categoryFileDialogController = null;
        categoryFileDialogLoading = false;
      }
    }
  }

  async function getCategoryFilesCached(category: string, audioOnly: boolean, signal: AbortSignal, fresh = false): Promise<CategoryFileListing> {
    signal.throwIfAborted();
    const normalized = normalizeCategoryTitle(category);
    const cacheKey = categoryFilesCacheKey(normalized, audioOnly);
    const cached = categoryFilesCache[cacheKey];
    if (cached && !fresh) return cached;

    const requestKey = fresh ? `fresh:${cacheKey}` : cacheKey;
    let entry = categoryFilesInFlight.get(requestKey);
    if (!entry || entry.controller.signal.aborted) {
      const controller = new AbortController();
      const promise = fetchCategoryFiles(normalized, audioOnly, controller.signal, fresh)
        .then(listing => {
          controller.signal.throwIfAborted();
          if (!listing.error && (fresh || !categoryFilesCache[cacheKey])) {
            categoryFilesCache = { ...categoryFilesCache, [cacheKey]: listing };
          }
          return listing;
        })
        .finally(() => {
          if (categoryFilesInFlight.get(requestKey)?.controller === controller) categoryFilesInFlight.delete(requestKey);
        });
      entry = { promise, controller, waiters: 0 };
      categoryFilesInFlight.set(requestKey, entry);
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
      if (entry.waiters === 0 && categoryFilesInFlight.get(requestKey) === entry) entry.controller.abort();
    }
  }

  function closeCategoryFileDialog(): void {
    categoryDialogRequest++;
    categoryDialogLoadFailed = false;
    if (categoryFileDialogOpen) closeLightbox();
    categoryFileDialogController?.abort();
    categoryFileDialogController = null;
    categoryFileDialogOpen = false;
    categoryFileDialogTitle = '';
    categoryFileDialogFiles = [];
    categoryFileDialogError = '';
    categoryFileDialogMissing = 0;
    categoryFileDialogLoading = false;
  }

  async function downloadSelectedFilesZip(): Promise<void> {
    if (downloadBusy || selectedFiles.size === 0) return;
    const missing: DownloadFailure[] = [];
    const files = [...selectedFiles].flatMap(title => {
      const asset = selectedFileAssets[title] || fileResults.find(result => result.title === title)?.file;
      const name = fileNameFromTitle(title);
      if (asset) return [{ name, url: asset.url, mime: asset.mime, size: asset.size }];
      missing.push({ name, error: '未找到文件地址' });
      return [];
    });

    zipDownloading = true;
    const controller = new AbortController();
    zipAbortController = controller;
    zipProgress = `${$english ? "Preparing ZIP" : "准备打包"} 0/${files.length}`;
    let downloaded = 0;
    try {
      const result = await downloadFilesZip(files, {
        fileName: `klbq-files-${new Date().toISOString().slice(0, 10)}.zip`,
        concurrency: downloadConcurrency,
        signal: controller.signal,
        preferDirect: true,
        missing,
        onProgress: ({ finished, total, failed }) => {
          if (zipAbortController !== controller || controller.signal.aborted) return;
          downloaded = finished - failed;
          zipProgress = $transfer.downloading(finished, total, failed);
        },
        onPacking: () => { if (zipAbortController === controller && !controller.signal.aborted) zipProgress = ($english ? 'Creating ZIP…' : '正在生成 ZIP'); },
      });
      if (zipAbortController === controller) zipProgress = $transfer.packed(result.downloaded, result.failed);
    } catch (error) {
      if (zipAbortController === controller) zipProgress = controller.signal.aborted
        ? downloadCancelledText(downloaded) : toError(error).message || ($english ? 'Could not create ZIP' : '打包失败');
    } finally {
      if (zipAbortController === controller) {
        zipDownloading = false;
        zipAbortController = null;
      }
    }
  }

  function cancelSelectedFilesZip(): void {
    if (!zipAbortController) return;
    zipAbortController.abort();
    zipProgress = ($english ? 'Canceling…' : '正在取消...');
  }

  async function expandCategoriesWithSubcats(
    roots: string[],
    signal: AbortSignal,
    failures: DownloadFailure[],
    onProgress: (done: number, total: number, name: string) => void,
  ): Promise<string[]> {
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

      let subcats = categorySubcats[category];
      const priorError = categorySubcatErrors[category];
      if (!subcats || priorError) {
        const name = `${categoryDisplayName(category)}${$english ? ' subcategories' : '的子分类'}`;
        if (blocked) {
          failures.push({ name, error: '受上游限制，未检查子分类' });
        } else {
          const listing = await fetchCategoryMembers(category, 14, 'subcat', signal, !!priorError);
          signal.throwIfAborted();
          const next = listing.items.map(item => item.title);
          const errors = { ...categorySubcatErrors };
          if (listing.error) {
            const message = subcategoryErrorMessage(listing.error);
            failures.push({ name, error: message });
            errors[category] = message;
            subcats = [...new Set([...(subcats ?? []), ...next])];
            blocked = listing.error instanceof WikiBackoffError;
          } else {
            delete errors[category];
            subcats = next;
          }
          categorySubcats = { ...categorySubcats, [category]: subcats };
          categorySubcatErrors = errors;
        }
      }
      for (const sub of subcats ?? []) {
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
      ? `${$english ? "Expanding subcategories" : "展开子分类"} 0/${rootCategories.length}`
      : `${$english ? "Preparing categories" : "准备分类"} 0/${rootCategories.length}`;
    const audioOnly = activeProfile === 'voiceCategory';
    let totalFiles = 0;
    let currentDownloaded = 0;
    const allFailures: DownloadFailure[] = [];
    try {
      const categories = categoryIncludeSubcats
        ? await expandCategoriesWithSubcats(rootCategories, controller.signal, allFailures, (done, total, name) => {
          if (categoryAbortController === controller && !controller.signal.aborted) categoryStatusText = `${$english ? "Expanding subcategories" : "展开子分类"} ${done}/${total}${$english ? ': ' : '：'}${name}`;
        })
        : [...new Set(rootCategories.map(normalizeCategoryTitle).filter(Boolean))];
      if (controller.signal.aborted) throw new Error('已取消下载');
      if (categories.length === 0) throw new Error(($english ? 'No categories to download' : '没有可打包的分类'));

      categoryStatusText = `${$english ? "Preparing ZIP" : "准备打包"} ${categories.length}${$english ? " categories" : " 个分类"}`;
      const zip = await generateZip();
      const seenFileUrls = new Set<string>();
      const folderNames = new Set<string>();
      let blocked: WikiBackoffError | undefined;
      for (const [index, category] of categories.entries()) {
        controller.signal.throwIfAborted();
        const displayName = categoryDisplayName(category);
        currentDownloaded = 0;
        categoryStatusText = `${$english ? "Loading" : "正在读取"} ${displayName} (${index + 1}/${categories.length})`;
        const cached = categoryFilesCache[categoryFilesCacheKey(category, audioOnly)];
        if (blocked && !cached) {
          allFailures.push({ name: displayName, error: '受上游限制，未读取分类文件' });
          continue;
        }
        const listing = cached ?? await getCategoryFilesCached(category, audioOnly, controller.signal);
        controller.signal.throwIfAborted();
        if (listing.error) {
          allFailures.push({ name: displayName, error: `分类文件不完整：${listing.error.name === 'AbortError' ? '请求超时' : listing.error.message}` });
          if (listing.error instanceof WikiBackoffError) blocked = listing.error;
        }
        allFailures.push(...listing.missing.map(name => ({ name, category: displayName, error: '未找到文件地址' })));
        const uniqueFiles = listing.items.filter(file => {
          if (seenFileUrls.has(file.url)) return false;
          seenFileUrls.add(file.url);
          return true;
        });
        if (uniqueFiles.length === 0) continue;
        const folder = zip.folder(uniqueFileName(safeFileName(displayName), folderNames));
        const downloaded = await downloadFilesInParallel(uniqueFiles, downloadConcurrency, progress => {
          if (categoryAbortController !== controller || controller.signal.aborted) return;
          currentDownloaded = progress.finished - progress.failed;
          categoryStatusText = progress.failed > 0
            ? `${$english ? "Downloading" : "正在下载"} ${displayName} ${progress.finished}/${progress.total}，失败 ${progress.failed}（分类 ${index + 1}/${categories.length}）`
            : `${$english ? "Downloading" : "正在下载"} ${displayName} ${progress.finished}/${progress.total}（分类 ${index + 1}/${categories.length}）`;
        }, {
          signal: controller.signal,
          preferDirect: true,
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
        currentDownloaded = 0;
      }
      if (totalFiles === 0) {
        if (allFailures.length > 0) throw new Error(`没有可打包文件，${allFailures.length} 项未完成。${allFailures[0].error}`);
        throw new Error(audioOnly ? ($english ? 'No downloadable audio in the selected categories' : '选中分类里没有可下载音频') : ($english ? 'No downloadable files in the selected categories' : '选中分类里没有可下载文件'));
      }
      if (allFailures.length > 0) zip.file('_download_failed.txt', downloadFailuresText(allFailures));
      categoryStatusText = ($english ? 'Creating ZIP…' : '正在生成 ZIP');
      const archivePrefix = audioOnly ? 'klbq-voice-categories' : 'klbq-categories';
      await saveZip(zip, `${archivePrefix}-${new Date().toISOString().slice(0, 10)}.zip`, controller.signal);
      if (categoryAbortController === controller) categoryStatusText = $transfer.packed(totalFiles, allFailures.length);
    } catch (error) {
      if (categoryAbortController === controller) categoryStatusText = controller.signal.aborted
        ? downloadCancelledText(totalFiles + currentDownloaded) : toError(error).message || ($english ? 'Could not create category ZIP' : '分类打包失败');
    } finally {
      if (categoryAbortController === controller) {
        categoryDownloading = false;
        categoryAbortController = null;
      }
    }
  }

  function cancelSelectedCategoriesZip(): void {
    if (!categoryAbortController) return;
    categoryAbortController.abort();
    categoryStatusText = ($english ? 'Canceling…' : '正在取消...');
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
    // Keep cross-page selections; only the visible page changes.
    void doSearch(false, nextPage);
    document.getElementById('results')?.scrollIntoView({ behavior: prefersReducedMotion() ? 'auto' : 'smooth' });
  }

  function clearAllSelections(): void {
    if (downloadBusy) return;
    clearSelections();
  }

  async function openLightbox(src: string, categoryImage?: LightboxImage): Promise<void> {
    const request = ++lightboxRequest;
    const sequence = lightboxSequence(src, categoryImage, results, activeProfile === 'images');
    previewFailedUrl = '';
    claimPreview(closeLightbox);
    if (!LightboxComp) {
      try {
        const component = await loadLightbox();
        if (request !== lightboxRequest) return;
        LightboxComp = component;
      } catch {
        if (request === lightboxRequest) {
          releasePreview(closeLightbox);
          previewFailedUrl = src;
        }
        return;
      }
    }
    lightboxImages = sequence.images;
    lightboxIndex = sequence.index;
    setLightboxSource(src);
    lightboxOpen = true;
  }

  function setLightboxSource(src: string): void {
    lightboxDownload?.abort();
    lightboxDownload = undefined;
    lightboxDownloading = false;
    lightboxDownloadError = '';
    lightboxSrc = src;
  }

  function lightboxPrev(): void {
    if (lightboxIndex > 0) {
      lightboxIndex -= 1;
      setLightboxSource(lightboxImages[lightboxIndex].full);
    }
  }

  function lightboxNext(): void {
    if (lightboxIndex < lightboxImages.length - 1) {
      lightboxIndex += 1;
      setLightboxSource(lightboxImages[lightboxIndex].full);
    }
  }

  function closeLightbox(): void {
    lightboxRequest++;
    previewFailedUrl = '';
    releasePreview(closeLightbox);
    if (!lightboxOpen) return;
    lightboxOpen = false;
    setLightboxSource('');
    lightboxImages = [];
    lightboxIndex = -1;
  }

  async function downloadLightboxImage(): Promise<void> {
    const src = lightboxSrc;
    if (!src || lightboxDownload) return;
    const controller = new AbortController();
    lightboxDownload = controller;
    lightboxDownloading = true;
    lightboxDownloadError = '';
    const fetchUrl = ensureProxyDownloadUrl(src, 'image-download');
    try {
      const size = lightboxImages[lightboxIndex]?.size;
      const blob = await downloadUrlWithRetry(fetchUrl, { signal: controller.signal }, size);
      if (lightboxDownload === controller) downloadBlob(blob, mediaFileNameFromUrl(src, 'wiki-image'));
    } catch (error) {
      if (lightboxDownload === controller) lightboxDownloadError = error instanceof Error ? error.message : ($english ? 'Image download failed' : '图片下载失败');
    } finally {
      if (lightboxDownload === controller) {
        lightboxDownload = undefined;
        lightboxDownloading = false;
      }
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
    <a href="/" class="header-back" aria-label={$t('assetBackToDownloads')}><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 18-6-6 6-6"/></svg></a>
    <h1 class="header-title"><img src="/icon.svg" alt="" class="header-logo">{$t('searchTitle')}</h1>
    <div class="header-actions">
      <LanguagePicker/>
      <a class="header-link" href="/nav/" title={$t('assetOpenWikiDirectory')}>
        <iconify-icon icon="lucide:compass" class="ext-icon" aria-hidden="true"></iconify-icon>
        <span>{$t('nav')}</span>
      </a>
      <a class="header-link header-source" href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer" aria-label={$t('source')} title={$t('assetOpenTheChineseWiki')}>
        <span>{$t('source')}</span>
        <iconify-icon icon="lucide:external-link" class="ext-icon" aria-hidden="true"></iconify-icon>
      </a>
    </div>
  </div>
</header>

<main bind:this={searchMain} class="main" class:is-centered={!voiceSubtitleActive && (activeProfile === 'exactFiles' || status === 'idle')}>
  <div class="search-controls-shell">
    <nav class="search-task-nav" aria-label={$t('assetSearchTools')}>
      {#each SEARCH_TASKS as task (task.profile)}
        {@const active = searchTask(activeProfile) === task.profile}
        <button type="button" class:task-active={active} aria-pressed={active} data-search-tour={active ? 'task' : undefined} disabled={downloadBusy} onclick={() => { if (activeProfile !== task.profile) setProfile(task.profile); }}>
          <iconify-icon icon={task.icon} aria-hidden="true"></iconify-icon><span>{$t(task.profile)}</span>
        </button>
      {/each}
    </nav>
    <div class="search-task-intro">
      <div class="search-task-intro-copy">
        <p>{guide.description}</p>
        {#if guide.capabilities.length > 0}
          <div class="search-task-caps">
            {#each guide.capabilities as cap (cap)}
              <span class="search-task-cap">{cap}</span>
            {/each}
          </div>
        {/if}
      </div>
      <button class="search-tool" type="button" aria-haspopup="dialog" aria-busy={tourOpen && !SearchTourComp || undefined} onclick={openTour}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M9.5 9.5a2.5 2.5 0 0 1 5 0c0 1.6-2.5 2-2.5 4M12 17h.01"/></svg>
        {tourOpen && !SearchTourComp ? $t('assetOpeningGuide') : $t('assetGuide')}
      </button>
    </div>
    {#if tourLoadFailed}<p class="dialog-load-error" role="alert">{$t('assetCouldNotLoadTheGuideRefresh')}</p>{/if}
    {#if searchTask(activeProfile) === 'images'}
      <div class="task-subnav task-file-modes" role="group" aria-label={$t('assetFindAssets')}>
        <button class:active={!categorySearchActive} aria-pressed={!categorySearchActive} type="button" disabled={downloadBusy} onclick={() => { if (categorySearchActive) setProfile('images'); }}>
          <iconify-icon icon="lucide:file-search" aria-hidden="true"></iconify-icon>{$english ? 'By keyword' : '按关键词找文件'}
        </button>
        <button class:active={categorySearchActive} aria-pressed={categorySearchActive} type="button" disabled={downloadBusy} onclick={() => { if (!categorySearchActive) setProfile('categoryDownload'); }}>
          <iconify-icon icon="lucide:folder-archive" aria-hidden="true"></iconify-icon>{$english ? 'By category' : '按分类下载 ZIP'}
        </button>
      </div>
    {/if}
    {#if activeProfile !== 'exactFiles'}
      <SearchBox
        bind:value={inputValue}
        bind:modePrefix={searchModePrefix}
        {voiceSubtitleActive}
        suggestionScope={`${activeProfile}:${suggestionNamespace}`}
        allowLocalSuggestions={suggestionNamespace.split('|').includes('0')}
        {aliasSearchEnabled}
        placeholder={guide.placeholder}
        {categorySearchActive}
        showSearchMode={activeProfile === 'advanced'}
        disabled={downloadBusy}
        {status}
        fetchSuggestions={fetchSearchSuggestions}
        onSubmit={submitSearch}
        onClear={clearSearch}
        onRawPaste={text => rawPastedQuery = text}
        onUserInput={() => { if (rawPastedQuery) rawPastedQuery = ''; }}
      />
      {#if fileListIntentText}
        <div class="intent-banner" role="status">
          <iconify-icon icon="lucide:file-down" aria-hidden="true"></iconify-icon>
          <span class="intent-banner-copy">{$t('assetFileListDetected')}</span>
          <button class="btn outline intent-banner-action" type="button" disabled={downloadBusy} onclick={routeToExactFiles}>
            <span>{$t('assetUseThisListInFileNames')}</span>
            <iconify-icon icon="lucide:arrow-right" aria-hidden="true"></iconify-icon>
          </button>
        </div>
      {/if}
      {#if !inputValue.trim()}
        <div class="search-task-examples"><span>{$t('examples')}</span>{#each guide.examples as example (example)}<button type="button" disabled={downloadBusy} onclick={() => { if (voiceSubtitleActive) inputValue = example; else submitSearch(example); }}>{$gameName(example)}<iconify-icon icon="lucide:arrow-up-left" aria-hidden="true"></iconify-icon></button>{/each}</div>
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
    <VoiceSubtitlePanel bind:this={voicePanel} query={inputValue} />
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
      {pivotCharacter}
      onSearchTerm={searchCanonical}
      onPivotVoice={pivotToVoice}
      onPivotImages={pivotToImages}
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
      {#if categoryDialogLoadFailed}<p class="dialog-load-error" role="alert">{$t('assetCouldNotOpenCategoryFilesRefresh')}</p>{/if}
      <SearchResults {status} {query} {errorMessage} {results} {categoryTree} fallback={errorFallback} onRetry={retrySearch} />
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
      {pivotCharacter}
      onSuggestion={submitSearch}
      onSearchTerm={searchCanonical}
      onSwitchProfile={setProfile}
      onPivotVoice={pivotToVoice}
      onPivotImages={pivotToImages}
      onPivotCategory={pivotToCategory}
      onSelectPage={setAllFileSelection}
      onClearAllSelections={clearAllSelections}
      onDownloadFiles={downloadSelectedFilesZip}
      onRetry={retrySearch}
      onCancelFiles={cancelSelectedFilesZip}
      onConcurrencyChange={setDownloadConcurrency}
    >
      <SearchResults
        {status}
        {query}
        {errorMessage}
        {results}
        assetsMode={activeProfile === 'images'}
        {previewFailedUrl}
        {fileSelection}
        fallback={errorFallback}
        onRetry={retrySearch}
        onOpenLightbox={openLightbox}
        suggestion={resultSuggestion ? { text: resultSuggestion, select: submitSearch } : undefined}
      />
      {@render resultPagination()}
    </WikiSearchPanel>
  {/if}
</main>

{#if tourOpen && searchMain && SearchTourComp}
  <SearchTourComp scope={searchMain} steps={searchTourSteps(activeProfile, $english)} onPrepareCharacter={() => voicePanel?.prepareVoiceDialog()} onDismiss={dismissTour} />
{/if}

<footer class="footer"><p>{$t('assetSource')}<a href="https://wiki.biligame.com/klbq/" target="_blank" rel="noopener noreferrer">{$t('assetStrinovaWiki')}<iconify-icon icon="lucide:external-link" aria-hidden="true"></iconify-icon></a></p></footer>

{#if lightboxOpen && LightboxComp}
  <LightboxComp
    open={lightboxOpen}
    src={lightboxSrc}
    downloading={lightboxDownloading}
    downloadError={lightboxDownloadError}
    hasPrev={lightboxIndex > 0}
    hasNext={lightboxIndex < lightboxImages.length - 1}
    counter={lightboxImages.length > 1 ? `${lightboxIndex + 1} / ${lightboxImages.length}` : ''}
    onPrev={lightboxPrev}
    onNext={lightboxNext}
    onClose={closeLightbox}
    onDownload={downloadLightboxImage}
  />
{/if}

{#if categoryFileDialogOpen && CategoryFileDialogComp}
  <CategoryFileDialogComp
    {previewFailedUrl}
    title={categoryDisplayName(categoryFileDialogTitle)}
    subtitle={activeProfile === 'voiceCategory' ? $t('assetAudioFiles') : $t('assetCategoryFiles')}
    emptyMessage={activeProfile === 'voiceCategory' ? $t('assetNoDownloadableAudioInThisCategory') : $t('assetNoFilesInThisCategory')}
    files={categoryFileDialogFiles}
    loading={categoryFileDialogLoading}
    error={categoryFileDialogError}
    missing={categoryFileDialogMissing}
    previewOpen={lightboxOpen}
    onClose={closeCategoryFileDialog}
    onPreview={(full, size) => openLightbox(full, { full, size })}
    onRetry={() => openCategoryFileDialog(categoryFileDialogTitle, true)}
  />
{/if}
