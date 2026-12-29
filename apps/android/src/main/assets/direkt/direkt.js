// Ein WebMessagePort pro Gerät. Nur lokal zugewiesene Kanalnummern passieren die Brücke.
// Der Spielcode und die unverschlüsselten Spielnachrichten bleiben in Kotlin.
window.addEventListener("message", function starten(event) {
    if (event.ports.length !== 1) return;
    window.removeEventListener("message", starten);
    const port = event.ports[0];
    const [rolle, ziel, eigeneId] = event.data.split("|");
    const host = rolle === "host";
    const kanaele = new Map();
    const melden = (typ, id = "", text = "") => port.postMessage(typ + "|" + id + "|" + text);
    let nummer = 0;
    let peer;
    try {
        peer = new Peer(eigeneId, {
            secure: true,
            config: { iceServers: [{urls: "stun:stun.cloudflare.com:3478"}] }
        });
    } catch (e) {
        melden("fehler", "", "browser-incompatible");
        return;
    }
    function aufnehmen(c) {
        if (kanaele.size >= 7 || c.serialization !== "raw") {
            c.close();
            return;
        }
        const id = String(++nummer);
        kanaele.set(id, c);
        const trennen = () => {
            if (!kanaele.delete(id)) return;
            melden("ende", id);
            c.close();
        };
        c.on("open", () => melden("offen", id));
        c.on("close", trennen);
        c.on("error", trennen);
        c.on("data", teil => {
            if (typeof teil !== "string" || teil.length > 12289) return trennen();
            melden("daten", id, teil);
        });
        setTimeout(() => { if (!c.open) trennen(); }, 23000);
    }
    port.onmessage = ({data}) => {
        const pos = data.indexOf("|");
        const c = kanaele.get(data.slice(0, pos));
        if (!c) return;
        const teil = data.slice(pos + 1);
        if (!teil || c.bufferSize > 2048) c.close();
        else if (c.open) c.send(teil);
    };
    peer.on("connection", c => host ? aufnehmen(c) : c.close());
    peer.on("call", call => call.close());
    peer.on("open", () => {
        melden("bereit");
        if (!host && !kanaele.size) aufnehmen(peer.connect(ziel, {serialization:"raw", reliable:true}));
    });
    peer.on("error", e => melden("fehler", "", e.type));
    peer.on("disconnected", () => {
        melden("getrennt");
        setTimeout(() => {
            if (!peer.destroyed && peer.disconnected) peer.reconnect();
        }, 2500);
    });
    window.addEventListener("pagehide", () => peer.destroy(), {once:true});
});
