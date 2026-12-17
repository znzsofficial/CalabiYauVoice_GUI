<script lang="ts">
  import { formatWeaponState, statesForCharacter, sampleAt, unionMeters, deltaFrom, type Metric, type Weapon, type WeaponTable } from './weaponStats';
  import { resultText, gapText, specs } from './weapon-panel';
  import WeaponAvatar from './WeaponAvatar.svelte';
  import WeaponHits from './WeaponHits.svelte';
  import WeaponMetricSwitch from './WeaponMetricSwitch.svelte';

  let { table, initial, other, metric, distance }: {
    table: WeaponTable; initial: Weapon; other?: Weapon; metric: Metric; distance: number;
  } = $props();

  let selected = $derived(metric);
  const names = $derived([...new Set(table.rows.map(r => r.name))]);
  let pair: [Weapon, Weapon] = $derived([
    initial,
    other ?? table.rows.find(r => r.name !== initial.name && r.meters.includes(distance))
      ?? table.rows.find(r => r !== initial) ?? initial
  ]);
  const a = $derived(pair[0]);
  const b = $derived(pair[1]);
  const meters = $derived(unionMeters(a, b));

  function change(side: 0 | 1, next: Weapon) {
    pair = side === 0 ? [next, b] : [a, next];
  }
</script>

{#snippet slot(side: 0 | 1)}
  {@const row = pair[side]}
  {@const letter = side === 0 ? 'A' : 'B'}
  {@const variants = statesForCharacter(table, row.name)}
  <div class="slot">
    <span>{letter}</span>
    <WeaponAvatar name={row.name}/>
    <label>
      <select aria-label={letter + ' 角色'} value={row.name}
        onchange={(event) => change(side, statesForCharacter(table, event.currentTarget.value)[0])}>
        {#each names as name}<option value={name}>{name}</option>{/each}
      </select>
    </label>
    <label>
      <select aria-label={letter + ' 状态'} value={row.state} disabled={variants.length < 2}
        onchange={(event) => change(side, variants[event.currentTarget.selectedIndex])}>
        {#each variants as variant}<option value={variant.state}>{formatWeaponState(variant.state)}</option>{/each}
      </select>
    </label>
  </div>
{/snippet}

<section class="compare" aria-label="双武器对比数据">
  <div class="picker">
    {@render slot(0)}
    <button type="button" onclick={() => pair = [b, a]} aria-label="互换 A 和 B" title="互换 A 和 B">
      <svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
        <path d="M3 7h17l-4-4m5 14H4l4 4"/>
      </svg>
    </button>
    {@render slot(1)}
  </div>
  {#if a === b}
    <p role="status">两侧的角色和状态相同，可切换任一侧的状态或角色。</p>
  {/if}
  <div class="grid">
    <section>
      <h3>基础参数</h3>
      <table aria-label="基础参数对比">
        <thead>
          <tr><th scope="col">参数</th><th scope="col">A</th><th scope="col">B</th></tr>
        </thead>
        <tbody>
          {#each specs as spec}
            {@const left = spec.read(a)}
            {@const right = spec.read(b)}
            <tr>
              <th scope="row">{spec.label}</th>
              <td class:best={(left-right)*spec.better > 0}>{left.toFixed(spec.decimals)} <small>{spec.unit}</small></td>
              <td class:best={(right-left)*spec.better > 0}>{right.toFixed(spec.decimals)} <small>{spec.unit}</small></td>
            </tr>
          {/each}
        </tbody>
      </table>
    </section>
    <section>
      <div class="toolbar">
        <h3>各距离表现</h3>
        <WeaponMetricSwitch metric={selected} onchange={(key) => selected = key}/>
      </div>
      <table aria-label="各距离表现对比">
        <thead>
          <tr><th scope="col">距离</th><th scope="col">A</th><th scope="col">B</th><th scope="col">B 相对 A</th></tr>
        </thead>
        <tbody>
          {#each meters as m}
            {@const left = sampleAt(a, m)}
            {@const right = sampleAt(b, m)}
            {@const gap = left && right ? deltaFrom(right, a[selected][left.i], selected) : null}
            {@const advantage = (gap ?? 0) * (selected === 'dps' ? 1 : -1)}
            <tr class:current={distance === m}>
              <th scope="row">{m} 米</th>
              <td class:best={advantage < 0}>{left ? resultText(a[selected][left.i],selected) : '—'}</td>
              <td class:best={advantage > 0}>{right ? resultText(b[selected][right.i],selected) : '—'}</td>
              <td class:gain={advantage > 0} class:loss={advantage < 0}>{gapText(gap, selected)}</td>
            </tr>
          {/each}
        </tbody>
      </table>
      <p>{selected === 'dps' ? '秒伤越高越好。' : '按每发命中身体计算，击杀耗时越短越快。'}“—”表示原表未提供数据。</p>
    </section>
  </div>
  <h3>10 米伤害与击杀弹数</h3>
  <div class="hits">
    {#each pair as row, side}
      <section>
        <h4><span>{side === 0 ? 'A' : 'B'}</span>{row.name} <small>{formatWeaponState(row.state)}</small></h4>
        <WeaponHits {row}/>
        {#if table.notes[row.name]}<p>{table.notes[row.name]}</p>{/if}
      </section>
    {/each}
  </div>
</section>

<style>
  .compare { container-type:inline-size; min-height:0; flex:1; overflow:auto; overscroll-behavior:contain; padding:12px 22px max(24px,env(safe-area-inset-bottom)); color:var(--foreground); font-size:13px; font-variant-numeric:tabular-nums }
  .picker,.slot,.toolbar,h4 { display:flex; align-items:center; gap:10px }
  .picker { padding-bottom:15px; border-bottom:1px solid var(--border) }
  .slot { flex:1; min-width:0 }
  label { position:relative; min-width:0; flex:1 }
  label:last-child { flex:1.35 }
  label::after { content:''; position:absolute; inset:calc(50% - 5px) 11px auto auto; width:6px; height:6px; border:solid var(--muted-foreground); border-width:0 1.5px 1.5px 0; transform:rotate(45deg); pointer-events:none }
  .picker select,.picker button { font:inherit; background:var(--card); color:var(--foreground); border:1px solid var(--border-strong); border-radius:8px; height:40px; cursor:pointer }
  .picker select { appearance:none; padding:0 23px 0 8px; width:100% }
  .picker button { display:grid; place-items:center; width:42px; flex:none; color:var(--brand-accent-ink) }
  .picker select:hover,.picker button:hover { background:var(--surface-hover) }
  .picker select:disabled { color:var(--muted-foreground); cursor:default }
  .picker :is(button,select):focus-visible { outline:2px solid var(--ring); outline-offset:2px }
  span { font-weight:700; font-family:var(--mono); color:var(--brand-accent-ink) }
  .grid,.hits { display:grid; grid-template-columns:2fr 3fr; gap:28px }
  .hits { grid-template-columns:1fr 1fr }
  h3,h4,p { margin:0 }
  .toolbar { justify-content:space-between; flex-wrap:wrap; gap:6px }
  .grid, .compare > h3 { margin-top:20px }
  h3 { font-size:15px }
  .grid h3 { display:flex; align-items:center; min-height:40px }
  h4 { margin-top:12px; font-size:14px }
  small,p,thead th { font-weight:400; font-size:12px; color:var(--muted-foreground) }
  p { margin-top:8px; line-height:1.55 }
  table { width:100%; border-collapse:collapse; margin-top:6px }
  th,td { padding:9px 4px; border-bottom:1px solid var(--border); text-align:right; font-weight:500 }
  th:first-child { text-align:left }
  .best { color:var(--brand-accent-ink); font-weight:700; background:var(--brand-accent-soft) }
  .gain { color:var(--success); font-weight:600 }
  .loss { color:var(--muted-foreground) }
  .current th { color:var(--brand-accent-ink); font-weight:700 }
  @container (max-width:810px) {
    .slot { display:grid; grid-template-columns:auto auto 1fr; gap:6px }
    label:last-child { grid-column:1/-1 }
    .grid { grid-template-columns:1fr; gap:12px }
  }
  @container (max-width:590px) {
    .hits { grid-template-columns:1fr; gap:12px }
    .picker { display:grid; grid-template-columns:1fr auto; gap:8px }
    .slot { grid-template-columns:auto 28px 1fr 1.15fr; gap:6px }
    .slot :global(.portrait) { width:28px; height:28px; border-radius:7px }
    label:last-child { grid-column:auto }
    .picker button { grid-column:2; grid-row:1/3 }
    .picker svg { transform:rotate(90deg) }
    th,td { padding:9px 2px }
  }
  @container (max-width:390px) {
    .slot { grid-template-columns:auto 28px 1fr }
    label:last-child { grid-column:2/-1 }
    .toolbar { display:block }
    .grid { margin-top:8px }
  }
  @media(max-width:600px) { .compare { padding-inline:12px } }
</style>
