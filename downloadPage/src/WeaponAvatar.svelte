<script lang="ts">
  import BalanceAvatar from './BalanceAvatar.svelte';
  import { resolveWeaponAvatarId } from './weaponStats';
  let {name}: {name:string} = $props();
</script>

<span class="portrait" aria-hidden="true">
  {#key name}<BalanceAvatar id={resolveWeaponAvatarId(name) ?? -1} {name}/>{/key}
</span>

<style>
  .portrait {display:grid;flex:none;width:32px;height:32px;background:var(--surface-subtle);border-radius:8px;overflow:hidden}
  .portrait :global(.bd-avatar) {position:relative;display:grid;place-items:center;width:32px;height:32px}
  .portrait :global(.bd-avatar-image) {position:absolute;inset:0;width:100%;height:100%;object-fit:cover}
  .portrait :global(.bd-avatar-image:not(.bd-avatar-loaded *)) {opacity:0}
</style>
