// Nur für den Kotlin-Integrationstest, ein Prozess pro Test, keine Netzwerkverbindung.
import { createInterface } from "node:readline";
import { database } from "./test-sqlite.mjs";
import worker from "./worker.mjs";
const env = {DB:database()};
for await (const line of createInterface({input:process.stdin})) {
  const {id,op,device,data} = JSON.parse(line);
  const req = new Request("https://worker.test/v1/games/"+id+"/"+op,{method:"POST",
    body:JSON.stringify(data),headers:{authorization:"Bearer "+device}});
  const res = await worker.fetch(req,env,{waitUntil(){}});
  console.log(res.status+" "+await res.text());
}
