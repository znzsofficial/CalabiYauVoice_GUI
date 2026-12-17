<script lang="ts">
  import { formatWeaponState, statesForCharacter, sampleAt, deltaFrom, isBaseState, type Metric, type Weapon, type WeaponTable } from './weaponStats';
  import { resultText, specs } from './weapon-panel';
  import WeaponHits from './WeaponHits.svelte';
  import WeaponMetricSwitch from './WeaponMetricSwitch.svelte';

  let { table, row, metric, distance, pinned, onpin, oncompare, ondistance, onstate }: {
    table: WeaponTable; row: Weapon; metric: Metric; distance: number; pinned: boolean;
    onpin: () => void; oncompare: () => void; ondistance: (distance: number) => void; onstate: (row: Weapon) => void;
  } = $props();

  let selected = $derived(metric);
  const maximum = $derived(Math.max(1, ...row[selected]));
  const variants = $derived(statesForCharacter(table, row.name));
  const base = $derived(variants.find(r => isBaseState(r.state)));
  const reference = $derived(base && sampleAt(base, distance));
  const columns: Metric[] = ['dps', 'ttk210', 'ttk230'];
</script>

<section aria-label={row.name + '武器详情'} class="detail">
  <div class="actions">
    <strong>{row.name}　{formatWeaponState(row.state)}</strong>
    <button type="button" aria-pressed={pinned} onclick={onpin}>{pinned ? '取消基准' : '设为基准'}</button>
    <button class="compare" type="button" onclick={oncompare}>对比另一把武器</button>
  </div>
  <dl>
    {#each specs as spec}
      <div>
        <dt>{spec.label}</dt>
        <dd>{spec.read(row).toFixed(spec.decimals)} <small>{spec.unit}</small></dd>
      </div>
    {/each}
  </dl>
  <div class="columns">
    <div>
      <h3>各距离表现</h3>
      <WeaponMetricSwitch metric={selected} onchange={(value) => selected = value} />
      <p>{selected === 'dps' ? '条越长，平均秒伤越高。' : '首发命中时为 0 ms，耗时越短越快。'}</p>
      {#each row.meters as meters, i}
        <button class="measure" type="button" aria-pressed={meters === distance}
          aria-label={`查看 ${meters} 米排行，伤害 ${row.damage[i]}，${resultText(row[selected][i], selected)}`}
          onclick={() => ondistance(meters)}>
          <span>{meters} 米</span>
          <small>伤害 {row.damage[i]}</small>
          <span class="track" aria-hidden="true"><span style:width={100 * row[selected][i] / maximum + '%'}></span></span>
          <b>{resultText(row[selected][i], selected)}</b>
        </button>
      {/each}
    </div>
    <div>
      <h3>10 米伤害与击杀弹数</h3>
      <WeaponHits {row}/>
      {#if table.notes[row.name]}<p class="note">{table.notes[row.name]}</p>{/if}
    </div>
    <div>
      <h3>状态对照（{distance} 米）</h3>
      <p>{reference ? '括号内为相对基础状态的变化，TTK 单位 ms。' : '该距离无基础状态数据，TTK 单位 ms。'}</p>
      <div class="variant labels"><span>状态</span><span>DPS</span><span>210 血</span><span>230 血</span></div>
      {#each variants as variant}
        {@const sample = sampleAt(variant, distance)}
        <button type="button" class="variant" aria-pressed={variant === row}
          onclick={() => onstate(variant)}>
          <span>{formatWeaponState(variant.state)}</span>
          {#each columns as key}
            <span>
              {sample ? variant[key][sample.i] : '—'}
              {#if sample && reference && variant !== base}
                {@const gap = deltaFrom(sample, reference.row[key][reference.i], key)}
                <small class:gain={key === 'dps' ? gap > 0 : gap < 0}>({gap > 0 ? '+' : ''}{gap})</small>
              {/if}
            </span>
          {/each}
        </button>
      {/each}
      {#if variants.some(v => !v.meters.includes(distance))}
        <p>选择缺少该距离数据的状态时，将切换到最近的已收录距离。</p>
      {/if}
    </div>
  </div>
</section>

<style>
  .detail { container-type:inline-size; text-align:left; font-size:13px; line-height:1.5; font-weight:400; font-variant-numeric:tabular-nums; white-space:normal; color:var(--foreground); padding:12px 16px 14px; background:var(--surface-subtle) }
  .detail button { font:inherit; color:inherit; background:none; border:0; min-height:34px; border-radius:7px; transition:background-color .14s ease,border-color .14s ease,color .14s ease }
  button:hover { background:var(--surface-hover) }
  button:focus-visible { outline:2px solid var(--ring); outline-offset:-2px }
  button[aria-pressed=true] { background:var(--brand-accent-soft); color:var(--brand-accent-ink); font-weight:600 }
  .actions { display:flex; align-items:center; gap:8px; flex-wrap:wrap }
  .actions strong { margin-right:auto; font-size:15px }
  .actions button { border:1px solid var(--border-strong); background:var(--card); padding:4px 12px; font-weight:500 }
  .actions .compare { background:var(--brand-accent-soft); color:var(--brand-accent-ink); border-color:color-mix(in oklch,var(--brand-accent) 40%,var(--border)); font-weight:600 }
  .actions .compare:hover { background:var(--brand-accent); color:var(--primary-foreground); border-color:var(--brand-accent) }
  dl { display:grid; grid-template-columns:repeat(4,1fr); margin:10px 0 12px; padding:8px 0; border-block:1px solid var(--border); gap:8px }
  small,dt,p,.labels { font-size:12px; color:var(--muted-foreground) }
  dd { margin:0; font-weight:600; font-size:15px }
  dd small { font-weight:400 }
  p { margin:6px 0 }
  .note { border-inline-start:2px solid var(--brand-accent); padding-left:8px; font-size:13px }
  .columns { display:grid; grid-template-columns:1fr 1fr 1.15fr; gap:18px }
  h3 { margin:0 0 8px; font-size:14px }
  .variant,.measure { width:100%; padding:5px 6px; display:grid; align-items:center; grid-template-columns:minmax(0,1fr) repeat(3,52px); gap:3px; text-align:right }
  .variant span:first-child,.measure span:first-child { text-align:left }
  .variant small { display:block; font-size:11px }
  .gain { color:var(--success) }
  .measure { grid-template-columns:auto auto 1fr 65px; gap:7px }
  .track { height:6px; border-radius:99px; background:repeating-linear-gradient(to right,color-mix(in oklch,var(--border-strong) 70%,transparent) 0 1px,transparent 1px 25%),color-mix(in oklch,var(--border) 75%,transparent); overflow:hidden }
  .track span { display:block; height:100%; border-radius:99px; background:var(--brand-accent-ink) }
  @container (max-width:840px) {
    .columns { grid-template-columns:1fr 1fr }
    .columns > :last-child { grid-column:1/-1 }
    .variant { grid-template-columns:1.5fr repeat(3,1fr) }
  }
  @container (max-width:548px) {
    .columns { display:flex; flex-direction:column }
    dl { grid-template-columns:1fr 1fr }
    .actions strong { width:100% }
    .actions button { flex:auto }
    .variant { grid-template-columns:minmax(0,1fr) repeat(3,46px) }
    .measure { gap:4px }
    .detail button { min-height:42px }
  }
  @media(max-width:600px) { .detail { padding:10px } }
</style>
