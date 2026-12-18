<script lang="ts">
  import './balance-dialog.css';
  import { english, gameName, t } from './i18n/locale';
  import { englishName } from './i18n/glossary';
  import { csvText } from './csv';
  import { downloadBlob } from './search/download/blob';
  import BalanceAvatar from './BalanceAvatar.svelte';
  import CsvExport from './CsvExport.svelte';
  import { supportsBalanceScore } from './balanceSeasons';
  import { balanceMetrics, formatBalanceMetric, balanceDelta, filterBalanceHeroes, hasBalanceStats } from './balanceView';
  import type { BalanceOption, BalanceHero, BalanceStatus, SortField, BalanceSettings, BalanceResult, CompareData } from './balanceView';

  let {
    dialogRef = $bindable(null), settings, characterMap = {}, positionMap = {}, settingsLoading = false, settingsStale = false,
    selectedModeCode = '', selectedMapCode = '', selectedSeasonCode = '', selectedSeason2Code = '', selectedRankCodes = [],
    balanceResult = null, compareData = null, comparisonMalformed = false, showAttackers = false, sortField = 'winRate', sortDesc = true,
    balanceStatus = 'idle', balanceError = '',
    onSelectMode, onSelectSeason, onSelectSeason2, onToggleMap, onToggleRank, onResetFilters, onClearRanks, onSwapSeasons,
    onSetSort, onToggleSide, onRetry, onRefresh
  }: {
    dialogRef?: HTMLDialogElement | null;
    settings: BalanceSettings | null;
    characterMap?: Record<number, BalanceOption>;
    positionMap?: Record<string, BalanceOption>;
    settingsLoading?: boolean; settingsStale?: boolean;
    selectedModeCode?: string; selectedMapCode?: string; selectedSeasonCode?: string; selectedSeason2Code?: string;
    selectedRankCodes?: string[];
    balanceResult?: BalanceResult | null; compareData?: CompareData | null; comparisonMalformed?: boolean;
    showAttackers?: boolean; sortField?: SortField; sortDesc?: boolean;
    balanceStatus?: BalanceStatus; balanceError?: string;
    onSelectMode: (code: string) => void; onSelectSeason: (code: string) => void; onSelectSeason2: (code: string) => void;
    onToggleMap: (code: string) => void; onToggleRank: (code: string) => void;
    onResetFilters: () => void; onClearRanks: () => void; onSwapSeasons: () => void;
    onSetSort: (field: SortField) => void; onToggleSide: (attackers: boolean) => void; onRetry: () => void; onRefresh: () => void;
  } = $props();

  let filtersOpen = $state(false);
  let mobileFiltersOpen = $state(false);
  let query = $state('');
  let position = $state('');
  let listElement: HTMLDivElement | undefined = $state();
  const selectedMode = $derived(settings?.modes.find(item => item.code === selectedModeCode));
  const selectedSeason = $derived(settings?.seasons.find(item => item.code === selectedSeasonCode));
  const selectedSeason2 = $derived(settings?.seasons.find(item => item.code === selectedSeason2Code));
  const selectedMap = $derived(settings?.maps.find(item => item.code === selectedMapCode));
  const hasCompare = $derived(!!selectedSeason2Code);
  const scoreAvailable = $derived(supportsBalanceScore(selectedSeasonCode));
  const compareScoreAvailable = $derived(supportsBalanceScore(selectedSeason2Code));
  const effectiveSort = $derived(sortField === 'score' && !scoreAvailable ? 'winRate' : sortField);
  const side = $derived(showAttackers ? 'attackers' : 'defenders');
  const sideList = $derived(balanceResult?.[side] || []);
  const validCount = $derived(sideList.filter(hasBalanceStats).length);
  const activeList = $derived(filterBalanceHeroes(sideList, characterMap, query, position, effectiveSort, sortDesc, englishName));
  const filterCount = $derived((selectedMapCode ? 1 : 0) + selectedRankCodes.length);
  const rankSummary = $derived(selectedRankCodes.length ? ($english ? `Ranks: ${selectedRankCodes.length}` : `已选 ${selectedRankCodes.length} 个段位`) : $t('allRanks'));

  // A new result/filter starts at the top; do not carry a previous season's scroll offset.
  $effect(() => {
    void balanceResult; void showAttackers; void effectiveSort; void sortDesc; void query; void position;
    listElement?.scrollTo({ top: 0, behavior: 'instant' });
  });

  $effect(() => {
    if (settings && position && !settings.positions.some(role => role.code === position)) position = '';
  });

  function closeOnBackdrop(event: MouseEvent): void {
    if (event.target === dialogRef) dialogRef?.close();
  }

  function clearLocalFilters(): void { query = ''; position = ''; }

  const exportScope = $derived.by(() => {
    const fields = balanceMetrics.map(m => m.label + (m.field === 'winRate' || m.field === 'selectRate' ? '(%)' : ''));
    const season = (item: BalanceOption | undefined, code: string) => item ? `S${code} · ${item.name}` : `S${code}`;
    const sideLabel = showAttackers ? '进攻方' : '防守方';
    const ranks = selectedRankCodes.map(code => settings?.ranks.find(r => r.code === code)?.name ?? code);
    const sort = balanceMetrics.find(m => m.field === effectiveSort)!.label + (sortDesc ? '降序' : '升序');
    const mode = selectedMode?.name || selectedModeCode;
    const map = selectedMap?.name || '全地图';
    const rank = ranks.join('、') || '全段位';
    const scope = [mode, map, rank, sideLabel, season(selectedSeason, selectedSeasonCode), sort];
    const header = ['模式','地图','段位','阵营','赛季','排序','排名','角色ID','角色', ...fields,
      ...(hasCompare ? ['对比赛季', ...fields.map(name => '对比' + name)] : [])];
    const comparison = hasCompare ? `含 S${selectedSeason2Code} 对比数据` : '仅当前赛季';
    const role = settings?.positions.find(item => item.code === position)?.name;
    const filters = [map, rank, role, query.trim() && `名称含“${query.trim()}”`].filter(Boolean).join('，');
    const description = $english
      ? [`S${selectedSeasonCode}`, $gameName(mode), $t(showAttackers ? 'attack' : 'defense'),
        hasCompare && `vs S${selectedSeason2Code}`, selectedMap ? $gameName(map) : $t('allMaps'),
        ranks.length ? ranks.map($gameName).join(', ') : $t('allRanks'), role && $gameName(role), query.trim(),
        $t(effectiveSort) + (sortDesc ? ' ↓' : ' ↑')].filter(Boolean).join(', ')
      : `S${selectedSeasonCode} ${mode}，${sideLabel}，${comparison}。${filters}，按${sort}排列。`;
    return { header, scope, sideLabel, description, previousSeason: season(selectedSeason2, selectedSeason2Code) };
  });

  function exportRanking() {
    const { header, scope, sideLabel, previousSeason } = exportScope;
    const rows = activeList.map((hero, i) => [
      ...scope, i + 1, hero.id, hero.heroName, ...balanceMetrics.map(m => metricValue(hero, m.field)),
      ...(hasCompare ? [previousSeason, ...balanceMetrics.map(m => previousValue(hero, m.field))] : [])
    ]);
    downloadBlob(new Blob([csvText([header, ...rows])], { type: 'text/csv;charset=utf-8' }),
      `平衡排名-S${selectedSeasonCode}-${sideLabel}.csv`);
  }

  function metricValue(hero: BalanceHero, field: SortField): number | undefined {
    return field === 'score' && !scoreAvailable ? undefined : hero[field];
  }

  function previousValue(hero: BalanceHero, field: SortField): number | undefined {
    if (field === 'score' && !compareScoreAvailable) return undefined;
    return compareData?.[side]?.[String(hero.id)]?.[field];
  }
</script>

{#snippet identity(hero: BalanceHero, rank: number)}
  {@const meta = characterMap[hero.id]}
  {@const image = meta?.character_image || meta?.imageUrl}
  {@const role = positionMap[meta?.position_code || meta?.positionCode || '']}
  <div class="bd-identity">
    <span class="bd-mobile-rank" class:bd-rank-top={rank <= 3}>{rank}</span>
    <BalanceAvatar id={hero.id} name={hero.heroName} officialUrl={image} />
    <span class="bd-hero-info"><strong>{$gameName(hero.heroName)}</strong><small>{role ? $gameName(role.name) : $t('agent')}</small></span>
  </div>
{/snippet}

{#snippet metric(hero: BalanceHero, field: SortField)}
  {@const current = metricValue(hero, field)}
  {@const previous = previousValue(hero, field)}
  {@const delta = balanceDelta(current, previous, field)}
  <span class="bd-metric-value">{formatBalanceMetric(current, field)}</span>
  {#if hasCompare}
    <span class="bd-metric-previous" title={`${$english ? "vs " : "对比："}${selectedSeason2?.name || ''}`}>
      <span>{formatBalanceMetric(previous, field)}</span>
      {#if delta}<span class:bd-up={delta.startsWith('+')} class:bd-down={delta.startsWith('−')} class="bd-delta" title={$t('deltaHint')}>{delta === '持平' ? $t('same') : delta}</span>{/if}
    </span>
  {/if}
{/snippet}

<dialog class="bd-dialog" bind:this={dialogRef} onclick={closeOnBackdrop} aria-labelledby="bd-title" aria-describedby="bd-description">
  <div class="bd-shell">
    <header class="bd-header">
      <div class="bd-heading">
        <span class="bd-heading-icon" aria-hidden="true"><iconify-icon icon="lucide:chart-no-axes-combined"></iconify-icon></span>
        <div class="bd-heading-text"><h2 id="bd-title">{$t('balance')}</h2><p id="bd-description">{$t('introStats')}</p></div>
      </div>
      <div class="bd-header-actions">
        <a href="https://klbq.idreamsky.com/balanceData" target="_blank" rel="noopener noreferrer" class="bd-source">{$t('dataSource')} <iconify-icon icon="lucide:arrow-up-right" aria-hidden="true"></iconify-icon></a>
        <button type="button" class="bd-icon-button bd-close-button" aria-label={$t('closeStats')} onclick={() => dialogRef?.close()}><iconify-icon icon="lucide:x"></iconify-icon></button>
      </div>
    </header>

    {#if settings}
      <section class="bd-controls" aria-label={$t('criteria')} aria-busy={settingsLoading}>
        <div class="bd-mobile-filter-bar">
          <div class="bd-mobile-summary">
            <span class="bd-summary-season">
              {selectedSeason ? `S${selectedSeason.code} ${selectedSeason.name}` : $t('season')}
              {#if selectedSeason2}<span class="bd-summary-vs">{$english ? 'vs' : '对比'} S{selectedSeason2.code}</span>{/if}
            </span>
            <span class="bd-scope">
              <span>{selectedMode ? $gameName(selectedMode.name) : $t('allModes')}</span>
              <span>{selectedMap ? $gameName(selectedMap.name) : $t('allMaps')}</span>
              <span>{rankSummary}</span>
            </span>
          </div>
          <button
            type="button"
            class="bd-mobile-filter-toggle"
            class:bd-filter-active={mobileFiltersOpen || filterCount > 0 || hasCompare}
            aria-expanded={mobileFiltersOpen}
            aria-controls="bd-controls-panel"
            onclick={() => mobileFiltersOpen = !mobileFiltersOpen}
          >
            <iconify-icon icon="lucide:sliders-horizontal" aria-hidden="true"></iconify-icon>
            <span>{$t('filter')}</span>
            {#if filterCount}<span class="bd-filter-count">{filterCount}</span>{/if}
            <iconify-icon icon={mobileFiltersOpen ? 'lucide:chevron-up' : 'lucide:chevron-down'} class="bd-toggle-chevron" aria-hidden="true"></iconify-icon>
          </button>
        </div>

        <div class="bd-controls-panel" id="bd-controls-panel" class:bd-mobile-open={mobileFiltersOpen}>
          <div class="bd-primary-filters">
            <label class="bd-field bd-mode"><span>{$t('gameMode')}</span><span class="bd-select-wrap">
              <select value={selectedModeCode} onchange={(e) => onSelectMode(e.currentTarget.value)} aria-label={$t('gameMode')}>
                {#each settings.modes as mode (mode.code)}<option value={mode.code}>{$gameName(mode.name)}</option>{/each}
              </select><iconify-icon icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
            </span></label>
            <label class="bd-field bd-season"><span>{$t('currentSeason')}</span><span class="bd-select-wrap">
              <select value={selectedSeasonCode} onchange={(e) => onSelectSeason(e.currentTarget.value)} aria-label={$t('currentSeason')}>
                {#each settings.seasons as season (season.code)}<option value={season.code}>S{season.code} {season.name}</option>{/each}
              </select><iconify-icon icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
            </span></label>
            <label class="bd-field bd-compare"><span>{$t('compareSeason')}</span><span class="bd-select-wrap">
              <select value={selectedSeason2Code} onchange={(e) => onSelectSeason2(e.currentTarget.value)} aria-label={$t('compareSeason')}>
                <option value="">{$t('noCompare')}</option>
                {#each settings.seasons.filter(s => s.code !== selectedSeasonCode) as season (season.code)}<option value={season.code}>S{season.code} {season.name}</option>{/each}
              </select><iconify-icon icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
            </span></label>
            <button type="button" class:bd-filter-active={filtersOpen || filterCount > 0} class="bd-filter-toggle" aria-expanded={filtersOpen} aria-controls="bd-advanced" onclick={() => filtersOpen = !filtersOpen}>
              <iconify-icon icon="lucide:sliders-horizontal" aria-hidden="true"></iconify-icon>{$t('mapRank')}{#if filterCount}<span class="bd-filter-count">{filterCount}</span>{/if}
            </button>
          </div>
          {#if filtersOpen}
            <div class="bd-advanced" id="bd-advanced">
              <div class="bd-filter-group"><span class="bd-filter-label">{$t('map')}<small>{$t('one')}</small></span><div class="bd-chips">
                <button type="button" class:bd-selected={!selectedMapCode} aria-pressed={!selectedMapCode} onclick={() => onToggleMap('')}>{$t('allMaps')}</button>
                {#each settings.maps as map (map.code)}<button type="button" class:bd-selected={selectedMapCode === map.code} aria-pressed={selectedMapCode === map.code} onclick={() => onToggleMap(map.code)}>{$gameName(map.name)}</button>{/each}
              </div></div>
              <div class="bd-filter-group"><span class="bd-filter-label">{$t('tier')}<small>{$t('multiple')}</small></span><div class="bd-chips">
                <button type="button" class:bd-selected={!selectedRankCodes.length} aria-pressed={!selectedRankCodes.length} onclick={() => { if (selectedRankCodes.length) onClearRanks(); }}>{$t('allRanks')}</button>
                {#each settings.ranks as rank (rank.code)}<button type="button" class:bd-selected={selectedRankCodes.includes(rank.code)} aria-pressed={selectedRankCodes.includes(rank.code)} onclick={() => onToggleRank(rank.code)}>{$gameName(rank.name)}</button>{/each}
              </div></div>
              <div class="bd-filter-foot"><span>{$t('autoQuery')}</span><button type="button" class="bd-text-button" disabled={!filterCount} onclick={onResetFilters}>{$t('resetMapRank')}</button></div>
            </div>
          {/if}
        </div>
        {#if settingsStale}<p class="bd-settings-note" role="status">{$t('staleFilters')}</p>{/if}
      </section>
    {/if}

    <section class="bd-results" aria-label={$t('agentStats')} aria-busy={balanceStatus === 'loading'}>
      <div class="bd-result-toolbar">
        <div class="bd-sides" role="group" aria-label={$t('sides')}>
          <button type="button" class:bd-side-active={!showAttackers} aria-pressed={!showAttackers} onclick={() => onToggleSide(false)}><iconify-icon icon="lucide:shield" aria-hidden="true"></iconify-icon>{$t('defense')}</button>
          <button type="button" class:bd-side-active={showAttackers} aria-pressed={showAttackers} onclick={() => onToggleSide(true)}><iconify-icon icon="lucide:zap" aria-hidden="true"></iconify-icon>{$t('attack')}</button>
        </div>
        <div class="bd-local-filters">
          <label class="bd-search"><iconify-icon icon="lucide:search" aria-hidden="true"></iconify-icon><input type="search" placeholder={$t('agentSearch')} aria-label={$t('agentSearch')} bind:value={query}></label>
          <span class="bd-select-wrap bd-position"><select aria-label={$t('roleFilter')} bind:value={position}><option value="">{$t('allRoles')}</option>
            {#each settings?.positions || [] as role (role.code)}<option value={role.code}>{$gameName(role.name)}</option>{/each}
          </select><iconify-icon icon="lucide:chevron-down" aria-hidden="true"></iconify-icon></span>
        </div>
      </div>

      <div class="bd-context">
        <div class="bd-scope">
          <span>{selectedSeason ? `S${selectedSeason.code} ${selectedSeason.name}` : $t('connecting')}</span>
          <span>{selectedMap ? $gameName(selectedMap.name) : $t('allMaps')}</span>
          <span>{rankSummary}</span>
        </div>
        <span class="bd-result-count" role="status">{balanceStatus === 'loading' ? $t('loadingStats') : balanceStatus === 'ready' ? ($english ? `${activeList.length} of ${validCount}` : `显示 ${activeList.length} 位，共 ${validCount} 位`) : ''}</span>
      </div>

      {#if balanceStatus === 'error' && balanceResult}
        <p class="bd-result-note" role="status">{$t('staleStats')}</p>
      {/if}
      {#if hasCompare}
        <div class="bd-compare-legend">
          {#if comparisonMalformed}
            <span role="status"><strong>{$t('missingSeason')}</strong>{$english ? '. Showing the current season.' : '，仍可查看当前赛季。'}</span>
          {:else}
            <span class="bd-legend-scope"><span><strong>{$t('topRow')}</strong> {$t('currentSeason')}</span><span><strong>{$t('lowerRow')}</strong> {selectedSeason2?.name}</span><span class="bd-legend-note">{$t('changeSeason')}</span></span>
          {/if}
          <button type="button" class="bd-text-button" onclick={onSwapSeasons} title={$t('swapSeason')}><iconify-icon icon="lucide:arrow-left-right" aria-hidden="true"></iconify-icon>{$t('swapOrder')}</button>
        </div>
      {/if}

      <div class="bd-mobile-sort">
        <span class="bd-select-wrap bd-mobile-sort-select">
          <select aria-label={$t('sortMetric')} value={effectiveSort} onchange={(e) => onSetSort(e.currentTarget.value as SortField)}>
            {#each balanceMetrics as { field, label } (field)}<option value={field} disabled={field === 'score' && !scoreAvailable}>{$english ? $t(field) : `按${label}排序`}</option>{/each}
          </select>
          <iconify-icon icon="lucide:chevron-down" aria-hidden="true"></iconify-icon>
        </span>
        <span class="bd-mobile-count" role="status">{balanceStatus === 'loading' ? $t('loadingStats') : balanceStatus === 'ready' ? `${activeList.length}/${validCount}${$english ? "" : " 位"}` : ''}</span>
        <button type="button" class="bd-icon-button bd-sort-dir-btn" aria-label={sortDesc ? $t('asc') : $t('desc')} onclick={() => onSetSort(effectiveSort)}>
          <iconify-icon icon={sortDesc ? 'lucide:arrow-down-wide-narrow' : 'lucide:arrow-up-narrow-wide'}></iconify-icon>
        </button>
      </div>

      <div class="bd-data-scroll" bind:this={listElement}>
        {#if (balanceStatus === 'idle' || balanceStatus === 'loading') && !balanceResult}
          <div class="bd-loading" role="status"><span class="bd-sr-only">{$t('queryStats')}</span>
            {#each Array(7) as _, i (i)}<div class="bd-skeleton-row" aria-hidden="true"><span class="bd-skeleton-avatar"></span><span class="bd-skeleton-name"></span>{#each Array(5) as _, j (j)}<span></span>{/each}</div>{/each}
          </div>
        {:else if balanceStatus === 'error' && !balanceResult}
          <div class="bd-empty"><iconify-icon icon="lucide:cloud-off"></iconify-icon><h3>{$t('noStats')}</h3><p>{balanceError}</p><button type="button" class="bd-action" onclick={onRetry}><iconify-icon icon="lucide:rotate-cw"></iconify-icon>{$t('retryStats')}</button></div>
        {:else if !activeList.length}
          <div class="bd-empty"><iconify-icon icon={validCount ? 'lucide:search-x' : 'lucide:chart-no-axes-column'}></iconify-icon><h3>{validCount ? $t('noAgents') : $t('noValid')}</h3><p>{validCount ? $t('tryAgents') : $t('tryFilters')}</p>{#if query || position}<button type="button" class="bd-action" onclick={clearLocalFilters}>{$t('clearLocal')}</button>{:else if filterCount}<button type="button" class="bd-action" onclick={onResetFilters}>{$t('resetScope')}</button>{/if}</div>
        {:else}
          <table class="bd-table" class:bd-comparing={hasCompare}>
            <caption class="bd-sr-only">{#if $english}S{selectedSeasonCode} {$t(showAttackers ? 'attack' : 'defense')} rankings{#if hasCompare && !comparisonMalformed}, compared with S{selectedSeason2Code}{/if}{:else}{selectedSeason?.name}的{showAttackers ? $t('attack') : $t('defense')}排名。{#if hasCompare && !comparisonMalformed}与{selectedSeason2?.name}对比，上排当前，下排对比。{/if}{/if}</caption>
            <thead><tr><th scope="col" class="bd-rank">#</th><th scope="col" class="bd-name-col">{$t('agent')}</th>
              {#each balanceMetrics as { field, label } (field)}<th scope="col" class:bd-sorted={effectiveSort === field} aria-sort={effectiveSort === field ? sortDesc ? 'descending' : 'ascending' : 'none'}>
                <button type="button" disabled={field === 'score' && !scoreAvailable} onclick={() => onSetSort(field)}>{$t(field)}<iconify-icon icon={effectiveSort === field ? sortDesc ? 'lucide:arrow-down' : 'lucide:arrow-up' : 'lucide:arrow-down-up'}></iconify-icon></button>
              </th>{/each}
            </tr></thead>
            <tbody>{#each activeList as hero, index (hero.id)}<tr>
              <td class="bd-rank"><span class="bd-rank-badge" class:bd-rank-top={index < 3}>{index + 1}</span></td>
              <th scope="row" class="bd-name-col">{@render identity(hero, index + 1)}</th>
              {#each balanceMetrics as { field, label } (field)}<td class:bd-sorted={effectiveSort === field} class:bd-win-rate={field === 'winRate'}><span class="bd-metric-label">{$t(field)}</span>{@render metric(hero, field)}</td>{/each}
            </tr>{/each}</tbody>
          </table>
        {/if}
      </div>
    </section>

    <footer class="bd-footer">
      <span class="bd-footer-note"><iconify-icon icon="lucide:info" aria-hidden="true"></iconify-icon>{!scoreAvailable || (hasCompare && !compareScoreAvailable) ? $t('scoreHelp') : hasCompare ? $t('deltaHelp') : $t('onlyValid')}</span>
      <div class="bd-footer-actions">
        <a href="https://klbq.idreamsky.com/balanceData" target="_blank" rel="noopener noreferrer" class="bd-footer-source">{$t('dataSource')} <iconify-icon icon="lucide:arrow-up-right" aria-hidden="true"></iconify-icon></a>
        <CsvExport disabled={settingsLoading || balanceStatus !== 'ready' || comparisonMalformed}
          options={[{ title: $t('csvRank'), rows: activeList.length, columns: exportScope.header.length,
            description: exportScope.description, download: exportRanking }]}
          note={$t('csvHelp')} />
        <button type="button" class="bd-text-button" disabled={settingsLoading || balanceStatus === 'loading' || balanceStatus === 'idle'} onclick={onRefresh} aria-label={$t('refreshStats')}><iconify-icon icon="lucide:rotate-cw" aria-hidden="true"></iconify-icon>{$t('refresh')}</button>
      </div>
    </footer>
  </div>
</dialog>
