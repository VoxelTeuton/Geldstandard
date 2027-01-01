// Nur für das einmalige Deployment, nicht Teil des Workers oder der Android-App.
// Das Dienstkonto wird ausschließlich im Cloudflare-Dashboard eingetragen.
import { execFileSync } from "node:child_process";
import { copyFileSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const mode = process.argv[2];
if (!["--deploy","--dry-run"].includes(mode)) {
  console.error("Aufruf mit --dry-run für einen lokalen Test oder --deploy zum Veröffentlichen.");
  process.exit(2);
}
const dir = mkdtempSync(join(tmpdir(),"geldstandard-worker-"));
const database = "geldstandard-spielstaende";
const name = "geldstandard-netzwerk";
const dry = mode === "--dry-run";
const cli = (args, stdio) => execFileSync("npx",["--yes","wrangler@4", ...args],
  {cwd:dir, encoding:"utf8",stdio});
try {
  let uuid = "00000000-0000-0000-0000-000000000000";
  if (!dry) {
    const info = JSON.parse(cli(["d1","info",database,"--json"],["ignore","pipe","inherit"]));
    uuid = info.uuid || info.database_id;
    if (!/^[0-9a-f-]{36}$/.test(uuid)) throw Error("Keine D1-Kennung gefunden. Bitte die Datenbank im Dashboard prüfen.");
  }
  copyFileSync(new URL("./worker.mjs",import.meta.url),join(dir,"worker.mjs"));
  writeFileSync(join(dir,"wrangler.json"),JSON.stringify({
    name, main:"worker.mjs", compatibility_date:"2026-12-31", workers_dev:true, keep_vars:true,
    preview_urls:false, observability:{enabled:true,logs:{enabled:true}},
    compatibility_flags:["nodejs_compat"],
    durable_objects:{bindings:[{name:"LIVE",class_name:"ZeitVerteiler"}]},
    migrations:[{tag:"zeitspiel-v2",new_sqlite_classes:["ZeitVerteiler"]}],
    d1_databases:[{binding:"DB",database_name:database,database_id:uuid}],
    triggers:{crons:["*/5 * * * *"]}
  }));
  cli(["deploy",...(dry?["--dry-run"]:[])],"inherit");
} finally {
  rmSync(dir,{recursive:true,force:true});
}
