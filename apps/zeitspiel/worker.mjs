// Als ES-Modul im Cloudflare-Dashboard einsetzbar. Nur Platznummern, Geräte und
// Übergaben sind hier sichtbar. Spielzustand und Spieler sind im verschlüsselten Paket.
import { createPublicKey, verify } from "node:crypto";
import { Buffer } from "node:buffer";
const schema = [
  `CREATE TABLE IF NOT EXISTS games (
     id TEXT PRIMARY KEY, rev INTEGER NOT NULL, turn INTEGER NOT NULL,
     blob TEXT NOT NULL, updated INTEGER NOT NULL, notify INTEGER,
     count INTEGER NOT NULL, creation TEXT NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS seats (
     game TEXT NOT NULL REFERENCES games(id) ON DELETE CASCADE,
     slot INTEGER NOT NULL, invite TEXT, device TEXT, token TEXT,
     PRIMARY KEY(game,slot), UNIQUE(game,device))`,
  "CREATE INDEX IF NOT EXISTS pending ON games(notify) WHERE notify IS NOT NULL",
  "CREATE TABLE IF NOT EXISTS limits (id TEXT PRIMARY KEY, day INTEGER, uses INTEGER)",
  `CREATE TABLE IF NOT EXISTS lokal (
    game TEXT PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE, round INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS teilnehmer (
    game TEXT NOT NULL REFERENCES games(id) ON DELETE CASCADE, slot INTEGER NOT NULL,
    pub TEXT, ack INTEGER DEFAULT -1, last TEXT, hilfe INTEGER DEFAULT 0,
    PRIMARY KEY(game,slot), UNIQUE(game,pub))`,
  `CREATE TABLE IF NOT EXISTS post (
    game TEXT NOT NULL REFERENCES games(id) ON DELETE CASCADE, rev INTEGER NOT NULL,
    digest TEXT NOT NULL, hash TEXT NOT NULL, data TEXT, PRIMARY KEY(game,rev))`,
  `CREATE TABLE IF NOT EXISTS rettung (
    game TEXT PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE, rev INTEGER NOT NULL,
    digest TEXT NOT NULL, data TEXT NOT NULL)`
];
const ready = new WeakSet();
async function init(db) {
  if (ready.has(db)) return;
  await db.batch(schema.map(sql => db.prepare(sql)));
  ready.add(db);
}
const sql = (db, query, ...args) => db.prepare(query).bind(...args);
const idPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;
const keyPattern = /^[A-Za-z0-9_-]{43}$/;
const b64 = bytes => btoa(String.fromCharCode(...new Uint8Array(bytes)))
  .replaceAll("+","-").replaceAll("/","_").replace(/=+$/,"");
const bytes = s => new TextEncoder().encode(s);
const hash = async s => b64(await crypto.subtle.digest("SHA-256", bytes(s)));
const reply = (data, status=200) => Response.json(data, {status, headers:{"Cache-Control":"no-store"}});
class Failure extends Error {
  constructor(status) { super(); this.status = status; }
}
function check(ok, status=400) { if (!ok) throw new Failure(status); }

async function body(req, max) {
  check(req.body && Number(req.headers.get("content-length") || 0) <= max, 413);
  const reader = req.body.getReader();
  const decoder = new TextDecoder();
  let text = "", n = 0;
  for (;;) {
    const {value, done} = await reader.read();
    if (done) break;
    n += value.length;
    if (n > max) { await reader.cancel(); throw new Failure(413); }
    text += decoder.decode(value,{stream:true});
  }
  let obj;
  try { obj = JSON.parse(text + decoder.decode()); } catch { throw new Failure(400); }
  check(obj && typeof obj === "object" && !Array.isArray(obj));
  return obj;
}
function packet(p, count, min) {
  check(Number.isInteger(p.turn) && p.turn >= min && p.turn < count);
  check(typeof p.blob === "string" && p.blob.length >= 40 && p.blob.length <= 1_800_000,413);
  check(!/[^a-zA-Z0-9_-]/.test(p.blob));
}

// Anonyme Neuanlage begrenzen. Die IP wird nur tagesbezogen gehasht.
async function limit(db, req, now) {
  const day = Math.floor(now/86400);
  const id = await hash(day + "/" + (req.headers.get("CF-Connecting-IP") || "local"));
  await sql(db, "DELETE FROM limits WHERE day < ?", day).run();
  const row = await sql(db, `INSERT INTO limits VALUES(?,?,1)
    ON CONFLICT(id) DO UPDATE SET uses=uses+1 RETURNING uses`,id,day).first();
  check(row.uses <= 24,429);
}

async function handle(req, env, ctx) {
  const db = env.DB;
  const [,v,g,id,op,extra] = new URL(req.url).pathname.split("/");
  const live = op === "live" && req.headers.get("Upgrade")?.toLowerCase() === "websocket";
  check(req.method === (live ? "GET" : "POST"),405);
  const lokal = ["lokal","beitritt","abgleich","zug","quittung","hilfe","rettung","live"].includes(op);
  check(v === "v1" && g === "games" && idPattern.test(id) && extra === undefined &&
    (lokal || ["create","join","state","turn","push","delete"].includes(op)),404);
  const auth = req.headers.get("authorization") || "";
  check(auth.startsWith("Bearer ") && keyPattern.test(auth.slice(7)),401);
  const device = await hash(auth.slice(7));
  const p = live ? {} : await body(req, ["turn","create","lokal","zug","rettung"].includes(op) ? 1_820_000 : 8192);
  if (p.token !== undefined)
    check(typeof p.token === "string" && p.token.length <= 4096 && !/\s/.test(p.token));
  const now = Math.floor(Date.now()/1000);
  await init(db);
  if (lokal) return lokalVerarbeiten({req,env,ctx,db,now,device,id,op,p,live});
  if (op !== "delete" && op !== "push")
    check(!await sql(db,"SELECT 1 FROM lokal WHERE game=?",id).first(),409);
  if (op === "create") {
    check(Array.isArray(p.invites) && p.invites.length >= 1 && p.invites.length <= 6 &&
      new Set(p.invites).size === p.invites.length &&
      p.invites.every(i => typeof i === "string" && keyPattern.test(i)));
    const count = p.invites.length + 1;
    packet(p,count,0);
    const old = await sql(db,"SELECT creation FROM games WHERE id=?",id).first();
    if (old) { check(old.creation === device,409); return reply({ok:true}); }
    await limit(db,req,now);
    await db.batch([
      sql(db,"INSERT INTO games VALUES(?,0,?,?,?,NULL,?,?)",id,p.turn,p.blob,now,count,device),
      sql(db,"INSERT INTO seats VALUES(?,0,NULL,?,?)",id,device,p.token || null),
      ...p.invites.map((inv,i) => sql(db,"INSERT INTO seats VALUES(?,?,?,NULL,NULL)",id,i+1,inv))
    ]);
    return reply({ok:true});
  }
  if (op === "join") {
    check(Number.isInteger(p.slot) && p.slot > 0 && p.slot <= 6 && keyPattern.test(p.invite));
    // Einmalige Belegung. Ein verlorener HTTP-Erfolg darf wiederholt werden.
    const res = await sql(db,`UPDATE seats SET device=?, invite=NULL
      WHERE game=? AND slot=? AND (device=? OR (device IS NULL AND invite=?))
      AND NOT EXISTS (SELECT 1 FROM seats WHERE game=? AND slot<>? AND device=?)`,
      device,id,p.slot,device,await hash(p.invite),id,p.slot,device).run();
    check(res.meta.changes === 1,403);
  }
  const seat = await sql(db,"SELECT slot FROM seats WHERE game=? AND device=?",id,device).first();
  check(seat,403);
  if (op === "delete") {
    check(seat.slot === 0,403);
    await sql(db,"DELETE FROM games WHERE id=?",id).run();
    return reply({ok:true});
  }
  if (op === "turn") {
    check(Number.isSafeInteger(p.rev) && p.rev >= 0);
    const game = await sql(db,"SELECT count FROM games WHERE id=?",id).first();
    check(game,404);
    packet(p,game.count,-1);
    check(p.turn !== seat.slot);
    // Compare-and-swap und Versandauftrag in EINER dauerhaften Änderung.
    const res = await sql(db,`UPDATE games SET rev=rev+1, turn=?, blob=?, updated=?, notify=?
      WHERE id=? AND rev=? AND turn=?`,p.turn,p.blob,now,p.turn < 0 ? null : now,id,p.rev,seat.slot).run();
    if (!res.meta.changes) {
      const duplicate = await sql(db,"SELECT 1 FROM games WHERE id=? AND rev=? AND blob=? AND turn=?",
        id,p.rev+1,p.blob,p.turn).first();
      check(duplicate,409);
    }
    ctx.waitUntil(deliver(env,id));
    return reply({ok:true});
  }
  if (p.token !== undefined) {
    await sql(db,"UPDATE seats SET token=? WHERE game=? AND slot=? AND token IS NOT ?",
      p.token || null,id,seat.slot,p.token || null).run();
  }
  if (op === "push") {
    ctx.waitUntil(deliver(env,id));
    return reply({ok:true});
  }
  const game = await sql(db,`SELECT rev,turn,blob,count,notify FROM games WHERE id=?`,id).first();
  check(game,404);
  const members = await sql(db,"SELECT slot FROM seats WHERE game=? AND device IS NOT NULL ORDER BY slot",id).all();
  if (game.notify !== null) ctx.waitUntil(deliver(env,id));
  return reply({rev:game.rev,turn:game.turn,blob:game.blob,count:game.count,
    joined:members.results.map(m=>m.slot),push:!!env.FIREBASE_SERVICE_ACCOUNT});
}

// Das Dienstkonto bleibt im Worker-Secret. Kurzlebige OAuth-Zugänge werden pro
// Isolat wiederverwendet. Weder Schlüssel noch Gerätekennungen werden protokolliert.
let cached;
async function oauth(account, now) {
  if (cached?.email === account.client_email && cached.until > now) return cached.token;
  const encode = obj => b64(bytes(JSON.stringify(obj)));
  const endpoint = "https://oauth2.googleapis.com/token";
  const jwt = encode({alg:"RS256",typ:"JWT"})+"."+encode({iss:account.client_email,
    scope:"https://www.googleapis.com/auth/firebase.messaging",aud:endpoint,iat:now,exp:now+3600});
  const der = Uint8Array.from(atob(account.private_key.replace(/-----[^-]+-----|\s/g,"")), c=>c.charCodeAt(0));
  const alg = "RSASSA-PKCS1-v1_5";
  const key = await crypto.subtle.importKey("pkcs8",der,{name:alg,hash:"SHA-256"},false,["sign"]);
  const signature = b64(await crypto.subtle.sign(alg,key,bytes(jwt)));
  const response = await fetch(endpoint,{method:"POST",body:new URLSearchParams({
    grant_type:"urn:ietf:params:oauth:grant-type:jwt-bearer",assertion:jwt+"."+signature})});
  if (!response.ok) throw new Error();
  const data = await response.json();
  if (!data.access_token) throw new Error();
  cached = {email:account.client_email,until:now+Math.min(3300,data.expires_in-60),token:data.access_token};
  return cached.token;
}

async function deliver(env,id) {
  try {
    if (!env.FIREBASE_SERVICE_ACCOUNT) return;
    const db = env.DB, now = Math.floor(Date.now()/1000);
    const due = await sql(db,`SELECT rev,turn,token FROM games JOIN seats ON game=id AND slot=turn
      WHERE id=? AND notify<=? AND token IS NOT NULL`,id,now).first();
    if (!due) return;
    const lock = await sql(db,"UPDATE games SET notify=? WHERE id=? AND rev=? AND notify<=?",
      now+180,id,due.rev,now).run();
    if (!lock.meta.changes) return;
    const account = JSON.parse(env.FIREBASE_SERVICE_ACCOUNT);
    const token = await oauth(account,now);
    const response = await fetch("https://fcm.googleapis.com/v1/projects/"+encodeURIComponent(account.project_id)+"/messages:send",{
      method:"POST",headers:{Authorization:"Bearer "+token,"Content-Type":"application/json"},
      body:JSON.stringify({message:{fid:due.token,android:{priority:"HIGH",ttl:"86400s"},
        data:{partie:id,revision:String(due.rev)}}})});
    if (response.ok) {
      await sql(db,"UPDATE games SET notify=NULL WHERE id=? AND rev=?",id,due.rev).run();
    } else {
      if (response.status === 401) cached = undefined;
      const failure = await response.json().catch(()=>({}));
      if (failure.error?.details?.some(d=>d.errorCode==="UNREGISTERED")) {
        await sql(db,"UPDATE seats SET token=NULL WHERE game=? AND slot=? AND token=?",id,due.turn,due.token).run();
      }
      console.warn("FCM-Versand ausstehend",response.status);
    }
  } catch { console.warn("Push-Versand wird später wiederholt."); }
}

export default {
  async fetch(req,env,ctx) {
    try { return await handle(req,env,ctx); }
    catch (e) { return reply({ok:false},e instanceof Failure ? e.status : 503); }
  },
  async scheduled(_event,env) {
    if (!env.FIREBASE_SERVICE_ACCOUNT) return;
    await init(env.DB);
    const due = await sql(env.DB,`SELECT id FROM games JOIN seats ON game=id AND slot=turn
      WHERE notify<=? AND token IS NOT NULL ORDER BY notify LIMIT 8`,Math.floor(Date.now()/1000)).all();
    for (const {id} of due.results) await deliver(env,id);
  }
};
// GS2. Der Worker kennt den Zustands-Hash und den Zugberechtigten.
// Ausschließlich nicht quittierte Pakete benötigen einen verschlüsselten Inhalt.
function publicKey(key) {
  check(typeof key === "string" && /^[A-Za-z0-9_-]{122}$/.test(key));
  const k = createPublicKey({key:Buffer.from(key,"base64url"), format:"der", type:"spki"});
  check(k.asymmetricKeyType === "ec" && k.asymmetricKeyDetails.namedCurve === "prime256v1");
  return k;
}

async function pruefen(id,slot,post,key,count,snapshot) {
  check(typeof post === "string" && post.length <= 1_802_000);
  let p;
  try { p = JSON.parse(post); } catch { throw new Failure(400); }
  check(p && p.slot === slot && Number.isSafeInteger(p.rev) && p.rev >= 0);
  packet(p,count,-1);
  check(p.snapshot === snapshot && keyPattern.test(p.hash) &&
    (snapshot ? p.prev === "-" : keyPattern.test(p.prev)));
  check(typeof p.sig === "string" && /^[A-Za-z0-9_-]{85,100}$/.test(p.sig));
  const text = ["GS2",id,p.rev,slot,p.turn,p.prev,p.hash,snapshot,await hash(p.blob)].join("/");
  check(verify("sha256",bytes(text),publicKey(key),Buffer.from(p.sig,"base64url")),403);
  return p;
}

async function lokalVerarbeiten({req,env,ctx,db,now,device,id,op,p,live}) {
  const dienst = env.LIVE?.get(env.LIVE.idFromName(id));
  const lade = () => sql(db,`SELECT rev,turn,count,blob,round,creation FROM games JOIN lokal ON game=id WHERE id=?`,id).first();
  const status = async (after,slot) => {
    const g = await lade();
    check(g,404);
    const members = (await sql(db,"SELECT slot,pub,hilfe,ack FROM teilnehmer WHERE game=?",id).all()).results;
    const keys = Object.fromEntries(members.filter(t=>t.pub).map(t=>[t.slot,t.pub]));
    const out = {rev:g.rev,turn:g.turn,count:g.count,hash:g.blob,round:g.round,keys,
      push:!!env.FIREBASE_SERVICE_ACCOUNT,hilfe:members.some(t=>t.hilfe && t.slot!==slot),
      quittieren:members.some(t=>t.slot===slot && (t.ack<g.rev || t.hilfe))};
    if (after !== undefined && after < g.rev) {
      check(Number.isSafeInteger(after) && after >= -1);
      const rettung = members.some(t=>t.slot===slot && t.hilfe) &&
        await sql(db,"SELECT data,digest FROM rettung WHERE game=? AND rev=?",id,g.rev).first();
      const paket = rettung || await sql(db,"SELECT data,digest FROM post WHERE game=? AND rev=?",id,after+1).first();
      if (rettung) out.rettung=true;
      if (paket) { out.digest=paket.digest; out.post=paket.data; }
    }
    return reply(out);
  };
  if (op === "lokal") {
    check(Array.isArray(p.invites) && p.invites.length >= 1 && p.invites.length <= 6 &&
      new Set(p.invites).size===p.invites.length && p.invites.every(k=>typeof k==="string" && keyPattern.test(k)));
    const count=p.invites.length+1;
    const start=await pruefen(id,0,p.post,p.key,count,true);
    check(start.rev===0 && start.turn>=0 && Number.isSafeInteger(p.round));
    const alt=await lade();
    if (alt) {
      check(alt.creation===device && alt.rev===0 && alt.blob===start.hash,409);
      return status(undefined,0);
    }
    await limit(db,req,now);
    await db.batch([
      sql(db,"INSERT INTO games VALUES(?,0,?,?,?,NULL,?,?)",id,start.turn,start.hash,now,count,device),
      sql(db,"INSERT INTO lokal VALUES(?,?)",id,p.round),
      sql(db,"INSERT INTO seats VALUES(?,0,NULL,?,?)",id,device,p.token || null),
      sql(db,"INSERT INTO teilnehmer(game,slot,pub,ack) VALUES(?,0,?,0)",id,p.key),
      sql(db,"INSERT INTO post VALUES(?,0,?,?,?)",id,await hash(p.post),start.hash,p.post),
      ...p.invites.flatMap((inv,i)=>[
        sql(db,"INSERT INTO seats VALUES(?,?,?,NULL,NULL)",id,i+1,inv),
        sql(db,"INSERT INTO teilnehmer(game,slot) VALUES(?,?)",id,i+1)
      ])
    ]);
    return status(undefined,0);
  }
  if (op==="beitritt") {
    check(Number.isInteger(p.slot) && p.slot>0 && p.slot<=6 && keyPattern.test(p.invite));
    publicKey(p.key);
    await db.batch([
      sql(db,`UPDATE seats SET device=?,invite=NULL WHERE game=? AND slot=? AND device IS NULL
          AND invite=? AND EXISTS (SELECT 1 FROM lokal WHERE game=?)
          AND NOT EXISTS (SELECT 1 FROM seats WHERE game=? AND device=?)`,
          device,id,p.slot,await hash(p.invite),id,id,device),
      sql(db,`UPDATE teilnehmer SET pub=? WHERE game=? AND slot=? AND pub IS NULL AND
          EXISTS (SELECT 1 FROM seats WHERE game=? AND slot=? AND device=?)`,p.key,id,p.slot,id,p.slot,device)
    ]);
  }
  const seat=await sql(db,`SELECT slot,pub,ack,last FROM teilnehmer JOIN seats USING(game,slot)
    WHERE game=? AND device=?`,id,device).first();
  check(seat?.pub,403);
  const slot=seat.slot;
  if (op==="beitritt") check(slot===p.slot && p.key===seat.pub,403);
  if (op==="live") {
    check(live && dienst,404);
    return dienst.fetch("https://relay/connect/"+slot,{headers:{Upgrade:"websocket"}});
  }
  if (p.token!==undefined) await sql(db,"UPDATE seats SET token=? WHERE game=? AND slot=? AND token IS NOT ?",
    p.token || null,id,slot,p.token || null).run();
  if (op==="abgleich" || op==="beitritt") return status(p.after,slot);
  const game=await lade();
  check(game,404);
  if (op==="hilfe") {
    await sql(db,"UPDATE teilnehmer SET hilfe=1 WHERE game=? AND slot=?",id,slot).run();
    return reply({ok:true});
  }
  if (op==="rettung") {
    const kopie=await pruefen(id,slot,p.post,seat.pub,game.count,true);
    check(kopie.rev===game.rev && kopie.hash===game.blob && kopie.turn===game.turn,409);
    await sql(db,`INSERT OR REPLACE INTO rettung SELECT ?,?,?,? WHERE EXISTS
      (SELECT 1 FROM teilnehmer WHERE game=? AND slot<>? AND hilfe=1)
      AND EXISTS (SELECT 1 FROM games WHERE id=? AND rev=?)`,
      id,game.rev,await hash(p.post),p.post,id,slot,id,game.rev).run();
    return reply({ok:true});
  }
  const aufraeumen = [
    sql(db,"DELETE FROM post WHERE game=? AND rev <= (SELECT MIN(ack) FROM teilnehmer WHERE game=?)",id,id),
    sql(db,`DELETE FROM rettung WHERE game=? AND (rev < (SELECT rev FROM games WHERE id=?)
          OR NOT EXISTS (SELECT 1 FROM teilnehmer WHERE game=? AND hilfe=1))`,id,id,id)
  ];
  if (op==="quittung") {
    check(Number.isSafeInteger(p.rev) && p.rev>=0 && p.rev<=game.rev && keyPattern.test(p.hash));
    if (p.rev===game.rev) check(p.hash===game.blob,409);
    else if (p.rev>seat.ack) check(await sql(db,"SELECT 1 FROM post WHERE game=? AND rev=? AND hash=?",
      id,p.rev,p.hash).first(),409);
    await db.batch([
      sql(db,"UPDATE teilnehmer SET ack=MAX(ack,?),hilfe=0 WHERE game=? AND slot=?",p.rev,id,slot),
      sql(db,"UPDATE games SET notify=NULL WHERE id=? AND rev=? AND turn=?",id,p.rev,slot),...aufraeumen
    ]);
    return reply({ok:true});
  }
  check(op==="zug" && Number.isSafeInteger(p.round));
  const zug=await pruefen(id,slot,p.post,seat.pub,game.count,false);
  const digest=await hash(p.post);
  if (seat.last===digest) return status(undefined,slot);
  check(zug.rev===game.rev+1 && zug.prev===game.blob && game.turn===slot && zug.turn!==slot && seat.ack===game.rev,409);

  // Erst wenn alle anderen Geräte den Empfang auf Platte zugesagt haben,
  // kann D1 auch während der fachlichen Prüfung auf den Inhalt verzichten.
  let direkt=false;
  if (dienst) {
    try {
      const r=await dienst.fetch("https://relay/angebot",{method:"POST",
        body:JSON.stringify({count:game.count,slot,digest,post:p.post})});
      direkt=r.status===204;
    } catch { /* Offline-Pfad */ }
  }
  // Keine konkurrierende Übergabe darf Daten derselben Revision überschreiben.
  const bedingung="EXISTS(SELECT 1 FROM post WHERE game=? AND rev=? AND digest=?)";
  await db.batch([
    sql(db,`INSERT OR IGNORE INTO post SELECT ?,?,?,?,? WHERE EXISTS
        (SELECT 1 FROM games WHERE id=? AND rev=? AND turn=? AND blob=?)`,
      id,zug.rev,digest,zug.hash,direkt?null:p.post,id,game.rev,slot,zug.prev),
    sql(db,`UPDATE games SET rev=?,turn=?,blob=?,updated=?,notify=?
       WHERE id=? AND rev=? AND turn=? AND ${bedingung}`,zug.rev,zug.turn,zug.hash,now,
       zug.turn<0?null:now,id,game.rev,slot,id,zug.rev,digest),
    sql(db,`UPDATE lokal SET round=? WHERE game=? AND ${bedingung}
      AND EXISTS (SELECT 1 FROM games WHERE id=? AND rev=?)`,p.round,id,id,zug.rev,digest,id,zug.rev),
    sql(db,`UPDATE teilnehmer SET ack=?, last=? WHERE game=? AND slot=? AND ack<? AND ${bedingung}`,
      zug.rev,digest,id,slot,zug.rev,id,zug.rev,digest),...aufraeumen
  ]);
  check(await sql(db,"SELECT 1 FROM teilnehmer WHERE game=? AND slot=? AND last=?",id,slot,digest).first(),409);
  if (dienst) ctx.waitUntil(dienst.fetch("https://relay/fertig/"+slot).catch(()=>{}));
  ctx.waitUntil(deliver(env,id));
  return status(undefined,slot);
}

// Keine Spielstände im Durable Object. WebSocket-Tags werden ausschließlich
// durch die authentifizierte Worker-Route vergeben.
export class ZeitVerteiler {
  constructor(ctx) { this.ctx=ctx; this.offen=new Map(); }
  async fetch(req) {
    const [,op,slot]=new URL(req.url).pathname.split("/");
    if (op==="connect") {
      const [client,server]=Object.values(new WebSocketPair());
      for (const ws of this.ctx.getWebSockets(slot)) ws.close(1000,"Neue Verbindung");
      this.ctx.acceptWebSocket(server,[slot]);
      return new Response(null,{status:101,webSocket:client});
    }
    if (op==="fertig") {
      for (const ws of this.ctx.getWebSockets()) {
        if (!this.ctx.getTags(ws).includes(slot)) ws.send("fertig");
      }
      return new Response(null,{status:204});
    }
    const {count,slot:sender,digest,post}=await req.json();
    const kontakte=new Map();
    for (let i=0;i<count;i++) if (i!==sender) {
      const ws=this.ctx.getWebSockets(String(i))[0];
      if (!ws) return new Response(null,{status:202});
      kontakte.set(String(i),ws);
    }
    if (this.offen.has(digest)) return new Response(null,{status:202});
    const ok=await new Promise(resolve=>{
      const timer=setTimeout(()=>{ this.offen.delete(digest); resolve(false); },750);
      this.offen.set(digest,{kontakte,fertig:()=>{
        clearTimeout(timer); this.offen.delete(digest); resolve(true);
      }});
      for (const ws of kontakte.values()) ws.send(JSON.stringify({digest,post}));
    });
    return new Response(null,{status:ok?204:202});
  }
  webSocketMessage(ws,text) {
    const [slot]=this.ctx.getTags(ws);
    // H1 trägt ausschließlich verschlüsselte persönliche Handelsnachrichten.
    // Im Ausgang steht das Ziel, im Eingang der authentifizierte Absender.
    if (typeof text!=="string" || text.length>65541) return;
    if (text.startsWith("H1:")) {
      const ziel=text[3];
      if (ziel===slot || !/^H1:[0-6]:[A-Za-z0-9_-]{40,65536}$/.test(text)) return;
      const partner=this.ctx.getWebSockets(ziel)[0];
      if (partner) partner.send("H1:"+slot+":"+text.slice(5));
      return;
    }
    const offen=this.offen.get(text);
    if (!offen || offen.kontakte.get(slot)!==ws) return;
    offen.kontakte.delete(slot);
    if (!offen.kontakte.size) offen.fertig();
  }
  webSocketClose(ws,code) { if (code!==1006) ws.close(1000); }
}
