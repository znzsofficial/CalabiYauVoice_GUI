<script lang="ts">
  import { english } from '../i18n/locale';
  import { t } from '../i18n/locale';
  import { lightboxOffset } from './lightboxTransform';

  let {
    open = true,
    src = '',
    downloading = false,
    downloadError = '',
    hasPrev = false,
    hasNext = false,
    counter = '',
    onClose = () => {},
    onDownload = () => {},
    onPrev = () => {},
    onNext = () => {},
  }: {
    open?: boolean;
    src?: string;
    downloading?: boolean;
    downloadError?: string;
    hasPrev?: boolean;
    hasNext?: boolean;
    /** 形如 `3 / 12` 的位置计数，空串不显示 */
    counter?: string;
    onClose?: () => void;
    onDownload?: () => void;
    onPrev?: () => void;
    onNext?: () => void;
  } = $props();

  let dialogEl: HTMLDialogElement | undefined = $state();
  let stageEl: HTMLDivElement | undefined = $state();
  let imgEl: HTMLImageElement | undefined = $state();

  let loaded = $state(false);
  let loadError = $state(false);
  let attempt = $state(0);
  let zoomed = $state(false);
  let pinching = $state(false);
  let dragging = $state(false);

  // Bypass Svelte reactivity for high-frequency transform updates
  let scale = 1;
  let translateX = 0;
  let translateY = 0;
  let dragStartX = 0;
  let dragStartY = 0;
  let startTranslateX = 0;
  let startTranslateY = 0;
  let dragMoved = false;
  let pointers = new Map<number, { x: number; y: number }>();
  let pinchStartDistance = 0;
  let pinchStartScale = 1;
  let pinchCenterX = 0;
  let pinchCenterY = 0;
  let pinchStartTranslateX = 0;
  let pinchStartTranslateY = 0;
  let rafId = 0;
  let pendingTransform = false;

  function applyTransform(): void {
    pendingTransform = false;
    if (!imgEl) return;
    imgEl.style.transform = `translate(${translateX}px,${translateY}px) scale(${scale})`;
  }

  function scheduleTransform(): void {
    if (pendingTransform) return;
    pendingTransform = true;
    rafId = requestAnimationFrame(applyTransform);
  }

  function syncZoomedState(): void {
    zoomed = scale > 1.05;
  }

  function resetTransform(): void {
    cancelAnimationFrame(rafId);
    pendingTransform = false;
    scale = 1;
    translateX = 0;
    translateY = 0;
    pointers = new Map();
    dragging = false;
    pinching = false;
    dragMoved = false;
    syncZoomedState();
    if (imgEl) imgEl.style.transform = '';
  }

  function toggleZoom(): void {
    if (scale > 1.05) {
      resetTransform();
      return;
    }
    scale = 2.5;
    translateX = 0;
    translateY = 0;
    syncZoomedState();
    if (imgEl) imgEl.style.transform = 'translate(0px,0px) scale(2.5)';
  }

  function handleWheel(event: WheelEvent): void {
    event.preventDefault();
    if (!loaded || !stageEl || !imgEl || pointers.size || !event.deltaY) return;
    const oldScale = scale;
    const nextScale = Math.max(0.5, Math.min(15, scale * (event.deltaY > 0 ? 0.92 : 1.08)));
    scale = nextScale;
    if (nextScale <= 1.05) {
      resetTransform();
      return;
    }
    const ratio = nextScale / oldScale;
    const x = event.clientX - stageEl.clientWidth / 2;
    const y = event.clientY - stageEl.clientHeight / 2;
    translateX = lightboxOffset(translateX, x, x, ratio, imgEl.clientWidth * scale, stageEl.clientWidth);
    translateY = lightboxOffset(translateY, y, y, ratio, imgEl.clientHeight * scale, stageEl.clientHeight);
    syncZoomedState();
    scheduleTransform();
  }

  function startDrag(event: PointerEvent): void {
    if (!loaded || pointers.size >= 2) return;
    if (event.button !== 0 && event.pointerType === 'mouse') return;
    (event.target as Element).setPointerCapture?.(event.pointerId);
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });

    if (pointers.size === 1) {
      dragMoved = false;
      dragStartX = event.clientX;
      dragStartY = event.clientY;
      if (scale <= 1.05) return;
      dragging = true;
      startTranslateX = translateX;
      startTranslateY = translateY;
      return;
    }

    if (pointers.size === 2) {
      const points = [...pointers.values()];
      pinchStartDistance = distanceBetween(points[0], points[1]);
      pinchStartScale = scale;
      pinchCenterX = (points[0].x + points[1].x) / 2;
      pinchCenterY = (points[0].y + points[1].y) / 2;
      pinchStartTranslateX = translateX;
      pinchStartTranslateY = translateY;
      dragging = false;
      pinching = true;
      dragMoved = true;
    }
  }

  function moveDrag(event: PointerEvent): void {
    if (!stageEl || !imgEl || !pointers.has(event.pointerId)) return;
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });

    if (pointers.size >= 2) {
      const points = [...pointers.values()];
      const nextDistance = distanceBetween(points[0], points[1]);
      if (pinchStartDistance <= 0) return;
      const nextScale = Math.max(1, Math.min(15, pinchStartScale * (nextDistance / pinchStartDistance)));
      const ratio = nextScale / pinchStartScale;
      scale = nextScale;
      const cx = stageEl.clientWidth / 2;
      const cy = stageEl.clientHeight / 2;
      translateX = lightboxOffset(pinchStartTranslateX, pinchCenterX - cx, (points[0].x + points[1].x) / 2 - cx,
        ratio, imgEl.clientWidth * scale, stageEl.clientWidth);
      translateY = lightboxOffset(pinchStartTranslateY, pinchCenterY - cy, (points[0].y + points[1].y) / 2 - cy,
        ratio, imgEl.clientHeight * scale, stageEl.clientHeight);
      dragMoved = true;
      syncZoomedState();
      scheduleTransform();
      return;
    }

    if (!dragging) return;
    const dx = event.clientX - dragStartX;
    const dy = event.clientY - dragStartY;
    if (Math.hypot(dx, dy) > 4) dragMoved = true;
    translateX = lightboxOffset(startTranslateX, 0, dx, 1, imgEl.clientWidth * scale, stageEl.clientWidth);
    translateY = lightboxOffset(startTranslateY, 0, dy, 1, imgEl.clientHeight * scale, stageEl.clientHeight);
    scheduleTransform();
  }

  function endDrag(event: PointerEvent): void {
    if (!pointers.delete(event.pointerId)) return;
    dragging = false;
    pinching = false;
    const remaining = pointers.values().next().value;
    if (remaining && scale > 1.05) {
      dragStartX = remaining.x;
      dragStartY = remaining.y;
      startTranslateX = translateX;
      startTranslateY = translateY;
      dragging = true;
    } else if (scale <= 1.05) {
      scale = 1;
      translateX = translateY = 0;
      scheduleTransform();
    }
  }

  function distanceBetween(a: { x: number; y: number }, b: { x: number; y: number }): number {
    return Math.hypot(b.x - a.x, b.y - a.y);
  }

  function handleDialogClick(event: MouseEvent): void {
    if (event.target === dialogEl) onClose();
  }

  function handleStageClick(event: MouseEvent): void {
    if (dragMoved) {
      dragMoved = false;
      return;
    }
    if (event.target === stageEl) onClose();
  }

  function handleKeydown(event: KeyboardEvent): void {
    if (event.key === 'ArrowLeft' && hasPrev) {
      event.preventDefault();
      onPrev();
    } else if (event.key === 'ArrowRight' && hasNext) {
      event.preventDefault();
      onNext();
    }
  }

  function handleCancel(event: Event): void {
    event.preventDefault();
    onClose();
  }

  $effect(() => {
    const dialog = dialogEl;
    if (!dialog || !open) return;
    if (!dialog.open) dialog.showModal();
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      if (dialog.open) dialog.close();
      document.body.style.overflow = previousOverflow;
    };
  });

  $effect(() => {
    void src;
    void attempt;
    loaded = false;
    loadError = false;
    resetTransform();
  });

  $effect(() => {
    return () => cancelAnimationFrame(rafId);
  });
</script>

<dialog
  class="lightbox"
  bind:this={dialogEl}
  aria-label={$t('assetImagePreview')}
  onclick={handleDialogClick}
  oncancel={handleCancel}
  onkeydown={handleKeydown}
>
  <div class="lightbox-topbar">
    <div class="lightbox-top-left">
      {#if counter}
        <span class="lightbox-counter" aria-live="polite">{counter}</span>
      {/if}
    </div>
    <div class="lightbox-top-actions">
      <button
        class="lightbox-btn"
        type="button"
        aria-label={$t('assetDownloadImage')}
        title={$t('assetDownloadImage')}
        disabled={downloading}
        onclick={onDownload}
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M12 3v12"/><path d="m7 10 5 5 5-5"/><path d="M5 21h14"/>
        </svg>
      </button>
      <button
        class="lightbox-btn"
        type="button"
        aria-label={$t('assetClosePreview')}
        title={$t('assetCloseEsc')}
        onclick={onClose}
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M18 6 6 18"/><path d="m6 6 12 12"/>
        </svg>
      </button>
    </div>
  </div>

  <!-- svelte-ignore a11y_click_events_have_key_events, a11y_no_static_element_interactions -->
  <div
    class="lightbox-stage"
    class:zoomed
    class:dragging
    class:pinching
    bind:this={stageEl}
    onclick={handleStageClick}
    onwheel={handleWheel}
    onpointerdown={startDrag}
    onpointermove={moveDrag}
    onpointerup={endDrag}
    onpointercancel={endDrag}
  >
    {#key `${attempt}:${src}`}
      <img
        bind:this={imgEl}
        class="lightbox-img"
        {src}
        alt={$t('assetPreviewImage')}
        draggable="false"
        ondblclick={toggleZoom}
        onload={event => { if (event.currentTarget === imgEl) loaded = true; }}
        onerror={event => { if (event.currentTarget === imgEl) loadError = true; }}
      >
    {/key}
    {#if !loaded}
      <div class="lightbox-loading" role="status" aria-live="polite">
        {#if loadError}
          <span class="lightbox-load-error">{$english ? 'Image unavailable' : '图片加载失败'} <button type="button" onclick={() => attempt++}>{$t('assetRetry')}</button></span>
        {:else}
          <div class="lightbox-spinner" aria-label={$t('assetLoadingImage')}></div>
        {/if}
      </div>
    {/if}
  </div>

  {#if downloadError}
    <div class="lightbox-load-error download-error" role="alert">
      {downloadError} <a href={src} target="_blank" rel="noopener noreferrer">{$t('assetOpenOriginal')}</a>
    </div>
  {/if}

  {#if hasPrev}
    <button
      class="lightbox-btn lightbox-nav lightbox-prev"
      type="button"
      aria-label={$t('assetPreviousImage')}
      title={$t('assetPrevious')}
      onclick={onPrev}
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="m15 18-6-6 6-6"/>
      </svg>
    </button>
  {/if}
  {#if hasNext}
    <button
      class="lightbox-btn lightbox-nav lightbox-next"
      type="button"
      aria-label={$t('assetNextImage')}
      title={$t('assetNext')}
      onclick={onNext}
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <path d="m9 18 6-6-6-6"/>
      </svg>
    </button>
  {/if}
</dialog>

<style>
  .lightbox {
    position: fixed;
    inset: 0;
    width: 100vw;
    height: 100dvh;
    max-width: none;
    max-height: none;
    margin: 0;
    padding: 0;
    border: 0;
    background: transparent;
    color: oklch(0.96 0.004 255);
    overflow: hidden;
    overscroll-behavior: contain;
  }

  .lightbox::backdrop {
    background-color: oklch(0.1 0.005 255 / 0.84);
    backdrop-filter: blur(6px);
    -webkit-backdrop-filter: blur(6px);
  }

  .lightbox-topbar {
    position: absolute;
    top: 0;
    left: 0;
    right: 0;
    z-index: 2;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    padding: max(14px, env(safe-area-inset-top)) max(16px, env(safe-area-inset-right)) 14px max(16px, env(safe-area-inset-left));
    pointer-events: none;
  }

  .lightbox-top-left,
  .lightbox-top-actions {
    display: flex;
    align-items: center;
    gap: 8px;
    pointer-events: auto;
  }

  .lightbox-counter {
    display: inline-flex;
    align-items: center;
    min-height: 32px;
    padding: 0 12px;
    border-radius: 999px;
    font-size: 0.8125rem;
    font-weight: 600;
    font-variant-numeric: tabular-nums;
    color: oklch(0.97 0.003 255);
    background-color: oklch(0.18 0.008 255 / 0.78);
    border: 1px solid oklch(1 0 0 / 0.16);
    user-select: none;
  }

  .lightbox-stage {
    position: relative;
    width: 100%;
    height: 100%;
    display: flex;
    align-items: center;
    justify-content: center;
    overflow: hidden;
    touch-action: none;
    user-select: none;
  }

  .lightbox-img {
    max-width: min(92vw, 1440px);
    max-height: 82dvh;
    object-fit: contain;
    border-radius: var(--radius-md);
    box-shadow: 0 18px 48px -12px oklch(0 0 0 / 0.55);
    user-select: none;
    -webkit-user-drag: none;
    transform-origin: center center;
    will-change: transform;
    cursor: zoom-in;
    transition: transform 0.2s cubic-bezier(0.16, 1, 0.3, 1);
  }

  .lightbox-stage.zoomed .lightbox-img {
    cursor: grab;
  }

  .lightbox-stage.dragging .lightbox-img {
    cursor: grabbing;
  }

  .lightbox-stage.dragging .lightbox-img,
  .lightbox-stage.pinching .lightbox-img {
    transition: none;
  }

  .lightbox-loading {
    position: absolute;
    display: flex;
    align-items: center;
    justify-content: center;
    pointer-events: none;
  }

  .lightbox-spinner {
    width: 32px;
    height: 32px;
    border: 3px solid oklch(1 0 0 / 0.2);
    border-top-color: oklch(0.96 0.004 255);
    border-radius: 50%;
    animation: spin 0.8s linear infinite;
  }

  .lightbox-load-error {
    pointer-events: auto;
    padding: 8px 14px;
    border-radius: var(--radius-md);
    border: 1px solid oklch(1 0 0 / 0.16);
    font-size: 0.8125rem;
    color: oklch(0.95 0.004 255);
    background-color: oklch(0.18 0.008 255 / 0.88);
  }

  .download-error {
    position: absolute;
    bottom: max(16px, env(safe-area-inset-bottom));
    left: 50%;
    transform: translateX(-50%);
    width: max-content;
    max-width: 90%;
    overflow-wrap: anywhere;
  }

  .lightbox-load-error :is(button, a) {
    color: inherit;
    background: transparent;
    border: none;
    padding: 8px;
    text-decoration: underline;
    white-space: nowrap;
    cursor: pointer;
  }

  .lightbox-load-error :is(button, a):focus-visible {
    outline: 2px solid var(--ring);
  }

  .lightbox-btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 44px;
    height: 44px;
    padding: 0;
    border: 1px solid oklch(1 0 0 / 0.18);
    border-radius: 50%;
    background-color: oklch(0.18 0.008 255 / 0.78);
    color: oklch(0.97 0.003 255);
    cursor: pointer;
    transition: background-color 0.15s ease, border-color 0.15s ease, transform 0.12s ease;
  }

  .lightbox-btn:hover:not(:disabled) {
    background-color: oklch(0.26 0.01 255 / 0.9);
    border-color: oklch(1 0 0 / 0.34);
  }

  .lightbox-btn:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .lightbox-btn:active:not(:disabled) {
    transform: scale(0.95);
  }

  .lightbox-btn:disabled {
    cursor: wait;
    opacity: 0.55;
  }

  .lightbox-btn svg {
    width: 20px;
    height: 20px;
  }

  .lightbox-nav {
    position: absolute;
    top: 50%;
    z-index: 2;
    transform: translateY(-50%);
  }

  .lightbox-nav:hover:not(:disabled) {
    transform: translateY(-50%) scale(1.04);
  }

  .lightbox-nav:active:not(:disabled) {
    transform: translateY(-50%) scale(0.95);
  }

  .lightbox-prev {
    left: max(12px, env(safe-area-inset-left));
  }

  .lightbox-next {
    right: max(12px, env(safe-area-inset-right));
  }

  @media (max-width: 640px) {
    .lightbox-topbar {
      padding: max(10px, env(safe-area-inset-top)) max(12px, env(safe-area-inset-right)) 10px max(12px, env(safe-area-inset-left));
    }

    .lightbox-img {
      max-width: 96vw;
      max-height: 76dvh;
    }

    .lightbox-prev {
      left: max(8px, env(safe-area-inset-left));
    }

    .lightbox-next {
      right: max(8px, env(safe-area-inset-right));
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .lightbox-img,
    .lightbox-btn {
      transition: none;
    }

    .lightbox-nav:hover:not(:disabled),
    .lightbox-nav:active:not(:disabled) {
      transform: translateY(-50%);
    }

    .lightbox-btn:active:not(:disabled) {
      transform: none;
    }
  }
</style>
