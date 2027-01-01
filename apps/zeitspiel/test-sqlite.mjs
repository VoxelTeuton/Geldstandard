import { DatabaseSync } from "node:sqlite";
// Führt dieselben SQL-Statements gegen SQLite aus, einschließlich Transaktionen und Constraints.
export function database() {
  const sqlite = new DatabaseSync(":memory:");
  sqlite.exec("PRAGMA foreign_keys=ON");
  return {
    sqlite,
    prepare(sql) {
      let args=[];
      const query = () => sqlite.prepare(sql);
      return {
        bind(...values) { args=values; return this; },
        run: () => ({meta:query().run(...args)}),
        first: () => query().get(...args),
        all: () => ({results:query().all(...args)})
      };
    },
    batch(queries) {
      sqlite.exec("BEGIN");
      try { for(const query of queries) query.run(); sqlite.exec("COMMIT"); }
      catch(e) { sqlite.exec("ROLLBACK"); throw e; }
    }
  };
}
