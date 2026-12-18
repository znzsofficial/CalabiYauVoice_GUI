<script lang="ts">
  import { english } from '../i18n/locale';
  import { t } from '../i18n/locale';
  import { onMount } from 'svelte';
  import { highlightMatch } from './utils';
  import { WIKI_BASE, type Suggestion } from './searchApi';
  import type { Status } from './searchTypes';
  import { readVoiceCatalog } from './voice/voiceData';
  import { searchLocalAliases } from '../nav/searchAliases';
  import { looksLikeFileListInput } from './searchExperience';

  type SuggestionItem = Suggestion & {
    localKind?: 'character' | 'alias';
    aliasHint?: string;
  };

  let {
    value = $bindable(),
    modePrefix = $bindable(),
    voiceSubtitleActive,
    categorySearchActive,
    suggestionScope,
    allowLocalSuggestions,
    aliasSearchEnabled,
    placeholder,
    showSearchMode,
    disabled,
    status,
    onSubmit,
    onClear,
    onRawPaste,
    onUserInput,
    fetchSuggestions,
  }: {
    value: string;
    modePrefix: string;
    voiceSubtitleActive: boolean;
    categorySearchActive: boolean;
    suggestionScope: string;
    allowLocalSuggestions: boolean;
    aliasSearchEnabled: boolean;
    placeholder: string;
    showSearchMode: boolean;
    disabled: boolean;
    status: Status;
    onSubmit: (value: string) => void;
    onClear: () => void;
    onRawPaste?: (rawText: string) => void;
    onUserInput?: () => void;
    fetchSuggestions: (value: string, modePrefix: string, signal: AbortSignal) => Promise<Suggestion[]>;
  } = $props();

  const DEBOUNCE_MS = 650;
  const LOCAL_SUFFICIENT_COUNT = 4;
  const modes = $derived([['', $t('assetFullText')], ['intitle:', $t('assetTitle')], ['insource:', $t('assetSourceCode')]] as const);
  const localCharacters = readVoiceCatalog().characters;

  let modeOpen = $state(false);
  let modeLabel = $derived(modes.find(([prefix]) => prefix === modePrefix)?.[1] ?? $t('assetFullText'));
  let localSuggestions: SuggestionItem[] = $state([]);
  let remoteSuggestions: Suggestion[] = $state([]);
  let remoteStatus = $state<'idle' | 'waiting' | 'loading' | 'ready' | 'error'>('idle');
  let dropdownOpen = $state(false);
  let suggestIdx = $state(-1);
  let savedValue: string | undefined;
  let searchTimer: ReturnType<typeof setTimeout> | undefined;
  let suggestionController: AbortController | null = null;

  let suggestions = $derived.by((): SuggestionItem[] => {
    if (localSuggestions.length === 0) return remoteSuggestions;
    if (remoteSuggestions.length === 0) return localSuggestions;
    const seen = new Set(localSuggestions.map(item => item.title.toLowerCase()));
    return [
      ...localSuggestions,
      ...remoteSuggestions.filter(item => !seen.has(item.title.toLowerCase())),
    ];
  });

  let showSuggestDropdown = $derived(
    !voiceSubtitleActive &&
    value.trim() !== '' &&
    dropdownOpen &&
    (suggestions.length > 0 || remoteStatus === 'loading' || remoteStatus === 'ready' || remoteStatus === 'error')
  );

  onMount(() => {
    document.addEventListener('click', handleDocumentClick);
    return () => {
      document.removeEventListener('click', handleDocumentClick);
      closeSuggestions();
    };
  });

  $effect(() => {
    void suggestionScope;
    void disabled;
    void aliasSearchEnabled;
    modeOpen = false;
    closeSuggestions();
  });

  function computeLocalSuggestions(draft: string): SuggestionItem[] {
    const raw = draft.trim();
    const q = raw.toLowerCase();
    if (!allowLocalSuggestions || modePrefix || !q || looksLikeFileListInput(raw)) return [];

    const items: SuggestionItem[] = [];
    const seen = new Set<string>();

    const prefixChars: typeof localCharacters = [];
    const containsChars: typeof localCharacters = [];
    for (const c of localCharacters) {
      const lower = c.title.toLowerCase();
      if (lower.startsWith(q)) prefixChars.push(c);
      else if (lower.includes(q)) containsChars.push(c);
    }
    for (const c of [...prefixChars, ...containsChars].slice(0, 6)) {
      const key = c.title.toLowerCase();
      if (seen.has(key)) continue;
      seen.add(key);
      items.push({
        title: c.title,
        desc: $t('assetAgent'),
        url: c.url,
        ns: 0,
        pageid: c.pageid,
        localKind: 'character',
      });
    }

    const aliases = aliasSearchEnabled ? searchLocalAliases(raw, 6) : [];
    for (const hit of aliases) {
      const key = hit.canonical.toLowerCase();
      if (seen.has(key)) continue;
      seen.add(key);
      const isAliasMatch = hit.matchedAlias.toLowerCase() !== key;
      items.push({
        title: hit.canonical,
        desc: isAliasMatch ? $t('assetAlias') : $t('assetArticle'),
        url: WIKI_BASE + encodeURIComponent(hit.canonical.replace(/ /g, '_')),
        ns: 0,
        localKind: 'alias',
        aliasHint: isAliasMatch ? hit.matchedAlias : undefined,
      });
    }
    return items.slice(0, 8);
  }

  function setMode(prefix: string): void {
    if (disabled) return;
    modePrefix = prefix;
    modeOpen = false;
    closeSuggestions();
  }

  function handleInput(draft: string): void {
    if (disabled) return;
    value = draft;
    onUserInput?.();
    cancelRemoteSuggestions();
    suggestIdx = -1;
    if (voiceSubtitleActive || !draft.trim()) {
      localSuggestions = [];
      dropdownOpen = false;
      savedValue = undefined;
      return;
    }
    savedValue = draft;
    const locals = computeLocalSuggestions(draft);
    localSuggestions = locals;
    if (locals.length > 0) dropdownOpen = true;
    else dropdownOpen = false;

    if (locals.length < LOCAL_SUFFICIENT_COUNT && !looksLikeFileListInput(draft)) {
      remoteStatus = 'waiting';
      searchTimer = setTimeout(loadSuggestions, DEBOUNCE_MS);
    }
  }

  function handlePaste(event: ClipboardEvent): void {
    if (disabled || voiceSubtitleActive) return;
    const clip = event.clipboardData?.getData('text') ?? '';
    if (!clip) return;
    if (/[\r\n]/.test(clip)) {
      event.preventDefault();
      const compact = clip.split(/\r?\n+/).map(line => line.trim()).filter(Boolean).join(', ');
      handleInput(compact);
      onRawPaste?.(clip);
      return;
    }
    if (looksLikeFileListInput(clip)) {
      onRawPaste?.(clip);
    }
  }

  function handleInputFocus(): void {
    if (disabled || voiceSubtitleActive || dropdownOpen || status !== 'idle') return;
    if (!value.trim()) return;
    // Show instant local suggestions only; never auto-fire remote prefixsearch on focus.
    const locals = computeLocalSuggestions(value);
    if (locals.length > 0) {
      savedValue = value;
      localSuggestions = locals;
      dropdownOpen = true;
    }
  }

  function handleKeydown(event: KeyboardEvent): void {
    if (disabled) return;
    if (event.isComposing) return;
    if (voiceSubtitleActive) {
      if (event.key === 'Enter') {
        event.preventDefault();
        closeSuggestions();
      } else if (event.key === 'Escape' && value) {
        clear();
      }
      return;
    }

    if (suggestions.length > 0 && dropdownOpen && event.key === 'ArrowDown') {
      event.preventDefault();
      if (suggestIdx === -1) savedValue = value;
      suggestIdx = Math.min(suggestIdx + 1, suggestions.length - 1);
      value = suggestions[suggestIdx].title;
      return;
    }
    if (suggestions.length > 0 && dropdownOpen && event.key === 'ArrowUp') {
      event.preventDefault();
      if (suggestIdx <= 0) {
        suggestIdx = -1;
        value = savedValue ?? value;
      } else {
        suggestIdx -= 1;
        value = suggestions[suggestIdx].title;
      }
      return;
    }
    if (event.key === 'Enter') {
      event.preventDefault();
      if (dropdownOpen && suggestIdx >= 0 && suggestions[suggestIdx]) {
        selectSuggestion(suggestions[suggestIdx]);
        return;
      }
      submit();
    }
    if (event.key === 'Escape') {
      if (dropdownOpen || remoteStatus !== 'idle') {
        value = savedValue ?? value;
        closeSuggestions();
      } else if (value || status !== 'idle') {
        clear();
      }
    }
    if (event.key === 'Tab') closeSuggestions();
  }

  function clear(): void {
    if (disabled) return;
    closeSuggestions();
    onClear();
  }

  function cancelRemoteSuggestions(): void {
    clearTimeout(searchTimer);
    suggestionController?.abort();
    suggestionController = null;
    remoteSuggestions = [];
    remoteStatus = 'idle';
  }

  function closeSuggestions(): void {
    cancelRemoteSuggestions();
    localSuggestions = [];
    dropdownOpen = false;
    suggestIdx = -1;
    savedValue = undefined;
  }

  function handleDocumentClick(event: MouseEvent): void {
    if (!dropdownOpen && remoteStatus === 'idle') return;
    if (event.target instanceof Element && event.target.closest('.search-box')) return;
    closeSuggestions();
  }

  function handleSuggestMousedown(event: MouseEvent): void {
    event.preventDefault();
  }

  async function loadSuggestions(): Promise<void> {
    if (disabled || voiceSubtitleActive || !value.trim()) return;
    const controller = new AbortController();
    suggestionController = controller;
    const requestValue = value;
    const requestModePrefix = modePrefix;
    const requestScope = suggestionScope;
    remoteStatus = 'loading';
    dropdownOpen = true;
    let nextSuggestions: Suggestion[] = [];
    let failed = false;
    try {
      nextSuggestions = await fetchSuggestions(requestValue, requestModePrefix, controller.signal);
    } catch {
      failed = true;
    }
    if (suggestionController !== controller || controller.signal.aborted) return;
    if (disabled || voiceSubtitleActive || requestScope !== suggestionScope || requestValue !== value || requestModePrefix !== modePrefix) {
      closeSuggestions();
      return;
    }
    suggestionController = null;
    remoteSuggestions = nextSuggestions;
    remoteStatus = failed ? 'error' : 'ready';
    dropdownOpen = true;
  }

  function submit(): void {
    if (disabled || !value.trim()) return;
    closeSuggestions();
    onSubmit(value);
  }

  function selectSuggestion(suggestion: SuggestionItem): void {
    closeSuggestions();
    onSubmit(suggestion.title);
  }

  function suggestionPath(title: string): string {
    return `/${title.replace(/ /g, '_')}`;
  }
</script>

<div class="search-box">
  <div class="search-input-wrap" data-search-tour="query">
    {#if !voiceSubtitleActive && showSearchMode}
      <div class:open={modeOpen} class="mode-select">
        <button
          class="mode-trigger"
          type="button"
          aria-expanded={modeOpen}
          aria-haspopup="listbox"
          disabled={disabled}
          onclick={() => modeOpen = !modeOpen}
        >
          <span class="mode-value">{modeLabel}</span>
          <svg class="mode-arrow" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">
            <path d="m6 9 6 6 6-6"/>
          </svg>
        </button>
        <div class="mode-menu" role="listbox">
          {#each modes as [prefix, label] (prefix)}
            <button
              class:selected={modePrefix === prefix}
              class="mode-option"
              type="button"
              role="option"
              aria-selected={modePrefix === prefix}
              disabled={disabled}
              onclick={() => setMode(prefix)}
            >{label}</button>
          {/each}
        </div>
      </div>
    {:else}
      <span class="search-mode-badge" aria-hidden="true">
        <iconify-icon icon="lucide:search"></iconify-icon>
      </span>
    {/if}
    <input
      bind:value={() => value, handleInput}
      onfocus={handleInputFocus}
      onpaste={handlePaste}
      onkeydown={handleKeydown}
      type="text"
      class="search-input"
      aria-label={voiceSubtitleActive ? $t('assetFilterAgentsOrLines') : categorySearchActive ? $t('assetSearchCategories') : $t('assetSearchKeywords')}
      {placeholder}
      autocomplete="off"
      {disabled}
    >
    {#if value || status !== 'idle'}
      <button class="search-clear" type="button" aria-label={$t('assetClearSearch')} {disabled} onclick={clear}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M18 6 6 18"/><path d="m6 6 12 12"/>
        </svg>
      </button>
    {/if}
  </div>
  {#if !voiceSubtitleActive}
    <button class="btn primary search-action task-search-submit" type="button" disabled={disabled || !value.trim()} onclick={submit}>
      {categorySearchActive ? $t('assetFindCategory') : $t('assetSearch')}
    </button>
  {/if}
  {#if showSuggestDropdown}
    <div class="suggest-dropdown" role="listbox" tabindex="-1" onmousedown={handleSuggestMousedown}>
      {#if suggestions.length > 0}
        {#each suggestions as suggestion, index (suggestion.title)}
          <button class:highlighted={suggestIdx === index} class="suggest-item" type="button" role="option" aria-selected={suggestIdx === index} onmouseenter={() => suggestIdx = index} onclick={() => selectSuggestion(suggestion)}>
            {#if suggestion.localKind === 'character'}
              <iconify-icon class="suggest-icon suggest-icon-local" icon="lucide:user-round" aria-hidden="true"></iconify-icon>
            {:else if suggestion.localKind === 'alias'}
              <iconify-icon class="suggest-icon suggest-icon-local" icon="lucide:sparkles" aria-hidden="true"></iconify-icon>
            {:else}
              <svg class="suggest-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
            {/if}
            <span class="suggest-text">
              <span class="suggest-title">{@html highlightMatch(suggestion.title, value)}</span>
              <span class="suggest-meta">
                <span class="suggest-ns" class:is-local={!!suggestion.localKind}>{suggestion.desc}</span>
                {#if suggestion.aliasHint}
                  <span>{$english ? `Matched “${suggestion.aliasHint}”` : `匹配「${suggestion.aliasHint}」`}</span>
                {:else}
                  <span>{suggestionPath(suggestion.title)}</span>
                {/if}
                {#if suggestion.pageid}<span>#{suggestion.pageid}</span>{/if}
              </span>
            </span>
          </button>
        {/each}
        {#if remoteStatus === 'loading'}
          <div class="suggest-state suggest-state-inline"><span class="suggest-spinner"></span><span>{$t('assetLoadingMoreWikiSuggestions')}</span></div>
        {/if}
      {:else if remoteStatus === 'loading'}
        <div class="suggest-state"><span class="suggest-spinner"></span><span>{$t('assetFindingSuggestions')}</span></div>
      {:else}
        <div class="suggest-state">{remoteStatus === 'error' ? $t('assetSuggestionsUnavailable') : $t('assetNoSuggestions')}</div>
      {/if}
    </div>
  {/if}
</div>

<style>
  button.mode-trigger,
  button.mode-option,
  button.suggest-item {
    border: 0;
    background: transparent;
    color: inherit;
    font: inherit;
    padding: 0;
  }

  button.mode-trigger {
    padding: 0 12px 0 20px;
    border-right: 1px solid var(--border);
  }

  button.mode-option {
    display: block;
    width: 100%;
    text-align: left;
    padding: 8px 12px;
  }

  button.mode-option:hover {
    background-color: var(--accent);
  }

  button.mode-option.selected {
    background-color: var(--primary);
    color: var(--primary-foreground);
    font-weight: 600;
  }

  button.suggest-item {
    width: 100%;
    text-align: left;
    padding: 10px 14px;
  }

  button.mode-trigger:focus-visible,
  button.mode-option:focus-visible,
  button.suggest-item:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }

  button.suggest-item:hover,
  button.suggest-item.highlighted {
    background-color: var(--surface-hover);
  }

  @media (max-width: 640px) {
    button.mode-trigger {
      padding: 0 8px 0 12px;
    }

    button.mode-option {
      padding: 6px 10px;
    }

    button.suggest-item {
      padding: 9px 12px;
    }
  }
</style>
