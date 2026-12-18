<script lang="ts">
  import { t } from './i18n/locale';
  import { metricLabels } from './i18n/weapon';
  import { metrics, type Metric } from './weaponStats';
  let { metric, onchange }: { metric: Metric; onchange: (metric: Metric) => void } = $props();
  const options = Object.keys(metrics) as Metric[];
</script>

<div role="group" aria-label={$t('metricChoice')}>
  {#each options as option}
    <button type="button" aria-pressed={metric === option} onclick={() => onchange(option)}>
      {$metricLabels[option]}
    </button>
  {/each}
</div>

<style>
  div { display:flex; padding:3px; background:var(--surface-subtle); border:1px solid var(--border); border-radius:9px }
  div button { font-size:12px; font-weight:600; flex:1 0 auto; min-height:32px; color:var(--muted-foreground); border:0; border-radius:6px; background:transparent; padding:0 6px }
  button:hover { color:var(--foreground); background:var(--surface-hover) }
  button[aria-pressed=true] { color:var(--brand-accent-ink); background:var(--brand-accent-soft) }
  button:focus-visible { outline:2px solid var(--ring); outline-offset:-2px }
  @media (pointer:coarse) { div button { min-height:38px } }
</style>
