<script lang="ts">
  import { t } from '../i18n/locale';
  import { categoryDisplayName } from './utils';
  import CategoryTreeNode from './CategoryTreeNode.svelte';
  import type { CategoryTree } from './searchTypes';

  let { title, ancestors, depth, tree }: { title: string; ancestors: string[]; depth: number; tree: CategoryTree } = $props();

  let displayName = $derived(categoryDisplayName(title));
  let selected = $derived(tree.selection.selected.has(title));
  let key = $derived(tree.keyForTitle(title));
  let seen = $derived(ancestors.includes(key));
  let path = $derived([...ancestors, key]);
  let expanded = $derived(!seen && tree.expanded.has(title));
  let loading = $derived(tree.loading(title));
  let error = $derived(tree.error(title));
  let children = $derived(tree.children(title));
  let childCount = $derived(children?.length);
  let canExpand = $derived(!seen && (expanded || childCount !== 0 || !!error));

  function handleExpand(e: MouseEvent): void {
    e.preventDefault();
    e.stopPropagation();
    tree.onToggleExpanded(title);
  }

  function handleSelect(e: MouseEvent): void {
    e.preventDefault();
    e.stopPropagation();
    if (tree.selection.disabled) return;
    tree.selection.onToggle(title);
  }

  function handleOpenFiles(e: MouseEvent): void {
    e.preventDefault();
    e.stopPropagation();
    tree.onOpenFiles(title);
  }

  function handleRetry(e: MouseEvent): void {
    e.preventDefault();
    e.stopPropagation();
    tree.onRetrySubcats(title);
  }

  function handleRowKeydown(e: KeyboardEvent): void {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      e.stopPropagation();
      if (!tree.selection.disabled) tree.selection.onToggle(title);
    } else if (e.key === 'ArrowRight' && canExpand && !expanded) {
      e.preventDefault();
      tree.onToggleExpanded(title);
    } else if (e.key === 'ArrowLeft' && expanded) {
      e.preventDefault();
      tree.onToggleExpanded(title);
    }
  }
</script>

<div
  class="tree-node"
  class:checked={selected}
  class:expanded
  class:child={depth > 0}
  style={`--tree-depth: ${depth}`}
  role="treeitem"
  aria-selected={selected}
  aria-expanded={canExpand ? expanded : undefined}
>
  <div class="tree-row">
    {#if canExpand}
      <button
        class="tree-toggle"
        class:active={expanded}
        type="button"
        onclick={handleExpand}
        aria-label={`${expanded ? $t('assetCollapse') : $t('assetExpand')} ${displayName}`}
      >
        {#if loading}
          <span class="suggest-spinner tree-spinner" aria-hidden="true"></span>
        {:else}
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d={expanded ? 'm18 15-6-6-6 6' : 'm9 18 6-6-6-6'} />
          </svg>
        {/if}
      </button>
    {:else}
      <span class="tree-spacer" aria-hidden="true"></span>
    {/if}

    <button
      class="tree-select"
      type="button"
      disabled={tree.selection.disabled}
      onclick={handleSelect}
      onkeydown={handleRowKeydown}
    >
      <iconify-icon class="tree-check" icon={selected ? 'lucide:check-square' : 'lucide:square'} aria-hidden="true"></iconify-icon>
      <iconify-icon class="tree-folder" icon={expanded ? 'lucide:folder-open' : 'lucide:folder'} aria-hidden="true"></iconify-icon>
      <span class="tree-name">{displayName}</span>
      {#if childCount != null && childCount > 0}
        <span class="tree-count">{childCount}</span>
      {/if}
    </button>

    <button class="tree-files" type="button" onclick={handleOpenFiles} title={$t('assetViewFiles')} aria-label={`查看 ${displayName} 文件`}>
      <iconify-icon icon="lucide:files" aria-hidden="true"></iconify-icon>
      <span>{$t('assetFiles')}</span>
    </button>
  </div>

  {#if expanded}
    <div class="tree-children" role="group">
      {#if loading && !children}
        <div class="tree-note" role="status"><span class="suggest-spinner" aria-hidden="true"></span><span>{$t('assetLoadingSubcategories')}</span></div>
      {:else if error}
        <div class="tree-note error" role="alert">
          <span>{error}</span>
          <button class="tree-retry" type="button" onclick={handleRetry}>{$t('assetRetry')}</button>
        </div>
      {/if}
      {#if children && children.length > 0}
        {#each children as child (child)}
          <CategoryTreeNode title={child} ancestors={path} depth={depth + 1} {tree} />
        {/each}
      {:else if children && !loading && !error}
        <div class="tree-note">{$t('assetNoSubcategories')}</div>
      {/if}
    </div>
  {/if}
</div>

<style>
  .tree-node {
    --indent: calc(min(var(--tree-depth), 4) * 12px);
  }

  .tree-row {
    display: flex;
    align-items: center;
    gap: 4px;
    min-height: 36px;
    padding: 2px 4px 2px calc(4px + var(--indent));
    border-radius: var(--radius-sm);
    transition: background-color 0.15s ease;
  }

  .tree-node.checked > .tree-row {
    background: var(--brand-accent-soft);
  }

  .tree-row:hover {
    background: var(--surface-hover);
  }

  .tree-node.checked > .tree-row:hover {
    background: color-mix(in oklch, var(--brand-accent) 16%, transparent);
  }

  .tree-toggle,
  .tree-files,
  .tree-select,
  .tree-retry {
    border: 0;
    background: transparent;
    color: inherit;
    font: inherit;
    cursor: pointer;
  }

  .tree-toggle:focus-visible,
  .tree-files:focus-visible,
  .tree-select:focus-visible,
  .tree-retry:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  .tree-toggle {
    width: 28px;
    height: 28px;
    border-radius: var(--radius-sm);
    display: inline-flex;
    align-items: center;
    justify-content: center;
    color: var(--muted-foreground);
    flex-shrink: 0;
  }

  .tree-toggle svg {
    width: 14px;
    height: 14px;
  }

  .tree-toggle:hover,
  .tree-toggle.active {
    color: var(--foreground);
    background: var(--card);
  }

  .tree-spinner {
    width: 12px;
    height: 12px;
  }

  .tree-spacer {
    width: 28px;
    height: 28px;
    flex-shrink: 0;
  }

  .tree-select {
    min-width: 0;
    flex: 1 1 auto;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    min-height: 32px;
    padding: 4px 6px;
    border-radius: var(--radius-sm);
    text-align: left;
  }

  .tree-select:disabled {
    opacity: 0.55;
    cursor: not-allowed;
  }

  .tree-check {
    font-size: 16px;
    color: var(--muted-foreground);
    flex-shrink: 0;
  }

  .tree-node.checked > .tree-row .tree-check {
    color: var(--brand-accent);
  }

  .tree-folder {
    font-size: 15px;
    color: var(--muted-foreground);
    flex-shrink: 0;
  }

  .tree-name {
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: 0.8125rem;
    color: var(--foreground);
  }

  .tree-count {
    margin-left: 2px;
    padding: 0 6px;
    border-radius: 999px;
    background: var(--card);
    border: 1px solid var(--border);
    color: var(--muted-foreground);
    font-size: 0.6875rem;
    font-variant-numeric: tabular-nums;
    line-height: 18px;
    flex-shrink: 0;
  }

  .tree-files {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    min-height: 30px;
    padding: 0 9px;
    border: 1px solid transparent;
    border-radius: var(--radius-sm);
    color: var(--muted-foreground);
    font-size: 0.75rem;
    flex-shrink: 0;
    transition: background-color 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }

  .tree-files iconify-icon {
    font-size: 14px;
  }

  .tree-files:hover {
    color: var(--foreground);
    border-color: var(--border);
    background: var(--card);
  }

  .tree-children {
    position: relative;
  }

  .tree-children::before {
    content: '';
    position: absolute;
    left: calc(17px + var(--indent));
    top: 0;
    bottom: 8px;
    width: 1px;
    background: var(--border);
  }

  .tree-note {
    display: flex;
    align-items: center;
    gap: 8px;
    min-height: 32px;
    margin-left: calc(30px + var(--indent));
    padding: 4px 8px;
    color: var(--muted-foreground);
    font-size: 0.75rem;
  }

  .tree-note.error {
    color: var(--danger);
  }

  .tree-retry {
    min-height: 28px;
    padding: 0 10px;
    border: 1px solid var(--border);
    border-radius: var(--radius-sm);
    background: var(--card);
    color: var(--foreground);
    font-size: 0.75rem;
  }

  .tree-retry:hover {
    background: var(--surface-hover);
    border-color: var(--border-strong);
  }

  @media (max-width: 640px) {
    .tree-row {
      min-height: 42px;
    }

    .tree-folder {
      display: none;
    }

    .tree-toggle,
    .tree-spacer {
      width: 36px;
      height: 36px;
    }

    .tree-select {
      min-height: 38px;
      padding: 4px;
    }

    .tree-files span {
      display: none;
    }

    .tree-files {
      width: 36px;
      min-height: 36px;
      padding: 0;
      justify-content: center;
      border-color: var(--border);
      background: var(--card);
    }
  }
</style>
