<script lang="ts">
  import type { Weapon } from './weaponStats';

  let { row }: { row: Weapon } = $props();
  const hits = $derived([
    { label: '身体', damage: row.damage[0], t210: row.ttk210[0], t230: row.ttk230[0] },
    { label: '爆头', damage: row.head, t210: row.head210[0], t230: row.head230[0] },
    { label: '头伤强化', damage: row.bonus, t210: row.head210[1], t230: row.head230[1] }
  ]);
</script>

{#snippet kill(time: number | null, shots: number | null)}
  <td>
    {#if time == null}—{:else}
      {time === 0 ? '瞬杀' : time + ' ms'}
      <small>{shots == null ? '—' : shots + ' 发'}</small>
    {/if}
  </td>
{/snippet}

<table aria-label={row.name + ' 10 米命中伤害、击杀时间和所需弹数'}>
  <thead>
    <tr><th scope="col">命中</th><th scope="col">伤害</th><th scope="col">210 血</th><th scope="col">230 血</th></tr>
  </thead>
  <tbody>
    {#each hits as hit, index}
      <tr>
        <th scope="row">{hit.label}</th>
        <td>{hit.damage ?? '—'}</td>
        {@render kill(hit.t210, row.btk210[index])}
        {@render kill(hit.t230, row.btk230[index])}
      </tr>
    {/each}
  </tbody>
</table>

<style>
  table { width:100%; border-collapse:collapse; font-size:13px; line-height:1.4 }
  th,td { padding:6px 2px; text-align:right; border-bottom:1px solid var(--border); font-weight:500; white-space:nowrap }
  th:first-child { text-align:left }
  thead th,small { color:var(--muted-foreground); font-size:12px; font-weight:400 }
  small { display:block }
</style>
