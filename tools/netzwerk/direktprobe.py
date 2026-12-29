"""Echte PeerJS-Probe mit zwei isolierten WebRTC-Seiten und zufälligen Testdaten."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import subprocess
import tempfile
import threading
import shutil
import sys
import uuid

assets = Path(__file__).resolve().parents[2] / "apps/android/src/main/assets/direkt"
seite = """<!doctype html>
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; connect-src wss://0.peerjs.com">
<script>""" + (assets/"peerjs.min.js").read_text() + "\n</script><script>" + (assets/"direkt.js").read_text() + "</script>"
probe = """<!doctype html>
<script>
const id = "test-HOST_ID";
const melden = text => fetch("/meldung", {method:"POST",body:text});
const anzahl = 180;
const muster = crypto.randomUUID().repeat(340);
let gesendet = 0, empfangen = 0;
function start(host) {
  const iframe = document.createElement("iframe");
  iframe.src = "/peer";
  iframe.onload = () => {
    const {port1,port2} = new MessageChannel();
    port1.onmessage = ({data}) => {
      const [art,kanal,teil] = data.split("|");
      if (art !== "daten") melden((host ? "Host " : "Gast ")+data);
      if (art === "offen" && !host) {
        while (gesendet < anzahl) port1.postMessage(kanal+"|"+(gesendet++)+muster);
      }
      if (art === "daten") {
        if (host) port1.postMessage(kanal+"|"+teil);
        else if (teil !== (empfangen++)+muster) melden("Fehler in der Datenfolge");
        else if (empfangen === anzahl) melden("OK");
      }
    };
    iframe.contentWindow.postMessage(host ? "host|"+id+"|"+id : "gast|"+id+"|test-"+crypto.randomUUID(),
      location.origin, [port2]);
  };
  document.body.appendChild(iframe);
}
window.onload = () => start(location.hash === "#host");
</script>""".replace("HOST_ID", uuid.uuid4().hex)
bereit = threading.Event()
fertig = threading.Event()

class Probe(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass
    def do_GET(self):
        if self.path not in ("/", "/peer"):
            return self.send_error(404)
        self.send_response(200)
        self.send_header("Content-Type","text/html; charset=utf-8")
        self.end_headers()
        self.wfile.write((probe if self.path == "/" else seite).encode())
    def do_POST(self):
        text = self.rfile.read(min(500, int(self.headers["Content-Length"]))).decode()
        print(text, flush=True)
        self.send_response(204)
        self.end_headers()
        if text == "Host bereit||":
            bereit.set()
        if text == "OK":
            fertig.set()

with tempfile.TemporaryDirectory() as profil, ThreadingHTTPServer(("127.0.0.1",0),Probe) as server:
    threading.Thread(target=server.serve_forever,daemon=True).start()
    browser = shutil.which("chromium-browser") or shutil.which("chromium")
    prozesse = []
    def starten(rolle):
        prozesse.append(subprocess.Popen([
            browser, "--headless", "--disable-background-networking", "--no-first-run",
            "--log-level=3", "--user-data-dir=" + str(Path(profil)/rolle),
            f"http://127.0.0.1:{server.server_port}/#{rolle}"
        ]))
    try:
        starten("host")
        if not bereit.wait(20):
            sys.exit("Gastgeber konnte sich nicht anmelden")
        starten("gast")
        if not fertig.wait(36):
            sys.exit("Keine vollständige WebRTC-Antwort")
    finally:
        for prozess in prozesse:
            prozess.terminate()
        for prozess in prozesse:
            prozess.wait(timeout=10)
        server.shutdown()
