import labels from './data/labels.json';
import terms from './data/glossary.json';

export const names = new Map<string, string>();
export const normalizeTerm = (term: string) => term.toLowerCase().replace(/[\s_-]/g, '');
const rankingSources = new Map<string, string>();
const englishSources = new Map<string, string>();
for (const { zh, en, aliases, rankingName, rankingTarget } of terms) {
  // A weapon's ranking target belongs to the row, not to its display aliases.
  const source = rankingTarget ?? rankingName ?? zh;
  for (const name of [zh, rankingName ?? zh, ...aliases ?? []]) {
    names.set(name, en);
    rankingSources.set(name, source);
  }
  englishSources.set(normalizeTerm(en), source);
}

export function rankingSource(input: string) {
  return rankingSources.get(input.trim()) ?? englishSources.get(normalizeTerm(input));
}

const descriptors = new Map(Object.entries(labels));

export function englishName(name: string) {
  return names.get(name) ?? descriptors.get(name) ?? name;
}
