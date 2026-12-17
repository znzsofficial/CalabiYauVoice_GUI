export type Cell = string | number | null | undefined;

export function csvText(rows: Cell[][]): string {
  const cell = (value: Cell) => {
    const raw = String(value ?? '');
    const guard = typeof value === 'string' && /^\s*[=+\-@]/.test(raw) ? "'" : '';
    return '"' + guard + raw.replaceAll('"', '""') + '"';
  };
  return '\uFEFF' + rows.map(row => row.map(cell).join(',') + '\r\n').join('');
}
