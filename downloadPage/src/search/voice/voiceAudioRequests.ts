import { downloadFilesInParallel, type DownloadProgress } from '../download';
import { lookupExactFiles } from '../exactFileLookup';
import { resolveAudioUrl, WIKI_BASE, type CategoryFile } from '../searchApi';

// Small exports can start immediately via the existing file redirect.
const MIN_BATCH_LOOKUP_NAMES = 8;

function resolvedMediaUrl(url: string): string | undefined {
  try {
    const parsed = new URL(url, WIKI_BASE);
    if (parsed.username || parsed.password) return;
    if (parsed.origin === 'https://patchwiki.biligame.com' || parsed.origin === 'https://wiki.biligame.com') {
      return parsed.href;
    }
  } catch {
    // Use the filename redirect if Wiki provided an unusable URL.
  }
}

export async function downloadVoiceAudio(
  names: string[],
  concurrency: number,
  signal: AbortSignal,
  onProgress: (progress: DownloadProgress) => void,
  onResolving: () => void,
) {
  signal.throwIfAborted();
  const resolved = new Map<string, CategoryFile>();
  const uniqueNames = [...new Set(names)];
  if (uniqueNames.length >= MIN_BATCH_LOOKUP_NAMES) {
    onResolving();
    const { matches } = await lookupExactFiles(uniqueNames, signal);
    for (const match of matches) {
      if (match.status !== 'found') continue;
      const url = resolvedMediaUrl(match.file.url);
      if (url) resolved.set(match.name, { ...match.file, url, name: match.name });
    }
  }
  signal.throwIfAborted();

  const files = names.map(name => resolved.get(name) ?? { name, url: resolveAudioUrl(name) });
  const results = await downloadFilesInParallel(files, concurrency, onProgress, { signal, preferDirect: true });
  signal.throwIfAborted();
  return results;
}
