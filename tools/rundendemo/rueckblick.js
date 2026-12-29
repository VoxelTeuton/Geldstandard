const zeichen = {
  bau: '<path d="m3 19 10-10 2 2L5 21H3zM9 5l4-3 5 2 4 5-4 4-5-6z"/>',
  handel: '<path d="M3 7h17l-4-4M21 17H4l4 4"/>',
  fahrt: '<circle cx="6" cy="18" r="2"/><circle cx="18" cy="18" r="2"/><path d="M4 16H2V5h12v11H8m6-7h4l4 5v2h-3m-5 0h2"/>',
  marsch: '<path d="M12 2c2 2 6 3 9 3v6c0 5-5 9-9 11-4-2-9-6-9-11V5c3 0 7-1 9-3zM12 6v11"/>',
  ort: '<path d="M19 10c0 5-7 12-7 12S5 15 5 10a7 7 0 1 1 14 0z"/><circle cx="12" cy="10" r="2.4"/>',
  bot: '<path d="M12 4v3M10 3h4M2 12v4m20-4v4"/><rect x="5" y="7" width="14" height="13" rx="3"/><path d="M9 12v1m6-1v1m-5 4h4"/>',
  weiter: '<path d="M3 12h17m-6-6 6 6-6 6"/>',
  links: '<path d="m15 6-6 6 6 6"/>', rechts: '<path d="m9 6 6 6-6 6"/>',
  zeit: '<path d="M3 11a9 9 0 1 1 2 7M3 4v7h7m2-4v5l4 2"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-9v.4"/>',
  alle: '<path d="M8 5h13M8 12h13M8 19h13M3 5h.2M3 12h.2M3 19h.2"/>',
  neu: '<path d="M12 5v14M5 12h14"/>'
};
const icon = typ => '<svg viewBox="0 0 24 24" class="zeichen" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">'+zeichen[typ]+'</svg>';
const bild = key => '<img draggable="false" alt="" src="'+bilder[key]+'">';
const typen = {bau:"Bau",handel:"Handel",fahrt:"Transport",marsch:"Marsch"};
const namen = {C:"Carlos",B:"Bernd",A:"Alexander",W:"Wilhelm"};
const titel = {lager:"Lager",foerster:"Försterei",schreiner:"Schreinerei",ziegelwerk:"Ziegelei",hof:"Viehhof",
  ziegel:"Ziegel",bretter:"Bretter",stamm:"Baumstämme",nahrung:"Nahrung",lehm:"Lehm",weizen:"Getreide",stahl:"Stahl"};
const bau = (was,wo) => ({typ:"bau",was,wo, detail:titel[was]+" gebaut · Feld "+wo});
const handel = (n,von,m,zu) => ({typ:"handel",n,von,m,zu,detail:n+" "+titel[von]+" gegen "+m+" "+titel[zu]+" getauscht"});
const fahrt = (n,was,von,wo) => ({typ:"fahrt",n,was,von,wo,detail:n+" "+titel[was]+" mit der Kutsche von Lager "+von+" zu Lager "+wo+" gebracht"});
const marsch = (n,von,wo) => ({typ:"marsch",n,von,wo,detail:n+" Ritter von Feld "+von+" nach Feld "+wo+" bewegt"});

// Beim Blickwechsel wandert der Anfang mit. Der neue, noch leere Zug gehört nicht zur Liste.
const protokoll = [
  ["A",14,[bau("ziegelwerk",7),fahrt(4,"lehm",6,7),handel(2,"ziegel",3,"weizen")]],
  ["W",14,[marsch(3,31,26),bau("hof",21)]],
  ["C",14,[bau("foerster",12),fahrt(4,"stamm",12,8),handel(3,"bretter",2,"ziegel"),bau("lager",15),bau("hof",14),fahrt(3,"nahrung",8,14),bau("schreiner",16)]],
  ["B",14,[bau("lager",18),marsch(2,23,19),marsch(4,17,18)]],
  ["A",15,[handel(4,"weizen",2,"stahl"),bau("schreiner",27),marsch(3,9,13),handel(2,"lehm",3,"bretter"),handel(4,"nahrung",2,"ziegel")]],
  ["W",15,[fahrt(5,"nahrung",31,24),bau("ziegelwerk",24),handel(2,"lehm",3,"stamm"),bau("lager",28)]]
].map(([id,runde,aktionen])=>({id,runde,aktionen}));
const schild = id => '<span aria-hidden="true" class="wappen p'+id+'">'+id+'</span>';
const bot = (id,art) => art==="Solo" ? id!=="C" : id==="B" || id==="W";
const taste = (aktion,inhalt,label,klasse="",extra="") =>
  '<button type="button" class="cursor-interaction '+klasse+'" data-do="'+aktion+'" aria-label="'+label+'" '+extra+'>'+inhalt+'</button>';
const ware = (n,key) => '<span class="ware">'+(n?'<b>'+n+'</b>':'')+bild(key)+'</span>';
const ziel = nr => '<span class="ziel">'+icon("ort")+nr+'</span>';
function symbole(a,gross=false) {
  switch(a.typ) {
    case "bau": return icon("neu")+bild(a.was)+(gross?ziel(a.wo):"");
    case "handel": return ware(a.n,a.von)+icon("handel")+ware(a.m,a.zu);
    case "fahrt": return bild("kutsche")+ware(a.n,a.was)+(gross?ziel(a.von):"")+icon("weiter")+ziel(a.wo);
    case "marsch": return ware(a.n,"ritter")+(gross?ziel(a.von):"")+icon("weiter")+ziel(a.wo);
  }
}
const feld = root.querySelector(".rb");
const opt = {sicht:"Carlos",art:"Netzwerk",groesse:40,umfang:"Viel los"};
let zustand = {};
function fenster() {
  const start = opt.sicht==="Carlos" ? 2 : 0;
  return protokoll.slice(start,start+4).map(z=>({
    ...z, aktionen:opt.umfang==="Ruhig" ? z.aktionen.slice(0,2) : z.aktionen
  }));
}
function person(z,ich) {
  return schild(z.id)+'<span class="spieler"><strong>'+namen[z.id]+'</strong><small>'+
    (ich?'Du · ':'')+'<span><span class="lang">Runde </span><span class="abk">R </span>'+z.runde+'</span>'+(bot(z.id,opt.art)?'<span aria-label="Bot">'+icon("bot")+'</span>':'')+'</small></span>';
}
const anzahl = n => n+(n===1?' Aktion':' Aktionen');
function zelle(z,i,typ) {
  const aktionen = z.aktionen.filter(a=>a.typ===typ);
  if (!aktionen.length) return '<span class="leer" aria-label="Keine Aktion">–</span>';
  const inhalt = aktionen.map(a=>'<span class="geste">'+symbole(a)+'</span>').join("");
  return taste("detail-"+i+"-"+typ,inhalt+'<span class="mehr" hidden>+'+(aktionen.length-1)+'</span>',
    namen[z.id]+' · '+typen[typ]+' · '+anzahl(aktionen.length)+' anzeigen',"zelle "+typ);
}
// Ganze Aktionen einpassen. Der Zähler reserviert nur Platz, wenn tatsächlich etwas fehlt.
function einpassen() {
  const zellen = [...feld.querySelectorAll(".zelle")];
  if (!zellen.length) return;
  for (const z of zellen) {
    z.classList.remove("kurz","eng");
    for (const teil of z.children) teil.hidden=false;
  }
  const masse = zellen.map(z=>{
    const breite = e=>e.getBoundingClientRect().width;
    const teile = [...z.children];
    const mehr = teile.pop();
    const platz = z.clientWidth;
    const luecke = parseFloat(getComputedStyle(z).columnGap);
    const laengen = teile.map(breite);
    let summe = laengen.reduce((a,b)=>a+b)+(teile.length-1)*luecke;
    let sichtbar = teile.length;
    if (summe>platz) {
      const reserve = breite(mehr)+luecke;
      while (sichtbar>1 && summe+reserve>platz) summe-=laengen[--sichtbar]+luecke;
      if (sichtbar<teile.length) summe+=reserve;
    }
    return {z,teile,mehr,sichtbar,kurz:summe>platz};
  });
  for (const {z,teile,mehr,sichtbar,kurz} of masse) {
    teile.forEach((teil,i)=>teil.hidden=i>=sichtbar);
    mehr.hidden=sichtbar===teile.length;
    mehr.textContent="+"+(teile.length-sichtbar);
    z.classList.toggle("kurz",kurz);
  }
  const eng = zellen.filter(z=>z.scrollWidth>z.clientWidth);
  for(const z of eng) z.classList.add("eng");
}
function vergleich(liste) {
  const arten=Object.keys(typen);
  return '<div class="vergleich"><div class="rubrik"><span>Spieler</span>'+
    arten.map(t=>'<span>'+icon(t)+typen[t]+'</span>').join("")+'</div>'+
    liste.map((z,i)=>'<div class="reihe">'+
      taste("detail-"+i,person(z,!i)+icon("rechts"),namen[z.id]+" · Ganzer Zug · "+anzahl(z.aktionen.length),"person")+
      arten.map(t=>zelle(z,i,t)).join("")+'</div>').join("")+'</div>';
}
function filterleiste(anzahlen,typ) {
  const filter = ["",...Object.keys(typen)].map(t=>{
    const name=typen[t]||"Alle";
    const n=anzahlen[t]||0;
    return taste("filter-"+(t||"alle"),icon(t||"alle")+'<span>'+name+'</span><b>'+n+'</b>',
      name+" · "+anzahl(n),"kategorie",'aria-pressed="'+(typ===t)+'"'+(n?"":" disabled"));
  });
  return '<div class="filterleiste" role="group" aria-label="Aktionen filtern">'+filter.join("")+'</div>';
}
function einzeln(liste,anzahlen) {
  const {index,typ}=zustand;
  const z=liste[index];
  const beschriftung=(typen[typ]||"Alle Aktionen")+" · "+namen[z.id];
  return '<div class="wahl">'+liste.map((t,i)=>taste("spieler-"+i,person(t,!i),namen[t.id]+" · Runde "+t.runde,
      "person",'aria-pressed="'+(i===index)+'"')).join("")+'</div>'+
    filterleiste(anzahlen,typ)+
    '<ol class="einzeln" aria-label="'+beschriftung+'">'+z.aktionen.map((a,i)=>typ && a.typ!==typ ? "" :
      '<li class="schritt" value="'+(i+1)+'"><span class="nummer">'+(i+1)+'</span>'+
      '<div class="sinn">'+icon(a.typ)+'<small>'+typen[a.typ]+'</small></div><div class="schema">'+symbole(a,true)+'</div>'+
      '<div class="satz">'+a.detail+'</div></li>').join("")+'</ol>';
}
function render(liste,anzahlen) {
  const ich=liste[0],runde=ich.runde+1;
  const {ansicht,index}=zustand;
  feld.style.setProperty("--mass",opt.groesse+"px");
  if (ansicht==="zu" || ansicht==="uebergabe") {
    const uebergabe=ansicht==="uebergabe";
    feld.innerHTML='<div class="blatt pause">'+schild(ich.id)+'<h2>'+(uebergabe?"Gerät an "+opt.sicht+" übergeben":opt.sicht+" ist am Zug")+
      '</h2><p>Runde '+runde+'</p>'+taste("zeigen",icon("zeit")+(uebergabe?"Rückblick öffnen":"Noch einmal ansehen"),"Rückblick öffnen","haupt")+'</div>';
    return;
  }
  const detail=ansicht==="detail";
  const summe=liste.reduce((sum,z)=>sum+z.aktionen.length,0);
  const zug=liste[index];
  const treffer=zustand.typ ? anzahlen[zustand.typ]+" von " : "";
  const untertitel=detail?namen[zug.id]+' · Runde '+zug.runde+' · '+treffer+anzahl(zug.aktionen.length):
    'Seit deinem letzten Zug · '+liste.length+' Züge · '+anzahl(summe);
  feld.innerHTML='<div class="blatt"><header><div><h2>'+(detail?"Einzelzüge":"Rundenrückblick")+'</h2><div class="zeit">'+icon("zeit")+
    '<span>'+untertitel+'</span></div></div>'+
    '<div class="jetzt">'+schild(ich.id)+'<div>'+opt.sicht+'<small>Am Zug · Runde '+runde+'</small></div></div></header>'+
    (detail?einzeln(liste,anzahlen):vergleich(liste))+
    '<footer>'+(detail?taste("vergleich",icon("links")+"Vergleich","Zurück zum Vergleich","link"):
      '<div class="tipp">'+icon("info")+'<span>Spieler oder Aktion antippen</span></div>')+
    taste("start","Zum Zug"+icon("weiter"),"Zum Zug","haupt")+'</footer></div>';
  if (!detail) einpassen();
}
function laden(daten={}) {
  const liste=fenster();
  const index=Number.isInteger(daten.index)&&liste[daten.index]?daten.index:0;
  const alle=liste[index].aktionen;
  const anzahlen={"":alle.length};
  for (const a of alle) anzahlen[a.typ]=(anzahlen[a.typ]||0)+1;
  const typ=typeof daten.typ==="string" && Object.hasOwn(anzahlen,daten.typ)?daten.typ:"";
  const ansicht=["detail","zu","uebergabe"].includes(daten.ansicht)?daten.ansicht:"vergleich";
  zustand={ansicht,index,typ};
  render(liste,anzahlen);
}
feld.addEventListener("click",event=>{
  const button=event.target.closest("[data-do]");
  if (!button) return;
  const [cmd,i,t]=button.dataset.do.split("-");
  let fokus;
  switch(cmd) {
    case "detail":
      laden({ansicht:"detail",index:Number(i),typ:t});
      fokus=t?"filter-"+t:"spieler-"+i;
      break;
    case "spieler":
      laden({...zustand,index:Number(i)});
      fokus=button.dataset.do;
      break;
    case "filter":
      laden({...zustand,typ:i==="alle"?"":i});
      fokus=button.dataset.do;
      break;
    case "vergleich":
      fokus="detail-"+zustand.index+(zustand.typ?"-"+zustand.typ:"");
      laden();
      break;
    case "start": laden({ansicht:"zu"});fokus="zeigen";break;
    case "zeigen": laden();fokus="detail-0";break;
  }
  feld.querySelector('[data-do="'+fokus+'"]')?.focus({preventScroll:true});
  if (globalThis.openai?.setWidgetState) {
    window.openai.setWidgetState({modelContent:null,privateContent:zustand}).catch(()=>{});
  }
});
feld.addEventListener("keydown",event=>{
  const liste=feld.querySelector(".einzeln");
  if (liste && ["ArrowUp","ArrowDown","Home","End","PageUp","PageDown"].includes(event.key)) {
    event.preventDefault();
    const schritt=liste.firstElementChild.offsetHeight;
    const seite=liste.clientHeight-schritt;
    const delta={ArrowDown:schritt,ArrowUp:-schritt,PageUp:-seite,PageDown:seite,Home:-liste.scrollHeight,End:liste.scrollHeight};
    liste.scrollTop+=delta[event.key];
  }
  if(event.key==="Escape") feld.querySelector('[data-do="vergleich"]')?.click();
});
feld.addEventListener("demo",event=>{
  Object.assign(opt,event.detail);
  laden({ansicht:opt.art==="Ein Gerät"?"uebergabe":"vergleich"});
});
const wiederherstellen = state=>laden(state?.privateContent||{ansicht:"detail"});
wiederherstellen(globalThis.openai?.widgetState);
window.addEventListener("openai:set_globals",event=>{
  if(event.detail?.globals && "widgetState" in event.detail.globals) {
    const state=event.detail.globals.widgetState;
    if(JSON.stringify(state?.privateContent)!==JSON.stringify(zustand)) wiederherstellen(state);
  }
});
let breite;
new ResizeObserver(([eintrag])=>{
  if(breite!==eintrag.contentRect.width) {breite=eintrag.contentRect.width;einpassen()}
}).observe(feld);
if (globalThis.Tweak) {
  const regler=new Tweak({container:feld,onChange:()=>laden(zustand)});
  regler.addSelect(opt,"umfang",{options:["Viel los","Ruhig"],label:"Beispielrunde"});
  regler.addSelect(opt,"sicht",{options:["Carlos","Alexander"],label:"Spieleransicht"});
  regler.addSlider(opt,"groesse",{min:34,max:48,step:2,unit:"px",label:"Symbolgröße"});
}
