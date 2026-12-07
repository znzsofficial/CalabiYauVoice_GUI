export type VoiceIndexLine = {
  category: string;
  cnText: string;
  jpText: string;
  enText: string;
};

export type VoiceIndexSection = {
  title: string;
  lines: VoiceIndexLine[];
};

export type VoiceIndexSections = VoiceIndexSection[];

const voiceIndexLineFields = ['cnText', 'jpText', 'enText', 'category'] as const;

export type VoiceIndexPosition = { sectionIndex: number; lineIndex: number };

export type VoiceIndexHit = VoiceIndexPosition & {
  sectionTitle: string;
  line: VoiceIndexLine;
  matchField: typeof voiceIndexLineFields[number];
  query: string;
};

const lowerFieldCache = new WeakMap<VoiceIndexLine, [string, string, string, string]>();

function getLowerFields(line: VoiceIndexLine): [string, string, string, string] {
  let cached = lowerFieldCache.get(line);
  if (!cached) {
    cached = [
      line.cnText.toLowerCase(),
      line.jpText.toLowerCase(),
      line.enText.toLowerCase(),
      line.category.toLowerCase(),
    ];
    lowerFieldCache.set(line, cached);
  }
  return cached;
}

export function findVoiceIndexMatch(line: VoiceIndexLine, lowerQuery: string): VoiceIndexHit['matchField'] | undefined {
  if (!lowerQuery) return undefined;
  const [cn, jp, en, cat] = getLowerFields(line);
  if (cn && cn.includes(lowerQuery)) return 'cnText';
  if (jp && jp.includes(lowerQuery)) return 'jpText';
  if (en && en.includes(lowerQuery)) return 'enText';
  if (cat && cat.includes(lowerQuery)) return 'category';
  return undefined;
}

export function resolveVoiceIndexHit(sections: VoiceIndexSections, hit: VoiceIndexHit): VoiceIndexPosition | undefined {
  let best: VoiceIndexPosition | undefined;
  let bestSectionDistance = Infinity;
  let bestLineDistance = Infinity;

  for (const [sectionIndex, section] of sections.entries()) {
    if (section.title !== hit.sectionTitle) continue;
    const sectionDistance = Math.abs(sectionIndex - hit.sectionIndex);
    if (sectionDistance > bestSectionDistance) continue;

    for (const [lineIndex, line] of section.lines.entries()) {
      if (!voiceIndexLineFields.every(field => line[field] === hit.line[field])) continue;
      const lineDistance = Math.abs(lineIndex - hit.lineIndex);
      // For equal distances, the first matching chapter and row in page order win.
      if (sectionDistance === bestSectionDistance && lineDistance >= bestLineDistance) continue;
      best = { sectionIndex, lineIndex };
      bestSectionDistance = sectionDistance;
      bestLineDistance = lineDistance;
    }
  }
  return best;
}

export type VoiceIndexFailure = {
  title: string;
  error: string;
  at: number;
  attempts: number;
};

export type VoiceIndexCacheRecord = {
  schemaVersion: typeof VOICE_INDEX_SCHEMA_VERSION;
  builtAt: number;
  characterTitles: string[];
  index: Array<[string, VoiceIndexSections]>;
  failed: VoiceIndexFailure[];
};

export const VOICE_INDEX_SCHEMA_VERSION = 2 as const;
/** After 24h, prefer a newer copy if already available; the last good copy remains usable. */
export const VOICE_INDEX_TTL_MS = 24 * 60 * 60 * 1000;
