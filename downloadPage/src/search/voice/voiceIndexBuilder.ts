import type { CategoryPage } from '../searchApi';
import { toError } from '../utils';
import { WikiBackoffError } from '../wikiRequestScheduler';
import { loadVoiceSections, primeVoiceIndexFromCache } from './voiceData';
import type { VoiceSectionGroup } from './voiceParser';
import type { VoiceIndexFailure, VoiceIndexSections } from './voiceIndexTypes';

export type VoiceIndexBuildProgress = {
  done: number;
  total: number;
  index: Map<string, VoiceIndexSections>;
  failures: VoiceIndexFailure[];
};

export type VoiceIndexBuildOptions = {
  /** Start from this map (retry/revalidate) instead of empty. */
  baseIndex?: Map<string, VoiceIndexSections>;
  /** Carry prior failure metadata (attempt counts). */
  baseFailures?: VoiceIndexFailure[];
  /** Limit work to these titles. */
  onlyTitles?: string[];
  /** When true with baseIndex, re-fetch every character in `chars`. */
  revalidateAll?: boolean;
  /** The website can source multiple already-cached pages without touching Wiki. */
  readEdgeCache?: boolean;
  /** Retained for callers; Wiki metadata work is always sequential. */
  concurrency?: number;
  signal?: AbortSignal;
  onProgress?: (progress: VoiceIndexBuildProgress) => void;
};

function sortFailures(failures: VoiceIndexFailure[]): VoiceIndexFailure[] {
  return [...failures].sort((a, b) => a.title.localeCompare(b.title, 'zh-CN'));
}

function searchableSections(groups: VoiceSectionGroup[]): VoiceIndexSections {
  return groups.map(({ title, lines }) => ({
    title,
    lines: lines.map(({ category, cnText, jpText, enText }) => ({ category, cnText, jpText, enText })),
  }));
}

export function resolveIndexTargets(
  chars: CategoryPage[],
  options: {
    baseIndex?: Map<string, VoiceIndexSections>;
    baseFailures?: VoiceIndexFailure[];
    onlyTitles?: string[];
    revalidateAll?: boolean;
    rebuild?: boolean;
  },
): CategoryPage[] {
  if (options.rebuild || !options.baseIndex) return chars;
  const failureSet = new Set((options.baseFailures || []).map(item => item.title));
  const onlySet = options.onlyTitles ? new Set(options.onlyTitles) : null;
  return chars.filter(c => {
    if (options.revalidateAll) return true;
    if (onlySet) return onlySet.has(c.title);
    return failureSet.has(c.title) || !options.baseIndex!.has(c.title);
  });
}

export async function buildVoiceSearchIndexMap(
  chars: CategoryPage[],
  options: VoiceIndexBuildOptions = {},
): Promise<{ index: Map<string, VoiceIndexSections>; failures: VoiceIndexFailure[] }> {
  const signal = options.signal;
  if (signal?.aborted) throw new DOMException('已取消', 'AbortError');

  const idx = options.baseIndex
    ? new Map(options.baseIndex)
    : new Map<string, VoiceIndexSections>();
  const failureMap = new Map<string, VoiceIndexFailure>(
    (options.baseFailures || []).map(item => [item.title, { ...item }]),
  );
  const targets = resolveIndexTargets(chars, {
    baseIndex: options.baseIndex,
    baseFailures: options.baseFailures,
    onlyTitles: options.onlyTitles,
    revalidateAll: options.revalidateAll,
    rebuild: !options.baseIndex,
  });

  if (targets.length === 0) {
    const failures = sortFailures([...failureMap.values()]);
    options.onProgress?.({ done: 0, total: 0, index: idx, failures });
    return { index: idx, failures };
  }

  const total = targets.length;
  const fresh = options.revalidateAll;
  const cached = !fresh && options.readEdgeCache && total > 1
    ? await primeVoiceIndexFromCache(targets.map(target => target.title), signal) : null;
  for (const [title, sections] of cached ?? []) {
    idx.set(title, searchableSections(sections));
    failureMap.delete(title);
  }
  let done = cached?.size ?? 0;
  const publishProgress = () => options.onProgress?.({
    done, total, index: new Map(idx), failures: sortFailures([...failureMap.values()]),
  });
  if (done > 0) publishProgress();

  for (const c of targets) {
    if (signal?.aborted) throw new DOMException('已取消', 'AbortError');
    if (cached?.has(c.title)) continue;
    let blocked = false;
    try {
      const groups = await loadVoiceSections(c.title, signal, fresh);
      idx.set(c.title, searchableSections(groups));
      failureMap.delete(c.title);
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') throw err;
      const prev = failureMap.get(c.title);
      failureMap.set(c.title, {
        title: c.title,
        error: toError(err).message || '索引失败',
        at: Date.now(),
        attempts: (prev?.attempts || 0) + 1,
      });
      // A failed refresh must not erase the last successful local index.
      blocked = err instanceof WikiBackoffError;
    } finally {
      done += 1;
    }
    // Avoid cloning/publishing the entire growing map once per character.
    if (done % 4 === 0 || done === total || blocked) publishProgress();
    // Leave untouched characters pending rather than publishing a wall of
    // synthetic failures while the shared metadata lane is cooling down.
    if (blocked) break;
  }

  const failures = sortFailures([...failureMap.values()]);
  return { index: idx, failures };
}
