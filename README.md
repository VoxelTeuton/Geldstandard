# Geldstandard

Das Repository enthält eine gemeinsame, ereignisbasierte Spiel-Engine für Android,
einen autoritativen JVM-Server und Headless-Simulationen. Die maßgeblichen
Fachtypen liegen in `core/domain`; Android-, HTTP- und Persistenzdetails liegen
außerhalb des Kerns.

Auf dem Tablet braucht Geldstandard **Android 12 (API 31) oder neuer** und
OpenGL ES 3.0. Android 12L wird ebenfalls unterstützt. Eine separate
Java-Installation ist auf dem Gerät nicht nötig.

Voraussetzung ist JDK 17. Für den Android-Build werden zusätzlich das Android
SDK mit API 37, das NDK, Rust 1.94.0 und cargo-ndk 4.1.2 benötigt. Die
[Anleitung zur 3D-Engine](engine/README.md) beschreibt Einrichtung, Tests und
den automatischen Akkubetrieb. Der Web-Client benötigt eine aktuelle
Node.js-/npm-Installation.

Das Hauptmenü zeigt unter dem Titel die Version und die Android-Buildnummer.
Die App übernimmt die Versionsbezeichnung aus `VERSION`.

## Eine Partie mit mk3 gründen

Im Hauptmenü **Partie gründen → Auf diesem Gerät** wählen. Drei Menschen sind
voreingestellt. Für ein Solospiel **Gegen Bots** wählen oder mit **Nur Bots**
zuschauen. Name und Bot-Profil lassen sich pro Platz anpassen.

Mit **Weiter** gelangst du zu **Karte und Start**. Hier kannst du die Partie
direkt starten. Die vorgeschlagene Globus-Größe passt zur Spielerzahl.
Unter **Karte ändern** zeigen die Vorschaubilder das Gelände der Karten.
Öffne **Karten → Europa** für den Ausschnitt von Island bis zum Schwarzen
Meer. Wie bei Globus, Amerika, Eurasien-Afrika und Westeros kannst du
sechs Größen vergleichen. Auf **Kontinental erweitert** hast du rund
dreimal so viel Platz wie auf **Kontinental**. Beim Start ergänzt das Spiel die
Goldfelder der Vorlage auf freien Landfeldern. Auf dem Globus sind es dann
bis zu 60 statt 48, auf den Doppelkontinenten je 24 statt 20 und auf Westeros
8 statt 4. Erst in der Runde nach dem Bau erfährst du, wie lange eine Grube
fördern kann. Nur wenige Quellen sind unerschöpflich.
Bestätige die Auswahl mit **Übernehmen**.

Unter **Karte ändern → Planeten → Kugelglobus** wählst du den Radius
der Erde für drei bis sieben Spieler. Die Pfeile in der großen Vorschau
drehen den Blick um jeweils 60°. Mit **S ↓** und **N ↑** wechselst du
zwischen den Halbkugeln. Radius **30**, **60**, **120** und **240**
bieten 5.120, 20.480, 81.920 und 327.680 Dreiecksfelder. Jede Größe der
Erde hat eigene Küsten. Ab Radius 60 sind die Adria und die beiden
Hauptinseln Neuseelands getrennt erkennbar. Gespeicherte Partien behalten
ihre bisherige Karte und Größe. Ziehe mit einem
Finger über die Kugel, um sie zu drehen. Mit zwei Fingern kannst du zoomen und
die Blickrichtung drehen. **Vorschlag** zentriert den empfohlenen Startplatz.
Auch über die Datumsgrenze hinweg teilen sich die Felder Kanten und Wege.
Die Erdkugel enthält die vereiste Antarktis. Die flache Polarkarte **Globus**
endet bei 60° Süd. Das Gradnetz lässt mehr Platz auf See, damit die
Kontinente ihre Proportionen möglichst gut behalten. Auf beiden Karten
kannst du von Alaska über Panama bis nach Patagonien gelangen. Der
Ärmelkanal, die Beringstraße und die Straße von Gibraltar sind schiffbar.
Inseln und schmale Küsten sind im Dreiecksraster teils vergrößert oder versetzt.

Unter **Karte ändern** findest du auch drei Spielkarten zur Welt von Game of Thrones.
**GoT · Weltkarte** zeigt Norden oben, **GoT · Nordpol** legt den Pol in die
Brettmitte ins erweiterte Eisland jenseits der Mauer. Die Kontinente behalten
ihre Umrisse. Zwischen ihnen liegen teils längere Seewege.
Beide bieten sechs Größen. **GoT · Kugelglobus** bietet die vier
Planetenradien der Erdkugel. Die regionale Karte **Westeros** bleibt separat.
Die [Fan-Kartendaten](tools/karten/quellen/README.md#got-weltkarten) enthalten frei
ergänzte Küsten und stehen unter CC BY-NC-SA 3.0.

**Eis** ist hellblaues Land. Im Karteneditor kannst du damit einzelne Dreiecke
bemalen. Auf Eis sind weder Ackerbau, Viehhof noch Förster möglich. Die Regeln
für Lagerstätten bleiben erhalten.

Eine selbst ausgewählte Karte bleibt auch bei einer Änderung der Spielerzahl erhalten.
In **Runde 0** tippst du eine Ecke an und prüfst die beiden Ertragsringe.
Setze kostenlos deinen Marktplatz mit 6 Nahrung. Platziere danach je einen
Förster, Schreiner, eine Lehmgrube, ein Ziegelwerk, einen Ackerbau und eine
Brauerei in den Ringen. Sobald alle Spieler bestätigt haben, beginnt Runde 1
mit drei freien Warenkutschen pro Spieler. Bei fehlenden
Rohstoffvorkommen zeigt die Kartenprüfung eine Warnung zum Kapitelverlauf.

### Netzwerkpartien

Unter **Zeitversetztes Netzwerkspiel** gründest du eine Partie oder trittst
per Einladung bei. Unter **Aktive Partien** neben **Spielstände** öffnest
du deine zeitversetzten Partien wieder. Dort siehst du die Runde und wer
am Zug ist. Deine Züge stehen farbig hervorgehoben ganz oben.
Wenn beide Spieler das Brett einer GS2-Partie online geöffnet haben, können
sie persönliche Handelsangebote sofort beantworten. Die Ware steht nach
der Bestätigung noch im laufenden Zug zur Verfügung. Dafür müssen alle
Mitspieler auf Version 3.7.0 oder neuer aktualisieren.
Die App übergibt den Stand beim Zugwechsel und kann den
nächsten Spieler per Push benachrichtigen. Dafür braucht die App eine
konfigurierte Worker-Adresse. [Einrichtung, Spielablauf und Grenzen](docs/ZEITSPIEL.md)
beschreiben diesen Modus für private Gruppen.

Unter **Partie gründen → Netzwerkpartie** legst du deinen Namen, dein
Spielerpasswort und das Platzlimit fest. Nach **Lobby öffnen** kannst du mit
**Bot hinzufügen** ein Profil wählen und Bots vor dem Start wieder entfernen.
Bots spielen auf dem Gastgebergerät und sind sofort bereit. Zum Start braucht
ihr mindestens drei belegte Plätze und die Bereitschaft aller Menschen.

Unter **Spielstände → Als Netzwerkpartie fortsetzen** kannst du einen
ladbaren Spielstand direkt anbieten. **Als Mensch spielen** gibt einen
Bot-Platz mit neuem Passwort frei. Auch bisher ungeschützte Plätze können
ein Passwort bekommen. Bei Änderungen legt **Kopie hosten** einen eigenen
Spielstand an. Sonst speichert ihr im gewählten Spielstand weiter.
Wähle nach dem Öffnen deinen Namen und **Mitspielen**.

Ab **3.3.0-mk3** speichern die Android-Geräte die Teilnahme zusammen mit
dem jeweiligen Spielerstand. Nach dem ersten Beitritt sind Geräte und Plätze
fest zugeordnet. Auf dem Gastgebergerät führt **Aktive Partien → Hosten**
wieder zur Netzwerkpartie. Gäste wählen unter
**Spiel beitreten → Gespeicherte Teilnahmen**
ihren Platz und verbinden sich über den aktuellen Spielcode oder das WLAN.
Alle sehen, wer noch fehlt und auf welchen Geräten der gemeinsame Stand
gespeichert ist. Jeder bestätigt **Diesen Spielstand fortsetzen**.
Bis alle aktiven Menschen bestätigt haben, bleiben Spielaktionen gesperrt.

Im selben WLAN finden die Gäste die Partie unter **Spiel beitreten**.
Bei getrennten Netzen könnt ihr im Hauptmenü **Verbindung testen** wählen.
Teilt den Testcode privat. Nach erfolgreichem Test wählt der Gastgeber in
der Lobby oder beim geladenen Spielstand **Spielcode freigeben**. Gäste
wählen **Spiel beitreten → Getestete Verbindung nutzen → Mitspielen**.
Diese [Direktverbindung](docs/NETZWERKPARTIE.md) nutzt PeerJS und Cloudflare
STUN zum Verbindungsaufbau und braucht weder eine VPN-App noch einen eigenen
Server. Wenn ein Netz den direkten Weg blockiert, bleibt das Relay optional.
Das Gastgebergerät bleibt während der Partie eingeschaltet und im Spiel.

Oben unter **Reich** findest du Gebäude, Verkehr, Truppen und Vorräte.
**Aktionen → Verarbeitung** zeigt die Rezepte direkt auf dem Brett.
Tippe für Diplomatie und Handel auf ein Objekt eines Mitspielers.
Eigene Lager zeigen ihre Bestände im Ring, Geschäftsbanken ihre Anleiheplätze.
Über **Handelsbündnis anbieten** könnt ihr eure Reichskarten teilen. Sobald
dein Partner annimmt, seht ihr unter **Reich → Ertragsringe** beide Reiche.
Die Wirtschaftsdaten bleiben im eigenen Reich. Verbindet eure Standorte
auf dem Brett oder unter **Reich → Verkehr**. An beiden Enden spart ihr
einmal je Standort [25 % des Fixkostenwerts](docs/KAPITEL.md#handelsbündnisse).

Mit **Zug beenden** rechnet die Partie
Versorgung und Produktion ab. Im lokalen Mehrspielermodus wechselt das Gerät
zum nächsten Spieler.

Unter **Reich → Militärlage** siehst du die Frontabschnitte und Truppen deiner
Kriegsgegner. Bündnispartner und ihre Truppen bleiben auch im Frieden sichtbar.
Die Entfernung zählt die Kartenkanten bis zum nächsten eigenen Standort,
auch über Wasser. Tippe auf einen Eintrag, um die Stelle auf der Karte zu sehen.

Die Farbe einer Figur zeigt, wem sie gehört. Die Zahl zählt nur Einheiten
desselben Spielers und Typs. Ohne Krieg können fremde Ritter am selben Ort
stehen. Nach einem Gefecht zeigt der **Kriegsbericht** die Verluste beider Seiten.
Du kannst ihn über **Zugplan → Ereignisse** wieder öffnen. Im laufenden Zug
kannst du unter **Zugplan → Konfrontation** Märsche und eigene
Kriegserklärungen entfernen, auch solche aus der Brandmeldung.
Bei abhängigen Aufträgen zeigt der Zugplan vor der Bestätigung, welche
weiteren Aktionen pausiert oder entfernt werden. Von anderen Spielern
bestätigte Geschäfte bleiben verbindlich.

Unter **Handel** wählst du **Inland**, **Ausland**, **Angebote** oder
**Archiv**. In Kapitel 1 tauschst du Rohstoffe, im Goldstandard kaufst
und verkaufst du gegen Goldmark und im Fiatstandard gegen Mark.
Im Archiv kannst du deine Abschlüsse nach Kapitel, Art, Rohstoff und
Runde filtern. Ab dem Goldstandard findest du unter
**Finanzen → Anleihenarchiv** deine ausgegebenen und gekauften Anleihen
mit ihren Zinszahlungen und Tilgungen.

**Lernen → Drei Kapitel** führt in einer vorbereiteten Partie vom letzten
fehlenden Tauschgeschäft bis zum Goldankauf im Fiatstandard. Die Übung kann
schrittweise zurückgenommen werden. Weitere Beispiele und die Befehle zur
Simulation stehen in der [Kapitelanleitung](docs/KAPITEL.md).

Unter **Bücher → Strategiebuch** findest du Tipps zur Baufolge, zur Versorgung
und zum Einsatz von Rittern gegen Pyromanen. Probiere beim Schreiner aus,
wie viele weitere Gebäude du mit einem freien Bonusfeld und genügend
Baumstämmen noch im selben Zug bauen kannst. Bei den Ritterübungen
kannst du eine Kutschenroute verlängern, die Wache versetzen und das
Abfangen eines Pyromanen mit verschiedenen Eskorten durchspielen.
**Krieg und Eroberung** erklärt an zwei Beispielen, wer bei einer **Annektion**
den Standort übernimmt und wann das Spiel einen **Genozid** meldet.

**Fortsetzen** öffnet die zuletzt angelegte, ladbare Partie. Unter **Spielstände**
kannst du deine lokalen Spielstände auswählen und verwalten. Netzwerkpartien
findest du unter **Aktive Partien**.
Ältere Partien aus der Zeit vor den Kapiteln bleiben als Archiv erhalten.

## Bisherige Industriepartien und Lerninhalte

Die folgenden Hinweise zur bisherigen Bedienung beziehen sich auf die
Industrieszenarien. Im Kapitelsystem gilt die oben verlinkte Anleitung.

Auf dem Brett führt **Bücher → Regelbuch** zum durchsuchbaren Katalog.
Auf schmalen Bildschirmen findest du **Bücher** unter **Mehr**.
Das **Ereignisbuch** erklärt die Schadensereignisse im Kapitelsystem.
Der **Zugplan** zeigt die Änderungen an Geld und Rohstoffen für jeden Schritt.
Unter **Regelbuch → Infrastruktur → Instandhaltung** findest du die Regeln
für die Versorgung. **Bahnhof und Großbahnhof** sowie **Hafen und Großhafen**
teilen sich jeweils eine Seite. Tippe auf das gewünschte Gebäude, um direkt
zum Abschnitt zu springen. Beim Scrollen ist das Gebäude markiert, dessen
Abschnitt gerade mehr Platz auf dem Bildschirm einnimmt.
**Zentralbank** und **Geschäftsbank** stehen direkt unter der Suche. Die
Zentralbank erklärt die Preisberechnung anhand von drei und fünf Runden.
Die Geschäftsbank zeigt, wie Anleihen funktionieren.
Mit **Aktionen → Verarbeitung** siehst du an jedem eigenen Betrieb die
verbleibenden Läufe. Ein Tipp auf die Zutaten plant einen Lauf ein. In der
Metzgerei teilen sich Fleisch und Fisch das Kontingent. Für Stahl benötigst
du Eisen und Kohle zusammen. **Auto** plant zu Beginn jedes eigenen Zugs
so viele Läufe wie mit den verfügbaren Zutaten im jeweiligen Bereich möglich.
Jeder Lauf lässt sich im Zugplan einzeln ändern.

Für einen Verarbeitungsbetrieb im Einzugsgebiet eines fremden Bahnhofs oder
Hafens brauchst du einen eigenen Standort im passenden Radius. Bei Überlappung
könnt ihr den Betrieb gemeinsam nutzen. Eine Schiene zum fremden Hauptbahnhof
allein reicht dafür nicht. Eroberte Standorte musst du erst wiederaufbauen.
Eine Geschäftsbank am eigenen, erreichbaren Gleis bietet auch außerhalb der
Radien einen Platz für eine Anleihe mit bis zu zwei Runden Laufzeit.

Im **Baumodus** tippst du auf den Bauort und wählst das Gebäude aus. Es steht
sofort im Bauplan. Aufeinanderfolgende Schienen bilden eine Strecke.
Auf einer Strecke dürfen höchstens zwei Wasser-Land-Kanten direkt aufeinander
folgen. Eine Land-Land-Kante oder eine zulässige Eisenbahnbrücke erlaubt
danach wieder zwei Küstenschienen. Die Seewege bleiben davon unabhängig.

Bei einer **Belagerung** zählen nur Gleise, die zu einem anderen eigenen
oder fremden Bahnhof führen. Ein frei endendes Gleis hilft dem belagerten
Standort nicht. Hat er keine Bahnhofsverbindung, genügt ein feindlicher
Panzer auf einer Kante direkt an der Ecke, auch ohne Gleis.

Wer in Runde 1 einen Bahnhof einschließt, erhält ohne Unterbrechung oder
Plünderung zu Beginn von Runde 5 die Siegesmeldung mit Beute und Friedensangebot.
Große Standorte brauchen fünf volle Runden. Der **Hauptbahnhof** bleibt auch
nach sieben vollen Runden erhalten. Der militärische Sieg über eine Hauptpartei
beendet den Krieg. Sie übernimmt die Anleiheschulden der ganzen Siegerseite.
Ein besiegter oder kapitulierender Alliierter verlässt den Krieg ohne
Reparationen und kann derselben Seite nach 15 Runden erneut beitreten.

Bei einer Materiallücke zeigt **Angebote einholen** auch Teilmengen und passende
Tauschangebote. Nach der Gegenzeichnung siehst du den verbleibenden Bedarf.
Mit **Zukauf** kannst du fehlende Waren über den Außenhandel beschaffen.
Im Zugplan klappt ein Tipp auf den Bauplan seine Vorhaben und Zukäufe auf
oder zu. Du kannst einzelne Schritte entfernen, solange die restlichen
Schritte gültig bleiben. Ein Zukauf bleibt als eigene Zeile erhalten.

In der Ansicht **Wirtschaftlich** siehst du die Einzugsgebiete der Bahnhöfe
und Häfen in Spielerfarbe. Die Tönung wird von ×1 über ×2 bis ×3 kräftiger.
Bei mehreren eigenen Anschlüssen gilt der höchste Faktor. Bei mehreren
Spielern zeigt das Feld die Farben nebeneinander. In der Ansicht **Strategisch**
erkennst du Eisen an blauen Spitzen und Lehm an orangefarbenen Schichten.

Unter **Wirtschaftlich → Gebäudeinfo** blendest du die Schilder der Gebäude
ein. Mit **Anzeigen** wählst du in der Gebäudeinfo und in der Verarbeitung
die Gebäudetypen anhand ihrer Symbole aus. Ein Tipp auf eine Geschäftsbank
zeigt ihren Bestand und die Rundenzinsen. Ein weiterer Tipp blendet das
Schild wieder aus. Geschäftsbanken sind anfangs ausgeblendet.

In **Militärisch** zeigen durchgezogene Linien die Frachtrouten zwischen
Häfen. **Wirtschaftlich** zeigt zusätzlich die Wege zu Bohrinseln. Ein Tipp
auf einen Hafen hebt alle ein- und ausgehenden Frachtrouten hervor.
Gemeinsame Abschnitte und Gegenverkehr teilen sich eine Linie.

Für einen Panzertransport wählst du eine Landkante am Zielhafen oder dahinter.
Die Gruppe nutzt offene eigene Frachtrouten in der erlaubten Richtung und
verbraucht zusammen **1 Schweröl je Seekante**. Auf Land einschließlich
der ersten Kante am Zielhafen gelten die üblichen Dieselkosten.

Der **Förster** liefert im Wald Stämme. Der **Schreiner** verarbeitet pro
Lauf einen Stamm zu zwei Brettern. Für Gebäude, Aufwertungen und Schienen
brauchst du Bretter. Beim Laden älterer Spielstände zählt jede Einheit
Holz als ein Brett.

Unter **Landwirtschaft** kannst du auf einer Ebene **Ackerbau** betreiben.
Er liefert je Standortfaktor eine Einheit Getreide.
Die **Windmühle** mahlt je Lauf 1 Getreide zu 2 Mehl.
Die **Bäckerei** verarbeitet je Lauf 2 Mehl zu 3 Nahrung.
Für die Eigenversorgung arbeiten Mühle und Bäckerei im selben Einzugsgebiet
automatisch zusammen. Überschüsse kannst du lagern, handeln oder selbst
weiterverarbeiten.

Die **Brauerei** macht aus zwei Getreide direkt eine Nahrung. Das
**Synthetik-Kohlewerk** verarbeitet einen Stamm zu einer Einheit Holzkohle,
die im Spiel als Kohle zählt. Das **Ziegelwerk** verarbeitet Lehm zu Ziegeln,
das **Stahlwerk** macht aus einem Eisen und einer Kohle zwei Stahl.

Unter **Zugplan → Fixkosten** öffnet ein Tipp auf einen Bahnhof oder Hafen
das Standortmenü. Die **Diesellok** ersetzt je eine Kohle durch zwei Diesel.
Du kannst sofort oder ab der nächsten eigenen Runde umstellen und später
zur Dampflok zurückwechseln. Nahrung und Schweröl bleiben unverändert.

Im selben Menü kannst du für **2 Stahl** einen **Lastkraftwagen** bauen
und einem Betrieb außerhalb der Einzugsgebiete zuweisen. Jeder Lkw bedient
genau einen Betrieb mit Faktor 1. Das erste Feld und jedes weitere Landfeld
kosten je Runde 1 Diesel. Beim Wechsel von Gebirge zu Gebirge kostet das
betretene Feld 3 Diesel. Der günstigste Landweg zählt. Beendest du die Fahrt,
kannst du den Lkw am selben Standort erneut einsetzen.

Unter **Bauen → Frachter & Öl** findest du deine Häfen, freie Frachter und
Liegeplätze. Wähle den Heimathafen in der Liste oder direkt auf der Karte.
Mit **Frachter bauen** planst du für zwei Stahl ein Schiff. Du kannst es
noch im selben Bauplan einsetzen.

- **Seeweg** – Wähle am Heimathafen **Frachter einsetzen** und dann einen
  zweiten eigenen Hafen über **Ziele** oder auf der Karte.
- **Hafen über See** – Tippe nach **Frachter einsetzen** auf eine erreichbare
  freie Küstenecke. Du bezahlst den Hafenbau und brauchst dort keine Schiene.
- **Bohrinsel** – Wähle unter **Frachter & Öl → Bohrinseln** ein freies
  Wasserölvorkommen. Die Karte springt zum Bauplatz. Tippe auf **Bohrinsel**.
  Bohrinsel, Bohrturm, Raffinerie und Synthetik-Raffinerie kosten jeweils 5 Stahl.
  Globus und Amerika haben in neuen Partien ebenfalls Wasseröl.
  Bestehende Spielstände behalten ihre Vorkommen.
- **Ölabholung** – Wähle am Heimathafen **Frachter einsetzen → Ziele →
  Bohrinseln** und die eigene Bohrinsel. Alternativ kannst du direkt an der Bohrinsel einen Hafen
  für den **Ölauftrag** wählen. Die Abholung beginnt im nächsten eigenen Zug.

Übernimm den Bauplan in den Zugplan. Seewege und Ölaufträge teilen sich die
Liegeplätze. Ein Hafen bietet einen Platz, ein Großhafen zwei. Ab dem
Folgezug braucht ein Hafen je **1 Nahrung, Kohle und Schweröl**, ein Großhafen je **2**.
Bahnhof, Großbahnhof und Hauptbahnhof brauchen je **1, 2 bzw. 3 Nahrung und Kohle**.
Unter **Vorräte** siehst du die voraussichtlichen Fehlmengen je Rohstoff für den nächsten Zug.

Tippe im Baumodus eine bestehende Schiene an und wähle **Abriss**. Für eine intakte
Schiene erhältst du 60 % des aktuellen Marktwerts von Brett und Stahl in Mark.
Fehlt ein Marktpreis, zeigt die Vorschau eine Erstattung von null an.

Im WLAN-Spiel findest du **Bohrinsel**, **Ölauftrag einrichten** und
**Seeweg einrichten** unter **Marktplatz → Gebäude wählen**, sobald der
Host die jeweilige Aktion anbietet. Einen Seeweg kannst du an beiden Häfen
auswählen.

Für **Import und Export** brauchst du im gewählten Bereich mindestens einen
freien, versorgten Seehafen. Setzt du unter **Fixkosten** die Instandhaltung
aus, entfallen seine Hafenpunkte. Ein Hafen zählt einen Punkt, ein Großhafen
zwei. Je mehr Punkte du hast, desto geringer sind der Aufschlag beim Import
und der Abschlag beim Export.

Über **Handel → Inlandsbilanz** erreichst du den Marktplatz. **Angebote einholen**
zeigt offene Angebote für den Rohstoff und die von jedem Bot akzeptierten Mengen
für Kauf oder Verkauf. Zur Auswahl stehen die Wunschmenge, ein Stück und die
größte handelbare Menge, soweit möglich. Die Auswahl übernimmt Menge und Gesamtpreis
in den Entwurf. Ein Bot antwortet direkt auf deine Anfrage.
Du kannst einen Gegenvorschlag
prüfen und unterschreiben, ändern oder ablehnen. Mit **Später** lässt du einen
Bot weiterspielen und kannst den Vertrag über **Bots** erneut öffnen. Vor
Zugende wirst du einmal erinnert. Direkte Bot-Angebote verfallen mit dem
Zug des Bots, öffentliche Angebote erst am Rundenende.

Unter **Handel → Handelsurkunden** kannst du nach Art, Rohstoff und Runde
filtern. Beim Tausch zählen beide Warenkörbe. Jeder Import und Export hat
einen eigenen Beleg zum tatsächlichen Gesamtpreis. Änderbare Geschäfte sind
mit **Im Zugplan** gekennzeichnet. Bei älteren Spielständen werden die
Einzelbelege aus den vorhandenen Handelsereignissen rekonstruiert.

Bei Bot-Angeboten zählt der auf Cent gerundete Stückpreis. Im Außenhandel
zählt die Gesamtmenge je Rohstoff im Zugplan, getrennt nach Import und Export.
Die **Anzahlbilanz** zeigt die Mengen je Runde, die **Preisbilanz** die bisher
geflossenen Mark je Rohstoff.

Die Diagramme vergleichen alle Spieler. Unter **Eigenkapital** siehst du den
Marktwert und den aktuellen Gebäudebestand. Unter **Fremdkapital** kannst du
die Sondervermögen aller Anleihen oder nur die bei Banken bzw. Mitspielern
anzeigen. Die an die Zentralbank geflossenen Zinsen findest du unter
**Währungspolitik**.

Die **Preisinflation** bestimmt den Leitzins. Die Zentralbank
gewichtet die prozentuale Preisänderung jedes Rohstoffs
in jeder Runde mit dessen Menge im festen Warenkorb. Sie teilt die Summe
der Produkte durch die Summe der Gewichte aller verfügbaren Vergleiche.
Unter **Wirtschaft → Zentralbank** stellst du bei der Gründung die Zahl
der Runden ein. Voreingestellt sind fünf. Nach drei Runden zählen alle
Vergleiche aus diesen drei Runden. Fehlt ein Preis, entfällt nur der
betroffene Vergleich. Unter **Währungspolitik**
kannst du mit **Warenkorb · Rundenänderung** auch einzelne Preissprünge
und die Zwischenstände der laufenden Runde sehen.

Bei Ausgabe und Neuverschuldung darf der Nennwert einer Bankanleihe
höchstens **10 % deines Marktwerts zu Zugbeginn** betragen. Unter
**Fremdkapital** siehst du auch den Marktwert nach dem aktuellen Zugplan.
Neue Bauten erhöhen die Bankgrenze erst zu Beginn deines nächsten Zugs.

Unter **Fremdkapital → Angebote einholen** siehst du die Kaufpreise und
Rundenzinsen aller interessierten Bots für deine neue Anleihe und für jedes
weiterverkäufliche Papier in deinem Besitz. Für eine neue Ausgabe kannst
du Wunschbetrag und Laufzeit ändern. Ein leeres Betragsfeld zeigt das
Höchstgebot jedes Bots. Bei neuen Anleihen bestimmt jeder Bot seinen Zins
aus Leitzins, Laufzeit, tatsächlichem Kaufbetrag und deiner Bonität. Im
Angebot siehst du die einzelnen Aufschläge in Prozentpunkten. Mehr freies
Geld und ein höherer Marktwert verbessern die Konditionen. Offene Schulden
und ein kürzlicher Schuldenstrich erhöhen den Zins. Beim Weiterverkauf
bleibt der vereinbarte Zins erhalten.
Die Angebote sind Alternativen. Erst deine Unterschrift übernimmt einen
Vertrag in den Zugplan und verringert das verfügbare Geld des Käufers.

Die Debug-Variante für Tabletproben wird mit
`./gradlew :apps:android:assembleDebug -Pgeraetetest=true` gebaut. Im Launcher heißt
sie **Geldstandard Live**. Sie hat die eigene Paketkennung `de.teutonstudio.zentralbank.mk3test`
und speichert ihre Partien getrennt von der regulären App. Die [Live-Vorschau](docs/UI_VORSCHAU.md)
übernimmt Layoutänderungen im laufenden Spiel. Hinweise zu [Spielregeln und Tests](docs/UMBAU_MK3.md).

## Bauen und testen

Der reguläre Build von **Geldstandard** behält die Paketkennung
`de.teutonstudio.zentralbank` und damit den Zugriff auf bisherige Spielstände.
Für eine separate Installation mit der Paketkennung `de.teutonstudio.geldstandard` verwende
`./gradlew :apps:android:assembleDebug -Pgeldstandard=true`. Die APK liegt unter
`apps/android/build/geldstandard/outputs/apk/debug/android-debug.apk`.

```bash
# alle JVM- und Android-Unit-Tests
./gradlew test

# Android-Debug-APK
./gradlew :apps:android:assembleDebug

# einzelne Server- und Simulationstests
./gradlew :apps:server:test
./gradlew :tools:simulation:test

# Modulgrenzen ohne vollständigen Build prüfen
./gradlew architekturPruefen
```

Quellpfade und JVM-Klassennamen verwenden ASCII (`ae`, `oe`, `ue`, `ss`), damit
Android Studio und Gradle auch unter einer C-Locale dieselben Dateien finden.
Deutsche Texte bleiben UTF-8. `buildDateinamenPruefen` kontrolliert die Quellpfade
vor der Kompilierung. `-Dfile.encoding=UTF-8` allein korrigiert unter Linux nicht
die vom Betriebssystem übernommene Dateinamenkodierung.

Falls ein älterer Build noch Dateien wie `Geschäftsbank.class` enthält, einmal
mit UTF-8-Locale bereinigen. Der anschließende Build muss auch unter `LC_ALL=C`
funktionieren:

```bash
LC_ALL=C.UTF-8 ./gradlew :apps:android:clean
LC_ALL=C ./gradlew :apps:android:assembleDebug :apps:android:testDebugUnitTest --no-daemon
```

## Server starten

Der Server speichert standardmäßig versionierte JSON-Dateien unter
`.data/games`. Für kurzlebige Entwicklungsläufe kann `--memory` verwendet werden.

```bash
./gradlew :apps:server:run --args="--port 8080 --data .data/games"
```

Anschließend antwortet `GET http://127.0.0.1:8080/health`. Die Spiel-API liegt
unter `/api/v1/games`.

## Web-Client starten

```bash
cd apps/web
npm ci
npm run build
npm start
```

Die API-Basis-URL kann im Browserformular geändert werden und wird lokal im
Browser gespeichert.

## Spielstände und Lebensräume auf Android

Unter **Spielstände** wählst du eine lokale Partie aus. **Weiter** lädt
den letzten Stand. Mit **Runde laden** wählst du den Beginn einer vorhandenen
Runde. Die App öffnet dafür eine neue Partie mit der bisherigen Besetzung
und dem Verlauf bis zu diesem Zeitpunkt. Der ursprüngliche Spielstand bleibt
erhalten. Runde 0 beginnt vor der Startaufstellung, Runde 1 direkt danach.

**Exportieren** speichert die Auswahl als JSON-Datei. Ein Spielstand enthält
auch die Karte, private Entwürfe und gegebenenfalls Passwortprüfwerte.
Bewahre die Datei vertraulich auf. Unter **Lebensräume** kannst du eigene
Karten und Vorlagen ohne das private Referenzbild des Editors exportieren.

Mit **Importieren** öffnest du die Datei im passenden Menü. Die App wählt
den neuen Spielstand oder die neue eigene Karte anschließend aus. Vorhandene
Einträge bleiben erhalten. Der Import unterstützt Dateien bis 32 MiB und
Lebensräume mit einem Kartenradius bis 256.

## Lokale Bot-Mitspieler

„Schnellspiel“ im Android-Hauptmenü startet direkt eine lokale Partie mit
einem Menschen und zwei bis sechs Bots. Karte, Kartengröße und Bot-Profile
werden automatisch gewählt. Die eigene Startaufstellung bestimmst du auch im
Schnellspiel selbst. Bots setzen ihre Gebäude nach denselben Regeln. Der
Startwert wird mit dem Spielstand gespeichert. Die manuelle Einrichtung öffnet sich über „Partie gründen“.

Bei der Android-Spielanlage können Plätze als Mensch oder Bot eingerichtet werden.
Drei bis sieben Spieler; auch ausschließlich Bots mit der Einstellung
„Nur Bots (Zuschauen)“. Bot-Profile: vorsichtig,
wirtschaftsorientiert und aggressiv. Im Spiel zeigt die Bot-Leiste den Fortschritt
und bietet Pause/Fortsetzen sowie Antworten auf Bot-Handelsangebote an.

Pausiert ein Bot im regulären Einzelzug, kannst du über **Bots → Zugplan öffnen**
freie Schritte bearbeiten und mit **Abschluss prüfen → Zug beenden** den Zug
selbst abschließen. Verträge im Zugplan lassen sich mit einem von beiden
Parteien unterschriebenen Rückabwicklungsvertrag aufheben. Danach spielen
die Bots automatisch weiter. Mit **Bots → Fortsetzen** überlässt du dem Bot
auch den laufenden Zug.

Regeln und technische Details: [Bot-Mitspieler](docs/BOT_SPIELER.md),
[Artikelabgleich](docs/REGELWERK_ABGLEICH.md). Mit Regelversion `4.2.0-mk2`
sperren offene Waffenstillstandsangebote den laufenden Zug bis zur Annahme,
Ablehnung oder Rücknahme. Partien aus `4.1.0-mk2` können fortgesetzt werden.
Ältere, inkompatible Spielstände bleiben in der Übersicht mit Versionshinweis sichtbar.

## Zugplanung

Ab Regelversion `5.2.0-mk3` gibt es nach Runde 0 einen Zug pro Spieler.
Unter **Fixkosten** ist jeder Bahnhof und Hafen automatisch eingeplant.
Entfernst du den Haken einer Standortzeile, entfallen für diesen Zug der
Bedarf, die Abbauerträge und die Verarbeitung am Standort. Die Einträge
bleiben ausgegraut und zählen weder in der Vorschau noch beim Abschluss.
Eigenversorgung und freie Produktion teilen sich das Kontingent eines
Felds. Mehrere automatische Läufe sind möglich, soweit das Kontingent reicht.

Auch freie Schritte kannst du einzeln abwählen. Die Filter **Alles**,
**Geplant** und **Ungeplant** zeigen alle Einträge, die aktiven oder nur
die ausgegrauten. **Gruppieren** ordnet die Anzeige nach Zone, Aktivität
oder Rohstoffen. Die Ausführungsreihenfolge bleibt erhalten. Setzt du den Bau
einer Verbindung aus, rechnet der Zugplan die getrennten Bereiche wieder
einzeln ab. Fällige Zahlungen bleiben verbindlich.

Getrennte Bereiche planen mit eigenen Rohstoffen und einem gemeinsamen
Geldkonto. Geplante Verbindungen führen ihre Bestände sofort zusammen.
Der Abschluss prüft alle Bereiche, Reservierungen und Lagerplätze und bucht
den Zug in einem Schritt. Zwischenzeitliche Fehlbeträge sind erlaubt.

## Lagerwirtschaft und Kartenorientierung

Neue Partien mit Regelversion `4.3.0-mk2` beginnen mit 80 Lagerplätzen am
Hauptbahnhof. Ein gebautes Lager fasst 40 weitere Einheiten beliebiger
Rohstoffe. Im Zugplan können Spieler Lager bauen oder
Überschüsse exportieren. Fehlt für einen Überschuss eine Exportmöglichkeit,
können sie ihn entsorgen. Im Zugplan zeigt der Verlagerungsbericht die Route
und die Gebühr von 0,1 % je Schienenkante und 1 % je Frachtroute.

Der Karteneditor speichert feste Himmelsrichtungen oder einen Nord- bzw.
Südpol. Die Karte „Globus“ verwendet den Nordpol in der Brettmitte. Der
eurasisch-afrikanische Doppelkontinent verwendet feste Himmelsrichtungen.
Ältere Partien laufen mit ihren bisherigen Lagerregeln weiter.

## Simulation und Trainingsdatenexport

```bash
./gradlew :tools:simulation:run --args="--spiele 2 --seed 42 --max-entscheidungen 500 --spieler sicherheit --karte kleine-wirtschaft-v1 --ausgabe build/simulation"

# separater Massentest mit 1.000 deterministischen Partien
./gradlew :tools:simulation:massentest

# vollständige Zielkonfigurationen (je 10.000 Partien)
./gradlew :tools:simulation:massentestFriedlich10000
./gradlew :tools:simulation:massentestKrieg10000

# Agentenliga und Kotlin-ONNX-Smoke-Test
./gradlew :tools:simulation:liga
./gradlew :tools:simulation:onnxSmoke
```

Die CLI schreibt `episoden.jsonl` und `statistik.json` in den Ausgabeordner.
`--episodes`, `--max-steps` und `--output` bleiben als kompatible englische
Aliase verfügbar.

Die Ausgabe ist Episodenformat 2 als JSONL und kann ohne duplizierte Kotlin-Regeln
mit der Python-Brücke gelesen und trainiert werden. Für einen dauerhaft laufenden
Mehrumgebungsworker steht `./gradlew :tools:simulation:worker` bereit.

```bash
cd tools/ai-python
python -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python -m fiat_ai.train build/data/episoden.jsonl \
  --checkpoint build/model/model.pt --epochs 1 --seed 42
.venv/bin/python -m fiat_ai.export_onnx build/model/model.pt \
  --output build/model/spieler-ki-v1.onnx \
  --manifest build/model/manifest.json
```

Die v1-Architektur ist in [`docs/SPIELER_KI_MODELL_V1.md`](docs/SPIELER_KI_MODELL_V1.md)
zusammengefasst. Beobachtung, Aktionsraum, Episoden, Worker und Krieg besitzen
eigene Dokumente unter `docs/`.
