<script lang="ts">
  import { t, english } from '../i18n/locale';
  import { onMount, tick } from 'svelte';
  import type { SearchTourStep } from './searchExperience';
  import { layoutSearchTour, type TourLayout } from './searchTourLayout';

  let { scope, steps, onPrepareCharacter, onDismiss }: {
    scope: HTMLElement;
    steps: SearchTourStep[];
    onPrepareCharacter: () => Promise<void> | undefined;
    onDismiss: () => void;
  } = $props();

  let dialog: HTMLDialogElement;
  let panel: HTMLElement;
  let content: HTMLElement;
  let heading: HTMLHeadingElement;
  let stepIndex = $state(0);
  let step = $derived(steps[stepIndex]);
  let layout = $state<TourLayout | null>(null);
  let target = $state<HTMLElement | null>(null);
  let actionTarget = $state<HTMLButtonElement | null>(null);
  let loadingTarget = $state(false);
  let targetLoadError = $state('');
  let lineSelected = $state(false);
  let openingCharacter = $state(false);
  let characterOpenRequest = 0;
  let openFailed = $state(false);
  let canSelectLine = $derived(step.action === 'select-line' && actionTarget !== null && !lineSelected);
  let targetStatus = $derived.by(() => {
    if (openingCharacter) return ($english ? 'Opening agent…' : '正在打开角色详情…');
    if (openFailed) return ($english ? 'Could not open the agent. Retry or skip the guide.' : '角色详情加载失败，可重试或跳过指引。');
    if (target) return '';
    if (targetLoadError) return targetLoadError;
    if (step.inCharacter) return loadingTarget ? ($english ? 'Loading voice lines…' : '正在加载语音台词…') : ($english ? 'No lines available.' : '暂无可选台词。');
    if (step.action === 'open-character') return loadingTarget ? ($english ? 'Loading agents…' : '正在加载角色列表…') : ($english ? 'No agents available.' : '当前没有可打开的角色。');
    return '';
  });
  let characterDialog: HTMLDialogElement | null = null;
  let anchor: Element | null = null;
  let resize: ResizeObserver;
  let frame = 0;

  function positionTour(reveal = false): void {
    if (!dialog.open) return;
    const viewport = window.visualViewport;
    const viewportLeft = Math.max(0, viewport?.offsetLeft ?? 0);
    const viewportTop = Math.max(0, viewport?.offsetTop ?? 0);
    const visibleWidth = Math.min(viewport?.width ?? dialog.clientWidth, dialog.clientWidth - viewportLeft);
    const visibleHeight = Math.min(viewport?.height ?? dialog.clientHeight, dialog.clientHeight - viewportTop);
    if (visibleWidth <= 0 || visibleHeight <= 0) return;
    dialog.style.setProperty('--tour-visible-width', `${visibleWidth}px`);
    const stepScope = step.inCharacter ? characterDialog : scope;
    target = stepScope?.querySelector<HTMLElement>(step.selector) ?? null;
    actionTarget = target instanceof HTMLButtonElement && !target.disabled ? target : null;
    const fallback = step.fallback ? stepScope?.querySelector<HTMLElement>(step.fallback) : null;
    const nextAnchor = target ?? fallback ?? scope.querySelector<HTMLElement>('[data-search-tour="query"]');
    const statusRegion = step.inCharacter ? stepScope : step.action === 'open-character'
      ? scope.querySelector('[data-search-tour="character-list-region"]')
      : null;
    loadingTarget = !target && statusRegion?.getAttribute('aria-busy') === 'true';
    targetLoadError = statusRegion?.getAttribute('data-search-tour-error') ?? '';
    lineSelected = step.action === 'select-line' && target?.getAttribute('aria-pressed') === 'true';

    let rect = nextAnchor?.getBoundingClientRect();
    if (nextAnchor && rect && (reveal || nextAnchor !== anchor)) {
      const scrollArea = nextAnchor.closest('.voice-dialog-body')?.getBoundingClientRect();
      const headerBottom = step.inCharacter ? 0 : document.querySelector('.header')?.getBoundingClientRect().bottom ?? 0;
      const top = Math.max(scrollArea?.top ?? headerBottom, viewportTop);
      const bottom = Math.min(scrollArea?.bottom ?? dialog.clientHeight, viewportTop + visibleHeight);
      if (rect.top < top || rect.bottom > bottom) {
        nextAnchor.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'instant' });
        rect = nextAnchor.getBoundingClientRect();
      }
    }
    if (anchor !== nextAnchor) {
      if (anchor) resize.unobserve(anchor);
      anchor = nextAnchor;
      if (anchor) resize.observe(anchor);
    }
    const positioned = layoutSearchTour(
      { width: visibleWidth, height: visibleHeight },
      { width: panel.offsetWidth, height: content.offsetHeight + panel.offsetHeight - panel.clientHeight },
      rect && {
        left: rect.left - viewportLeft, right: rect.right - viewportLeft,
        top: rect.top - viewportTop, bottom: rect.bottom - viewportTop
      }
    );
    if (positioned.spotlight) {
      positioned.spotlight.x += viewportLeft;
      positioned.spotlight.y += viewportTop;
    }
    if (positioned.pointer) {
      positioned.pointer.x += viewportLeft;
      positioned.pointer.top += viewportTop;
    }
    layout = { ...positioned, left: positioned.left + viewportLeft, top: positioned.top + viewportTop };
  }

  function schedulePosition(): void {
    if (frame) return;
    frame = requestAnimationFrame(() => {
      frame = 0;
      positionTour();
    });
  }

  onMount(() => {
    const previousOverflow = document.body.style.overflow;
    resize = new ResizeObserver(schedulePosition);
    resize.observe(dialog);
    resize.observe(content);
    resize.observe(scope);
    const changes = new MutationObserver(schedulePosition);
    changes.observe(scope, {
      childList: true, subtree: true, attributes: true,
      attributeFilter: ['aria-busy', 'aria-pressed', 'data-search-tour', 'data-search-tour-error', 'disabled']
    });
    window.addEventListener('scroll', schedulePosition, { capture: true, passive: true });
    const viewport = window.visualViewport;
    viewport?.addEventListener('resize', schedulePosition);
    viewport?.addEventListener('scroll', schedulePosition);
    scope.addEventListener('animationend', schedulePosition);
    dialog.showModal();
    document.body.style.overflow = 'hidden';
    positionTour(true);
    heading.focus({ preventScroll: true });

    return () => {
      document.body.style.overflow = previousOverflow;
      if (frame) cancelAnimationFrame(frame);
      resize.disconnect();
      changes.disconnect();
      window.removeEventListener('scroll', schedulePosition, true);
      viewport?.removeEventListener('resize', schedulePosition);
      viewport?.removeEventListener('scroll', schedulePosition);
      scope.removeEventListener('animationend', schedulePosition);
      if (dialog?.open) dialog.close();
    };
  });

  async function goTo(index: number): Promise<void> {
    characterOpenRequest++;
    openingCharacter = false;
    if (characterDialog && !steps[index].inCharacter) {
      characterDialog.close();
      characterDialog = null;
    }
    openFailed = false;
    stepIndex = index;
    await tick();
    if (!dialog?.open) return;
    panel.scrollTop = 0;
    positionTour(true);
    heading.focus({ preventScroll: true });
  }

  async function openCharacter(): Promise<void> {
    const button = actionTarget;
    if (!button?.isConnected || button.disabled || openingCharacter) return;
    const request = ++characterOpenRequest;
    openingCharacter = true;
    openFailed = false;
    try {
      // Keep the guide on top while the detail component is being fetched.
      await onPrepareCharacter();
    } catch {
      if (request === characterOpenRequest && dialog?.open) {
        openFailed = true;
        openingCharacter = false;
      }
      return;
    }
    if (request !== characterOpenRequest || !dialog?.open) return;
    if (!button.isConnected || button.disabled) {
      openingCharacter = false;
      schedulePosition();
      return;
    }

    // Mount the already-loaded detail, then put the guide back above its dialog.
    dialog.close();
    button.focus({ preventScroll: true });
    button.click();
    await tick();
    if (!dialog?.isConnected) return;
    characterDialog = scope.querySelector<HTMLDialogElement>('[data-search-tour="character-dialog"][open]');
    openingCharacter = false;
    dialog.showModal();
    if (characterDialog) await goTo(stepIndex + 1);
    else {
      openFailed = true;
      heading.focus({ preventScroll: true });
      schedulePosition();
    }
  }

  function selectLine(): void {
    if (!canSelectLine || !actionTarget?.isConnected) return;
    if (actionTarget.getAttribute('aria-pressed') !== 'true') actionTarget.click();
    void goTo(stepIndex + 1);
  }

  function dismiss(): void {
    characterOpenRequest++;
    dialog.close();
    onDismiss();
  }

  function finish(): void {
    const focusTarget = step.inCharacter ? actionTarget : null;
    dismiss();
    focusTarget?.focus({ preventScroll: true });
  }
</script>

<dialog class="search-tour" bind:this={dialog} aria-labelledby="search-tour-title" aria-describedby="search-tour-description" oncancel={(event) => { event.preventDefault(); dismiss(); }}>
  <div
    class="tour-shade" class:tour-spotlight={!!layout?.spotlight} aria-hidden="true"
    style:--spot-x={`${layout?.spotlight?.x ?? 0}px`} style:--spot-y={`${layout?.spotlight?.y ?? 0}px`}
    style:--spot-radius={`${layout?.spotlight?.radius ?? 0}px`}
  ></div>

  <section class="tour-panel" bind:this={panel} style:left={`${layout?.left ?? 12}px`} style:top={`${layout?.top ?? 12}px`} style:max-height={layout ? `${layout.maxHeight}px` : undefined}>
    <div class="tour-content" bind:this={content}>
      <div class="tour-panel-meta">
        <span>{$t('assetGuide')} <span class="tour-number" aria-label={$english ? `Step ${stepIndex + 1} of ${steps.length}` : `第 ${stepIndex + 1} 步，共 ${steps.length} 步`}>{stepIndex + 1} / {steps.length}</span></span>
        <button class="tour-skip" type="button" onclick={dismiss}>{$t('assetSkipGuide')}</button>
      </div>
      <div class="tour-progress" aria-hidden="true"><span style:transform={`scaleX(${(stepIndex + 1) / steps.length})`}></span></div>
      <h2 id="search-tour-title" bind:this={heading} tabindex="-1" aria-describedby="search-tour-description">{step.title}</h2>
      <p id="search-tour-description">{step.description}</p>
      {#if targetStatus}
        <p class="tour-status" role="status">{targetStatus}</p>
      {/if}
      <div class="tour-nav">
        {#if stepIndex > 0}
          <button class="btn outline" type="button" onclick={() => goTo(stepIndex - 1)}>{$t('assetBack')}</button>
        {/if}
        {#if step.action === 'open-character' && (actionTarget || loadingTarget)}
          <button class="btn primary" type="button" disabled={!actionTarget || openingCharacter} onclick={openCharacter}>{$t('assetOpenAgent')}</button>
        {:else if step.action === 'open-character' || stepIndex + 1 === steps.length}
          <button class="btn primary" type="button" onclick={finish}>{$t('assetDone')}</button>
        {:else if canSelectLine}
          <button class="btn outline" type="button" onclick={() => goTo(stepIndex + 1)}>{$t('assetNextStep')}</button>
          <button class="btn primary" type="button" onclick={selectLine}>{$t('assetSelectThisLine')}</button>
        {:else}
          <button class="btn primary" type="button" onclick={() => goTo(stepIndex + 1)}>{$t('assetNextStep')}</button>
        {/if}
      </div>
    </div>
  </section>
  {#if layout?.pointer}
    <svg class="tour-pointer" class:down={layout.pointer.pointsDown} aria-hidden="true" viewBox="0 0 16 9" style:left={`${layout.pointer.x}px`} style:top={`${layout.pointer.top}px`}>
      <path d="M0 9 8 1 16 9Z" fill="var(--card)" />
      <path d="M.5 8.5 8 1 15.5 8.5" fill="none" stroke="var(--border)" />
    </svg>
  {/if}
</dialog>

<style>
  .search-tour {
    --tour-dim: oklch(0.1 0.005 255 / 0.65);
    --tour-muted: var(--muted-foreground);
    position: fixed;
    inset: 0;
    width: 100%;
    height: 100%;
    max-width: none;
    max-height: none;
    margin: 0;
    padding: 0;
    border: 0;
    background: transparent;
    color: var(--foreground);
    overflow: hidden;
    overscroll-behavior: contain;
  }

  .search-tour::backdrop { background: transparent; }
  .tour-shade { position: absolute; inset: 0; background: var(--tour-dim); pointer-events: none; }
  .tour-shade.tour-spotlight {
    background: radial-gradient(circle at var(--spot-x) var(--spot-y),
      transparent calc(var(--spot-radius) - 1px),
      oklch(1 0 0 / 0.82) var(--spot-radius),
      var(--tour-dim) calc(var(--spot-radius) + 1px));
  }

  .tour-panel {
    position: absolute;
    width: min(350px, calc(var(--tour-visible-width, 100%) - 24px));
    max-height: calc(100% - 24px);
    overflow: auto;
    overscroll-behavior: contain;
    border: 1px solid var(--border);
    border-radius: 12px;
    background: var(--card);
  }
  .tour-pointer {
    position: absolute;
    width: 16px;
    height: 9px;
    transform: translateX(-50%);
    pointer-events: none;
  }
  .tour-pointer.down { transform: translateX(-50%) rotate(180deg); }
  .tour-content { padding: 4px 16px 16px; }
  .tour-panel-meta {
    position: sticky;
    top: 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    background: var(--card);
    color: var(--tour-muted);
    font-size: .75rem;
  }
  .tour-number {
    margin-inline-start: 4px;
    font-variant-numeric: tabular-nums;
  }
  .tour-skip {
    border: 0;
    border-radius: 5px;
    background: transparent;
    color: inherit;
    min-height: 44px;
    padding-inline: 8px;
    margin-inline-end: -8px;
    font: inherit;
    cursor: pointer;
  }
  .tour-skip:hover { background: var(--muted); color: var(--foreground); }
  .tour-skip:focus-visible { outline: 2px solid var(--ring); outline-offset: 2px; }
  .tour-progress { height: 2px; border-radius: 2px; overflow: hidden; background: var(--border); }
  .tour-progress span { display: block; height: 100%; background: var(--brand-accent); transform-origin: left center; transition: transform 180ms cubic-bezier(.22, 1, .36, 1); }
  h2 { margin: 12px 0 6px; font-size: 1.0625rem; font-weight: 650; }
  h2:focus { outline: none; }
  p { margin: 0; color: var(--tour-muted); font-size: .875rem; line-height: 1.6; }
  .tour-status { margin-top: 8px; font-size: .8125rem; }
  .tour-nav { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: 8px; margin-top: 12px; }
  .tour-nav .btn { min-height: 44px; }
  @media (max-width: 640px) {
    .tour-panel { width: min(440px, calc(var(--tour-visible-width, 100%) - 24px)); }
  }
  @media (prefers-reduced-motion: reduce) {
    .tour-progress span { transition: none; }
  }
</style>
