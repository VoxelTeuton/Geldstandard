# Zeitversetztes Netzwerkspiel

Eine Person richtet den Cloudflare Worker und Firebase für alle Teilnehmenden ein.
Jedes Gerät braucht dieselbe Spielversion und dieselbe Worker-Adresse. Eine
eigene Domain, ein laufendes Gastgebergerät und der bisherige Relay-Dienst
werden für diesen Modus nicht gebraucht.

Die beiden Android-APKs im GitHub-Release 3.7.1 sind bereits eingerichtet.
Sie nutzen für neue MK3-Partien GS2. Wer diese APKs verwendet, kann direkt
mit [Spielen und prüfen](#spielen-und-prüfen) beginnen.

## Android aktivieren

1. Ergänze in `local.properties` im Projektverzeichnis diese Zeile mit deiner
   tatsächlichen Worker-Adresse ohne Pfad.

   ```properties
   zeitspiel.worker=https://geldstandard-netzwerk.DEINE-SUBDOMAIN.workers.dev
   ```

2. Lege die Android-Konfiguration aus Firebase unter
   `apps/android/google-services.json` ab. Verwende dafür die Datei, die nach
   Registrierung der gewünschten Paketnamen heruntergeladen wurde.
3. Baue die gewünschte Variante neu und installiere sie auf den Geräten.

   ```sh
   ./gradlew :apps:android:assembleDebug
   ./gradlew :apps:android:assembleDebug -Pgeldstandard=true
   ./gradlew :apps:android:assembleDebug -Pgeraetetest=true
   ```

Die drei Befehle sind Alternativen. Sie bauen jeweils die Standard-App
(`de.teutonstudio.zentralbank`), die Zusatzinstallation
(`de.teutonstudio.geldstandard`) oder die Test-App
(`de.teutonstudio.zentralbank.mk3test`). Der letzte Befehl nutzt dasselbe
APK-Ausgabeverzeichnis wie der erste. Die Gradle-Option `-Pzeitspiel.worker=…`
überschreibt den lokalen Wert für einen einzelnen Build.

Ohne Adresse zeigt das Menü einen Einrichtungshinweis. Mit Adresse und ohne
Firebase-Datei kann man manuell spielen und aktualisieren. Die UI-Lasttests
laufen ohne Firebase. Veröffentliche niemals einen Dienstkontoschlüssel in
der APK, in den Projektdateien oder im Chat.

## Cloudflare einmalig vorbereiten

1. Erstelle in [Cloudflare D1](https://developers.cloudflare.com/d1/configuration/data-location/)
   die Datenbank `geldstandard-spielstaende`. Wähle bei Bedarf direkt beim
   Anlegen unter **Data location → Specify jurisdiction** die EU.
2. Veröffentliche den [Worker](../apps/zeitspiel/worker.mjs) in deinem Konto.
   Mit Node.js 22.13 oder neuer und npm geht das aus dem Projektverzeichnis
   mit den folgenden Befehlen. Kontrolliere beim Login das Zielkonto.
   Der letzte Befehl aktualisiert den Worker `geldstandard-netzwerk` samt
   Datenbankbindung und Zeitplan. Verwende diesen Namen nur für dieses Spiel.

   ```sh
   npx wrangler@4 login
   node apps/zeitspiel/bereitstellen.mjs --deploy
   ```

   Für GS2 das Skript verwenden. Es bindet neben der bestehenden D1-Datenbank
   auch das Durable Object `LIVE` mit der Klasse `ZeitVerteiler` ein und aktiviert
   die Node-Kompatibilität für die Signaturprüfung. Ein Probelauf mit
   `node apps/zeitspiel/bereitstellen.mjs --dry-run` veröffentlicht nichts.
   Der Rollout beginnt mit dem Worker. Erst danach die Apps für neue
   GS2-Partien verteilen. Bestehende GS1-Partien und ihre Einladungen
   bleiben auf dem vorherigen Übertragungsverfahren. Eine automatische
   Umstellung laufender Partien findet nicht statt.
3. Der Worker erstellt seine Tabellen selbst. Übernimm die angezeigte
   HTTPS-Adresse in die Android-Konfiguration. Der Worker akzeptiert nur
   die Spielanfragen der API. Der Aufruf der Startseite im Browser lädt
   keine Partie.

## Push einmalig freischalten

1. Registriere die oben genannten Android-Pakete im selben
   [Firebase-Projekt](https://firebase.google.com/docs/android/setup).
   Der Spark-Tarif genügt. Aktiviere die Firebase Cloud Messaging API v1.
2. Erstelle für dieses Projekt ein eigenes Google-Dienstkonto und weise ihm
   eine benutzerdefinierte Rolle mit der einzelnen
   [Versandberechtigung `cloudmessaging.messages.create`](https://docs.cloud.google.com/iam/docs/roles-permissions/firebasecloudmessaging)
   zu. Erstelle für dieses Konto einen JSON-Schlüssel oder
   [lade ein öffentliches X.509-Zertifikat hoch](https://docs.cloud.google.com/iam/docs/keys-upload).
3. Hinterlege das Dienstkonto als JSON in **Worker → Settings → Runtime
   variables and secrets → Production → Add variable** unter
   `FIREBASE_SERVICE_ACCOUNT`. Aktiviere **Secret** und wähle **Add 1 variable
   and deploy**. Der Worker benötigt nur `project_id`, `client_email` und den
   zugehörigen privaten Schlüssel `private_key` im PKCS#8-PEM-Format.
   Prüfe nach dem Neuladen **Value encrypted**. Entferne temporäre
   Schlüsseldateien. Ersetze den Schlüssel vor Ablauf des Zertifikats und
   prüfe den Versand, bevor du den alten Schlüssel deaktivierst.
   Bei Offenlegung widerrufe den Schlüssel bei Google
   und ersetze das Secret. [Cloudflare Secrets](https://developers.cloudflare.com/workers/configuration/secrets/)
   und [FCM-Versand](https://firebase.google.com/docs/cloud-messaging/send/v1-api).
4. Wähle auf jedem Android-Gerät **Bei meinem Zug benachrichtigen** und erlaube
   die Benachrichtigungen. Das Gerät braucht die Google-Dienste für FCM.
   Die App meldet ihre [Firebase-Installations-ID](https://firebase.google.com/docs/cloud-messaging/android/get-started)
   nach der Registrierung und bei Änderungen beim Worker an.

## Spielen und prüfen

- Im Hauptmenü steht **Aktive Partien** neben **Spielstände**. Du siehst
  die Runde und den Namen des Spielers am Zug. Wenn du dran bist, steht
  die Partie farbig hervorgehoben ganz oben unter **Deine Züge**.
  Die Kurzkennung unterscheidet Partien mit denselben Spielern.
- Die App zeigt zuerst den letzten gespeicherten Stand und prüft beim
  Öffnen der Übersicht jede laufende Zeitpartie beim Worker. Ein Push
  aktualisiert die betroffene Partie auch bei geöffneter Übersicht.
  Du kannst die Liste außerdem mit **Aktualisieren** neu laden.
  Ohne Verbindung bleibt der letzte bekannte Stand sichtbar. Bei Partien
  aus früheren App-Versionen ist dafür einmal eine Verbindung nötig.
- **Zeitversetztes Netzwerkspiel → Neue Partie gründen** verwendet den
  gewohnten Karten- und Spielerdialog. Wähle mindestens zwei Menschen.
  Du spielst den ersten menschlichen Platz. Bots werden lokal berechnet.
  Für einen geeigneten lokalen Spielstand gibt es **Spielstände →
  Zeitversetzte Kopie**. Das Original bleibt unter **Spielstände**.
  Passwortgeschützte und bereits an Geräte gebundene
  Netzwerkpartien sind ausgeschlossen.
- Wähle für jeden freien Platz **Einladung kopieren**. Sende den Code nur
  an die betreffende Person. Diese fügt ihn unter **Zeitversetztes
  Netzwerkspiel** ein und tippt auf **Mitspielen**. Der erste erfolgreiche
  Beitritt bindet den Platz an die App-Installation. Löschen der App-Daten
  oder Deinstallation kann die Partie dauerhaft blockieren.
- Mit **Zug spielen** öffnest du das Brett. Die App speichert die einzelnen
  Schritte lokal. Bei einem Wechsel zum nächsten Menschen oder am Spielende
  überträgt sie bei GS1 den verschlüsselten Spielstand, bei GS2 nur die neuen
  Spielbefehle. Andere Geräte können dabei ausgeschaltet sein.
  Für den ersten Test kann das zweite Gerät nach dem Beitritt zum
  Startbildschirm wechseln. Beende den Zug auf Gerät eins und prüfe auf
  Gerät zwei die Nachricht **Du bist am Zug**. Antippen öffnet die Partie
  und lädt ihren aktuellen Stand. Spiele auch die Übergabe zurück durch.
- Nach **Zug erfolgreich übergeben** siehst du das Brett aus deiner
  Perspektive. Auch wenn du eine laufende Partie öffnest, während jemand
  anders am Zug ist, kannst du die Karte bewegen, dein Reich ansehen
  und Angebote lesen. Bauen und die übrigen Zugaktionen bleiben der Person
  am Zug vorbehalten.
- **Direkthandel in GS2** setzt auf allen Geräten Version 3.7.0 oder neuer voraus.
  Die bisherigen APKs aus Release 3.6.0 können die neuen Handelsbelege bei
  der Übergabe noch nicht prüfen. Öffnet beide dieselbe Partie. Wer am Zug
  ist, wählt im Inlandshandel eine Person und unterschreibt das Angebot.
  Auf dem Wartebrett kann die andere Person sofort unterschreiben, ablehnen
  oder ein Gegenangebot machen. Ein geschlossener Dialog lässt sich unter
  **Handelsangebote** wieder öffnen. Mit der Bestätigung ist die Ware im
  laufenden Zug verfügbar. Die Karte auf dem Wartebrett zeigt weiterhin den
  letzten übergebenen Stand.
- Wenn ein Gerät offline ist, bleibt das Angebot im Entwurf. Öffnen beide
  ihre Bretter vor dem Zugende wieder, werden die offenen persönlichen
  Angebote erneut abgeglichen. Andernfalls gilt der bisherige Weg über die
  Zugübergabe und die Laufzeit des Angebots. Ohne Bestätigung ist eine
  Antwort noch ungewiss. Prüfe den Eingang vor einem neuen Angebot.
- Die Zuganzeige oben zeigt, wer gerade spielt. Tippe auf den Kreispfeil
  in der Anzeige, um den letzten übergebenen Stand abzurufen. Bei einer
  Zugmeldung und bei der Rückkehr zum offenen Brett aktualisiert sich
  die Ansicht automatisch. Über **Zurück** kommst du zur Spielerübersicht.
- Unterbricht das Netz, versucht Android die Übergabe im Hintergrund
  erneut. Beim nächsten Öffnen gleicht die App den Stand ab und sendet
  offene Züge nach.
  **Aktualisieren** funktioniert auch nach einer verspäteten oder verpassten
  Push-Nachricht. Nach erzwungenem Beenden die App wieder öffnen.
- Der Gründer kann die Partie für alle löschen. Das entfernt auch die
  Gerätezuordnungen und ausstehenden Pakete in D1. Kopien auf den Geräten
  anderer Spieler bleiben erhalten.

## Lokale Spielstände in neuen MK3-Partien (GS2)

Die Geräte speichern im privaten Verzeichnis der App den letzten bestätigten
Spielstand mit vollständigem Verlauf (`.stand`), den lokalen Arbeitsstand samt
ausgehender Übergabe (`.zug`) und den Gerätezugang (`.json`). Beim Kaltstart
wird der Stand aus der lokalen Historie einmal rekonstruiert und überprüft.
Während der Partie verwendet die App die geprüfte Sitzung weiter.

Für die geöffnete Partie hält die App je eine Kopie der letzten `.stand`-
und `.zug`-Datei im Arbeitsspeicher. Beim Lesen vergleicht sie die gesamten
Dateibytes. Nur bei Übereinstimmung kann sie das bereits dekodierte Objekt
weiterverwenden. So erkennt sie auch Änderungen durch einen Hintergrundauftrag
bei gleicher Revision und Dateigröße.

Beim Senden kodiert die App den gemeinsamen Spielteil für Entwurf und
Bestätigung nur einmal. Beide Dateien werden weiterhin einzeln synchronisiert
und atomar ersetzt. Der bereits berechnete Zustandshash gilt nur für den
unverändert zurückgelesenen, selbst signierten Entwurf. Nach einem Neustart
oder einer Dateiänderung berechnet die App ihn vor dem Versand neu.
Empfangene Züge werden unabhängig davon vollständig geprüft.

Für den Direkthandel vermittelt das Durable Object zwischen den beiden
geöffneten Brettern verschlüsselte Nachrichten. Den Absender bestimmt es
aus dem authentifizierten WebSocket. Es speichert keine Handelsangebote.
Das Gerät am Zug prüft die Antwort am aktuellen lokalen Stand und speichert
die Buchung vor der Bestätigung. Die Auftragskennung enthält die
Gerätesignatur der antwortenden Person über Partie, Übergaberevision,
Platz, Angebot und Antwort. Beim Nachspielen wird sie mit dem registrierten
öffentlichen Schlüssel erneut geprüft. Fremde Bauaufträge bleiben gesperrt.

1. Beim Beitritt erhalten die Mitspieler den verschlüsselten Startstand.
   Die Einladung enthält den gemeinsamen Spielschlüssel und den Fingerabdruck
   des öffentlichen Gründerschlüssels. Jedes Gerät erzeugt pro Partie ein
   eigenes ECDSA-Schlüsselpaar (P-256). Der private Schlüssel verbleibt im
   App-Verzeichnis ohne Android-Backup.
2. Beim Zugende verschickt das Gerät nur die neuen menschlichen Befehle
   einschließlich ihrer Kennungen und Ausgangsrevisionen. Das Paket wird mit
   AES-GCM verschlüsselt. Die Signatur umfasst Partie, Platz, Empfänger,
   Übergabenummer, Paketart, vorherigen und neuen Zustandshash und den
   SHA-256-Hash des verschlüsselten Inhalts.
3. Der Worker prüft Gerätezuordnung, Zugrecht, Signatur und Ausgangsrevision.
   Für sichtbare Wartebretter vermittelt das Durable Object per WebSocket.
   Die Empfänger sichern den ungeprüften Umschlag atomar als `.post`.
   Wenn alle übrigen Plätze dies innerhalb von 750 ms bestätigen, schreibt D1
   nur die Verwaltungsdaten und den Paketbeleg. Bei fehlender Verbindung
   oder Quittung speichert D1 das verschlüsselte Paket einmal für alle
   ausstehenden Empfänger. Eine Transaktion bindet es an die Revision.
4. Der Empfänger verwendet ausschließlich die vom Worker bestätigte
   Paketkennung. Er prüft die Signatur, die bisherige Hashkette und den
   Zugberechtigten. Die lokale Spiellogik führt die Befehle und die
   nachfolgenden Botzüge aus. Erst wenn gemeinsamer Zustand, nächster
   Platz und SHA-256-Hash übereinstimmen, ersetzt die App die lokale Basis
   atomar. Eine zweite, fachliche Quittung erlaubt das Löschen des Pakets
   und des Belegs, sobald alle Plätze diese Revision erreicht haben.
   Die Vorschau der aktiven Partien löst keine Quittung aus.
5. Bei einer unterbrochenen Übertragung kann das ursprüngliche Paket
   wiederholt werden. Verspätete Spieler laden die noch ausstehenden
   Übergaben in Reihenfolge. Fehlt die lokale Basis, fordert das betroffene
   Gerät eine Kopie an. Ein anderer Spieler öffnet die aktuelle Partie
   und stellt so eine signierte, verschlüsselte Kopie bereit. Danach öffnet
   der betroffene Spieler die Partie erneut. Der Zustand muss zum bestätigten
   Hash passen. Die Wiederherstellung setzt den ursprünglichen Gerätezugang
   voraus. Eine Deinstallation kann diesen Zugang dauerhaft löschen.

## Grenzen und Vertrauensmodell

D1 bleibt zuständig für Revision, aktiven Platz, Zustandshash, Schlüsselbindung,
Zustellstatus und Push. Ein längere Zeit abwesender oder noch unbelegter
Platz kann das Löschen offener Pakete verzögern. Für GS1 speichert der
Worker weiter den letzten vollständigen verschlüsselten Spielstand.

Alle Mitspieler besitzen den gemeinsamen Schlüssel und können mit
einer veränderten App verborgene Informationen auslesen. Der Worker
prüft die signierten Metadaten. Die Spielregeln prüfen die Geräte.
Eine ungültige, aber vom berechtigten Platz signierte Übergabe kann
die Partie blockieren. Die App übernimmt sie nicht ungeprüft.
Firebase erhält die Installations-ID, Partiekennung und Übergabenummer.
Die Nachricht enthält keine Spielinhalte. Push ist ein Hinweis und kann
ausfallen. Die manuelle Aktualisierung bleibt möglich.

Pro Paket gelten maximal 1.350.000 Byte für die verschlüsselten Daten,
64 MiB für einen entpackten Start- oder Wiederherstellungsstand und
8 MiB für einen entpackten Befehlssatz. Die Neuanlage ist auf 24 Partien
pro IP und UTC-Tag begrenzt.

## Lokale Prüfung ohne Zugangsdaten

```sh
node apps/zeitspiel/worker.test.mjs
node apps/zeitspiel/bereitstellen.mjs --dry-run
./gradlew :adapters:network-game:test :apps:android:testDebugUnitTest --tests '*ZeitspielAndroidTest'
```

Der Worker-Test verwendet SQLite im Arbeitsspeicher und simuliert Google
OAuth und FCM. Der Kotlin-Integrationstest verbindet zwei getrennte lokale
Archive mit dem echten Worker über einen Node-Unterprozess. Ohne
`node:sqlite` wird dieser eine Test übersprungen.
