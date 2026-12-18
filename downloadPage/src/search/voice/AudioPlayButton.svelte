<script lang="ts">
  import { english } from '../../i18n/locale';
  import { createAudioPreview, idleAudioPreview } from '../preview';

  let {
    src = '',
    size = 'sm' as 'sm' | 'md',
    label = '',
  }: {
    src?: string;
    size?: 'sm' | 'md';
    label?: string;
  } = $props();

  let playback = $state(idleAudioPreview);
  const preview = createAudioPreview(next => playback = next);

  $effect(() => {
    void src;
    return preview.stop;
  });

  const pct = $derived(
    playback.url === src && playback.duration > 0
      ? Math.max(0, Math.min(100, (playback.currentTime / playback.duration) * 100))
      : 0
  );
  const isActive = $derived(playback.url === src && playback.playing);
  const isBuffering = $derived(isActive && playback.buffering);
  const ariaLabel = $derived.by(() => {
    const action = $english ? (isBuffering ? 'Buffering, pause' : isActive ? 'Pause' : 'Play') : isBuffering ? '正在缓冲，点击暂停' : isActive ? '暂停' : '播放';
    return label ? `${action} ${label}` : action;
  });
  const C = 2 * Math.PI * 15;
</script>

<button
  class="audio-ring"
  class:size-md={size === 'md'}
  class:playing={isActive}
  class:buffering={isBuffering}
  type="button"
  aria-label={ariaLabel}
  aria-pressed={isActive}
  aria-busy={isBuffering || undefined}
  onclick={() => preview.toggle(src)}
  disabled={!src}
>
  <span class="audio-ring-visual" aria-hidden="true">
    <svg class="audio-ring-svg" viewBox="0 0 36 36" fill="none">
      <circle cx="18" cy="18" r="15" stroke="var(--border)" stroke-width="2.25" fill="none" />
      {#if isBuffering}
        <circle
          class="audio-ring-buffer"
          cx="18"
          cy="18"
          r="15"
          stroke="var(--brand-accent)"
          stroke-width="2.25"
          fill="none"
          stroke-linecap="round"
          stroke-dasharray={`${C * 0.28} ${C * 0.72}`}
        />
      {:else if pct > 0}
        <circle
          cx="18"
          cy="18"
          r="15"
          stroke="var(--brand-accent)"
          stroke-width="2.25"
          fill="none"
          stroke-linecap="round"
          stroke-dasharray={C}
          stroke-dashoffset={C * (1 - pct / 100)}
        />
      {/if}
    </svg>
    <span class="audio-ring-core">
      {#if isBuffering}
        <span class="audio-ring-spinner"></span>
      {:else if isActive}
        <svg viewBox="0 0 24 24" fill="currentColor"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>
      {:else}
        <svg viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>
      {/if}
    </span>
  </span>
</button>

<style>
  .audio-ring {
    position: relative;
    width: 38px;
    height: 38px;
    border: 0;
    border-radius: 999px;
    background: transparent;
    color: inherit;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex: 0 0 auto;
    cursor: pointer;
    padding: 0;
  }

  .audio-ring.size-md {
    width: 48px;
    height: 48px;
  }

  .audio-ring:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .audio-ring:disabled {
    opacity: 0.35;
    cursor: not-allowed;
  }

  .audio-ring-visual {
    position: relative;
    width: 32px;
    height: 32px;
    display: flex;
    align-items: center;
    justify-content: center;
  }

  .audio-ring.size-md .audio-ring-visual {
    width: 44px;
    height: 44px;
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

  .audio-ring-buffer {
    transform-origin: center;
    animation: spin 0.9s linear infinite;
  }

  .audio-ring-core {
    position: relative;
    z-index: 1;
    width: 24px;
    height: 24px;
    border-radius: 999px;
    display: flex;
    align-items: center;
    justify-content: center;
    background: var(--surface-subtle);
    color: var(--foreground);
    transition: background-color 0.15s ease, color 0.15s ease, transform 0.15s ease;
  }

  .audio-ring.size-md .audio-ring-core {
    width: 34px;
    height: 34px;
  }

  .audio-ring-core svg {
    width: 12px;
    height: 12px;
  }

  .audio-ring.size-md .audio-ring-core svg {
    width: 15px;
    height: 15px;
  }

  .audio-ring-spinner {
    width: 12px;
    height: 12px;
    border: 2px solid color-mix(in oklch, var(--brand-accent) 28%, transparent);
    border-top-color: var(--brand-accent);
    border-radius: 50%;
    animation: spin 0.8s linear infinite;
  }

  .audio-ring.size-md .audio-ring-spinner {
    width: 15px;
    height: 15px;
  }

  .audio-ring:hover:not(:disabled) .audio-ring-core {
    background: var(--surface-hover);
    transform: scale(1.06);
  }

  .audio-ring:active:not(:disabled) .audio-ring-core {
    transform: scale(0.94);
  }

  .audio-ring.playing:not(.buffering) .audio-ring-core {
    background: var(--brand-accent);
    color: var(--primary-foreground);
  }

  .audio-ring.buffering .audio-ring-core {
    background: var(--brand-accent-soft);
  }

  @media (max-width: 640px) {
    .audio-ring {
      width: 42px;
      height: 42px;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .audio-ring-core { transition: none; }
    .audio-ring:hover:not(:disabled) .audio-ring-core,
    .audio-ring:active:not(:disabled) .audio-ring-core { transform: none; }
    .audio-ring-buffer,
    .audio-ring-spinner { animation-duration: 1.6s; }
  }
</style>
