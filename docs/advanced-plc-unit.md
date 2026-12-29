# Advanced PLC Unit

Mit der Advanced PLC Unit lassen sich vier Anschlüsse einzeln oder als Bus verwenden. Für das formlose Rezept einen Signalprozessor, ein Signal-Buskabel und einen einfachen Schaltkreis kombinieren. Die PLC benötigt im Betrieb kein Redstone im Inventar.

## In einer Minute zum ersten Programm

1. Einen Sensor an den roten Anschluss A und eine Lampe an den schwarzen Anschluss D anschließen. Für beide reicht ein normales Signalkabel.
2. Die PLC mit Rechtsklick öffnen. Diesen Code einfügen und mit **Strg+S** starten.

```js
AttachEventHandler(A, value => {
    digital(D, value >= 0.5);
});
```

3. Ab der halben Signalspannung schaltet die Lampe ein. Für einen proportionalen Ausgang die Zeile durch `analog(D, value);` ersetzen.

## Text bearbeiten und speichern

**Strg+S** speichert auch unvollständigen Code. Bei einem Syntaxfehler bleibt der Text als Entwurf erhalten, und der Editor zeigt die Fehlerzeile an. Das letzte gültige Programm läuft weiter, auch nach erneutem Laden der Welt. Ohne gültiges Programm bleibt die PLC inaktiv. Sobald du fehlerfreien Code speicherst, ersetzt er das aktive Programm und den Entwurf. Ein leeres Programm schaltet die PLC ab.

| Bedienung | Wirkung |
| --- | --- |
| Linke Maustaste ziehen | Text über eine oder mehrere Zeilen markieren |
| Doppelklick | Wort oder Bezeichner auswählen |
| Umschalt + Klick oder Pfeiltasten | Auswahl erweitern oder verkleinern |
| Pos1 / Ende, Bild auf / ab | Zum Zeilenrand oder eine Seite weiter springen. Mit Umschalt markieren. |
| Strg + links / rechts | Wortweise springen, mit Umschalt wortweise markieren |
| Strg + Pos1 / Ende | Zum Anfang oder Ende des Programms springen |
| Strg+A / C / X / V | Alles auswählen, kopieren, ausschneiden, einfügen. Ohne Auswahl kopiert Strg+C das ganze Programm. |
| Strg + Rücktaste / Entf | Wortweise nach links oder rechts löschen |
| Strg+Z | Änderung rückgängig machen |
| Strg+Y oder Strg+Umschalt+Z | Änderung wiederholen |
| Esc | Vorschläge schließen oder Editor ohne weiteres Speichern verlassen |

Der Verlauf speichert bis zu 128 Änderungen, solange der Editor geöffnet ist. Nach dem Rückgängigmachen erneut speichern, um den früheren Stand an die PLC zu übertragen.

## Live-Anzeige rechts im Editor

Die vier Spalten A bis D zeigen alle 16 Adern pro Port auf der Skala von `read()` zwischen 0,00 und 1,00. Die erste Zeile (`black`) gilt auch für normale Signalkabel. Auf schmalen Bildschirmen markieren Farbfelder die Zeilen. Mit der Maus über einem Wert erscheint der Prozentwert direkt am Mauszeiger und der vollständige Kanalname über dem Log.

- **Hellblau** zeigt den gemessenen Eingang, auch wenn noch kein Programm läuft.
- **Orange** zeigt den aktuell von der PLC ausgegebenen Sollwert. Unter Last kann die tatsächliche Leitungsspannung abweichen. Nach `release` wird wieder die Eingangsspannung angezeigt.

Die Anzeige folgt dem laufenden Programm. Änderungen im Editor werden erst mit **Strg+S** aktiv. Auf der deutschen Tastatur ergeben **AltGr+7** und **AltGr+0** die geschweiften Klammern `{` und `}`.

## Log unter den Live-Werten

Mit `log("Text");` schreibt das Programm eine Zeile ins Log der PLC. Die neueste Meldung steht unten. Einfache und doppelte Anführungszeichen sind möglich. Mit Kommas lassen sich Texte und Zahlen kombinieren. Die folgenden Meldungen zeigen den normierten Eingangspegel von 0 bis 1.

```js
log("PLC gestartet");
AttachEventHandler(A.black, (value, previous) => {
    log("A vorher:", previous, "jetzt:", value);
    if (value >= 0.5) {
        log('Eingang aktiv');
    } else {
        log("Eingang aus");
    }
});
```

Die PLC behält die letzten acht Meldungen mit jeweils höchstens 96 Zeichen. Je nach Fensterhöhe ist nur ein Teil davon sichtbar. Mit der Maus über einer gekürzten Zeile erscheint der vollständige Eintrag. Beim erneuten Starten des Programms oder Laden der Welt beginnt das Log leer.

## Vorschläge im Editor

Das Mausrad scrollt links durch den Quelltext und rechts durch das Log. Bild auf und Bild ab verschieben die Ansicht um eine Seite. Die nächste Texteingabe bringt den Cursor wieder ins Bild. Funktionen sind gelb, Variablen hellblau, `let`, `var`, `const` und `function` violett. Kommentare, Zeichenketten und Zahlen haben eigene Farben.

Mit **Strg+Leertaste** die Liste öffnen oder einfach anfangen zu tippen. Bei `set` erscheinen die Timer, bei `A.` alle Busfarben und bei `A.light_` nur noch die hellen Farben. Nach `read(` zeigt Strg+Leertaste die vier Ports. Die Liste enthält auch im Programm deklarierte Variablen und Funktionen.

Mit **↑ / ↓** auswählen, mit **Tab** oder **Enter** einfügen, mit **Esc** verwerfen. Ein zweites Esc schließt den Editor. Bei einem Timer oder Ereignis fügt der Editor den ganzen Block ein und setzt den Cursor in den Funktionskörper. Port, Dauer und Beispielwerte anschließend anpassen.

## JavaScript-Schreibweise

Anweisungen außerhalb von Blöcken laufen einmal beim Start im ersten asynchronen Durchlauf. Danach folgen die Ereignisse. Dieses Beispiel wartet nach der letzten Änderung eine Viertelsekunde, bevor es den Messwert ausgibt. Gleichzeitig blinkt eine zweite Busader zehn Sekunden lang.

```js
let pending;
let light = false;
digital(D.blue, false);

function update(level, oldLevel) {
    clearTimeout(pending);
    pending = setTimeout(() => analog(D.red, level), 250);
}
AttachEventHandler(A.green, update);

const blink = setInterval(() => {
    light = !light;
    digital(D.blue, light);
}, 500);

setTimeout(() => {
    clearInterval(blink);
    digital(D.blue, false);
}, 10000);
```

- `AttachEventHandler(A.green, callback)` reagiert auf die erste Messung und Änderungen. Die Parameter sind der aktuelle und der vorige Messwert. `AttachReadHandler(A.green, callback)` reagiert auf explizite Lesezugriffe. Registrierungen für Kabel gehören auf die oberste Ebene.
- Als Callback funktionieren eine benannte Funktion, `function(x) { ... }`, `(x, alt) => { ... }` und kurze Formen wie `x => analog(D, x)`. Verschachtelte Timer behalten die übergebenen Messwerte.
- `setTimeout(callback, ms)` läuft einmal, `setInterval(callback, ms)` wiederholt. Beide liefern eine ID. `clearTimeout(id)` und `clearInterval(id)` löschen den Timer. Eine unbekannte ID hat keine Wirkung. Die kleingeschriebenen Varianten werden ebenfalls akzeptiert.
- Die PLC rundet die Zeit auf ganze Millisekunden auf, mindestens 1 ms. Alle innerhalb eines 50-ms-Ticks fälligen Aufrufe laufen in zeitlicher Reihenfolge. Ein Intervall von 1 ms führt bei 20 TPS zu 50 Aufrufen pro Tick, 10 ms zu 5 Aufrufen. Restzeiten bleiben erhalten. Neue Timer beginnen an der aktuellen Tickgrenze und laufen frühestens im nächsten Tick. LED-Streifen und elektrische Ausgänge zeigen jeweils den Endstand des Ticks. Kurze Impulse innerhalb eines Ticks können dadurch unsichtbar bleiben.
- Bei gleichem Fälligkeitszeitpunkt gilt die Registrierungsreihenfolge. Ein früherer Callback kann einen späteren noch abbrechen. Pro PLC sind 128 aktive Timer und 8192 Anweisungen pro Durchlauf erlaubt. Bei Überschreitung stoppt das Programm.
- Benannte Funktionen lassen sich als Callback oder direkt mit bis zu 16 Parametern aufrufen. Du kannst Zahlen, Wahrheitswerte (1 oder 0), Texte und MQTT-Zählerdaten mischen und an weitere Funktionen übergeben. Fehlende Argumente haben den Wert 0. Parameter sind lokal, Variablen programmweit sichtbar. Bis zu 16 direkte Aufrufe dürfen ineinander verschachtelt sein.
- Texte lassen sich mit `+` verbinden und mit `==` oder `!=` vergleichen. Timer behalten die Parameter des jeweiligen Aufrufs. Für Kanalnamen und Zähler-IDs gelten weiterhin die Vorgaben der jeweiligen API.

```js
function melde(name, modus, pegel) {
    if (modus == "an") analog(D, pegel);
    setTimeout(() => log(name + " " + modus, pegel), 50);
}
melde("Pumpe", "an", 0.75);
```

```js
function setColor(red, green, blue) {
    setLedOf(A, red, green, blue);
}
setColor(255, 128, 0);
```

### Einzelne Anweisungen und vorzeitiges Beenden

```js
function func() {
    log("Eingang aktiv");
}

AttachEventHandler(A, value => {
    if (value >= 0.5)
        func();
    else
        return;
    log("Freigabe erteilt");
});
```

`return;` beendet die aktuelle Funktion oder den aktuellen Ereignisaufruf. Auf oberster Ebene überspringt es die restlichen Startanweisungen. Timer und Ereignisblöcke bleiben aktiv. Es gibt keinen Rückgabewert.

## Blinker mit Freigabe auf A

Dieses Beispiel prüft A in jedem Tick. Ab 2,5 V ist D an und C wechselt jede Sekunde. Unter 2,5 V werden beide Ausgänge abgeschaltet. Beim nächsten Einschalten beginnt C wieder mit der hellen Phase. Es wird kein Intervall registriert.

```js
let phase = 0;
tick {
    let enabled = read(A.black) >= 0.5;
    digital(D, enabled);
    digital(C, enabled && phase < 20);
    if (enabled) {
        phase = (phase + 1) % 40;
    } else {
        phase = 0;
    }
}
```

Zur Fehlersuche im Live-Monitor die schwarze Zeile prüfen. Bei ausgeschaltetem Eingang müssen C und D nach der Verarbeitung orange `0.00` anzeigen. Bleibt D an, zuerst den Messwert von A und das gespeicherte Programm prüfen. Zeigt C orange `0.00` und die Lampe blinkt weiter, die Leitung auf weitere Signalquellen prüfen.

## Anschlüsse und Busfarben

| Port | Pin am Gehäuse | Lage relativ zur Vorderseite |
| --- | --- | --- |
| A | Rot | Rechts |
| B | Grün | Gegenüber |
| C | Blau | Links |
| D | Schwarz | Vorne |

Ein normales Kabel immer ohne Farbsuffix ansprechen, z. B. `read(A)`. Am Bus bezeichnet `A.red` die rote Ader an A. Die Pinfarbe hat keinen Einfluss auf die Busfarbe. Die Adern folgen den **Pinseln im Spiel**, in dieser Reihenfolge ab Farbnummer 0:

```text
black red green brown blue purple cyan light_gray
gray pink lime yellow light_blue magenta orange white
```

`light_gray` entspricht dem silbernen Pinsel. Ohne Suffix wird am Bus `black` verwendet. Zum Abzweigen ein mit der gewünschten Farbe gestrichenes Signalkabel an das Buskabel anschließen. Zwischen zwei PLCs für mehrere Farben mindestens ein Buskabel einsetzen.

### Analoge und digitale Werte gleichzeitig

```js
tick {
    let level = read(A.red);
    analog(D.red, level);
    digital(D.green, level >= 0.8);
    digital(D.blue, read(B) && level < 0.2);
    analog(C, 1 - level);
}
```

Hier laufen drei Ausgänge über D und ein Einzelsignal über C. Jede der 64 Adern beginnt hochohmig. Schreiben aktiviert den Ausgang. `release(D.red);` gibt ihn wieder zum Lesen frei. Ein Ausgang behält seinen letzten Wert, bis das Programm ihn ändert oder freigibt. Nur einen aktiven Treiber pro Ader verwenden.

## Zeit und Ereignisse

Ein Tick dauert bei 20 TPS 50 ms. Die PLC zählt ab 1. Bei Serververzögerungen läuft ihre Uhr mit der Simulation.

```js
start { let lamp = false; }
every(10) {
    lamp = !lamp;
    digital(D.yellow, lamp);
}
onChange(A.green) {
    if (value >= 0.5 && previous < 0.5) {
        digital(D.red, true);
        after(40) { digital(D.red, false); }
    }
}
```

Gelb wechselt alle zehn Ticks. Eine steigende Flanke schaltet Rot für 40 Ticks ein. Jede weitere steigende Flanke startet denselben Abschalttimer neu.

| Block | Ausführung |
| --- | --- |
| `start { ... }` | Einmal im ersten Durchlauf |
| `tick { ... }` | In jedem Durchlauf |
| `every(n) { ... }` | An den Ticks n, 2n, 3n usw. |
| `after(n) { ... }` | Auf oberster Ebene einmal an Tick n. In einem Block n Ticks nach der letzten Aktivierung dieser Codezeile |
| `onChange(A.red) { ... }` | Beim ersten Messwert und dann ab einer Differenz von 0,000001 zum letzten gemeldeten Wert. `value` ist der neue, `previous` der vorige Wert, anfangs 0 |
| `onRead(B) { ... }` | Nach einem expliziten `read(B)` im Programm, auch bei unverändertem Wert. `value` enthält den Messwert |

```js
every(20) { read(B.blue); }
onRead(B.blue) { analog(C, value); }
```

Die PLC führt zuerst fällige verschachtelte Timer aus, dann die übrigen passenden Blöcke in Quelltextreihenfolge, zuletzt Leseereignisse. Mehrere Lesezugriffe auf dieselbe Ader ergeben ein Ereignis pro Durchlauf. So können sich zwei Leseereignisse gegenseitig auslösen, ohne endlos zu laufen. Die automatische Eingangsmessung selbst erzeugt kein Leseereignis. Alle Lesezugriffe sehen denselben Tick-Anfangswert. Bei mehreren Schreibzugriffen gewinnt der letzte.

## Sprachumfang

Die Sprache ist eine begrenzte JavaScript-ähnliche PLC-Sprache. Sie erlaubt keine externen Bibliotheken, Dateien, Netzwerkzugriffe oder JVM-Aufrufe.

### Arrays und Schleifen

Das [Beispiel mit Lichtstufen](advanced-plc-markisen-steps.js) legt für jede Markise eine Stufentabelle und den Regenschutz fest. Sortiere die Stufen nach aufsteigender Helligkeit. Bei 55 % Licht gilt schon die Zeile mit `ab: 55`. Wenn keine Stufe erreicht ist, bleibt der Zielwert bei 0.

```js
var steps = [{ ab: 0, pos: 0 }, { ab: 55, pos: 75 }];
for (var step of steps) {
    log(step.pos);
}
for (let i = 0; i < steps.length; i++) {
    log(steps[i].ab);
}
```

Arrays haben eine feste Länge. Die Indizes beginnen bei 0. Vorhandene Elemente lassen sich ersetzen. Die Zählschleife unterstützt `i++` als Schritt. Jede Iteration zählt zum Ausführungsbudget der PLC. Lege Tabellen einmal beim Start an, da ihre Einträge zum Speicherlimit zählen. Lokale `var`-Variablen lassen sich innerhalb derselben Funktion neu zuweisen.

- Anweisungen enden mit `;`. Nach `if` und `else` darf eine einzelne Anweisung ohne Klammern stehen. Für mehrere Anweisungen sind `{ ... }` nötig. Ein `else` gehört zum nächsten noch offenen `if`. Kommentare beginnen mit `//`.
- `let x = 0;` deklariert eine programmweit sichtbare Variable. `x = x + 1;` ändert sie. Eine Deklaration weist bei jeder Ausführung neu zu. Dauerhafte Zähler daher in `start` initialisieren. `ticks` enthält die aktuelle Ticknummer.
- `if (Bedingung) { ... } else { ... }`, Zahlen mit Dezimalpunkt, Klammern, `+ - * / %`, `== != < <= > >=`, `! && ||`. Null ist falsch, alle anderen Zahlen sind wahr. `true` und `false` entsprechen 1 und 0.
- `analog(port, x)` begrenzt auf 0 bis 1 der Signalspannung. `digital(port, x)` schaltet ab 0,5 auf volle Spannung. Für einen Schwellwert bei analogen Eingängen explizit vergleichen.
- `after` und `every` benötigen positive ganzzahlige Tick-Konstanten. `setTimeout` und `setInterval` akzeptieren auch berechnete Millisekunden. Maximal 4096 Zeichen, 16 verschachtelte Blockebenen und begrenzte Ausdruckstiefe. Portnamen sind Großbuchstaben.

## Ablauf und Grenzen

Pro Servertick liest die PLC alle Eingänge einmal aus. Änderungen zwischen zwei Abtastungen sind nicht erkennbar. Ein gemeinsamer Pool mit zwei bis vier Threads verarbeitet unterschiedliche PLCs parallel. Eine PLC verarbeitet ihre Messungen strikt nacheinander. Nur der Simulationsthread greift auf die elektrischen Komponenten zu.

Jeder Durchlauf liefert ein vollständiges Ausgangsfenster. Pro Tick übernimmt die Simulation höchstens ein fertiges Fenster in Reihenfolge, frühestens im Folgetick. Wenn noch kein Ergebnis vorliegt, gilt das vorherige Fenster weiter. Dadurch können Impulse verzögert ankommen. Bei voller Warteschlange (32 Eingangs- oder Ausgangsfenster), abgewiesener Arbeit oder ungültiger Arithmetik stoppt die PLC und gibt alle Treiber frei. Programm korrigieren und mit Strg+S neu starten.

Die Welt speichert den Quelltext. Nach Laden oder erneutem Speichern beginnen Variablen, Timer und Ausgänge neu. Alte Hintergrundaufträge können keine Werte ins neue Programm schreiben.

## Tests

`./gradlew test --tests "mods.eln.sixnode.plc.*"` prüft Interpreter, Timer, parallele Verarbeitung, Überlast, Portbelegung, Verkabelung und NBT. Für einen zusätzlichen Spieltest zwei PLCs über ein Buskabel verbinden, auf `D.red` und `D.green` unterschiedliche Werte ausgeben und an der zweiten PLC mit `read(A.red)` und `read(A.green)` auf getrennte normale Ausgänge legen. Mit dem Multimeter prüfen, dann drehen und die Welt neu laden.

## MQTT-Zähler

Die PLC greift per Zähler-ID auf geladene MQTT-Energiezähler derselben Spielwelt zu. Die ID steht am Zähler. Ein externer MQTT-Broker ist dafür nicht nötig. Verwende die ID als Zeichenkette, damit führende Nullen erhalten bleiben. Kurze Zahlkonstanten werden links auf sechs Stellen mit Nullen ergänzt.

```js
const meterId = "001234";
let data = getMeterData(meterId);
if (data.available) log(data.meterName, data.power, "W");

AttachEventHandler(mqttMeter(meterId), (value, previous) => {
    if (!value.available) return;
    analog(D, value.voltage / 240);
    if (value.power > 1000 && previous.power <= 1000)
        log("Über 1000 W", value.power);
});

AttachEventHandler(A, level => {
    setMeterOutput(meterId, level >= 0.5);
});
```

Das Beispiel schaltet den Zähler bereits beim ersten Messwert von A. Wer nur beobachten möchte, lässt den letzten Block weg. `setMeterOutput(id, true)` schließt den Schalter, `false` öffnet ihn. Bei mehreren Befehlen für dieselbe ID pro Durchlauf gilt der letzte. Das Schalten erfolgt mit dem nächsten fertigen Ausgangsfenster. Ein Befehl für einen nicht geladenen Zähler verfällt.

`getMeterData(id)` liefert eine Momentaufnahme. Für aktuelle Werte die Abfrage im `tick`-Block oder einem Timer wiederholen. Einzelne Felder lassen sich direkt lesen, etwa `getMeterData("001234").power`. Der Ereignisblock erhält die aktuelle und vorherige Momentaufnahme. Er läuft beim ersten Messwert und bei Änderungen. Auch die laufende Zeit kann ihn jeden Tick auslösen.

| Feld | Inhalt |
| --- | --- |
| `available` | 1 bei geladenem Zähler, sonst 0. Fehlende Messwerte sind 0. |
| `enabled`, `status` | Schalter geschlossen (1) oder offen (0) |
| `voltage`, `current`, `power` | Volt, Ampere und Watt. Strom und Leistung haben ein Vorzeichen. |
| `energy`, `energyKJ`, `energyWh` | Energie in kJ über die ersten beiden Felder, in Wh über das dritte |
| `time`, `timeSeconds` | Verstrichene Sekunden |
| `dimension`, `x`, `y`, `z` | Dimensionsnummer und Blockposition |
| `meterId`, `meterName`, `serverName`, `dimensionName`, `pos` | Textfelder für `log()` |

Weitere Feldnamen sind `currentAmps`, `powerWatts`, `name` und `level`. Nach einem Punkt zeigt der Editor die verfügbaren Felder an. Pro Programm sind bis zu 64 feste Zähler-IDs möglich.

## Hybridwechselrichter

Montiere den **Hybrid Inverter** links an einer Wand. Schließe links das Netz, oben das Kupferkabel zur Kühlung und unten die Verbraucher an. Setze **Inverter String Module** direkt rechts daneben an dieselbe Wand. Jedes Modul kann oben einen PV-String und unten einen Batteriestring aufnehmen. Beide Anschlüsse sind optional.

Öffne den Master, um die Ausgangsspannung (0 bis 3.200 V) und die Entladegrenze in Prozent einzustellen. Der Master zeigt die Summen an. Öffne ein einzelnes Modul für dessen PV-Nennleistung und Speicherkapazität.

Der blaue Balken am Master zeigt den nach Kapazität gewichteten Ladestand aller Speicher. Am Modul zählt nur der angeschlossene Batteriestring. Der zwei Blöcke hohe LiPo-Akku liefert bei 48 V eine Nennleistung von 2,5 kW und speichert 5 kWh. Lass bei der Platzierung den Block darüber frei. Über die seitlichen Pole lassen sich mehrere Akkus in Reihe oder parallel verbinden.

Die Netzeinspeisung ist anfangs ausgeschaltet. Ist sie aktiv, versorgt die PV zuerst die Verbraucher und lädt dann die Akkus. Verbleibende Leistung fließt bei verfügbarem Netz über den linken Anschluss zurück. Der Master begrenzt die Spannungsanhebung auf 5 % der gemessenen Leerlaufspannung. Der Wirkungsgrad des Wechselrichters beträgt 98 %.

Klicke beim Master oder einem verbundenen Stringmodul ins ID-Feld. Mit **Strg+A** und **Strg+C** kopierst du die Master-ID. Im Master kannst du die ID ändern und mit Enter bestätigen. Erlaubt sind 4 bis 24 Zeichen aus A–Z, a–z, 0–9, Bindestrich und Unterstrich. Ist die ID ungültig oder bereits vergeben, bleibt die bisherige ID erhalten. Aktualisiere nach einer Änderung die ID in deinen PLC-Programmen.

Ersetze die Beispiel-ID durch die ID aus dem Master. Dieses Programm schaltet D bei Netzausfall ein und schreibt die Messwerte einmal pro Sekunde ins Log.

```js
every(20) {
    let pv = getMeterData("PV-12345678-abc");
    digital(D, pv.available && pv.emergency);
    if (pv.available) log(pv.gridWatts, pv.pvWatts, pv.batterySoc);
}
```

| Feld | Inhalt |
| --- | --- |
| `available` | 1, wenn der Master geladen und erreichbar ist |
| `exportEnabled` | 1, wenn der Schalter die Einspeisung erlaubt |
| `exporting` | 1, solange tatsächlich Leistung ins Netz fließt |
| `gridDirection` | 1 bei Bezug, 0 ohne Netzleistung, −1 bei Einspeisung |
| `gridWatts` | Netzleistung in W, positiv bei Bezug und negativ bei Einspeisung |
| `gridImportWatts`, `gridExportWatts` | Getrennte, jeweils positive Leistungen für Bezug und Einspeisung |
| `pvWatts` | Genutzte PV-Leistung in W vor Wandlungsverlusten |
| `batteryWatts` | Akkuleistung in W, positiv beim Entladen und negativ beim Laden |
| `batteryChargeWatts`, `batteryDischargeWatts` | Getrennte Leistungen für Laden und Entladen am Akku in W |
| `pvToLoadWatts`, `batteryToLoadWatts`, `gridToLoadWatts` | Anteile von PV, Akku und Netz an der Ausgangsleistung nach Wandlung in W |
| `pvToBatteryWatts`, `pvToGridWatts` | PV-Leistung, die am Akku oder im Netz ankommt, in W |
| `lossWatts` | Wandlungsverluste des Masters in W |
| `batterySoc` | Nach Kapazität gewichteter Ladestand in Prozent |
| `power` | Ausgangsleistung in W |
| `emergency` | 1, wenn keine nutzbare Netzquelle anliegt, auch bei leerem Speicher |

Die PLC hat Lesezugriff. Bei vorhandenem Netz bleibt `emergency` auch dann 0, wenn die PV den Verbrauch vollständig deckt.

Mit diesem Beispiel zeigt A die Freigabe und B die tatsächliche Einspeisung an. C signalisiert Netzbezug. Die Freigabe kann auch bei Netzbezug oder Netzausfall aktiv bleiben.

```js
tick {
    let pv = getMeterData("PV-Haus");
    digital(A, pv.available && pv.exportEnabled);
    digital(B, pv.available && pv.exporting);
    digital(C, pv.available && pv.gridDirection > 0);
}
```

Bei 3.000 W PV-Leistung können beispielsweise je 980 W an Verbraucher, Akku und Netz gehen. Die restlichen 60 W werden zu Wärme. In diesem Fall zeigt `gridWatts` −980 W und `gridExportWatts` 980 W. Beide Felder beschreiben denselben Stromfluss.

## Funkkanäle

Die PLC verwendet die vorhandenen Funksender, Empfänger und Repeater. Ein Signal kann von einer anderen PLC oder einem normalen Funksender kommen. Der Kanalname muss exakt übereinstimmen.

```js
AttachEventHandler(wirelessChannel("Halle"), (value, previous) => {
    digital(D, value >= 0.5);
    setWirelessChannel("Halle aktiv", value >= 0.5);
});

every(20) {
    log("Halle:", getWirelessChannel("Halle"));
}
```

- `setWirelessChannel("Name", wert)` sendet einen auf 0 bis 1 begrenzten Wert. Der letzte Wert bleibt aktiv. Bei Programmwechsel, Störung, Entladen oder Abbau wird der Sender abgemeldet.
- `getWirelessChannel("Name")` liefert den höchsten empfangenen Wert oder 0 ohne Empfang. Der Messwert gilt für den gesamten Durchlauf. Neue Sendewerte werden mit dem nächsten fertigen Ausgangsfenster wirksam.
- `AttachEventHandler(wirelessChannel("Name"), callback)` meldet wie ein Kabeleingang den ersten Wert und spätere Änderungen. Auch die PLC selbst kann auf demselben Kanal senden und empfangen.
- Die Reichweite folgt der Konfiguration der normalen Funksender. Die PLC aktualisiert die Empfangswege alle 20 Ticks und bei Änderungen der Senderliste. Signalwerte werden in jedem Tick gelesen. Verwende höchstens 64 verschiedene Kanalnamen pro Programm mit je 1 bis 64 Zeichen in Anführungszeichen.

### Funkkanäle in eigenen Funktionen

Das [vollständige JavaScript-Beispiel](advanced-plc-presence.js) definiert zwei eigene Funktionen für einen Präsenzmelder mit sanftem Auf- und Abdimmen. Kopiere das gesamte Skript in die PLC. Der Aufruf am Ende legt Sensor, Licht, Nachlaufzeit in Millisekunden und maximale Leistung fest. Für weitere Räume kannst du zusätzliche Aufrufe ergänzen.

Für ein zweites Licht im Bad ergänze am Ende des Skripts `AttachPresenceToChannels("BadSensor", "BadLicht", 60000, 0.6);`.

`AttachEventHandler(wirelessChannel(name), callback)` kann innerhalb einer Funktion einen Funkkanal registrieren. Rufe die Funktion einmal pro Zuordnung beim Programmstart auf. Jeder Aufruf registriert einen weiteren Handler (maximal 128). Dynamische Eingänge stehen nach der Übergabe an den Funkempfänger zur Verfügung. Auch `setWirelessChannel` akzeptiert Kanalnamen als Parameter.

Die PLC unterstützt für dieses Beispiel Objektliterale, Zugriffe wie `cache[name]` und `state.direction`, `null`, `===`, `!==` sowie `Math.min` und `Math.max` mit zwei Zahlen. Timer behalten die Referenz auf das mit `var` lokal gespeicherte Objekt. Pro Programmlauf können insgesamt 4096 Objektfelder angelegt werden. Verwende bestehende Objekte weiter, wenn sich nur ihre Werte ändern.

## Rollläden und Raffstoren

Die angeklickte Fläche bestimmt die Ausrichtung des Kastens.

- **Fenster oder Tor.** Schau zur gewünschten Wand und platziere die Kästen an der Unterseite eines Balkens oder einer Decke. Kasten und Führungsschienen sitzen bündig an der Wandseite. Ein Rechtsklick mit der Wrench auf einen senkrechten Kasten wechselt die Wandseite der ganzen Anlage.
- **Terrassendach.** Platziere die Kästen nebeneinander an der senkrechten Seite einer Wand oder eines Balkens. Das Dach fährt waagerecht von der Wand weg. Ab fährt es aus, Auf zieht es ein. Ein gegenüberliegender Querbalken auf Höhe der Kästen begrenzt die Ausladung. Ohne Hindernis reicht das Dach bis zu 16 Blöcke vor die Kastenreihe.

Rollläden und Raffstoren lassen in jeder Stellung Tageslicht und künstliches Licht durch. Beim Terrassendach halten die Lamellen bei +80° und −80° Regen ab. Sobald sie sich öffnen, regnet es durch. Ein Rollladenpanzer schützt die ausgefahrene Fläche unabhängig vom Winkel.

Mit Rechtsklick öffnest du den Kasten. Lege einen Rollladenpanzer oder einen Raffstore in den Einsatzslot. Gleiche Einsätze und gleiche Ausrichtung bilden eine Anlage. Das erste Hindernis begrenzt die ganze Reihe und beide Führungsschienen. Mit Linksklick baust du den Kasten ab.

Endet eine Führungsschiene zu früh, fahre in der Kasten-GUI mit der Maus über den Shutterkanal. Der Tooltip zeigt die numerische Block-ID und die Koordinaten des ersten Hindernisses. **Show collisions** schließt die GUI und markiert 15 Sekunden lang alle Blöcke am gemeinsamen Endanschlag mit roten Rahmen. Das funktioniert auch beim Terrassendach.

Reine ELN-Kabel, Leitungsrohre und PLC-Datenkabel lassen den Behang passieren. Sie bleiben beim Ausfahren erhalten. Befindet sich im selben Block ein Gerät oder eine feste Abdeckung, stoppt die Anlage dort. Unsichtbare ELN-Lichtblöcke begrenzen die senkrechte Fahrt ebenfalls nicht.

Trage im Kasten den Namen des Lichtstromkanals und den Shutterkanal ein. Am Wandschalter öffnet ein Rechtsklick mit der Wrench das Feld für den Shutterkanal. Verwende dort denselben Namen wie am Kasten, etwa `Westfenster`. Bestätige mit **Apply** oder Enter. Leere Felder trennen die Verbindung. Reine Kanalnummern sind nicht vorgesehen.

Fahre mit der Maus über das jeweilige Kanalfeld, um den Verbindungsstatus im ELN-Tooltip zu sehen. Während der Texteingabe bleibt der Tooltip ausgeblendet. **Connected to Westfenster** zeigt den verbundenen Kanalnamen an. Der Schalter sucht erreichbare Anlagen, der Kasten sucht Schalter und sendende PLCs. Der Stromkanal prüft, ob eine eingeschaltete Lichtstromversorgung in Reichweite ist. Bei fehlender Verbindung erscheint **Disconnected**. Für die Fahrt braucht der Motor zusätzlich ausreichend Spannung.

Drücke oben für Auf, unten für Ab und in der Mitte für Stopp. Halte bei Raffstoren die Taste eine Viertelsekunde, um die Fahrt zu starten. Ist der Raffstore bereits ganz unten, schließt langes Drücken auf Ab die Lamellen vollständig. Vor dem Abfahren drehen sich die Lamellen auf +80°, vor dem Hochfahren auf −80°. Der Winkel bleibt am Ziel erhalten. Ein kurzer Druck auf Auf verringert den Winkel um 5°, Ab erhöht ihn um 5°. Bei 0° stehen die Lamellen waagerecht. Stopp hält auch die Drehung an. Der Motor ist während der Bewegung einmal pro Anlage zu hören.

```js
tick {
    setShadePositionAndAngle("Westfenster", 70, 45);
}
```

Mit `setShadePositionAndAngle(Kanal, Prozent, Grad)` fährt jeder Raffstore auf dem Kanal zuerst auf die Zielposition und stellt danach den Lamellenwinkel ein. Im Beispiel fährt er auf 70 % und dreht die Lamellen anschließend auf 45°. Steht er schon auf 70 %, dreht er sie sofort. Die PLC braucht dafür keinen Timer. Ein Rollladen ohne Lamellen übernimmt nur die Position.

Alle drei Markisenbefehle akzeptieren Kanalnamen auch als Funktionsparameter. Im [Beispiel zur stufenlosen Beschattung](advanced-plc-markisen.js) fährt `AttachShadeToChannel("PoolRoof", 40, 70)` das Dach bei bis zu 40 % Tageslicht ganz hoch und darüber ganz herunter. Nur der Winkel steigt zwischen 40 und 70 % Licht linear von 0° auf 80°. Regen schließt die beiden Dächer, Gewitter fährt alle Markisen hoch.

Die Position reicht von 0 % (oben) bis 100 % (unten), der Winkel von −80° bis +80°. Bei Stromausfall bleibt der Auftrag erhalten. Ein manueller Stopp verwirft den ausstehenden Winkel. Unveränderte Aufrufe im `tick` starten die Fahrt nicht erneut. Ändert sich einer der beiden Werte des kombinierten Befehls, erhält die Anlage wieder den ganzen Auftrag.

Mit `setShadePosition("Westfenster", 70);` und `setShadeAngle("Westfenster", 0);` steuerst du die Werte einzeln. Während der Fahrt hat der Fahrwinkel Vorrang. Der Beschattungsfunk ist unabhängig vom normalen Signalfunk mit gleichem Kanalnamen.

## Flatscreen

Ein [Flatscreen](flatscreen.md) am PLC Data Cable erscheint als `MON`. Mit `renderMonitor(A, context)` zeigst du die vorbereiteten Texte und Formen gemeinsam an.

## LED-Streifen

```js
let blocks = getLedBlocks(A);
let pixels = getLedPixels(A);
log("Blöcke:", blocks, "Pixel:", pixels);
if (pixels > 0) {
    setLedPixelOf(A, 0, 255, 0, 0);
    log("RGB:", getLedPixel(A, 0));
}
```

`getLedBlocks(A)` zählt die Streifenblöcke ohne Kabel und Controller. `getLedPixels(A)` liefert die Gesamtzahl der Pixel (16 pro Block). Ohne gültige Verbindung sind beide Zahlen 0.

`getLedPixel(A, n)` liest die eingestellte Controllerfarbe als Zahl im Format `0xRRGGBB`. Rot ist 16711680, Grün 65280, Blau 255 und Schwarz 0. Der Index beginnt bei 0. Ein ungültiger Index oder ein fehlender Streifen liefert −1. Schreibzugriffe im selben Durchlauf sind sofort lesbar. Die Farbe beschreibt den Sollwert, auch wenn die Versorgungsspannung zum Leuchten fehlt.

Ein PLC Data Cable zum LED-Controller schaltet den angeschlossenen Port automatisch auf LED-Anzeige. Mit `setLedOf(A, 0, 0, 255)` leuchtet die gesamte Reihe blau. Mit `setLedPixelOf(A, 15, 255, 0, 0)` wird das letzte Pixel des ersten Streifens rot. `clearLedOf(A)` schaltet die Reihe aus. [Anschlüsse, Funkversorgung und Beispielprogramm](led-strip.md)
