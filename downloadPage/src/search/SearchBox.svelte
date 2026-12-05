<script lang="ts">
  import { onMount } from 'svelte';
  import { highlightMatch } from './utils';
  import type { Suggestion } from './searchApi';
  import type { Status } from './searchTypes';

  let {
    value = $bindable(),
    modePrefix = $bindable(),
    voiceSubtitleActive,
    categorySearchActive,
    suggestionScope,
    placeholder,
    showSearchMode,
    disabled,
    status,
    onSubmit,
    onClear,
    fetchSuggestions,
  }: {
    value: string;
    modePrefix: string;
    voiceSubtitleActive: boolean;
    categorySearchActive: boolean;
    suggestionScope: string;
    placeholder: string;
    showSearchMode: boolean;
    disabled: boolean;
    status: Status;
    onSubmit: (value: string) => void;
    onClear: () => void;
    fetchSuggestions: (value: string, modePrefix: string, signal: AbortSignal) => Promise<Suggestion[]>;
  } = $props();

  const DEBOUNCE_MS = 300;
  const modes = [['', '全文'], ['intitle:', '标题'], ['insource:', '源码']] as const;

  let modeOpen = $state(false);
  let modeLabel = $derived(modes.find(([prefix]) => prefix === modePrefix)?.[1] ?? '全文');
  let suggestions: Suggestion[] = $state([]);
  let suggestionStatus = $state<'closed' | 'waiting' | 'loading' | 'ready' | 'error'>('closed');
  let suggestIdx = $state(-1);
  let savedValue: string | undefined;
  let searchTimer: ReturnType<typeof setTimeout> | undefined;
  let suggestionController: AbortController | null = null;

  let showSuggestDropdown = $derived(
    !voiceSubtitleActive && value.trim() !== '' && suggestionStatus !== 'closed' && suggestionStatus !== 'waiting'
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
    modeOpen = false;
    closeSuggestions();
  });

  function setMode(prefix: string): void {
    if (disabled) return;
    modePrefix = prefix;
    modeOpen = false;
    closeSuggestions();
  }

  function handleInput(draft: string): void {
    if (disabled) return;
    value = draft;
    closeSuggestions();
    if (voiceSubtitleActive || !draft.trim()) return;
    savedValue = draft;
    suggestionStatus = 'waiting';
    searchTimer = setTimeout(loadSuggestions, DEBOUNCE_MS);
  }

  function handleInputFocus(): void {
    if (disabled || voiceSubtitleActive || suggestionStatus !== 'closed' || status !== 'idle') return;
    if (!value.trim()) return;
    savedValue = value;
    void loadSuggestions();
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

    if (suggestions.length > 0 && event.key === 'ArrowDown') {
      event.preventDefault();
      if (suggestIdx === -1) savedValue = value;
      suggestIdx = Math.min(suggestIdx + 1, suggestions.length - 1);
      value = suggestions[suggestIdx].title;
      return;
    }
    if (suggestions.length > 0 && event.key === 'ArrowUp') {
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
      if (suggestIdx >= 0 && suggestions[suggestIdx]) {
        selectSuggestion(suggestions[suggestIdx]);
        return;
      }
      submit();
    }
    if (event.key === 'Escape') {
      if (suggestionStatus !== 'closed') {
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

  function closeSuggestions(): void {
    clearTimeout(searchTimer);
    suggestionController?.abort();
    suggestionController = null;
    suggestionStatus = 'closed';
    suggestions = [];
    suggestIdx = -1;
    savedValue = undefined;
  }

  function handleDocumentClick(event: MouseEvent): void {
    if (suggestionStatus === 'closed') return;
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
    suggestionStatus = 'loading';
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
    suggestions = nextSuggestions;
    suggestionStatus = failed ? 'error' : 'ready';
  }

  function submit(): void {
    if (disabled || !value.trim()) return;
    closeSuggestions();
    onSubmit(value);
  }

  function selectSuggestion(suggestion: Suggestion): void {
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
      onkeydown={handleKeydown}
      type="text"
      class="search-input"
      aria-label={voiceSubtitleActive ? '筛选角色或台词' : categorySearchActive ? '搜索分类名' : '搜索关键词'}
      {placeholder}
      autocomplete="off"
      {disabled}
    >
    {#if value || status !== 'idle'}
      <button class="search-clear" type="button" aria-label="清空搜索" {disabled} onclick={clear}>
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M18 6 6 18"/><path d="m6 6 12 12"/>
        </svg>
      </button>
    {/if}
  </div>
  {#if !voiceSubtitleActive}
    <button class="btn primary search-action task-search-submit" type="button" disabled={disabled || !value.trim()} onclick={submit}>
      {categorySearchActive ? '查找分类' : '搜索'}
    </button>
  {/if}
  {#if showSuggestDropdown}
    <div class="suggest-dropdown" role="listbox" tabindex="-1" onmousedown={handleSuggestMousedown}>
      {#if suggestionStatus === 'loading'}
        <div class="suggest-state"><span class="suggest-spinner"></span><span>正在查找建议…</span></div>
      {:else if suggestions.length > 0}
        {#each suggestions as suggestion, index (suggestion.title)}
          <button class:highlighted={suggestIdx === index} class="suggest-item" type="button" role="option" aria-selected={suggestIdx === index} onmouseenter={() => suggestIdx = index} onclick={() => selectSuggestion(suggestion)}>
            <svg class="suggest-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/></svg>
            <span class="suggest-text"><span class="suggest-title">{@html highlightMatch(suggestion.title, value)}</span><span class="suggest-meta"><span class="suggest-ns">{suggestion.desc}</span><span>{suggestionPath(suggestion.title)}</span>{#if suggestion.pageid}<span>#{suggestion.pageid}</span>{/if}</span></span>
          </button>
        {/each}
      {:else}
        <div class="suggest-state">{suggestionStatus === 'error' ? '实时建议暂不可用' : '暂无实时建议'}</div>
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

  button.suggest-item:hover,
  button.suggest-item.highlighted {
    background-color: var(--accent);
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
