<script lang="ts">
  import { createAudioPreview, idleAudioPreview } from '../preview';

  let { src = '' }: { src?: string } = $props();
  let playback = $state(idleAudioPreview);
  const preview = createAudioPreview(next => playback = next);

  $effect(() => {
    void src;
    return preview.stop;
  });

  const pct = $derived(playback.url === src && playback.duration > 0 ? Math.max(0, Math.min(100, (playback.currentTime / playback.duration) * 100)) : 0);
  const isActive = $derived(playback.url === src && playback.playing);
  const C = 2 * Math.PI * 11;
</script>

<button class="audio-ring" class:playing={isActive} type="button" aria-label={isActive ? '暂停' : '播放'} onclick={() => preview.toggle(src)} disabled={!src}>
  <svg class="audio-ring-svg" viewBox="0 0 26 26" fill="none">
    <circle cx="13" cy="13" r="11" stroke="var(--border)" stroke-width="2" fill="none" />
    <circle cx="13" cy="13" r="11" stroke="var(--muted-foreground)" stroke-width="2" fill="none" stroke-linecap="round" stroke-dasharray={C} stroke-dashoffset={C * (1 - pct / 100)} />
  </svg>
  <span class="audio-ring-core">
    {#if isActive}
      <svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>
    {:else}
      <svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>
    {/if}
  </span>
</button>

<style>
  .audio-ring {
    position: relative;
    width: 30px;
    height: 30px;
    border: 0;
    border-radius: 999px;
    background: transparent;
    color: inherit;
    display: flex;
    align-items: center;
    justify-content: center;
    flex: 0 0 auto;
    cursor: pointer;
    padding: 0;
  }
  .audio-ring:disabled {
    opacity: 0.3;
    cursor: not-allowed;
  }
  .audio-ring svg { display: block; }
  .audio-ring-svg {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    transform: rotate(-90deg);
    pointer-events: none;
  }
  .audio-ring-core {
    position: relative;
    z-index: 1;
    width: 22px;
    height: 22px;
    border-radius: 999px;
    display: flex;
    align-items: center;
    justify-content: center;
    background: var(--background);
    color: var(--foreground);
    transition: background 0.2s, transform 0.15s;
  }
  .audio-ring-core svg {
    width: 11px;
    height: 11px;
  }
  .audio-ring:hover .audio-ring-core {
    background: var(--accent);
    transform: scale(1.08);
  }
  .audio-ring:active .audio-ring-core {
    transform: scale(0.92);
  }
  .audio-ring.playing .audio-ring-core {
    background: var(--primary);
    color: var(--primary-foreground);
  }
</style>
