# Gemeinsam über verschiedene Netze spielen

Für Partien mit längeren Pausen gibt es einen eigenen Modus
[Zeitversetztes Netzwerkspiel](ZEITSPIEL.md) mit Push-Benachrichtigungen.
Die folgende Anleitung beschreibt das gemeinsame Live-Spiel.

Das Gastgebergerät führt die Partie und speichert ihren Fortschritt.
Über einen Spielcode verbindet ihr euch direkt aus der Android-App. Ihr
braucht weder eine weitere App noch einen eigenen Server. Lasst die App
während des Tests und der Partie geöffnet.

## Erst die Verbindung testen

1. Öffnet beide im Hauptmenü **Verbindung testen**. Der künftige Gastgeber
   wählt **Testcode erstellen** und teilt den Code privat mit den Gästen.
2. Jeder Gast gibt den Code ein und tippt auf **Verbindung testen**.
   Bindestriche und Leerzeichen sind optional. Der Test braucht kein
   Spielerprofil und legt keinen Spielstand an.
3. Wartet auf **Test erfolgreich**. Die App sendet 24 KiB zufällige Daten
   über den Spielkanal und prüft die vollständige Antwort. Der Gast sieht
   die Dauer des Datenaustauschs, der Gastgeber die Zahl bestätigter Geräte.
   Eine bloße Anmeldung beim Vermittlungsdienst genügt dafür nicht.
4. Wählt **Schließen**, damit die Verbindung für die Partie erhalten bleibt.
   Nach zehn Minuten ohne Nutzung endet der Test automatisch. **Verbindung
   beenden** verwirft den Test sofort.

## Spielcode nutzen

1. Installiert dieselbe Spielversion auf allen Geräten. Öffne als Gastgeber
   eine neue Netzwerkpartie oder wähle unter **Spielstände** eine ladbare
   Partie und tippe auf **Als Netzwerkpartie fortsetzen**.
2. Schalte **Im lokalen Netzwerk anbieten** aus, wenn alle per Einladung
   teilnehmen. So erreichst nur du den lokalen Spielserver auf deinem Gerät.
   Lass die Option für eine gemischte Gruppe im vertrauten WLAN an.
3. In der neuen Lobby kannst du freie Plätze mit Bots besetzen. Bei einem
   Spielstand kannst du bisherige Bots unter **Als Mensch spielen** für
   Mitspieler freigeben. Gib ihnen den angezeigten Namen und das neu
   vergebene Passwort. Ein Platz ohne Passwort ist für jeden mit Zugang
   zur Partie nutzbar. Nutze eigene Spielpasswörter.

   Änderungen an der Besetzung oder an Passwörtern erzeugen eine Kopie.
   Falls ein früherer Handel oder Bündnisbeitritt die damalige Bot-Steuerung
   voraussetzt, beginnt die Kopie am aktuellen Stand. Den vollständigen
   Verlauf findest du weiterhin im Original.
4. Wähle **Spielcode freigeben → Für diese Partie freigeben**. Erst
   jetzt können Teilnehmer mit dem Testcode auf diese Partie zugreifen.
   Ohne vorherigen Test wählst du **Spielcode erstellen** und teilst den
   Code privat. **Spielcode deaktivieren** trennt die Code-Verbindungen.
5. Gäste öffnen **Spiel beitreten**, geben Spielername und Passwort ein
   und wählen **Getestete Verbindung nutzen → Mitspielen**. Ohne Vortest
   wählen sie **Mit Spielcode beitreten**, geben den Code ein, testen und
   tippen auf **Mitspielen**. Für einen Spielstand gilt der gespeicherte
   Spielername. Ohne gespeichertes Passwort bleibt das Passwortfeld leer.
6. In der neuen Lobby wählen alle eine freie Farbe und melden sich bereit.
   Der Gastgeber startet die Partie. Nach einem Neustart der Gastgeber-App
   öffnet ihr den Spielstand erneut und erstellt einen neuen Code.

## Eine Partie ab Version 3.3.0-mk3 gemeinsam fortsetzen

Verwendet auf allen Tablets dieselbe Version. Bei einem älteren Spielstand
legt ihr die Gerätezuordnung beim ersten gemeinsamen Beitritt fest. Wählt
vorher die gewünschten Plätze. Danach sind die Spielerplätze an ihre Geräte
gebunden und ihr könnt das Original nur gemeinsam weiterspielen.

* Unter **Aktive Partien** siehst du die Runde und wer am Zug ist. Eigene
  Züge erscheinen farbig hervorgehoben unter **Deine Züge**. Als Gast
  siehst du den zuletzt bestätigten Stand, bis du dich wieder verbindest.
* Das Gastgebergerät speichert den Spielverlauf. Öffne **Fortsetzen** oder
  wähle unter **Aktive Partien** bei deinem Spiel **Hosten**. Wähle wieder deinen Platz.
  In getrennten WLANs erstellst du nach dem Neustart einen neuen Spielcode.
* Als Gast tippst du unter **Aktive Partien** direkt auf das Spiel oder wählst
  es unter **Spiel beitreten → Gespeicherte Teilnahmen** aus. Der Name ist
  vorgegeben. Gib ein eventuell vergebenes
  Spielerpasswort wieder ein. Verbinde dich über den neuen Code oder die
  WLAN-Suche. Dein Tablet hat deine letzte bestätigte Spielansicht gespeichert.
  Sie bleibt dem Gastgeber und deiner Rolle zugeordnet.
* Vergleicht unter **Gemeinsam fortsetzen** Partie, Runde, Stand und Prüfsumme.
  Die Nummer allein kann bei verschiedenen Gastgebern gleich sein. Ein älterer
  Gaststand wird vom Gastgeber aktualisiert. Ist der Gaststand neuer oder bei
  gleicher Revision unterschiedlich, wird die Fortsetzung abgelehnt.
* Jeder wählt **Diesen Spielstand fortsetzen**. Wer fehlt, gerade speichert
  oder noch bestätigen muss, steht auf beiden Seiten. Bots und ausgeschiedene
  Spieler zählen dabei nicht mit. Die Partie bleibt bis zur Freigabe gesperrt.
* Zum Aussteigen wählt ihr **Partie → Verbindung verlassen**. Die App speichert
  die eigene Spielansicht bereits vor der Bestätigung jedes neuen Stands.
  Nach einem unerwarteten Abbruch erkennt der Gastgeber das fehlende Gerät
  nach 45 Sekunden ohne Rückmeldung.

Bewahrt die App-Daten auf allen Geräten auf. Löschen der Daten oder eine
Deinstallation entfernt die jeweilige Gerätezuordnung. Eine Gastansicht
kann den vollständigen Spielstand des Gastgebers nicht ersetzen.
Spielcodes, Passwörter und Sitzungstoken werden nicht im Gaststand abgelegt.

## Dienste und Verbindungsprobleme

Erst beim Erstellen oder Testen eines Codes nutzt die App
[PeerJS Cloud](https://peerjs.com/client/faq) zum Vermitteln der Verbindung
und [Cloudflare STUN](https://developers.cloudflare.com/realtime/turn/faq/)
zum Ermitteln der Netzwerkadressen. Die Dienste sehen IP-Adressen.
PeerJS erhält eine abgeleitete Kennung. Der private Spielcode bleibt bei
den Teilnehmern. Spieldaten laufen über einen verschlüsselten WebRTC-Kanal
zwischen den Geräten. Die App verschlüsselt die Spielnachrichten zusätzlich
mit einem aus dem Code abgeleiteten Schlüssel. Verwendet den Code nur mit
vertrauenswürdigen Mitspielern, die eure IP-Adresse sehen können.

Bei **Code nicht gefunden** prüft die Eingabe und ob der Gastgeber noch
online ist. Falls kein Datenaustausch zustande kommt, probiert ein anderes
WLAN oder mobile Daten. Manche Router und Firewalls blockieren den direkten
Weg. Ein automatisches TURN-Relay ist nicht aktiv. WebRTC setzt ein
funktionierendes Android System WebView voraus.

Im selben WLAN könnt ihr auch ohne die externen Dienste nach Spielen
suchen oder IP und Port angeben. Die lokale WLAN-Verbindung verwendet HTTP.
Gebt den Spielport des Tablets nicht im Internet frei.

## Optional mit eigenem Relay spielen

Wenn kein direkter Weg möglich ist, kann der Gastgeber **Eigenes Relay**
wählen, die HTTPS-Adresse und seinen Relay-Zugang angeben und **Einladung
erstellen** wählen. Nur die vollständige Einladung wird privat geteilt.
Gäste setzen sie unter **Spiel beitreten → Optionale Relay-Einladung** ein
und wählen **Per Relay beitreten**. Der Relay-Zugang bleibt beim Gastgeber.
Nach längerem Ausfall oder einem Neustart des Relays erstellt ihr eine
neue Einladung. **Relay-Freigabe beenden** deaktiviert die Einladung. Eine
zusätzliche WLAN-Freigabe bleibt aktiv, bis ihr **Host beenden** wählt.

## Einen Relay bereitstellen

Der Betreiber braucht einen erreichbaren Server mit Java 17, einem DNS-Namen
und einem HTTPS-Reverse-Proxy. Der folgende Ablauf verwendet das mitgelieferte
Serverpaket. Aus dem Quellprojekt baust du es mit
`./gradlew :apps:server:distZip`. Die Datei liegt dann unter
`apps/server/build/distributions/server.zip`.

Entpacke das Paket auf dem Server. Erzeuge einmalig einen zufälligen
Relay-Zugang, speichere ihn vertraulich und gib ihn nur an Gastgeber weiter.

```bash
unzip server.zip
openssl rand -hex 24
```

Starte den Dienst auf demselben Rechner wie den HTTPS-Proxy. Gib
den erzeugten Zugang auf Nachfrage ein. Der Dienst läuft im Vordergrund.

```bash
read -r -s -p 'Relay-Zugang eingeben ' PARTIE_RELAY_KEY
export PARTIE_RELAY_KEY
./server/bin/server --relay --port 8080
```

Der Modus `--relay` bindet nur an `127.0.0.1` und stellt ausschließlich die
Vermittlung bereit. Verwende für den Proxy beispielsweise dieses Caddyfile
mit deinem tatsächlichen DNS-Namen.

```caddyfile
spiel.example.org {
    reverse_proxy /relay/* 127.0.0.1:8080
}
```

Im Spiel gibst du in diesem Beispiel `https://spiel.example.org` ohne weiteren
Pfad ein. Das Zertifikat muss auf den Android-Geräten gültig sein. Erlaube im
Proxy Antworten mit mindestens 45 Sekunden Wartezeit und leite die Header
`Authorization`, `X-Room` und `X-Job` unverändert weiter. Protokolliere keine
Zugangsdaten. Die App verschlüsselt die komprimierten Spielnachrichten mit
dem Schlüssel aus der Einladung. Der Relay hält ausstehende Nachrichten im
Arbeitsspeicher. Er akzeptiert bis zu acht Räume und verwirft inaktive Räume
nach 90 Sekunden beim nächsten Zugriff.
