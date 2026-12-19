import labels from './data/labels.json';
import terms from './data/glossary.json';

export const names = new Map<string, string>();
export const normalizeTerm = (term: string) => term.toLowerCase().replace(/[\s_-]/g, '');
type Term = typeof terms[number];
const byName = new Map<string, Term>();
const byEnglish = new Map<string, Term>();
for (const term of terms) {
  const { zh, en, aliases, rankingName } = term;
  for (const name of [zh, rankingName ?? zh, ...aliases ?? []]) {
    names.set(name, en);
    byName.set(name, term);
  }
  byEnglish.set(normalizeTerm(en), term);
}

export function gameTerm(input: string) {
  return byName.get(input.trim()) ?? byEnglish.get(normalizeTerm(input));
}

const descriptors = new Map(Object.entries(labels));

export function englishName(name: string) {
  return names.get(name) ?? descriptors.get(name) ?? name;
}
