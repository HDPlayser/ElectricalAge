# LED-Streifen und Advanced PLC

Jeder Streifen hat 16 einzeln steuerbare RGB-Pixel. Verlege die Streifen wie Kabel auf Boden, Wand oder Decke. Die Reihe darf um Ecken führen. Pro Controller sind bis zu 64 Streifen mit zusammen 1024 Pixeln möglich.

## Schwebende LED-Röhren

Setze die erste **LED Tube** an einen Block auf der gewünschten Höhe. Den Hilfsblock kannst du anschließend entfernen. Klicke mit einer weiteren Röhre auf die Stirnseite, um die Reihe waagerecht zu verlängern. Das Gehäuse ist vier Pixel breit und vier Pixel hoch. Die Leuchtfläche zeigt nach unten.

Setze den normalen **LED Controller** direkt an das Ende der Reihe. Er richtet sich zur Röhre aus und erscheint als graues Endstück. Wähle im Controller den Versorgungskanal und aktiviere für eine durchgehende Leuchtfläche den Diffusor. Fernbeleuchtung, Abstrahlwinkel, Leistung und PLC-Pixel funktionieren wie beim Streifen.

## Anschlüsse

| Markierung am Controller | Anschluss |
| --- | --- |
| Weiß | Erster LED-Streifen der Reihe |
| Orange | Stromversorgung mit 240 V |
| Violett | PLC Data Cable zu einem Port der Advanced PLC. Eine der beiden Seiten verwenden. |

Drehe den Controller mit dem Schraubenschlüssel. Bei 240 V benötigt ein vollständig eingeschalteter Streifen standardmäßig 4 W. Die maximale Leistung pro Streifen und die Helligkeit lassen sich am Controller einstellen. Unter 180 V erlöschen die LEDs. Ein angeschlossenes Stromkabel hat Vorrang vor der Funkversorgung.

Für Funkbetrieb den orangefarbenen Anschluss frei lassen. Der Controller verwendet zunächst den Kanal `Default channel` der Lamp Supply. Im LED-Controller unter **Kanal** den Namen aus der Lamp Supply eingeben. Eingabe mit **Enter**, Klick außerhalb des Feldes oder Schließen des Fensters speichern. Alternativ funktioniert weiterhin ein Rechtsklick mit einem entsprechend benannten Namensschild.

Bewege den Mauszeiger nach dem Speichern über das Kanalfeld. **Connected to** zeigt eine aktive Lamp Supply in Reichweite an. **Disconnected** erscheint auch bei direkter Kabelversorgung. Die tatsächliche Spannung steht unter den elektrischen Messwerten.

Ohne PLC genügt ein Rechtsklick mit leerer Hand auf den Controller. Die drei Farbregler bestimmen die gemeinsame Farbe aller Pixel. Der Controller speichert die Farbe auch bei Verwendung der PLC.

## Herstellung

Alle vier Rezepte sind formlos.

- **PLC Data Cable** aus einem Signalkabel und einem magentafarbenen Farbstoff
- **LED Controller** aus einem PLC Data Cable und einem Signalprozessor
- **LED Strip** aus einem PLC Data Cable und einer 120-V-LED-Lampe
- **LED Tube** aus einem LED Strip, einem Eisenbarren und einer Glasscheibe

## Programmieren

Verbinde einen Port A bis D der [Advanced PLC](advanced-plc-unit.md) über ein PLC Data Cable mit dem Controller. Der Editor zeigt am Port **LED** und die Pixelanzahl. Halte Datenleitung und Streifenreihe frei von Abzweigungen und Ringen. Das PLC Data Cable überträgt ausschließlich Daten.

Pixel 0 liegt direkt am Controller. Der erste Streifen umfasst 0–15, der zweite 16–31. Verwende für Rot, Grün und Blau ganze Zahlen von 0 bis 255.

- `setLedPixelOf(A, pixelNo, r, g, b)` ändert nur das angegebene Pixel.
- `clearLedOf(A)` schaltet alle Pixel an A aus. Die PLC behält die Kontrolle.
- `setLedOf(A, r, g, b)` färbt die gesamte Reihe an A.

Dieses Programm markiert das erste und letzte Pixel des ersten Streifens. Ein Signal an B schaltet die Reihe aus, ein sinkender Pegel stellt die Farben wieder her.

```js
setLedOf(A, 0, 0, 32);
setLedPixelOf(A, 0, 255, 0, 0);
setLedPixelOf(A, 15, 0, 255, 0);
AttachEventHandler(B, value => {
    if (value >= 0.5) {
        clearLedOf(A);
    } else {
        setLedOf(A, 0, 0, 32);
        setLedPixelOf(A, 0, 255, 0, 0);
        setLedPixelOf(A, 15, 0, 255, 0);
    }
});
```

Bis zum ersten gültigen Befehl gilt die gespeicherte Controllerfarbe. Bei Programmstopp oder Trennung der Datenleitung kehrt sie nach wenigen Simulationstakten zurück. Ohne Versorgung bleibt die Reihe dunkel. Bei Rückkehr der Versorgung erscheint der aktuelle Sollzustand.

Bei ungültigen Werten oder fehlender Verbindung erscheint eine Meldung im PLC-Log. Ein fehlerhafter Befehl ändert keine Pixel. Nach dem Wiederverbinden ein einmalig ausgeführtes Startprogramm mit **Strg+S** neu starten.
