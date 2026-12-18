<script lang="ts">
  import { t } from '../i18n/locale';
  import { searchTask } from './searchExperience';
  import type { NamespaceOption, ProfileValue, SortValue } from './searchTypes';
  let {
    activeProfile = 'voiceSubtitle', activeSort = 'relevance', selectedNS = [0], nsList = [], nsExpanded = false,
    aliasSearchEnabled, disabled = false, onSetProfile, onSetSort, onToggleAliasSearch, onToggleNS, onToggleAllNS, onToggleNSExpanded
  }: {
    activeProfile?: ProfileValue; activeSort?: SortValue; selectedNS?: number[]; nsList?: NamespaceOption[];
    nsExpanded?: boolean; aliasSearchEnabled: boolean; disabled?: boolean;
    onSetProfile: (v: ProfileValue) => void; onSetSort: (v: SortValue) => void; onToggleNS: (id: number) => void;
    onToggleAliasSearch: () => void; onToggleAllNS: () => void; onToggleNSExpanded: () => void;
  } = $props();
</script>

{#if activeProfile !== 'voiceSubtitle' && activeProfile !== 'exactFiles'}
  <div class="task-search-options">
    {#if activeProfile === 'categoryDownload' || activeProfile === 'voiceCategory'}
      <div class="task-category-contents">
        <span id="task-category-contents-label">{$t('assetArchiveContents')}</span>
        <div class="task-subnav" role="group" aria-labelledby="task-category-contents-label">
          <button class:active={activeProfile === 'categoryDownload'} aria-pressed={activeProfile === 'categoryDownload'} type="button" {disabled} onclick={() => { if (activeProfile !== 'categoryDownload') onSetProfile('categoryDownload'); }}>{$t('assetAllFiles')}</button>
          <button class:active={activeProfile === 'voiceCategory'} aria-pressed={activeProfile === 'voiceCategory'} type="button" {disabled} onclick={() => { if (activeProfile !== 'voiceCategory') onSetProfile('voiceCategory'); }}>{$t('assetAudioOnly')}</button>
        </div>
      </div>
    {/if}
    <details class="task-advanced" open={activeProfile === 'advanced'}>
      <summary class="search-tool">
        <iconify-icon icon="lucide:sliders-horizontal" aria-hidden="true"></iconify-icon>
        <span>{searchTask(activeProfile) === 'default' ? $t('assetScopeSortingAndAliases') : $t('assetSortingAndAliases')}</span>
        <iconify-icon class="task-advanced-chevron" icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
      </summary>
      <div class="task-advanced-body">
        {#if searchTask(activeProfile) === 'default'}
          <p class="task-advanced-note" id="task-wiki-scope-label">{$t('assetSearchScope')}</p>
          <div class="task-subnav" role="group" aria-labelledby="task-wiki-scope-label">
            {#each [{ value: 'default', label: $t('assetArticles') }, { value: 'all', label: $t('assetAllPages') }, { value: 'advanced', label: $t('assetChoosePageTypes') }] as item (item.value)}
              <button class:active={activeProfile === item.value} aria-pressed={activeProfile === item.value} type="button" disabled={disabled} onclick={() => onSetProfile(item.value as ProfileValue)}>{item.label}</button>
            {/each}
          </div>
        {/if}
        <label class="task-sort-label">{$t('assetSortBy')}<select aria-label={$t('assetSortBy')} value={activeSort} disabled={disabled} onchange={(e) => onSetSort(e.currentTarget.value as SortValue)}>
          <option value="relevance">{$t('assetRelevance')}</option><option value="last_edit_desc">{$t('assetLastEdited')}</option><option value="last_edit_asc">{$t('assetOldestEdit')}</option><option value="create_timestamp_desc">{$t('assetNewest')}</option><option value="incoming_links_desc">{$t('assetMostLinks')}</option>
        </select></label>
        <label class="task-sort-label">
          <input type="checkbox" checked={aliasSearchEnabled} disabled={disabled} onchange={onToggleAliasSearch}>
          {$t('assetMatchCommonAliases')}
        </label>
        {#if activeProfile === 'advanced'}
          <p class="task-advanced-note">{$t('assetPageTypes')}</p>
          <div class="chip-group"><button type="button" class="chip" disabled={disabled} onclick={onToggleAllNS}>{$t('assetSelectAllClear')}</button>
            {#each nsList as ns (ns.id)}<button type="button" class:active={selectedNS.includes(ns.id)} aria-pressed={selectedNS.includes(ns.id)} class="chip" disabled={disabled} onclick={() => onToggleNS(ns.id)}>{ns.name}</button>{/each}
          </div>
          <button class="search-tool" type="button" disabled={disabled} onclick={onToggleNSExpanded}>
            <iconify-icon icon={nsExpanded ? 'lucide:chevron-up' : 'lucide:chevron-down'} aria-hidden="true"></iconify-icon>
            {nsExpanded ? $t('assetShowFewerTypes') : $t('assetShowAllTypes')}
          </button>
        {/if}
      </div>
    </details>
  </div>
{/if}
