<script lang="ts">
  import { balanceAvatarSources } from './balanceAvatars';
  let { id, name, officialUrl }: { id: number; name: string; officialUrl?: string } = $props();
  let attempt = $state(0);
  let loaded = $state(false);
  const sources = $derived(balanceAvatarSources(id, officialUrl));
  $effect(() => { void id; void officialUrl; attempt = 0; loaded = false; });

  function handleError(): void {
    loaded = false;
    attempt += 1;
  }
</script>

<span class="bd-avatar bd-avatar-fallback" class:bd-avatar-loaded={loaded} aria-hidden="true">
  {#if !loaded}
    <span class="bd-avatar-initial">{name.charAt(0)}</span>
  {/if}
  {#if sources[attempt]}
    <img
      class="bd-avatar-image"
      src={sources[attempt]}
      alt=""
      width="96"
      height="96"
      loading="lazy"
      decoding="async"
      onload={() => loaded = true}
      onerror={handleError}
    >
  {/if}
</span>
