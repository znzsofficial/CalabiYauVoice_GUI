export type VoiceSectionSelections = Partial<Record<number, ReadonlySet<number>>>;

export function toggleVoiceSelection(selected: ReadonlySet<number>, selectable: readonly number[]): Set<number> {
  const next = new Set(selected);
  const allSelected = selectable.every(index => selected.has(index));
  for (const index of selectable) {
    if (allSelected) next.delete(index);
    else next.add(index);
  }
  return next;
}
