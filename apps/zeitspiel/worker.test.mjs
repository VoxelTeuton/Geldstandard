import test from "node:test";
import assert from "node:assert/strict";
import { database } from "./test-sqlite.mjs";
import { createHash, randomBytes, randomUUID, sign, generateKeyPairSync } from "node:crypto";
import worker, { ZeitVerteiler } from "./worker.mjs";

test("Direkthandel erreicht nur das Ziel und verwendet den authentifizierten Absender",()=>{
  const empfang=[[],[],[]];
  const sockets=empfang.map(liste=>({send:text=>liste.push(text)}));
  const relay=new ZeitVerteiler({
    getTags:ws=>[String(sockets.indexOf(ws))],
    getWebSockets:slot=>sockets.slice(Number(slot),Number(slot)+1)
  });
  const blob=key();
  for (const text of ["H1:0:"+blob,"H1:3:"+blob,"H1:1:0:"+blob,"H1:1:kurz","H1:1:"+"a".repeat(65537),new ArrayBuffer(8)]) {
    relay.webSocketMessage(sockets[0],text);
  }
  assert.deepEqual(empfang,[[],[],[]]);
  relay.webSocketMessage(sockets[0],"H1:2:"+blob);
  assert.deepEqual(empfang,[[],[],["H1:0:"+blob]]);
  relay.webSocketMessage(sockets[2],"H1:0:"+blob);
  assert.deepEqual(empfang,[["H1:2:"+blob],[],["H1:0:"+blob]]);
});

const key=()=>randomBytes(32).toString("base64url");
const digest=s=>createHash("sha256").update(s).digest("base64url");
const alice=key(), bob=key(), other=key(), invite=key();
const initial={invites:[digest(invite)],turn:0,blob:key()};
const join={slot:1,invite,token:"bob-token"};
const turn={rev:0,turn:1,blob:key()};
function fixture() {
  const env={DB:database()}, id=randomUUID();
  async function send(op,device,data={},expected=200) {
    const req=new Request("https://worker.test/v1/games/"+id+"/"+op,{method:"POST",
      body:JSON.stringify(data),headers:{authorization:"Bearer "+device}});
    const jobs=[];
    const res=await worker.fetch(req,env,{waitUntil:job=>jobs.push(job)});
    await Promise.all(jobs);
    assert.equal(res.status,expected,op);
    return res.json();
  }
  return {env,id,send};
}

test("Einladungen sind einmalig, idempotent und platzgebunden",async()=>{
  const {send,env}=fixture();
  await send("create",alice,initial);
  await send("create",alice,initial);
  await send("create",other,initial,409);
  await send("state",other,{},403);
  await send("join",other,{...join,invite:key()},403);
  await send("join",bob,join);
  await send("join",bob,join);
  await send("join",other,join,403);
  assert.deepEqual((await send("state",alice)).joined,[0,1]);
  await send("delete",bob,{},403);
  await send("delete",alice);
  assert.equal(env.DB.sqlite.prepare("SELECT COUNT(*) AS n FROM seats").get().n,0);
});
test("Zugrecht, konkurrierende Übergaben, Wiederholung, Spielende",async()=>{
  const {send}=fixture();
  await send("create",alice,initial);
  await send("join",bob,join);
  await send("turn",bob,{...turn,turn:0},409);
  await send("turn",alice,{...turn,turn:3},400);
  await send("turn",alice,{...turn,blob:"x".repeat(1800001)},413);
  await send("turn",alice,turn);
  await send("turn",alice,turn);
  await send("turn",alice,{...turn,blob:key()},409);
  await send("turn",alice,{...turn,rev:1,turn:0},400);
  assert.equal((await send("state",bob)).blob,turn.blob);
  await send("turn",bob,{rev:1,turn:-1,blob:key()});
  assert.equal((await send("state",alice)).turn,-1);
  await send("turn",alice,{rev:2,turn:1,blob:key()},409);
});
test("FCM HTTP v1 mit erneuerter Installations-ID, Ausfall und erneutem Versand",async t=>{
  const {send,id,env}=fixture();
  env.FIREBASE_SERVICE_ACCOUNT=JSON.stringify({
    client_email:"test@dummy.invalid",project_id:"test",
    private_key:generateKeyPairSync("rsa",{modulusLength:2048}).privateKey.export({format:"pem",type:"pkcs8"})
  });
  const messages=[];
  t.mock.method(globalThis,"fetch",async (url,options)=>{
    if (url==="https://oauth2.googleapis.com/token") {
      assert.equal(options.body.get("assertion").split(".").length,3);
      return Response.json({access_token:"test-access",expires_in:3600});
    }
    messages.push({url,auth:options.headers.Authorization,...JSON.parse(options.body)});
    return Response.json({}, {status:messages.length===1 ? 503 : 200});
  });
  await send("create",alice,initial);
  await send("join",bob,join);
  await send("push",bob,{token:"erneuert"});
  await send("turn",alice,turn);
  assert.equal((await send("state",bob)).rev,1);
  assert.equal(messages.length,1);
  env.DB.sqlite.exec("UPDATE games SET notify=0");
  await worker.scheduled({},env);
  await worker.scheduled({},env);
  await send("turn",alice,turn);
  assert.equal(messages.length,2);
  assert.deepEqual(messages[1],{url:"https://fcm.googleapis.com/v1/projects/test/messages:send",
    auth:"Bearer test-access",message:{fid:"erneuert",android:{priority:"HIGH",ttl:"86400s"},
      data:{partie:id,revision:"1"}}});
});

test("Übergabe vor Beitritt, verspätete Registrierung und ungültige Installation",async t=>{
  const {send,env}=fixture();
  env.FIREBASE_SERVICE_ACCOUNT=JSON.stringify({
    client_email:"late@dummy.invalid",project_id:"test",
    private_key:generateKeyPairSync("rsa",{modulusLength:2048}).privateKey.export({format:"pem",type:"pkcs8"})
  });
  const targets=[];
  t.mock.method(globalThis,"fetch",async (url,options)=>{
    if (url.startsWith("https://oauth2.")) return Response.json({access_token:"test-access",expires_in:3600});
    const {message}=JSON.parse(options.body);
    targets.push(message.fid);
    return message.fid === "alt"
      ? Response.json({error:{details:[{errorCode:"UNREGISTERED"}]}},{status:404})
      : Response.json({name:"local"});
  });
  await send("create",alice,initial);
  await send("turn",alice,turn);
  await send("join",other,{...join,invite:"zu-kurz"},400);
  const state=await send("join",bob,{...join,token:""});
  assert.equal(state.turn,1);
  assert.deepEqual(targets,[]);
  await send("push",bob,{token:"alt"});
  assert.deepEqual(targets,["alt"]);
  env.DB.sqlite.exec("UPDATE games SET notify=0");
  await worker.scheduled({},env);
  assert.deepEqual(targets,["alt"]);
  await send("push",bob,{token:"neu"});
  assert.deepEqual(targets,["alt","neu"]);
});

test("Zeitgleiche, verschiedene Züge können dieselbe Revision nur einmal belegen",async()=>{
  const {send,env,id}=fixture();
  await send("create",alice,initial);
  const submit=blob=>worker.fetch(new Request("https://worker.test/v1/games/"+id+"/turn",{
    method:"POST",body:JSON.stringify({...turn,blob}),headers:{authorization:"Bearer "+alice}
  }),env,{waitUntil(){}});
  const replies=await Promise.all([submit(key()),submit(key())]);
  assert.deepEqual(replies.map(r=>r.status).sort(),[200,409]);
  assert.equal((await send("state",alice)).rev,1);
});
function schluessel() {
  const {publicKey,privateKey}=generateKeyPairSync("ec",{namedCurve:"prime256v1"});
  const pub=publicKey.export({format:"der",type:"spki"}).toString("base64url");
  return {pub, paket(id,rev,slot,turn,prev,hash,snapshot=false) {
    const blob=key();
    const text=["GS2",id,rev,slot,turn,prev,hash,snapshot,digest(blob)].join("/");
    const sig=sign("sha256",Buffer.from(text),privateKey).toString("base64url");
    return {round:1,post:JSON.stringify({rev,slot,turn,prev,hash,blob,sig,snapshot})};
  }};
}
async function lokal(anzahl=2) {
  const {id,env,send}=fixture();
  const [a,b,c]=[schluessel(),schluessel(),schluessel()];
  const basis=key(), code=key();
  const zeilen=()=>env.DB.sqlite.prepare("SELECT rev,data FROM post ORDER BY rev").all();
  const ack=(device,rev,hash)=>send("quittung",device,{rev,hash});
  await send("lokal",alice,{...a.paket(id,0,0,0,"-",basis,true),key:a.pub,
    invites:anzahl===3?[digest(invite),digest(code)]:[digest(invite)]});
  const start=await send("beitritt",bob,{...join,key:b.pub,after:-1});
  assert.equal(JSON.parse(start.post).hash,basis);
  await ack(bob,0,basis);
  return {id,send,env,a,b,c,basis,code,zeilen,ack};
}

test("GS2 bindet Signatur, Basis, Partie, Empfänger und Platz. Wiederholung bleibt eindeutig",async()=>{
  const {id,send,a,b,basis,zeilen,ack}=await lokal();
  assert.equal(zeilen().length,0);
  const neu=key();
  const angebot=a.paket(id,1,0,1,basis,neu);
  await send("state",alice,{},409);
  await send("turn",alice,turn,409);
  await send("beitritt",bob,{...join,key:a.pub},403);
  await send("zug",bob,b.paket(id,1,1,0,basis,neu),409);
  await send("zug",alice,b.paket(id,1,0,1,basis,neu),403);
  await send("zug",alice,a.paket(randomUUID(),1,0,1,basis,neu),403);
  await send("zug",alice,a.paket(id,1,0,1,key(),neu),409);
  await send("zug",alice,{...angebot,post:angebot.post.replace(neu,key())},403);
  await send("zug",alice,angebot);
  assert.equal((await send("zug",alice,angebot)).rev,1);
  await send("zug",alice,a.paket(id,1,0,1,basis,key()),409);
  await send("quittung",bob,{rev:1,hash:key()},409);
  assert.equal(zeilen().length,1);
  assert.equal((await send("abgleich",bob,{after:0})).post,angebot.post);
  await ack(bob,1,neu);
  assert.equal(zeilen().length,0);
  assert.equal((await send("abgleich",bob,{after:1})).post,undefined);
});

test("GS2 hält Pakete für verspätete Dritte nur bis zur letzten Quittung",async()=>{
  const {id,send,a,b,c,basis,code,zeilen,ack}=await lokal(3);
  const h1=key(),h2=key();
  await send("zug",alice,a.paket(id,1,0,1,basis,h1));
  await ack(bob,1,h1);
  await send("zug",bob,b.paket(id,2,1,2,h1,h2));
  await ack(alice,2,h2);
  assert.deepEqual(zeilen().map(p=>p.rev),[0,1,2]);
  await send("beitritt",other,{slot:2,invite:code,key:c.pub});
  for(const [rev,h] of [basis,h1,h2].entries()) {
    const s=await send("abgleich",other,{after:rev-1});
    assert.equal(JSON.parse(s.post).hash,h);
    await ack(other,rev,h);
    assert.equal(zeilen().length,2-rev);
  }
  await send("delete",alice);
  await send("abgleich",other,{},403);
});

test("GS2 legt bei Direktzustellung nur einen Beleg an und begrenzt die Wiederherstellung auf den aktuellen Hash",async()=>{
  const {id,send,env,a,basis,zeilen,ack}=await lokal();
  env.LIVE={idFromName:s=>s,get:()=>({fetch:async()=>new Response(null,{status:204})})};
  const h=key();
  await send("zug",alice,a.paket(id,1,0,1,basis,h));
  assert.equal(zeilen()[0].data,null);
  await ack(bob,1,h);
  await send("hilfe",bob);
  assert.equal((await send("abgleich",alice)).hilfe,true);
  await send("rettung",alice,a.paket(id,1,0,1,"-",key(),true),409);
  const kopie=a.paket(id,1,0,1,"-",h,true);
  await send("rettung",alice,kopie);
  assert.equal((await send("abgleich",bob,{after:-1})).post,kopie.post);
  await ack(bob,1,h);
  assert.equal(env.DB.sqlite.prepare("SELECT count(*) AS n FROM rettung").get().n,0);
});
