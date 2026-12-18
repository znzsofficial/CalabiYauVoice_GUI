<script lang="ts">
  import { weaponNote, buildName, metricLabels } from './i18n/weapon';
  import { t, gameName, english } from './i18n/locale';
  import { metrics, weaponKey, deltaFrom, nearestDistance, type Metric, type Sample, type Weapon, type WeaponTable } from './weaponStats';
  import WeaponDetailPanel from './WeaponDetailPanel.svelte';
  import WeaponAvatar from './WeaponAvatar.svelte';

  let {table, samples, metric, distance, base, baseline, cards, pin, expanded=$bindable(),
    onsort, onpin, oncompare, onmove}: {
      table:WeaponTable; samples:Sample[]; metric:Metric; distance:number; base:boolean;
      baseline:{row:Weapon;i:number}|null; cards:boolean; pin:string; expanded:string;
      onsort:(metric:Metric)=>void; onpin:(row:Weapon)=>void; oncompare:(row:Weapon)=>void;
      onmove:(row:Weapon,d:number)=>void;
    } = $props();

  const columns = Object.keys(metrics) as Metric[];
  const best = $derived({
    dps: Math.max(...samples.map(s=>s.row.dps[s.i])),
    ttk210: Math.min(...samples.map(s=>s.row.ttk210[s.i])),
    ttk230: Math.min(...samples.map(s=>s.row.ttk230[s.i]))
  });

  function toggle(row:Weapon) {
    expanded = expanded === weaponKey(row) ? '' : weaponKey(row);
  }
</script>

{#snippet detail(row:Weapon)}
  <WeaponDetailPanel {table} {row} {metric} {distance} pinned={pin===weaponKey(row)}
    onpin={()=>onpin(row)} oncompare={()=>oncompare(row)} ondistance={d=>onmove(row,d)}
    onstate={target=>onmove(target,nearestDistance(target,distance))}/>
{/snippet}

{#snippet rank(n:number)}
  <span class="wd-rank" class:wd-top={n<=3}>{n}</span>
{/snippet}

{#snippet identity(row:Weapon)}
  <WeaponAvatar name={row.name}/>
  <span class="wd-name">{$gameName(row.name)}{#if table.notes[row.name]}<span class="wd-info" title={$weaponNote(table.notes[row.name])} aria-label={$t('note')}>ⓘ</span>{/if}
    {#if !base || row.state!=='无'}<small>{$buildName(row.state)}</small>{/if}
  </span>
{/snippet}

{#snippet score(sample:Sample,m:Metric)}
  {@const dps=m==='dps'}
  {@const diff=deltaFrom(sample,baseline ? baseline.row[m][baseline.i] : best[m],m)}
  <span class="wd-value">{sample.row[m][sample.i]}{#if !dps || cards} <span>{dps?'DPS':'ms'}</span>{/if}</span>
  <small class="wd-gap" class:wd-better={dps ? diff>0 : diff<0}>
    {#if diff===0}{!baseline?$t('first'):baseline.row===sample.row?$t('pinned'):$t('same')}
    {:else if dps}{diff>0?'+':''}{diff} DPS
    {:else}{diff<0?$t('faster'):$t('slower')} {Math.abs(diff)} ms{/if}
  </small>
{/snippet}

{#if cards}
  <ol class="wd-cards">
    {#each samples as sample (weaponKey(sample.row))}
      {@const row=sample.row}
      {@const open=expanded===weaponKey(row)}
      <li class:wd-expanded={open}>
        <button type="button" class="wd-card" aria-expanded={open} onclick={()=>toggle(row)}>
          {@render rank(sample.rank)}
          {@render identity(row)}
          <span class="wd-score">{@render score(sample,metric)}</span>
          <span class="wd-stats">
            <span>{$t('damage')} {row.damage[sample.i]}</span><span>{row.rpm} {$english ? 'RPM' : '发/分'}</span><span>{$t('ammo')} {row.ammo}</span>
          </span>
        </button>
        {#if open}{@render detail(row)}{/if}
      </li>
    {/each}
  </ol>
{:else}
  <table class="wd-table">
    <thead>
      <tr>
        <th scope="col">{$t('rank')}</th><th scope="col">{$t('agentBuild')}</th>
        {#each columns as m}
          <th scope="col" class:wd-sorted={metric===m} aria-sort={metric!==m ? 'none' : m==='dps'?'descending':'ascending'}>
            <button type="button" onclick={()=>onsort(m)}>{$metricLabels[m]}{#if metric===m}{m==='dps'?' ↓':' ↑'}{/if}</button>
          </th>
        {/each}
        <th scope="col">{$t('damage')}</th><th scope="col">{$t('rpm')}<span class="wd-rpm">{$t('rpmUnit')}</span></th><th scope="col" class="wd-ammo">{$t('ammo')}</th>
        <th scope="col">{$t('reference')}</th>
      </tr>
    </thead>
    <tbody>
      {#each samples as sample (weaponKey(sample.row))}
        {@const row=sample.row}
        {@const open=expanded===weaponKey(row)}
        {@const pinned=pin===weaponKey(row)}
        <!-- svelte-ignore a11y_click_events_have_key_events a11y_no_noninteractive_element_interactions (The row delegates to its keyboard-accessible label button.) -->
        <tr class="wd-row" class:wd-expanded={open} class:wd-selected={pinned} onclick={()=>toggle(row)}>
          <td>{@render rank(sample.rank)}</td>
          <th scope="row">
            <button class="wd-identity" type="button" aria-expanded={open}
              onclick={e=>{e.stopPropagation();toggle(row)}}>
              {@render identity(row)}
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d={open?'M6 15l6-6 6 6':'M6 9l6 6 6-6'}/></svg>
            </button>
          </th>
          {#each columns as m}
            <td class:wd-sorted={m===metric}>{@render score(sample,m)}</td>
          {/each}
          <td>{row.damage[sample.i]}</td><td>{row.rpm}</td><td class="wd-ammo">{row.ammo}</td>
          <td>
            <button type="button" class="wd-icon" aria-pressed={pinned}
              title={pinned ? $t('unpin'):$t('pin')} aria-label={$gameName(row.name)+' '+$buildName(row.state)+' '+$t(pinned?'unpin':'pin')}
              onclick={e=>{e.stopPropagation();onpin(row)}}>
              <svg viewBox="0 0 24 24" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 17v5M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z"/></svg>
            </button>
          </td>
        </tr>
        {#if open}<tr><td colspan="9" class="wd-detail">{@render detail(row)}</td></tr>{/if}
      {/each}
    </tbody>
  </table>
{/if}
