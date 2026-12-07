<script lang="ts">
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
        <span id="task-category-contents-label">打包内容</span>
        <div class="task-subnav" role="group" aria-labelledby="task-category-contents-label">
          <button class:active={activeProfile === 'categoryDownload'} aria-pressed={activeProfile === 'categoryDownload'} type="button" {disabled} onclick={() => { if (activeProfile !== 'categoryDownload') onSetProfile('categoryDownload'); }}>全部文件</button>
          <button class:active={activeProfile === 'voiceCategory'} aria-pressed={activeProfile === 'voiceCategory'} type="button" {disabled} onclick={() => { if (activeProfile !== 'voiceCategory') onSetProfile('voiceCategory'); }}>仅音频</button>
        </div>
      </div>
    {/if}
    <details class="task-advanced" open={activeProfile === 'advanced'}>
      <summary class="search-tool">
        <iconify-icon icon="lucide:sliders-horizontal" aria-hidden="true"></iconify-icon>
        <span>{searchTask(activeProfile) === 'default' ? '范围、排序与别名' : '排序与别名'}</span>
        <iconify-icon class="task-advanced-chevron" icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
      </summary>
      <div class="task-advanced-body">
        {#if searchTask(activeProfile) === 'default'}
          <p class="task-advanced-note" id="task-wiki-scope-label">搜索范围</p>
          <div class="task-subnav" role="group" aria-labelledby="task-wiki-scope-label">
            {#each [{ value: 'default', label: '条目' }, { value: 'all', label: '全部页面' }, { value: 'advanced', label: '自选页面类型' }] as item (item.value)}
              <button class:active={activeProfile === item.value} aria-pressed={activeProfile === item.value} type="button" disabled={disabled} onclick={() => onSetProfile(item.value as ProfileValue)}>{item.label}</button>
            {/each}
          </div>
        {/if}
        <label class="task-sort-label">结果排序<select aria-label="结果排序" value={activeSort} disabled={disabled} onchange={(e) => onSetSort(e.currentTarget.value as SortValue)}>
          <option value="relevance">相关度</option><option value="last_edit_desc">最近编辑</option><option value="last_edit_asc">最早编辑</option><option value="create_timestamp_desc">最新创建</option><option value="incoming_links_desc">最多链接</option>
        </select></label>
        <label class="task-sort-label">
          <input type="checkbox" checked={aliasSearchEnabled} disabled={disabled} onchange={onToggleAliasSearch}>
          匹配常见别名
        </label>
        {#if activeProfile === 'advanced'}
          <p class="task-advanced-note">页面类型</p>
          <div class="chip-group"><button type="button" class="chip" disabled={disabled} onclick={onToggleAllNS}>全选 / 清空</button>
            {#each nsList as ns (ns.id)}<button type="button" class:active={selectedNS.includes(ns.id)} aria-pressed={selectedNS.includes(ns.id)} class="chip" disabled={disabled} onclick={() => onToggleNS(ns.id)}>{ns.name}</button>{/each}
          </div>
          <button class="search-tool" type="button" disabled={disabled} onclick={onToggleNSExpanded}>
            <iconify-icon icon={nsExpanded ? 'lucide:chevron-up' : 'lucide:chevron-down'} aria-hidden="true"></iconify-icon>
            {nsExpanded ? '收起扩展类型' : '显示全部页面类型'}
          </button>
        {/if}
      </div>
    </details>
  </div>
{/if}
