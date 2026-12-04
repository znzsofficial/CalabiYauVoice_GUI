import { fileNameFromTitle } from '../utils';

export { fileNameFromTitle };

export function uniqueFileName(name: string, usedNames: Set<string>): string {
  // ZIP entries keep their spelling but must also coexist on case-insensitive file systems.
  const keyFor = (value: string) => value.normalize('NFC').toLowerCase();
  if (!usedNames.has(keyFor(name))) {
    usedNames.add(keyFor(name));
    return name;
  }

  const dotIndex = name.lastIndexOf('.');
  const base = dotIndex > 0 ? name.slice(0, dotIndex) : name;
  const ext = dotIndex > 0 ? name.slice(dotIndex) : '';
  let index = 2;
  let nextName = `${base}-${index}${ext}`;
  while (usedNames.has(keyFor(nextName))) {
    index += 1;
    nextName = `${base}-${index}${ext}`;
  }
  usedNames.add(keyFor(nextName));
  return nextName;
}
