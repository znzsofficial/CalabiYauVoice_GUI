import labels from './data/labels.json';
import terms from './data/glossary.json';

export const names = new Map<string, string>();
for (const { zh, en, aliases, rankingName } of terms) {
  if (rankingName) names.set(rankingName, en);
  for (const name of [zh, ...aliases ?? []]) names.set(name, en);
}

const descriptors = new Map(Object.entries(labels));

export function englishName(name: string) {
  return names.get(name) ?? descriptors.get(name) ?? name;
}
