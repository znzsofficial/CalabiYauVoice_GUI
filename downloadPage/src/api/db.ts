// D1 returns one result per statement, in order. Associate the projection with
// the SELECT itself, so reordering a batch also reorders its inferred types.
const projection = Symbol("D1 projection");
interface Query<Row> {
  readonly [projection]: D1PreparedStatement;
  readonly rowType?: Row;
}

export function query<Row>(statement: D1PreparedStatement): Query<Row> {
  return { [projection]: statement };
}

type Entry = D1PreparedStatement | Query<unknown>;
type Results<T extends readonly Entry[]> = {
  [K in keyof T]: T[K] extends Query<infer Row> ? D1Result<Row> : D1Result;
};

export async function batch<const T extends readonly Entry[]>(db: D1Database, entries: T) {
  const statements = entries.map(entry => projection in entry ? entry[projection] : entry);
  const results = await db.batch(statements);
  if (results.length !== statements.length) throw new Error("Incomplete D1 batch");
  // D1's generic describes a homogeneous array. This is the sole tuple boundary.
  return results as Results<T>;
}

// Variable-length mutation lists (e.g. optional audit) end with a single
// readback in the same transaction. Only the last result has the row type.
export async function readAfter<Row>(db: D1Database, writes: D1PreparedStatement[], read: Query<Row>) {
  const results = await db.batch<Row>([...writes, read[projection]]);
  const first: D1Result | undefined = results[0];
  const result = results[writes.length];
  if (!first || !result || results.length !== writes.length + 1) throw new Error("Incomplete D1 readback");
  return { first, result };
}

// For aggregate queries or other projections guaranteed to return exactly one row.
// Optional lookups deliberately use results[0] and must handle absence themselves.
export function one<Row>(result: D1Result<Row>): Row {
  const [row] = result.results;
  if (result.results.length !== 1 || row === undefined) throw new Error("Expected one D1 row");
  return row;
}
