<script lang="ts">
  import { weaponText } from './weapon-panel';
  import { buildName, metricLabels } from './i18n/weapon';
  import { t, gameName, english } from './i18n/locale';
  import { tick } from 'svelte';
  import { metrics, parseWeaponTable, rankWeapons, weaponRows, weaponKey, isUnlistedWeapon,
    nearestDistance, sampleAt, distanceNotice, type Metric, type WeaponTable,
    type Weapon } from './weaponStats';
  import WeaponResults from './WeaponResults.svelte';
  import WeaponComparePanel from './WeaponComparePanel.svelte';
  import CsvExport from './CsvExport.svelte';
  import { csvText } from './csv';
  import { downloadBlob } from './search/download/blob';
  import './weapon-dialog.css';

  const metricKeys = Object.keys(metrics) as Metric[];
  const source = 'https://wiki.biligame.com/klbq/主武器理论数据表';
  let dialog: HTMLDialogElement;
  let scroll = $state<HTMLDivElement>();
  let track = $state<HTMLDivElement>();
  let backButton = $state<HTMLButtonElement>();
  let returnFocus: HTMLElement | null;
  let table = $state.raw<WeaponTable>();
  let error = $state(false);
  let loading = $state(false);
  let distance = $state(10);
  let metric = $state<Metric>('dps');
  let base = $state(true);
  let query = $state('');
  let pin = $state('');
  let expanded = $state('');
  let comparing = $state.raw<Weapon>();
  let width = $state(window.innerWidth);
  let height = $state(window.innerHeight);
  const landscape = $derived(height <= 520 && width >= 601);
  const cards = $derived(width <= 640 && !landscape);
  const distances = $derived([...new Set(table?.rows.flatMap(r => r.meters))].sort((a,b) => a-b));
  const samples = $derived(table ? rankWeapons(table, metric, distance, base, query) : []);
  const notice = $derived(table && distanceNotice(table,distance,base,$english));
  const pinned = $derived(table?.rows.find(row => weaponKey(row) === pin));
  const baseline = $derived(pinned ? sampleAt(pinned,distance) : null);
  const allCount = $derived(table?.rows.reduce((n,row) => n+row.meters.length, 0) ?? 0);
  const alternatives = $derived.by(() => {
    if (!table || samples.length) return;
    const hits = rankWeapons(table,metric,distance,false,query);
    if (hits.length) return {distance, base:false};
    for (const d of [...distances].sort((a,b) => Math.abs(a-distance) - Math.abs(b-distance))) {
      const matches = rankWeapons(table,metric,d,false,query);
      if (matches.length) return {distance:d, base:base && !!rankWeapons(table,metric,d,true,query).length};
    }
  });

  $effect(() => {
    void distance; void base; void metric; void query;
    scroll?.scrollTo(0,0);
  });
  $effect(() => {
    void width; void distance;
    track?.querySelector('[aria-pressed="true"]')?.scrollIntoView({block:'nearest',inline:'center'});
  });

  export async function open() {
    if (!dialog.open) dialog.showModal();
    if (loading) return;
    loading = true;
    error = false;
    try {
      const response = await fetch('/data/weapons/weapons-v1.json');
      if (!response.ok) throw new Error();
      table = parseWeaponTable(await response.json(), table);
      if (!distances.includes(distance)) distance = 10;
      if (!pinned) pin = '';
    } catch { error = true; }
    finally { loading = false; }
  }

  function save(all: boolean) {
    if (!table) return;
    const rows = weaponRows(table, all ? undefined : {samples,metric});
    const suffix = all ? '全部' : metrics[metric] + '-' + distance + 'm-' + (base ? '基础状态' : '全部状态');
    downloadBlob(new Blob([csvText(rows)], {type:'text/csv;charset=utf-8'}), `主武器-${table.version}-${suffix}.csv`);
  }

  function backdrop(event:MouseEvent) {
    if (event.target !== dialog) return;
    const box = dialog.getBoundingClientRect();
    if (event.clientX < box.left || event.clientX > box.right ||
        event.clientY < box.top || event.clientY > box.bottom) dialog.close();
  }

  function showAlternative() {
    // Changing either filter invalidates the empty-state suggestion.
    const next = alternatives;
    if (!next) return;
    base = next.base;
    distance = next.distance;
  }

  async function compare(row:Weapon) {
    returnFocus = document.activeElement as HTMLElement | null;
    comparing = row;
    await tick();
    backButton?.focus();
  }

  async function back() {
    comparing = undefined;
    await tick();
    returnFocus?.focus({preventScroll:true});
  }

  async function moveDetail(row:Weapon,d:number) {
    if (!table) return;
    if (!rankWeapons(table,metric,d,base,query).some(s=>s.row===row)) {
      base = false;
      query = '';
    }
    expanded = weaponKey(row);
    distance = d;
    await tick();
    scroll?.querySelector('.wd-expanded')?.scrollIntoView({block:'start'});
  }
</script>

<svelte:window bind:innerWidth={width} bind:innerHeight={height}/>

<dialog class="wd-dialog" aria-labelledby="weaponTitle" bind:this={dialog}
    onclick={backdrop} onclose={() => comparing = undefined}
    oncancel={(event) => { if (comparing) { event.preventDefault(); back(); } }}>
  <div class="wd-shell">
    <div class="wd-tools" class:wd-compare={!!comparing}>
      <header class="wd-header">
        {#if comparing}
          <button type="button" class="wd-link" bind:this={backButton} onclick={back}>{$t('back')}</button>
        {:else}
          <svg class="wd-brand" viewBox="0 0 24 24" aria-hidden="true"><path d="M4 20V10m8 10V4m8 16v-7" stroke="currentColor" stroke-width="3" stroke-linecap="round"/></svg>
        {/if}
        <h2 id="weaponTitle">{comparing ? $t('comparison') : $t('ranking')}</h2>
        {#if table}
          <div class="wd-meta"><span>{table.seasons}</span><span>{$t('updated')} {table.version}</span><span>{$t('compiled')} {table.author}</span></div>
        {/if}
      </header>
      <div class="wd-actions">
        <a href={source} target="_blank" rel="noopener noreferrer">{$t('wiki')}</a>
        <button type="button" class="wd-icon" aria-label={$t('close')} onclick={()=>dialog.close()}>
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M6 18L18 6"/></svg>
        </button>
      </div>
      {#if table && !comparing}
        {#if cards || landscape}
          <div class="wd-switch wd-metrics" role="group" aria-label={$t('metric')}>
            {#each metricKeys as m}
              <button type="button" aria-pressed={metric===m} onclick={()=>metric=m}>{$metricLabels[m]}</button>
            {/each}
          </div>
        {/if}
        <div class="wd-distances" role="group" aria-label={$t('range')} bind:this={track}>
          <span>{$t('distance')}</span>
          {#each distances as d}
            <button type="button" aria-pressed={distance===d} aria-label={d+($english?' m':' 米')} title={distanceNotice(table,d,base,$english) ?? undefined}
                onclick={()=>distance=d}>{d}m</button>
          {/each}
        </div>
        <div class="wd-switch wd-states" role="group" aria-label={$t('build')}>
          <button type="button" aria-pressed={base} onclick={()=>base=true}>{$t('base')}</button>
          <button type="button" aria-pressed={!base} onclick={()=>base=false}>{$t('all')}</button>
        </div>
        <label class="wd-search">
          <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg>
          <input type="search" placeholder={cards ? $t('weaponHintShort') : $t('weaponHint')} aria-label={$t('weaponQuery')} bind:value={query}/>
        </label>
        <span class="wd-count" role="status">{$weaponText.count(samples.length)}</span>
      {/if}
    </div>
    {#if error}
      <div class="wd-message" class:wd-empty={!table} role="alert">
        <span>{table ? $t('oldData') : $t('unavailable')}</span>
        <button type="button" class="wd-link" onclick={open}>{$t('retry')}</button>
      </div>
    {/if}
    {#if table}
      {#if comparing}
        <WeaponComparePanel {table} initial={pinned ?? comparing} other={pinned && pinned !== comparing ? comparing : undefined} {metric} {distance}/>
      {/if}
      <div class="wd-ranking" hidden={!!comparing}>
        {#if pinned}
          <div class="wd-pinbar" role="status">
            <span class="wd-pinbar-info">
              <span class="wd-pinbar-tag">{$t('reference')}</span>
              <strong>{$gameName(pinned.name)}</strong>
              <span class="wd-pinbar-state">{$buildName(pinned.state)}</span>
              {#if !baseline}
                <span class="wd-pinbar-warn">{$weaponText.noBaseline(distance)}</span>
              {/if}
            </span>
            <span class="wd-pinbar-actions">
              {#if !baseline}
                {@const nearest = nearestDistance(pinned,distance)}
                <button class="wd-pinbar-btn" type="button" onclick={()=>distance=nearest}>{$weaponText.back(nearest)}</button>
              {/if}
              <button type="button" class="wd-pinbar-btn is-accent" onclick={()=>pinned && compare(pinned)}>{$t('comparison')}</button>
              <button type="button" class="wd-pinbar-btn" onclick={()=>pin=''}>{$t('clearPin')}</button>
            </span>
          </div>
        {/if}
        <div class="wd-scroll" bind:this={scroll}>
          {#if notice || cards}
            <div class="wd-note">{notice ?? ($english ? `Results: ${samples.length}` : `共 ${samples.length} 条结果`)}</div>
          {/if}
          {#if samples.length}
            <WeaponResults {table} {samples} {metric} {base} {distance} {baseline} {cards} {pin}
              bind:expanded onsort={m=>metric=m} onpin={row=>pin=pin===weaponKey(row)?'':weaponKey(row)}
              oncompare={compare} onmove={moveDetail}/>
          {:else}
            <div class="wd-empty" role="status">
              <strong>{alternatives ? $t('noResults') : isUnlistedWeapon(table,query) ? $t('unlisted') : $t('unknown')}</strong>
              {#if alternatives}
                <button type="button" class="wd-link" onclick={showAlternative}>
                  {alternatives.distance===distance ? $t('showAll') : $weaponText.show(alternatives.distance)}
                </button>
              {/if}
              <button type="button" class="wd-link" onclick={()=>{query='';base=true;distance=10}}>{$t('reset')}</button>
            </div>
          {/if}
        </div>
        <footer class="wd-footer">
          <a href={source} target="_blank" rel="noopener noreferrer">{$t('wiki')}</a>
          <span>{$english ? (baseline ? 'Compared with your baseline.' : 'Compared with the leader for each metric.') : 'DPS 从高到低，TTK 从短到长。' + (baseline ? '差值相对所选基准。' : '差值相对各指标榜首。')}</span>
          <CsvExport disabled={loading} options={[
            {title:$t('filtered'), rows:samples.length, columns:30, description:$english ? `${distance} m, ${base?$t('base'):$t('all')}, ${$metricLabels[metric]}${query.trim() ? `, search: ${query.trim()}` : ''}` : `${distance} 米，${base?$t('base'):$t('all')}，按 ${$metricLabels[metric]} 排序${query.trim() ? `，搜索「${query.trim()}」` : ''}`, download:()=>save(false)},
            {title:$t('complete'), rows:allCount, columns:30, description:$t('allRanges'), download:()=>save(true)}
          ]} note={$english ? '30 columns with original Chinese headers and values. Headshot and BTK data are recorded at 10 m only.' : '共 30 列，包含版本、排行、武器参数、伤害、DPS、两种血量的 TTK、射击间隔、清空时间及来源。爆头数据和击杀弹数仅填写在 10 米行。'}/>
        </footer>
      </div>
    {:else if loading}
      <div class="wd-skeleton" role="status" aria-label={$t('loading')}>
        {#each Array(9) as _}<div></div>{/each}
      </div>
    {/if}
  </div>
</dialog>
