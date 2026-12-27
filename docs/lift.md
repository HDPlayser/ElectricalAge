# Elektrischer Aufzug

## Beispiel mit 2 × 2 Blöcken Fahrfläche

Baue oben und unten je einen geschlossenen Ring aus Schachtrahmen (Lift frame). Verbinde die Ecken mit vier durchgehenden Pfosten aus demselben Block. Die Seitenflächen dürfen offen bleiben. Für eine freie Fahrfläche von 2 × 2 Blöcken misst jeder Ring außen 4 × 4 Blöcke.

    F F F F
    F . . F
    F . . F
    F F F F

Klicke mit der Wrench auf einen beliebigen Rahmenblock. Das Transportgerüst passt sich automatisch an die Innenmaße an. Das Bedienfeld öffnet sich auch ohne Türen. Dort kannst du die Bauart der Kabine wählen. Für die Fahrt brauchst du Türen an mindestens zwei verschiedenen Höhen.

Ein Beispiel verwendet einen unteren Ring bei Y=63, einen oberen bei Y=80 und zwei Türen mit Unterkanten bei Y=64 und Y=72. Baue zwischen den Pfosten pro Zugang ein gefülltes Rechteck aus Lift sliding door, etwa zwei Blöcke breit und drei hoch. Trenne unterschiedliche Türflächen durch mindestens eine Reihe anderer Blöcke oder Luft. Lass oberhalb der höchsten Haltestelle Platz für das Dach und den Motor.

Die beiden 800-V-Anschlüsse sitzen an den markierten Nordwestecken des unteren und oberen Rings (kleinstes X und Z). Beide Anschlüsse bilden ein durchgehendes Netz. Verbinde einen davon mit 800 V. Die Leistungswerte stehen in der Mod-Config unter balance.lift.runningWatts und balance.lift.standbyWatts.

## Verkleidung und Licht

Jede Haltestelle erhält automatisch eine Edelstahlverkleidung. Sie deckt neben dem Durchgang je einen Block und über der Tür eine Reihe ab. Lass die tragenden Pfosten stehen. Der Ruftaster sitzt mittig auf der linken Blende. Die Verkleidung ersetzt keine Blöcke der Welt.

Die Deckenleuchte fährt mit der Kabine. Bei Stromversorgung hat sie Lichtstärke 15, beim Stromausfall wechselt sie auf rotes Notlicht mit Lichtstärke 8. Das rote Licht ist an der Leuchte sichtbar. Die Lichtausbreitung in der Welt folgt Minecrafts Blocklicht.

## Fassaden und Blockvorlagen

Klicke mit einem Block auf die gewünschte Seite eines Rahmenblocks. Nur diese Fläche erhält die Fassade. Mit leerer Hand entfernst du sie per Rechtsklick. Mit gedrückter Umschalttaste kannst du normal weiterbauen. Die Fassaden und Vorlagen bleiben beim Abbau erhalten, wenn du den Rahmen am selben Ort in derselben Dimension wieder aufbaust.

Öffne mit der Wrench das Bedienfeld. Die linke Seite zeigt die Etagen von oben nach unten. Der türkise Marker folgt der Kabine. Wähle eine Zeile direkt, mit den Pfeilen oder dem Mausrad. Die Zahl rechts ist die Y-Höhe.

Wähle unten einen Block im Inventar und klicke dann auf eine oder mehrere Flächen. N, S, W und O bezeichnen die Kabinenwände. Der Pfeil nach unten bezeichnet den Boden, der Pfeil nach oben die Decke. Glas erzeugt eine durchsichtige Scheibe. Das abgesetzte Feld „Etage“ gilt für alle Türverkleidungen der ausgewählten Höhe. Die Vorlagen werden sofort kopiert, der Gegenstand bleibt im Inventar. Leere ein Feld per Rechtsklick, um die Standardoberfläche wiederherzustellen. Ohne Etagenvorlage wird Edelstahl verwendet.

## Maße und Fahrverhalten

Die Kabine ist so hoch wie die höchste aktive Tür, üblicherweise mindestens drei Blöcke. Der obere Rahmen begrenzt die Höhe. Bleiben weniger als zwei Blöcke Innenhöhe, fällt die betroffene Etage aus. Bei einer höheren Tür bleibt der Bereich über der Kabinendecke verschlossen.

Bei 20 Spielticks pro Sekunde erreicht die Kabine bis zu 3,6 Blöcke pro Sekunde. Die Türen brauchen jeweils 1,5 Sekunden zum Öffnen und Schließen. Nach dem Öffnen warten sie fünf Sekunden. Ein Spieler oder Mob in der Lichtschranke startet diese Wartezeit nach dem Freigeben erneut.

## Bedienung

- Rechtsklick auf den Ruftaster links oder die Tür ruft den Aufzug. Die Etagen der aktuellen Fahrtrichtung werden zuerst bedient.
- Klicke in der Kabine direkt auf eine Taste am diagonal montierten Panel in der Südostecke. Beim Anvisieren erscheint der vollständige Name.
- Mit der Wrench öffnest du die Einstellungen. Die Pfeile wechseln die Etage. Trage ein Kürzel und optional einen Namen ein und wähle den Kabinentyp. Speichere die Änderungen.
- Neue Türflächen erkennt der Aufzug im Stillstand bei geschlossenen Türen. Öffne das Bedienfeld danach erneut, um die neuen Halte zu benennen. Beim Entfernen eines Rahmen- oder Türblocks wird die Anlage deaktiviert. Baue sie anschließend wieder zusammen.
- Ohne Strom hält die Kabine an. Öffne bei Bedarf die Dachluke in der Nordwestecke per Rechtsklick. Klettere zur Wartungsleiter. Entriegle die Tür von der Schachtseite aus mit Umschalt-Rechtsklick. Nach dem Ausstieg aller Personen öffne mit der Wrench das Bedienfeld und löse die Sicherheitsbremse über die Freigabetaste.

## Prüfung im Spiel

1. Prüfe unten und oben die elektrische Verbindung sowie 40 W im Stand und 8 kW während der Fahrt bei Nennspannung.
2. Rufe eine Gegenetage und blockiere beim Schließen kurz den Durchgang. Alle Türen der Etage müssen erneut öffnen.
3. Teste mit zwei Spielern und einem losen Item das Springen, Bremsen und die Bedienung während der Fahrt.
4. Trenne die Stromversorgung zwischen zwei Halten. Prüfe das Notlicht und den automatischen Neustart einmal ohne und einmal mit geöffnetem Notausstieg. Nach dem Öffnen muss die Freigabe erforderlich bleiben.
5. Lade die Welt neu und prüfe Etagen, Beschriftungen, Rufliste und beide Anschlüsse.
