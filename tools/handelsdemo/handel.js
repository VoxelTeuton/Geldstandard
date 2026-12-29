// Drei voneinander unabhängige Demopartien. Gold in kg, Geld in Hundertsteln.
const spiel = root.querySelector('.spiel');
const dialog = root.querySelector('dialog');
const meldung = root.querySelector('.meldung');
const kapitelrunde = 26;
const kapitel = {
  rohstoff:{nr:1,titel:'Rohstoffstandard',innen:['tausch'],aussen:['steg']},
  gold:{nr:2,titel:'Goldstandard',innen:['kauf','verkauf'],aussen:['import','export'],
    waehrung:'Goldmark',einheit:'GM',symbol:'goldmark'},
  fiat:{nr:3,titel:'Fiatstandard',innen:['kauf','verkauf'],aussen:['import','export'],
    waehrung:'Mark',einheit:'Mark',symbol:'mark'}
};
const grundwaren = ['ziegel','bretter','stamm','lehm','eisen','kohle','weizen','mehl',
  'nahrung','fisch','fleisch','wolle','gold'];
const waren = {
  ziegel:['Ziegel',18,125], bretter:['Bretter',7,250], stamm:['Baumstämme',12,135],
  lehm:['Lehm',9,70], eisen:['Eisen',5,310], kohle:['Kohle',4,180],
  weizen:['Getreide',16,100], mehl:['Mehl',6,175], nahrung:['Nahrung',8,260],
  fisch:['Fisch',3,210], fleisch:['Fleisch',2,275], wolle:['Wolle',7,160],
  stahl:['Stahl',3,450], rohoel:['Rohöl',0,300], diesel:['Diesel',4,470],
  schweroel:['Schweröl',0,320], gold:['Gold',9,100]
};
const kurse = [
  ['ziegel',2,'bretter',1],['stamm',2,'bretter',1],['lehm',3,'ziegel',2],
  ['weizen',2,'mehl',1],['eisen',1,'kohle',2],['kohle',3,'stahl',1],
  ['nahrung',1,'weizen',3],['fisch',3,'fleisch',2],['wolle',2,'eisen',1],
  ['bretter',1,'weizen',2],['eisen',2,'bretter',3],['ziegel',2,'kohle',1],
  ['rohoel',2,'diesel',1],['schweroel',1,'rohoel',1],['bretter',2,'gold',5]
];
const partner = {
  markt:['Offener Markt','Für alle sichtbar'], nord:['Nordmark','Bot · Antwort sofort'],
  see:['Seebund','Mitspieler · WLAN'], falken:['Falkenau','Am selben Gerät'],
  steg1:['Steg am Westufer','2 Handelsplätze'], steg2:['Steg am Kap','2 Handelsplätze'],
  hafen:['Stadthafen','1 Hafenpunkt'], gross:['Großhafen','2 Hafenpunkte']
};
const namen = {tausch:'Tausch',kauf:'Kauf',verkauf:'Verkauf',steg:'Stegtausch',import:'Import',export:'Export'};
const schritte = {tausch:'Tauschen',kauf:'Kaufen',verkauf:'Verkaufen',steg:'Steg',import:'Import',export:'Export'};
const seiten = {innen:'Inland',aussen:'Ausland',angebote:'Angebote',archiv:'Archiv'};
const pfade = {
  innen:'M3 10 5 4h14l2 6c0 3-4 4-6 1-1 3-5 3-6 0-2 3-6 2-6-1ZM5 13v7h14v-7M10 20v-5h4v5',
  aussen:'M4 13V8h16v5M9 8V4h6v4M2 14l10-4 10 4-3 5M2 14l3 5M12 10v8M2 20q3 3 6 0 4 3 8 0 3 3 6 0',
  angebote:'M3 5h18v14H3z M3 6l9 7 9-7',
  archiv:'M12 6Q8 3 2 4v15q5-1 10 2 4-3 10-2V4q-6-1-10 2v15',
  tausch:'M3 7h17l-4-4M21 17H4l4 4', kauf:'M2 3h3l3 13h11l3-9H6M9 20h.1M18 20h.1M9 19a1 1 0 1 0 .1 0M18 19a1 1 0 1 0 .1 0',
  verkauf:'M3 3h9l10 10-9 9L3 12zM9 7.5a1.5 1.5 0 1 0 .1 0',
  steg:'M3 5h18v5H3zM6 10v8M18 10v8M2 19q3 3 6 0 4 3 8 0 3 3 6 0',
  import:'M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5',export:'M12 15V3m-5 5 5-5 5 5M4 16v5h16v-5',
  drehen:'M3 8h18l-5-5M21 16H3l5 5',an:'M5 19 19 5M6 5h13v13',von:'M19 5 5 19M18 19H5V6',
  plus:'M5 12h14M12 5v14',minus:'M5 12h14',ab:'M6 9l6 6 6-6',weiter:'M9 6l6 6-6 6',
  pfeil:'M3 12h18m-7-7 7 7-7 7',ok:'m4 12 5 5L20 6',zu:'M5 5l14 14M5 19 19 5',
  daten:'M3 3v18h18M8 16v-4m5 4V5m5 11V9',neu:'M3 4v6h6M3 10a9 9 0 1 1 1 7',
  offen:'M6 10h12q2 0 2 2v7q0 2-2 2H6q-2 0-2-2v-7q0-2 2-2M8 10V7a4 4 0 0 1 7.9-1M12 15v2',
  fest:'M6 10h12q2 0 2 2v7q0 2-2 2H6q-2 0-2-2v-7q0-2 2-2M8 10V7a4 4 0 1 1 8 0v3M12 15v2',
  stift:'M4 16 17 3l4 4-13 13-5 1zM14 6l4 4M12 21h9'
};
function icon(id) {
  return `<svg class="zeichen" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="${pfade[id]}"/></svg>`;
}
const siegel = `<svg class="siegel" viewBox="0 0 52 52" aria-hidden="true" fill="none" stroke="currentColor">
  <circle cx="26" cy="26" r="25"/><circle cx="26" cy="26" r="22.5" stroke-width=".55"/>
  <g stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round">
    <path d="M26 13v25m-7 0h14M12 19q7-4 14-2 7-2 14 2M15 19l-5 10h10zM37 19l-5 10h10z"/>
    <path d="M10 29q5 7 10 0M32 29q5 7 10 0M23 37l3-5 3 5" fill="currentColor"/>
    <circle cx="26" cy="13" r="1.5" fill="currentColor"/>
  </g></svg>`;
const heraldik = {
  nord:['#2c5983','M9 29 18 13l4 7 4-5 9 14zM22 8l1 3 3 1-3 1-1 3-1-3-3-1 3-1z'],
  see:['#157770','M22 10v15m-2-12L11 25h9zm5 3 7 9h-7zM10 28h24l-5 5H15z'],
  falken:['#993f39','M11 13l9 5 2-5 5 1-3 3 9-4-2 7-6 4-1 3 3 6-5-2-5 2 3-6-1-3-6-4z']
};
function bild(w,klasse='') {
  const symbol=w==='geld'?standard().symbol:w;
  return `<img class="${klasse}" src="${bilder[symbol]}" alt="" draggable="false">`;
}
function wappen(p) {
  if (!heraldik[p]) return bild(p.startsWith('steg')?'steg':p,'wappen');
  const [farbe,zeichen]=heraldik[p];
  return `<svg class="wappen" viewBox="0 0 44 50" aria-hidden="true">
    <path fill="${farbe}" stroke="#c49b58" stroke-width="1.6" d="M3 6 22 2 41 6v14Q41 38 22 47 3 38 3 20Z"/>
    <path fill="#fffae6" opacity=".12" d="M22 3 4 7v13q0 17 18 26Z"/>
    <path fill="none" stroke="#ffe0a4" stroke-width=".85" d="M6 8 22 5 38 8v12q0 15-16 24Q6 35 6 20Z"/>
    <path fill="#fff2c9" stroke="#fff2c9" stroke-width="1.2" stroke-linejoin="round" d="${zeichen}"/></svg>`;
}
function taste(aktion,text,klasse='',label='',aktiv,gesperrt=false) {
  return `<button type="button" class="cursor-interaction ${klasse}" data-tun="${aktion}"${label?' aria-label="'+label+'"':''}${aktiv===undefined?'':' aria-pressed="'+aktiv+'"'}${gesperrt?' disabled':''}>${text}</button>`;
}
function neu(id) {
  const k=kapitel[id];
  const lager=Object.fromEntries(gueter(k.innen[0],id).map(w=>[w,waren[w][1]]));
  const start={kapitel:id,seite:'innen',innen:k.innen[0],aussen:k.aussen[0],partner:'markt',lager};
  if (!k.waehrung) return {
    ...start,steg:'steg1',
    tausch:{a:'ziegel',x:6,b:'bretter',y:4,fest:false},
    stegPaar:{a:'ziegel',b:'bretter',pakete:1},
    angebote:[
      {art:'tausch',a:'ziegel',x:4,b:'bretter',y:2,p:'see',runde:26},
      {art:'tausch',a:'weizen',x:6,b:'nahrung',y:2,p:'nord',runde:25}
    ],
    archiv:[
      {art:'tausch',a:'eisen',x:2,b:'bretter',y:3,p:'falken',runde:25},
      {art:'steg',a:'lehm',x:4,b:'ziegel',y:2,p:'steg1',runde:24}
    ]
  };
  lager.geld=6250;
  return {
    ...start,hafen:'hafen',
    kauf:{w:'bretter',n:3}, verkauf:{w:'ziegel',n:4},
    import:{w:'eisen',n:2},export:{w:'bretter',n:2},
    angebote:[
      {art:'kauf',a:'geld',x:500,b:'bretter',y:2,p:'see',runde:26},
      {art:'verkauf',a:'weizen',x:5,b:'geld',y:550,p:'nord',runde:25}
    ],
    archiv:[
      {art:'import',a:'geld',x:335,b:'weizen',y:3,p:'hafen',runde:24},
      {art:'verkauf',a:'wolle',x:2,b:'geld',y:320,p:'see',runde:23},
      {art:'kauf',a:'geld',x:875,b:'mehl',y:5,p:'nord',runde:23}
    ]
  };
}
let spiele=Object.fromEntries(Object.keys(kapitel).map(id=>[id,neu(id)]));
let s=spiele.rohstoff, filter={}, fenster=null, zeit;
const standard=()=>kapitel[s.kapitel];
const art=()=>s.seite==='aussen'?s.aussen:s.innen;
const name=w=>w==='geld'?standard().waehrung:waren[w][0];
const preis=w=>waren[w][2];
const geld=n=>(n/100).toFixed(2).replace('.',',');
const menge=(w,n)=>w==='geld'?geld(n)+' '+standard().einheit:n+(w==='gold'?' kg':'');
const wert=(w,n)=>menge(w,n)+(w==='geld'?'':' '+(n===1?({bretter:'Brett',stamm:'Baumstamm'}[w]||name(w)):name(w)));
const imAusland=t=>['steg','import','export'].includes(t);
const tausch=t=>t==='tausch'||t==='steg';
function gueter(t,id=s.kapitel) {
  const liste=kapitel[id].waehrung?Object.keys(waren):grundwaren;
  return kapitel[id].aussen.includes(t)?liste.filter(w=>w!=='gold'):liste;
}
function passtZumKapitel(o,id) {
  const k=kapitel[id];
  if (!o || ![...k.innen,...k.aussen].includes(o.art)) return false;
  const erlaubt=gueter(o.art,id);
  if (!k.waehrung) return o.a!==o.b && erlaubt.includes(o.a) && erlaubt.includes(o.b);
  return o.art==='kauf'||o.art==='import'
    ? o.a==='geld' && erlaubt.includes(o.b)
    : o.b==='geld' && erlaubt.includes(o.a);
}
function kurs(a,b) {
  for (const [von,x,nach,y] of kurse) {
    if (von===a && nach===b) return [x,y];
    if (von===b && nach===a) return [y,x];
  }
}
function gekuerzt(x,y) {
  if (!(x>0 && y>0)) return [0,0];
  let a=x,b=y;
  while (b) [a,b]=[b,a%b];
  return [x/a,y/a];
}
const verhaeltnis=(x,y)=>x&&y?gekuerzt(x,y).join(' : '):'–';
const platz=o=>o.a+'-'+o.b;
const heute=()=>s.archiv.filter(o=>o.runde===kapitelrunde);
const paare=()=>new Set(heute().filter(o=>o.art==='steg').map(platz));

// Derselbe kumulierte Hafentarif wie in AussenhandelsAuswertung, mit drei Hafenpunkten.
function hafenpreis(t,w,n) {
  const vorher=heute().filter(o=>o.art===t && (o.a===w||o.b===w))
    .reduce((sum,o)=>sum+(t==='import'?o.y:o.x),0);
  function summe(i) {
    const basis=preis(w)*i, zusatz=Math.ceil(basis*30*(2*i+8)/(300*(i+9)));
    return basis+(t==='import'?zusatz:-zusatz);
  }
  return summe(vorher+n)-summe(vorher);
}
function auftrag() {
  const t=art();
  const o={art:t,runde:kapitelrunde,p:imAusland(t)?(t==='steg'?s.steg:s.hafen):s.partner};
  if (t==='tausch') return {...o,...s.tausch};
  if (t==='steg') {
    const {a,b,pakete}=s.stegPaar;
    const k=kurs(a,b);
    return {...o,a,b,x:k?(k[0]+1)*pakete:0,y:k?k[1]*pakete:0};
  }
  const {w,n,basis}=s[t];
  const summe=imAusland(t)?hafenpreis(t,w,n):basis?Math.round(basis.cent*n/basis.n):preis(w)*n;
  return t==='kauf'||t==='import'?{...o,a:'geld',x:summe,b:w,y:n}:{...o,a:w,x:n,b:'geld',y:summe};
}
function pruefen(o) {
  if (!passtZumKapitel(o,s.kapitel)) return 'Dieses Geschäft ist in diesem Kapitel nicht möglich.';
  if (o.art==='steg') {
    if (!kurs(o.a,o.b)) return 'Kein Stegkurs für dieses Paar. Wähle ein Paar aus den Marktdaten.';
    if (!paare().has(platz(o)) && paare().size>=4) return 'Alle Plätze belegt. Ergänze eine bestehende Tauschrichtung.';
  }
  if (!o.x || !o.y) return 'Bitte eine positive Menge und einen gültigen Preis eingeben.';
  if (s.lager[o.a]<o.x) {
    if (o.a==='geld') return 'Guthaben zu niedrig. Verfügbar sind '+menge('geld',s.lager.geld)+'.';
    const fehlt=o.x-s.lager[o.a];
    return (fehlt===1?'Dir fehlt ':'Dir fehlen ')+wert(o.a,fehlt)+'. Verfügbar sind '+menge(o.a,s.lager[o.a])+'.';
  }
  return '';
}
function bot(o) {
  if (tausch(o.art)) {
    const [x,y]=kurs(o.a,o.b)||[1,1];
    return {...o,x:Math.max(o.x,Math.ceil(o.y*x/y))};
  }
  if (o.a==='geld') return {...o,x:Math.max(o.x,preis(o.b)*o.y)};
  return {...o,y:Math.min(o.y,preis(o.a)*o.x)};
}
function leistung(o,mitBild=true) {
  const teil=(w,n)=>`<span>${mitBild?bild(w):''}${wert(w,n)}</span>`;
  return `<div class="leistung" aria-label="Ich gebe ${wert(o.a,o.x)} und erhalte ${wert(o.b,o.y)}">${teil(o.a,o.x)}${icon('pfeil')}${teil(o.b,o.y)}</div>`;
}
function reiter(liste,aktiv,vorgang,mitBild=false) {
  return `<div class="reiter">${Object.entries(liste).map(([id,titel])=>
    taste(vorgang+' '+id,(mitBild?icon(id):'')+titel,'','',id===aktiv)).join('')}</div>`;
}
function kopf() {
  const eingang=s.angebote.filter(o=>!o.eigen).length;
  const auswahl=Object.entries(kapitel).map(([id,k])=>
    `<option value="${id}"${id===s.kapitel?' selected':''}>${k.nr} · ${k.titel}</option>`).join('');
  return `<header class="kopf">
    <div class="marke zeile">${siegel}<div><h1>Handel</h1><div class="runde">Demo · Runde ${kapitelrunde}</div></div></div>
    <nav aria-label="Handelsseiten">${Object.entries(seiten).map(([id,n])=>taste('seite '+id,icon(id)+n+
      (id==='angebote'&&eingang?'<span class="zahl">'+eingang+'</span>':''),'','',s.seite===id)).join('')}</nav>
    <div class="kapitelwahl">
      <label class="kapitel">
        <span aria-hidden="true"><span class="runde">Kapitel ${standard().nr}</span><br>${standard().titel}</span>${icon('ab')}
        <select class="cursor-interaction" aria-label="Kapitel wechseln" data-kapitel>${auswahl}</select>
      </label>
      ${taste('neu',icon('neu'),'neu','Aktuelles Demokapitel zurücksetzen')}
    </div>
  </header>`;
}
function option(p,auswahl,kompakt=false) {
  const [titel,beschreibung]=partner[p];
  const aus=auswahl===p;
  return taste(kompakt?'partner':'wahl '+p, wappen(p)+
    `<span>${kompakt?'<span class="klein">'+(imAusland(art())?'Standort':'Handelspartner')+'</span><br>':''}${titel}${kompakt?'':'<span class="klein sub">'+beschreibung+'</span>'}</span>`+
    (kompakt?icon('weiter'):`<span class="auswahl">${aus?icon('ok'):''}</span>`),'option','',kompakt?undefined:aus);
}
function partnerliste(o) {
  const ids=o.art==='steg'?['steg1','steg2']:imAusland(o.art)?['hafen','gross']:['markt','nord','see','falken'];
  return `<div class="partnerliste">${ids.map(p=>option(p,o.p)).join('')}</div>`;
}
function standortinfo(o) {
  if (!imAusland(o.art)) return '';
  const gebraucht=paare().size;
  return `<div class="info">${o.art==='steg'?`<b>${4-gebraucht} von 4 Plätzen frei</b><div class="sub">${paare().has(platz(o))?'Diese Richtung belegt schon einen Platz.':'Jede neue Tauschrichtung belegt einen Platz.'}</div>`:
    '<b>3 Hafenpunkte</b><div class="sub">Beide Häfen zählen für den Tarif. Mit jeder weiteren Einheit steigt der Preisabstand zum Markt.</div>'}</div>`;
}
function schritt(id,n,label) {
  const [min,max]=grenzen(n);
  return `<div class="schritt">${taste('schritt '+id+' -1',icon('minus'),'',label+' verringern',undefined,min)}
    <input type="text" inputmode="numeric" maxlength="3" data-feld="${id}" aria-label="${label}" value="${n}">
    ${taste('schritt '+id+' 1',icon('plus'),'',label+' erhöhen',undefined,max)}</div>`;
}
function grenzen(n) {
  if (fenster||art()!=='tausch'||!s.tausch.fest) return [n<=1,n>=999];
  const {x,y}=s.tausch;
  const [a,b]=gekuerzt(x,y);
  return [x===a,x+a>999||y+b>999];
}
function geldfeld(n) {
  return `<div class="geldfeld"><input type="text" inputmode="decimal" maxlength="10" data-feld="preis" aria-label="Gesamtpreis in ${standard().waehrung}" value="${geld(n)}"></div>`;
}
function bestand(w,n) {
  const jetzt=s.lager[w];
  return `<span class="bestand ${jetzt+n<0?'negativ':''}"><span>${w==='geld'?'Guthaben':'Bestand'}</span> ${w==='geld'?geld(jetzt):jetzt} ${icon('pfeil')} <strong>${menge(w,jetzt+n)}</strong></span>`;
}
function seite(o,gibt) {
  const w=gibt?o.a:o.b, n=gibt?o.x:o.y, geldseite=w==='geld';
  const titel=gibt?'Ich gebe':'Ich erhalte', aenderbar=!geldseite;
  const inhalt=bild(w)+`<span class="warentitel">${name(w)}${aenderbar?icon('ab'):''}</span>`;
  const fix=imAusland(o.art)&&(geldseite||o.art==='steg');
  return `<section class="seite ${gibt?'':'erhalt'}">
    <div class="richtung">${icon(gibt?'an':'von')}${titel}</div>
    ${aenderbar?taste('waren '+(gibt?'a':'b'),inhalt,'ware',titel+' · '+name(w)+' ändern'):'<div class="ware">'+inhalt+'</div>'}
    ${fix?'<div class="geldfeld fest">'+(geldseite?geld(n):n||'–')+'</div>':geldseite?geldfeld(n):schritt(o.art==='tausch'?(gibt?'x':'y'):'n',n,name(w))}
    ${bestand(w,gibt?-n:n)}
  </section>`;
}
function daten(titel,ziffer,klasse='') {
  return `<div class="daten ${klasse}"><span class="klein">${titel}</span><b>${ziffer}</b></div>`;
}
function vergleich(o) {
  const k=kurs(o.a,o.b);
  if (o.art==='tausch') return `<div class="vergleich">
    <div class="wert">${daten(o.fest?'Fixiert':'Dein Verhältnis',verhaeltnis(o.x,o.y),'kurs')}
    ${taste('fest',icon(o.fest?'fest':'offen'),'verknuepfen',o.fest?'Verhältnis freigeben':'Verhältnis fixieren',o.fest)}</div>
    <div class="trennung"></div>${daten('Letzter Kurs',k?k.join(' : '):'–','kurs')}
    ${!k?taste('daten','Kurse','umrandet'):o.x*k[1]===o.y*k[0]?'<span class="gleich">'+icon('ok')+'Gleich</span>':taste('kurs','Übernehmen','umrandet','Letzten Kurs übernehmen')}
  </div>`;
  if (o.art==='steg') return `<div class="vergleich pakete">
    ${daten('Tauschpakete',k?(k[0]+1)+' : '+k[1]:'–')}${schritt('pakete',s.stegPaar.pakete,'Pakete')}
    ${k?daten('Kurs '+k.join(' : '),'+'+wert(o.a,1)):taste('daten','Kurse','umrandet')}</div>`;
  const kauf=o.a==='geld', w=kauf?o.b:o.a, n=kauf?o.y:o.x, total=kauf?o.x:o.y;
  const delta=total-n*preis(w);
  return `<div class="vergleich">${daten('Markt je Einheit',menge('geld',preis(w)))}
    <div class="trennung"></div>${daten('Gesamtpreis',menge('geld',total))}
    ${imAusland(o.art)?daten(kauf?'Aufschlag':'Abschlag',menge('geld',Math.abs(delta))):
      taste('marktpreis','Marktpreis','umrandet','Gesamtpreis auf Marktpreis setzen',undefined,!s[o.art].basis)}</div>`;
}
function fuss(o) {
  const aus=imAusland(o.art), fehler=pruefen(o);
  const titel=aus?(o.art==='steg'?'Tausch':namen[o.art])+' prüfen':'Angebot prüfen';
  const ziel=aus?partner[o.p][0]:o.p==='markt'?'Offener Markt':'Angebot an '+partner[o.p][0];
  return `<footer class="fuss"><div aria-live="polite">
    ${fehler?'<div class="fehler" role="alert">'+fehler+'</div>':'<div class="ziel">'+ziel+'</div>'+leistung(o,false)}</div>
    ${taste('pruefen',titel+icon('pfeil'),'haupt','',undefined,!!fehler)}</footer>`;
}
function handel() {
  const o=auftrag(), aus=imAusland(o.art);
  const typen=Object.fromEntries(standard()[s.seite].map(id=>[id,schritte[id]]));
  const auswahl=tausch(o.art)?`<h2 class="tauschkopf">${aus?'Tausch am Steg':'Rohstofftausch'}</h2>`:
    reiter(typen,o.art,'art',true);
  const richtung=tausch(o.art)?'Tauschrichtung umkehren':aus?'Import und Export wechseln':'Kauf und Verkauf wechseln';
  const bilanz=taste('daten',icon('daten')+'Marktdaten'+icon('weiter'),'bilanz umrandet');
  return `<div class="arbeit">
    <div class="wahl">
      ${auswahl}
      <div class="paar${standard().waehrung?' geldhandel':''}">${seite(o,true)}${seite(o,false)}
        ${taste('drehen',icon('drehen'),'wechsel',richtung)}</div>
      ${vergleich(o)}
    </div>
    <aside class="partner ${aus?'meer':''}"><h2>${aus?'Standort':'Handelspartner'}</h2>
      ${partnerliste(o)}${standortinfo(o)}${bilanz}
    </aside>
    <div class="mobil">${option(o.p,o.p,true)}${bilanz}</div>
  </div>${fuss(o)}`;
}

function filterfeld(id,alle,werte) {
  return `<select data-filter="${id}" aria-label="${alle}"><option value="">${alle}</option>${Object.entries(werte)
    .map(([k,v])=>`<option value="${k}"${filter[id]===k?' selected':''}>${v}</option>`).join('')}</select>`;
}
function liste() {
  const archiv=s.seite==='archiv';
  const eintraege=s[s.seite];
  const runden=[...new Set(eintraege.map(o=>o.runde))];
  const auswahl=archiv?`<div class="filter">
    ${filterfeld('typ','Alle Geschäftsarten',Object.fromEntries([...standard().innen,...standard().aussen].map(t=>[t,namen[t]])))}
    ${filterfeld('ware','Alle Waren',Object.fromEntries(gueter(s.innen).map(w=>[w,name(w)])))}
    ${filterfeld('runde','Alle Runden',Object.fromEntries(runden.map(r=>[r,'Runde '+r])))}</div>`:'';
  function gruppe(eigen) {
    const zeilen=eintraege.map((o,i)=>{
      if (!archiv && !!o.eigen!==eigen) return '';
      if (archiv && (filter.typ && filter.typ!==o.art || filter.ware && ![o.a,o.b].includes(filter.ware)
          || filter.runde && +filter.runde!==o.runde)) return '';
      const titel=(archiv?'':eigen?'An ':'Von ')+partner[o.p][0];
      const detail=(o.gegen&&!archiv?'Gegenangebot':namen[o.art])+' · '+(archiv?'Runde '+o.runde:'Bis Runde '+(o.runde+1));
      return taste('eintrag '+i,`<span class="zeile">${wappen(o.p)}<span>${titel}<span class="klein sub">${detail}</span></span></span>${leistung(o)}${icon('weiter')}`,'eintrag');
    }).join('');
    if (!zeilen) return '';
    return (archiv?'':'<h3>'+(eigen?'Von mir':'Für mich')+'</h3>')+'<div class="buchungen">'+zeilen+'</div>';
  }
  const inhalt=gruppe(false)+(archiv?'':gruppe(true));
  return `<div class="liste">
    <div class="zeile raum"><h2>${archiv?'Handelsarchiv':'Offene Angebote'}</h2>
      ${archiv?'':taste('seite innen',icon('plus')+'Neues Angebot','umrandet')}</div>
    ${auswahl}<div class="klein">Ich gebe → Ich erhalte</div>
    ${inhalt||'<p class="leer">'+(archiv?'Keine passenden Abschlüsse.':'Keine offenen Angebote.')+'</p>'}
  </div>`;
}
function auswahl(seite) {
  const o=auftrag();
  return `<div class="zeile raum"><b>Ware wählen</b><span class="klein">Verfügbarer Bestand</span></div>
    <div class="gitter">${gueter(o.art).map(w=>{
      const gewaehlt=o[seite]===w, drehen=o[seite==='a'?'b':'a']===w;
      return taste('gut '+w,(gewaehlt?'<span class="gewaehlt">'+icon('ok')+'</span>':'')+bild(w)+name(w)+
        `<span class="klein">${drehen?'Umkehren':menge(w,s.lager[w])}</span>`,'gut',name(w)+' · '+menge(w,s.lager[w])+' verfügbar'+(drehen?' · Richtung umkehren':''),gewaehlt);
    }).join('')}</div>`;
}
function marktdaten(tab) {
  const moeglich=gueter(art());
  const tabs=standard().waehrung?{preise:'Preise',anzahl:'Anzahlbilanz'}:{kurse:'Tauschkurse',anzahl:'Anzahlbilanz'};
  if (!Object.hasOwn(tabs,tab)) tab=Object.keys(tabs)[0];
  const nav=reiter(tabs,tab,'daten');
  if (tab==='kurse') {
    const liste=kurse.map(([a,x,b,y],i)=>{
      if (!moeglich.includes(a)||!moeglich.includes(b)) return '';
      return taste('paar '+i,leistung({a,x,b,y})+icon('weiter'),'eintrag');
    }).join('');
    return nav+`<div class="klein">${s.seite==='aussen'?'Paar für den Steg wählen. Je Paket kommt eine Einheit der Abgabe hinzu.':'Warenpaar und Kurs für den Tausch übernehmen.'}</div>
      <div class="buchungen kurse">${liste}</div>`;
  }
  const anzahl=tab==='anzahl';
  const hinweis=standard().waehrung?'Runde '+kapitelrunde+' · '+standard().waehrung:'Gehandelte Mengen seit Kapitelbeginn';
  return nav+`<div class="verkehr"><b>Ware</b><span>${anzahl?'Bestand':'Marktpreis'}</span><span>${anzahl?'Gehandelt':'Ø Runde'}</span>
    ${moeglich.map((w,i)=>{
      let n=(i*5+3)%14, cent=n*(preis(w)+5*(i%3-1));
      for (const o of standard().waehrung?heute():s.archiv) {
        if (tausch(o.art)) {
          if (o.a===w) n+=o.x;
          if (o.b===w) n+=o.y;
        }
        if (o.art==='kauf' && o.b===w) { n+=o.y;cent+=o.x }
        if (o.art==='verkauf' && o.a===w) { n+=o.x;cent+=o.y }
      }
      return `<span class="zeile">${bild(w)}${name(w)}</span><span>${anzahl?menge(w,s.lager[w]):menge('geld',preis(w))}</span>
        <span>${anzahl?menge(w,n):n?menge('geld',Math.round(cent/n)):'–'}</span>`;
    }).join('')}</div><div class="klein">${hinweis}</div>`;
}
function beleg(o,archiv=false) {
  const zeile=(w,n,t)=>`<div class="zeile raum"><span class="zeile">${bild(w,'wappen')}<span><span class="klein">${t}</span><br><b>${wert(w,Math.abs(n))}</b></span></span>
    ${archiv?'':bestand(w,n)}</div>`;
  return `<div class="beleg">
    <div class="zeile raum"><b>${partner[o.p][0]}</b><span class="klein">${namen[o.art]} · Runde ${o.runde}</span></div>
    ${zeile(o.a,-o.x,'Ich gebe')}${zeile(o.b,o.y,'Ich erhalte')}
    ${tausch(o.art)?'<div class="zeile raum"><span class="klein">Tauschverhältnis</span><strong>'+verhaeltnis(o.x,o.y)+'</strong></div>':''}
    ${archiv?'<div class="info">'+(imAusland(o.art)?'Gebucht am Standort':'Beide Seiten haben unterschrieben.')+'</div>':''}
  </div>`;
}
function gegenentwurf(o) {
  return `<div class="zeilen">${['x','y'].map(id=>{
    const w=id==='x'?o.a:o.b;
    return `<div class="posten"><div><span class="klein">${id==='x'?'Ich gebe':'Ich erhalte'}</span><br><b>${name(w)}</b></div>
      ${w==='geld'?geldfeld(o[id]):schritt(id,o[id],name(w))}</div>`;
  }).join('')}</div>`;
}
function pruefblatt(f) {
  const o=f.o, aus=imAusland(o.art), p=partner[o.p][0], fehler=pruefen(o);
  const annehmen=f.typ==='eingang', gemeinsam=f.typ==='zweiter', korrigieren=f.typ==='gegen';
  let titel='Angebot prüfen', hinweis='', aktion='senden', knopf='Angebot senden', daneben='';
  if (annehmen) {
    titel='Angebot von '+p;
    hinweis=p+' hat unterschrieben. Mit deiner Unterschrift wird der Handel gebucht.';
    aktion='buchen';knopf='Unterschreiben';
    daneben=taste('ablehnen','Ablehnen','weg')+taste('gegen','Gegenangebot','umrandet');
  } else if (aus) {
    titel=namen[o.art]+' prüfen';aktion='buchen';
    knopf=o.art==='steg'?'Am Steg tauschen':o.art==='import'?'Importieren':'Exportieren';
    hinweis='Die Buchung ändert den Bestand in dieser Demo sofort.';
  } else if (o.p==='markt') {
    knopf='Veröffentlichen';
    hinweis='Alle Reiche sehen das Angebot. Der Bestand ändert sich erst bei Annahme.';
  } else if (gemeinsam) {
    titel='Freigabe durch '+p;
    hinweis='Deine Unterschrift liegt vor. '+p+' bestätigt den Vertrag am selben Gerät. Die Mengen stehen weiterhin aus deiner Sicht.';
    aktion='buchen';knopf='Als '+p+' unterschreiben';
    daneben=taste('ablehnen','Ablehnen','weg')+taste('gegen','Gegenangebot','umrandet');
  } else if (korrigieren) {
    titel='Gegenangebot';
    aktion='gegnen';knopf='Gegenangebot prüfen';
    hinweis='Bisher angeboten';
  } else if (o.p==='nord') {
    titel=f.original?'Gegenangebot von '+p:'Direkter Handel';
    hinweis=f.original?'Dein Vorschlag':'Nordmark stimmt zu. Mit deiner Unterschrift wird der Handel gebucht.';
    aktion='buchen';knopf='Unterschreiben & abschließen';
    daneben=taste('gegen','Gegenangebot','umrandet');
  } else if (o.p==='falken') {
    titel='Direkter Handel';
    aktion='weiter';knopf='Unterschreiben & weiter';
    hinweis='Zuerst unterschreibst du, dann bestätigt '+p+' am selben Gerät.';
  } else {
    titel=o.gegen?'Gegenangebot prüfen':'Angebot an '+p;
    knopf='Unterschreiben & senden';
    hinweis='Die Demo legt das Angebot unter „Von mir“ ab. Es wird keine Nachricht verschickt.';
  }
  const alt=f.original||korrigieren&&f.vorher;
  return [titel,`${alt?'<div class="info">'+hinweis+leistung(alt)+'</div>':''}
    ${korrigieren?gegenentwurf(o):beleg(o)}
    ${alt?'':'<div>'+hinweis+'</div>'}
    ${fehler?'<div class="fehler" role="alert">'+fehler+'</div>':''}
    <div class="aktionen">${daneben}${taste(aktion,icon(aus||o.p==='markt'?'ok':'stift')+knopf,'haupt','',undefined,!!fehler)}</div>`];
}
function dialoginhalt(f) {
  switch(f.typ) {
    case 'neu': return ['Kapitel zurücksetzen?',`<p>Bestände, Angebote und Belege im ${standard().titel} kehren zum Start der Demo zurück. Die anderen Kapitel bleiben erhalten.</p><div class="aktionen">${taste('zu','Abbrechen','umrandet')}${taste('reset','Zurücksetzen','haupt')}</div>`];
    case 'waren': return [f.feld==='a'?'Ich gebe':'Ich erhalte',auswahl(f.feld)];
    case 'partner': return [imAusland(art())?'Standort':'Handelspartner',partnerliste(auftrag())+standortinfo(auftrag())];
    case 'daten': return ['Marktdaten',marktdaten(f.tab)];
    case 'archiv': return ['Handelsbeleg',beleg(f.o,true)+taste('zu','Zurück zum Archiv','umrandet')];
    case 'eigen': return ['Mein Angebot',beleg(f.o)+'<p>Noch offen. Die Waren bleiben bis zum Abschluss im Bestand.</p>'+taste('zurueckziehen','Angebot zurückziehen','umrandet')];
    case 'erfolg': return ['Handel abgeschlossen',beleg(f.o,true)+`<div class="aktionen">${taste('seite archiv','Zum Archiv','umrandet')}${taste('zu','Weiterhandeln','haupt')}</div>`];
    default:return pruefblatt(f);
  }
}
function zeigeDialog() {
  const [titel,inhalt]=dialoginhalt(fenster);
  dialog.classList.toggle('breit',fenster.typ==='waren');
  dialog.innerHTML=`<div class="zeile raum dialogkopf"><h2 id="gs-dialogtitel">${titel}</h2>${taste('zu',icon('zu'),'schliessen','Schließen')}</div>
    <div class="inhalt">${inhalt}</div>`;
}
function auf(typ,werte={}) {
  fenster={typ,...werte};
  zeigeDialog();
  if (!dialog.open) dialog.showModal();
  else dialog.querySelector('button').focus({preventScroll:true});
  dialog.scrollTop=0;
}
function zu() {
  if (dialog.open) dialog.close();
  fenster=null;
}
function hinweis(text) {
  clearTimeout(zeit);
  meldung.textContent=text;
  meldung.hidden=false;
  zeit=setTimeout(()=>meldung.hidden=true,2600);
}
function darstellung() {
  spiel.innerHTML=kopf()+(['innen','aussen'].includes(s.seite)?handel():liste());
}
function pruefung(o,index) {
  const angebot=o.p==='nord'?bot(o):o;
  const original=angebot.x!==o.x||angebot.y!==o.y?o:null;
  auf('pruefen',{o:angebot,index,original});
}
function abschliessen(sofort) {
  const {o,index}=fenster;
  if (pruefen(o)) return;
  if (index!==undefined) s.angebote.splice(index,1);
  if (sofort) {
    s.lager[o.a]-=o.x;s.lager[o.b]+=o.y;
    const beleg={...o,runde:kapitelrunde};
    s.archiv.unshift(beleg);
    filter={};
    auf('erfolg',{o:beleg});
  } else {
    s.angebote.unshift({...o,eigen:true,runde:kapitelrunde});
    s.seite='angebote';
    zu();
    hinweis(o.p==='markt'?'Angebot veröffentlicht.':'Angebot gesendet.');
  }
}

function richtung() {
  const t=art();
  if (tausch(t)) {
    const d=t==='steg'?s.stegPaar:s.tausch;
    [d.a,d.b]=[d.b,d.a];
    if (t==='tausch') [d.x,d.y]=[d.y,d.x];
  } else {
    const ziel={kauf:'verkauf',verkauf:'kauf',import:'export',export:'import'}[t];
    s[ziel]={...s[t]};s[s.seite]=ziel;
  }
}
function wareWaehlen(feld,w) {
  const t=art(),o=auftrag();
  if (!gueter(t).includes(w)||o[feld]==='geld') return;
  if (o[feld]===w) return;
  if (o[feld==='a'?'b':'a']===w) return richtung();
  if (t==='steg') { s.stegPaar[feld]=w;s.stegPaar.pakete=1 }
  else if (t==='tausch') { s.tausch[feld]=w;s.tausch.fest=false }
  else { s[t].w=w;delete s[t].basis }
}
function mitKurs(a,b,x,y) {
  if (!tausch(art())||!passtZumKapitel({art:art(),a,b},s.kapitel)) return;
  if (s.seite==='aussen') {
    s.aussen='steg';s.stegPaar={a,b,pakete:1};
  } else {
    s.innen='tausch';s.tausch={a,b,x,y,fest:false};
  }
}
function setzeZahl(id,n,delta=0) {
  const t=art(),d=fenster?fenster.o:t==='steg'?s.stegPaar:s[t];
  if (id==='preis') {
    if (fenster) d[d.a==='geld'?'x':'y']=n;
    else d.basis={cent:n,n:d.n};
  } else if (!fenster && t==='tausch' && d.fest) {
    const [x,y]=gekuerzt(d.x,d.y);
    const faktor=Math.min(Math.floor(999/Math.max(x,y)),Math.max(1,
      delta?d.x/x+delta:Math.round(n/(id==='x'?x:y))));
    d.x=x*faktor;d.y=y*faktor;
  } else {
    d[id]=Math.min(999,Math.max(1,delta?d[id]+delta:n));
  }
}
// Alte, gemischte Demostände nie als Kapitelpartie laden.
function gueltigePartie(u,id) {
  const k=kapitel[id];
  const gueltig=(k,d)=>typeof k==='string' && Object.hasOwn(d,k);
  const betrag=n=>Number.isSafeInteger(n)&&n>0;
  const eintrag=o=>passtZumKapitel(o,id)&&gueltig(o.p,partner)&&betrag(o.x)&&betrag(o.y)&&betrag(o.runde);
  if (!u||u.kapitel!==id||!gueltig(u.seite,seiten)||!k.innen.includes(u.innen)||!k.aussen.includes(u.aussen)||
      !['markt','nord','see','falken'].includes(u.partner)||!u.lager||
      !Object.keys(neu(id).lager).every(w=>Number.isSafeInteger(u.lager[w])&&u.lager[w]>=0)||
      !Array.isArray(u.angebote)||!u.angebote.every(o=>eintrag(o)&&k.innen.includes(o.art))||
      !Array.isArray(u.archiv)||!u.archiv.every(eintrag)) return false;
  if (!k.waehrung) return ['steg1','steg2'].includes(u.steg)&&
    passtZumKapitel({...u.tausch,art:'tausch'},id)&&betrag(u.tausch.x)&&betrag(u.tausch.y)&&
    passtZumKapitel({...u.stegPaar,art:'steg'},id)&&betrag(u.stegPaar.pakete);
  return ['hafen','gross'].includes(u.hafen)&&[...k.innen,...k.aussen].every(t=>
    u[t]&&gueter(t,id).includes(u[t].w)&&betrag(u[t].n)&&
    (!u[t].basis||betrag(u[t].basis.cent)&&betrag(u[t].basis.n)));
}
function laden(state) {
  const v=state?.privateContent;
  if (v?.version!==2||!Object.hasOwn(kapitel,v.aktiv)||!v.spiele||
      !Object.keys(kapitel).every(id=>gueltigePartie(v.spiele[id],id))) return;
  spiele=structuredClone(v.spiele);
  s=spiele[v.aktiv];filter={};zu();darstellung();
}
function merken() {
  if (!window.openai?.setWidgetState) return;
  const o=auftrag();
  const modelContent={Kapitel:standard().titel,Bereich:seiten[s.seite],Handel:namen[o.art],Abgabe:wert(o.a,o.x),Erhalt:wert(o.b,o.y),Partner:partner[o.p][0]};
  const privateContent={version:2,aktiv:s.kapitel,spiele};
  if (JSON.stringify(privateContent).length<14000) window.openai.setWidgetState({modelContent,privateContent}).catch(()=>{});
}
function tue(aktion,arg,delta) {
  const t=art(), f=fenster;
  switch (aktion) {
    case 'zu':zu();return;
    case 'neu':auf('neu');return;
    case 'reset':s=spiele[s.kapitel]=neu(s.kapitel);filter={};zu();break;
    case 'kapitel': {
      if (!Object.hasOwn(kapitel,arg)) return;
      const seite=s.seite;
      zu();filter={};meldung.hidden=true;
      s=spiele[arg];s.seite=seite;
      break;
    }
    case 'seite':zu();s.seite=arg;break;
    case 'art':
      if (!standard()[s.seite]?.includes(arg)) return;
      s[s.seite]=arg;break;
    case 'partner':auf('partner');return;
    case 'wahl':
      if (s.seite==='innen') s.partner=arg;
      else s[t==='steg'?'steg':'hafen']=arg;
      zu();break;
    case 'waren':auf('waren',{feld:arg});return;
    case 'gut':wareWaehlen(f.feld,arg);zu();break;
    case 'drehen':richtung();break;
    case 'schritt':
      setzeZahl(arg,0,+delta);
      if (f) { zeigeDialog();return }
      break;
    case 'fest':
      if (t!=='tausch') return;
      s.tausch.fest=!s.tausch.fest;
      hinweis(s.tausch.fest?'Verhältnis fixiert. Beide Mengen ändern sich zusammen.':'Beide Mengen lassen sich einzeln ändern.');
      break;
    case 'kurs': {
      if (t!=='tausch'||!kurs(s.tausch.a,s.tausch.b)) return;
      const d=s.tausch, [x,y]=kurs(d.a,d.b);
      const n=Math.max(1,Math.min(Math.round(d.x/x),Math.floor(999/Math.max(x,y))));
      d.x=n*x;d.y=n*y;
      break;
    }
    case 'daten':auf('daten',{tab:arg||(tausch(t)?'kurse':'preise')});return;
    case 'paar': {
      if (!tausch(t)||!kurse[+arg]) return;
      const [a,x,b,y]=kurse[+arg];
      mitKurs(a,b,x,y);zu();break;
    }
    case 'marktpreis':delete s[t].basis;break;
    case 'eintrag': {
      const o=s[s.seite][+arg];
      auf(s.seite==='archiv'?'archiv':o.eigen?'eigen':'eingang',{o,index:+arg});return;
    }
    case 'pruefen':pruefung(auftrag());return;
    case 'weiter':auf('zweiter',{o:f.o,index:f.index});return;
    case 'gegen':auf('gegen',{o:{...f.o,gegen:true},vorher:f.o,index:f.index});return;
    case 'gegnen':pruefung(f.o,f.index);return;
    case 'ablehnen':case 'zurueckziehen':
      if (f.index!==undefined) s.angebote.splice(f.index,1);
      zu();hinweis(aktion==='ablehnen'?'Angebot abgelehnt.':'Angebot zurückgezogen.');break;
    case 'senden':case 'buchen':abschliessen(aktion==='buchen');break;
    default:return;
  }
  darstellung();merken();
}
root.addEventListener('click',e=>{
  const taste=e.target.closest('button[data-tun]');
  if (!taste || taste.disabled) return;
  const id=taste.dataset.tun;
  meldung.hidden=true;
  tue(...id.split(' '));
  if (e.detail===0 && !taste.isConnected) {
    const bereich=dialog.open?dialog:spiel;
    const ziel=[...bereich.querySelectorAll('button')].find(k=>!k.disabled&&k.dataset.tun===id);
    (ziel||bereich.querySelector('button'))?.focus({preventScroll:true});
  }
});
root.addEventListener('change',e=>{
  if (e.target.matches('[data-kapitel]')) {
    tue('kapitel',e.target.value);
    spiel.querySelector('[data-kapitel]').focus({preventScroll:true});
    return;
  }
  const feld=e.target.dataset.filter;
  if (feld) {
    filter[feld]=e.target.value;darstellung();
    spiel.querySelector('[data-filter="'+feld+'"]').focus({preventScroll:true});
  }
});
root.addEventListener('focusin',e=>{ if (e.target.matches('input')) e.target.select() });
root.addEventListener('keydown',e=>{
  if (e.key==='Enter'&& e.target.matches('input')) { e.preventDefault();e.target.blur() }
});
function eingabe(feld,ende) {
  const id=feld.dataset.feld;
  const preiseingabe=id==='preis';
  const text=feld.value.trim();
  const n=preiseingabe?Math.round(Number(text.replace(',','.'))*100):Number(text);
  const ok=(preiseingabe?/^[0-9]+([,.][0-9]{0,2})?$/:/^[0-9]{1,3}$/).test(text)&&n>=1;
  feld.setCustomValidity(ok?'':preiseingabe?'Gib einen positiven Preis mit bis zu zwei Nachkommastellen ein.':'Gib eine Menge von 1 bis 999 ein.');
  feld.setAttribute('aria-invalid',String(!ok));
  const bereich=fenster?dialog:spiel;
  if (ok && ende) {
    feld.value=preiseingabe?geld(n):!fenster&&art()==='tausch'?s.tausch[id]:n;
    return;
  }
  let fehler=bereich.querySelector('.eingabefehler');
  if (!ok) {
    if (!fehler) {
      fehler=document.createElement('div');fehler.className='eingabefehler fehler';
      fehler.setAttribute('role','alert');
      (fenster?dialog.querySelector('.aktionen'):spiel.querySelector('.fuss')).before(fehler);
    }
    fehler.textContent=feld.validationMessage;
    bereich.querySelector('.haupt').disabled=true;
    return;
  }
  setzeZahl(id,n);
  const ungueltig=bereich.querySelector('input[aria-invalid=true]');
  if (ungueltig) {
    fehler.textContent=ungueltig.validationMessage;
    return;
  }
  fehler?.remove();
  if (fenster) {
    const problem=pruefen(fenster.o);
    const box=dialog.querySelector('.inhalt');
    box.querySelector('.fehler')?.remove();
    if (problem) box.querySelector('.aktionen').insertAdjacentHTML('beforebegin','<div class="fehler" role="alert">'+problem+'</div>');
    box.querySelector('.haupt').disabled=!!problem;
  } else {
    const o=auftrag();
    spiel.querySelector('.fuss').outerHTML=fuss(o);
    const [links,rechts]=spiel.querySelectorAll('.seite');
    links.querySelector('.bestand').outerHTML=bestand(o.a,-o.x);
    rechts.querySelector('.bestand').outerHTML=bestand(o.b,o.y);
    if (id!=='pakete') spiel.querySelector('.vergleich').outerHTML=vergleich(o);
    if (o.art==='tausch') {
      spiel.querySelectorAll('[data-feld]').forEach(el=>{if (el!==feld) el.value=o[el.dataset.feld]});
    } else if (imAusland(o.art)) {
      if (links.querySelector('.fest')) links.querySelector('.fest').textContent=o.a==='geld'?geld(o.x):o.x||'–';
      if (rechts.querySelector('.fest')) rechts.querySelector('.fest').textContent=o.b==='geld'?geld(o.y):o.y||'–';
    } else if (!preiseingabe) spiel.querySelector('[data-feld="preis"]').value=geld(o.a==='geld'?o.x:o.y);
    merken();
  }
  bereich.querySelectorAll('.schritt').forEach(el=>{
    const v=+el.querySelector('input').value;
    const [min,max]=grenzen(v);
    el.firstElementChild.disabled=min;
    el.lastElementChild.disabled=max;
  });
}
root.addEventListener('input',e=>{ if (e.target.dataset.feld) eingabe(e.target,false) });
root.addEventListener('focusout',e=>{
  if (e.target.dataset.feld && e.target.isConnected && dialog.open===dialog.contains(e.target)) eingabe(e.target,true);
});
dialog.addEventListener('cancel',()=>{fenster=null});
dialog.addEventListener('click',e=>{
  if (e.target===dialog) {
    const box=dialog.getBoundingClientRect();
    if (e.clientX<box.left||e.clientX>box.right||e.clientY<box.top||e.clientY>box.bottom) zu();
  }
});
root.style.setProperty('--kueste','url("'+bilder.kueste+'")');
darstellung();
laden(window.openai?.widgetState);
window.addEventListener('openai:set_globals',e=>{
  const neu=e.detail?.globals?.widgetState;
  if (neu && (neu.privateContent?.aktiv!==s.kapitel ||
    JSON.stringify(neu.privateContent?.spiele)!==JSON.stringify(spiele))) laden(neu);
});
if (globalThis.Tweak) {
  const entwurf={groesse:100,abstand:18};
  const tweak=new Tweak({container:root,onChange:()=>{
    spiel.style.setProperty('--bild','clamp(74px,'+(entwurf.groesse*.126)+'cqw,160px)');
    spiel.style.setProperty('--abstand',entwurf.abstand+'px');
  }});
  tweak.addSlider(entwurf,'groesse',{label:'Warensymbole',min:80,max:125,step:5,unit:'%'});
  tweak.addSlider(entwurf,'abstand',{label:'Abstand',min:10,max:26,step:2,unit:'px'});
}
