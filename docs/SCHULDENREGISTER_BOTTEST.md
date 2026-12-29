# Schuldenregister und Kreditprüfung im Kapitelspiel

Die neuen Regeln lassen den Wechsel in den Fiatstandard in allen 32 Vergleichspartien unverändert. Im Belastungstest sinkt die Summe der ausgegebenen Bankanleihen um **32,9 %**. Der höchste gleichzeitig offene Betrag pro Partie verändert sich dagegen kaum. Die Begrenzung wirkt in diesem Szenario hauptsächlich bei wiederholter Kreditaufnahme.

## Vergleich über 200 Runden

Für jede Variante starteten die gleichen Schnellspiele mit den Startwerten 1 bis 31 und 42. Jede Partie lief mit Bots, einer Prüfung der Goldbilanz nach jeder Runde und einem Wiederaufbau aus den gespeicherten Ereignissen. Die Einzelwerte stehen in [der Ergebnistabelle](SCHULDENREGISTER_BOTTEST.csv).

**Normaler Spielverlauf.** Die Kapitelbots nehmen von sich aus keine Bankanleihen auf. Mit und ohne Kreditprüfung erreichten 30 Partien den Fiatstandard, im Median nach 49 abgeschlossenen Runden. Die Startwerte 8 und 10 verblieben im Goldstandard. Die übrigen wechselten nach 30 bis 181 Runden. Bankanleihen stehen erst nach der Reform zur Verfügung.

**Belastungstest.** Nach jeweils zehn abgeschlossenen Runden im gesamten Spiel fragt jeder bereits im Fiatstandard spielende Bot zu Zugbeginn bei seiner ersten verfügbaren Geschäftsbank einen Kredit an. Er verlangt 10 % seines Gebäudewerts für fünf Runden. Früher konnte er 0 % Zinsen wählen. Jetzt akzeptiert er das Bankangebot bis zur gewünschten Höhe, auch wenn es kleiner ausfällt. Die Bots erhalten kein zusätzliches Startgeld und keine Anweisung zur Investition des Geldes. Die Abfragen nutzen den normalen Buchungsweg. Die Vergleichsgruppe hat in jedem Spiel dieselbe Anzahl Anfragen.

| Messwert über 32 Partien | Alte Regeln | Erste Prüfung ohne Zinsreserve | Mit Zinsreserve |
|---|---:|---:|---:|
| Anfragen | 1.476 | 1.476 | 1.476 |
| Voll bewilligt | 1.476 | 1.163 | 1.108 |
| Gekürzt | 0 | 0 | 54 |
| Abgelehnt | 0 | 313 | 314 |
| Insgesamt ausgezahlt | 41.022,55 M | 28.541,75 M | 27.537,87 M |
| Median der höchsten offenen Kreditsumme je Fiatpartie | 84,40 M | 84,40 M | 84,40 M |
| Partien mit Zahlungsrückstand | 0 | 26 | 0 |
| Offene Anleihen nach 200 Runden | 0 | 55 | 0 |
| Summe der Spielerguthaben am Ende | 3.931,22 M | 4.438,95 M | 2.542,47 M |

Die Summe der Auszahlungen zählt auch Kredite, deren Nennwert später wieder getilgt wird. Sie misst den Kreditumsatz. Die Differenz der Spielerguthaben bei den beiden vollständig zurückgezahlten Varianten beträgt **1.388,75 M**. Im Belastungstest mit Zinsen haben bei den Startwerten 3, 25, 29 und 42 am Ende alle Spieler zusammen 0 M. Das ist ein Hinweis auf knappe Liquidität bei ständig wiederholter Kreditaufnahme ohne gezielte Investitionen. Aus diesem Versuch lässt sich keine allgemeine Inflationswirkung ableiten.

Die erste Prüfung ließ Kreditnehmer mit gutem Warenertrag immer wieder Geld aufnehmen, auch wenn sie die Zinsen nicht mehr bezahlen konnten. Die zusätzliche Prüfung verlangt deshalb bei der Ausgabe genug freies Guthaben für die Zinsen der gesamten Laufzeit. Sie blockiert das Guthaben nicht. Wer es später ausgibt, kann weiter in Verzug geraten.

## Was die Geschäftsbank prüft

- Zu Zugbeginn werden intakte fertige Bauten zu den Marktpreisen ihrer Baurohstoffe bewertet. Unbekannte Preise gehen mit null ein. Guthaben und Kreditauszahlungen erhöhen den Sachwert nicht.
- Die Bank verrechnet Forderungen und Gegenschulden je Vertragspartner. Vom positiven Rest zählen je nach Bonität 90, 75, 50, 20 oder 0 %. Dafür bewertet die Bank den Schuldner nur anhand seines Sachwerts, seiner Schulden und Ausfälle. Das verhindert eine rekursive Bewertung von Kreditketten. Forderungen an ausgeschiedene Spieler zählen nicht.
- Bei der Verschuldung zählen alle noch offenen Nennwerte in voller Höhe. Das gilt für sämtliche Filialen, private Gläubiger und frühere Goldverträge zum Goldpreis. Eine neue Bankanleihe ist auf 10 % des Marktwerts begrenzt, die Gesamtverschuldung nach Ausgabe auf 40 %. Bei 2.000 M Marktwert und 700 M Schulden bleiben somit höchstens 100 M.
- Der Schuldendienst darf die Hälfte des durchschnittlichen Ertrags der letzten fünf verfügbaren Züge nicht übersteigen. Die Warenbilanz im Fiatstandard berücksichtigt Produktion, Zutaten, Standortverbrauch und Diesel. Anfangs fließen noch verfügbare Ertragsaufzeichnungen aus dem Goldstandard ein. Die kalkulatorische Tilgungsrücklage entspricht pro Runde dem Nennwert geteilt durch die verbleibenden Runden. Private Einmalzinsen zählen zum Rückzahlungsbetrag. Bei Fälligkeit zählt der volle Betrag.
- Von der niedrigeren Summe aus aktuellem Guthaben und Guthaben zu Zugbeginn werden fällige Zahlungen und bereits zugesagte künftige Zinsen abgezogen. Der Rest muss für die Zinsen der neuen Anleihe reichen. Die Bank prüft Betrag, Platz, Laufzeit und Zinssatz erneut bei der Buchung.
- Zum nichtnegativen Leitzins kommen 0,1 Prozentpunkte pro Laufzeitrunde und ein Risikoaufschlag. Vor der neuen Ausgabe gelten unter 10 % Schuldenquote 0,5 Prozentpunkte, ab 10 % ein Punkt, ab 20 % zwei und ab 30 % vier Punkte. Jeder frühere Ausfall verschlechtert die Einstufung um eine Stufe bis höchstens „Kritisch“. Beträge für Rundenzins und Rücklage werden jeweils auf den nächsten Pfennig aufgerundet.
- Der erste Zins wird am Ende der Folgerunde fällig. Bei vorzeitiger Tilgung entfallen künftige Zinsen. Unbezahlte Verträge bleiben offen, werden erneut zur Zahlung vorgelegt und sperren neue Bankanleihen bis zur Begleichung. Ein fortlaufender Rückstand zählt nur einmal. Die Gläubiger erhalten keine fremden Vertragsdetails.
- Spieler können weiterhin eigene Konditionen vereinbaren. Früher ausgegebene Anleihen behalten ihren einmaligen Zins. Für private Forderungen, Filialwechsel, manipulierte Angebote und Zahlungsausfälle gibt es eigene Fachtests. Die Bots im Belastungstest vergeben keine Privatkredite.

## Vergleich wiederholen

```bash
./gradlew :tools:simulation:installDist
for seed in {1..31} 42
do
  tools/simulation/build/install/simulation/bin/simulation --kapitel "$seed" 200
  tools/simulation/build/install/simulation/bin/simulation --kapitel-bank "$seed" 200
done
```

Die Befehle testen den aktuellen Spielkern. Die Vergleichswerte der früheren Fassungen wurden vor den jeweiligen Änderungen mit separat gesicherten Builds ermittelt. Die letzte Protokollzeile enthält die Geldbeträge in Pfennig und die Zahl der abgeschlossenen Runden bis zur Reform.
