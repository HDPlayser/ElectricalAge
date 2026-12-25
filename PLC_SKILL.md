---
name: plc
description: Advanced PLC Units in Electrical Age programmieren und diagnostizieren. Bei Live-Aufträgen über die lokale PLC-Probe Anschlüsse und Monitore auslesen, Programme sichern, prüfen, übertragen und im Betrieb kontrollieren.
---

# Advanced PLC Unit programmieren

Nutze diese Anleitung, wenn du ein Programm für die Advanced PLC Unit in Electrical Age schreibst, erklärst oder korrigierst. Die PLC interpretiert eine eigene JavaScript-Teilmenge. Maßgeblich sind [PlcProgram.kt](src/main/kotlin/mods/eln/sixnode/plc/PlcProgram.kt) und die [PLC-Tests](src/test/kotlin/mods/eln/sixnode/plc). Die [Bedienungsanleitung](docs/advanced-plc-unit.md) beschreibt Verkabelung, Editor und Laufzeit.

## An einer laufenden PLC arbeiten

Bei Aufgaben an einer vorhandenen Anlage nutze [plc_probe.py](script/plc_probe.py) selbst aus dem Projektverzeichnis. Für reine Diagnose genügen `list` und `read`. Bei einem Auftrag zum Einbau in die laufende PLC übertrage das Programm nach erfolgreicher Prüfung. Bei einem Beispiel oder einem reinen Codeentwurf bleibt die Welt unverändert.

Der Server muss mit der aktualisierten Mod laufen und die Welt weiter ticken. Standard ist `run/client`. Für andere Spielordner setze beispielsweise `--game run/server` vor den Unterbefehl. Stelle Anfragen nacheinander. Details zu Dateiformaten und Wiederherstellung stehen in der [Probe-Anleitung](docs/network-probe.md).

### Ziel und Belegung ermitteln

```powershell
python script/plc_probe.py list
python script/plc_probe.py read 0 100 64 -30 ZP
```

Die Adresse ist ein Beispiel. Wähle Dimension, X, Y, Z und Montagefläche aus `list`. Mehrere PLCs können denselben Block belegen. Vergleiche bei Bedarf Programm, Verdrahtung und Monitore der Kandidaten. Bleibt die Zuordnung mehrdeutig, kläre das Ziel vor dem Schreiben.

- Prüfe `source`, `draft`, `syntaxLine`, `pending`, `running`, `fault` und `log`. Warte bei ausstehendem Speichern auf den nächsten Scan. Unterscheide das aktive Programm vom gespeicherten Entwurf. Lokale, noch nicht abgesendete Editoränderungen sind unsichtbar.
- Ordne in `ports[].channels` die Namen A.black bis D.white den beobachteten Anschlüssen zu. `connected` und `peers` beschreiben die Verdrahtung. Ein angeschlossener Bus belegt noch keinen aktiven Sender. `mode` zeigt den momentanen Treibermodus. Ein aktiv getriebener Nullwert unterscheidet sich von einem freigegebenen Eingang. Vergleiche `level` mit der gemessenen `voltageV` und bei wechselnden Signalen mehrere Ticks.
- Prüfe je Port `endpoint`, `ledPixels`, `monitor.size`, `monitor.panels` und `monitor.conflict`. Vergleiche `frames` mit den Zeichenobjekten und dem sichtbaren Ausschnitt `monitor.displayedTile`. Plane die Oberfläche anhand der tatsächlichen Wandgröße und Skalierung.
- Wenn die Gegenstelle unklar ist, folge den elektrischen Verbindungen im [Netzwerkexport](script/network_probe.py) mit `python script/network_probe.py --at 0 100 64 -30 --full`. Nutze die echte Adresse ohne Montagefläche. Leite die Funktion einer Ader aus Programm und Netz ab. Kennzeichne offene Zuordnungen.

### Bearbeiten und verifizieren

1. Sichere mit `python script/plc_probe.py checkout 0 100 64 -30 ZP steuerung.js` den Stand unter einem freien Dateinamen. Bearbeite nur die JS-Datei. Die zugehörige `.plc.json` enthält Ziel, Revision und Entwurf. Bewahre bestehende Funktionen außerhalb des Auftrags.
2. Führe `python script/plc_probe.py check steuerung.js` aus. Korrigiere Syntaxfehler anhand der gemeldeten Zeile. Der Befehl prüft die Revision und parst den Text ohne Ausführung.
3. Für die beauftragte Installation nutze `python script/plc_probe.py apply steuerung.js`. Das Werkzeug sichert die vorherige Version, speichert das Programm und liest es zurück. Dabei starten Timer und Variablen neu, Ausgänge werden kurz freigegeben und ein gespeicherter Entwurf wird verworfen. Nutze `--allow-empty` nur zum ausdrücklich gewünschten Löschen des Programms.
4. Lies nach einigen Ticks erneut mit `read` aus. Vergleiche Laufstatus, Fehler, Log, Ausgänge und Monitorbilder mit dem erwarteten Verhalten. `verified` bestätigt nur den Quelltextvergleich. Berichte Ziel, Änderung, Sicherungspfad und tatsächlich beobachtete Ergebnisse.

Bei `conflict` den aktuellen Stand unter neuem Namen auschecken, Änderungen abgleichen und erneut prüfen. Bei Timeout kann die Anfrage noch ausgeführt werden. Vor einem weiteren Schreibversuch den tatsächlichen Stand lesen. Für eine Wiederherstellung den früheren `source` aus der `.bak.json` in eine aktuelle Arbeitskopie übernehmen, prüfen und wie oben übertragen. Ist die Welt unerreichbar, arbeite mit vorhandenen Exporten oder lokalem Code weiter und benenne die ausstehende Live-Prüfung.

## Ein Programm zum Kopieren liefern

1. Übernimm die angegebenen Ports, Busfarben, Kanalnamen, Zähler-IDs und Zeiten. Kennzeichne Annahmen bei fehlenden Angaben. Gib die Belegung kurz an.
2. Liefere ein vollständiges, direkt in den PLC-Editor kopierbares Programm in einem `js`-Codeblock. Maximal 4096 Zeichen pro PLC. Keine HTML-Escapes oder Backslashes an Zeilenenden.
3. Initialisiere dauerhaften Zustand einmal auf oberster Ebene. Lege fest, was beim Start, beim Abschalten und bei fehlenden Messwerten passieren soll. Vermeide konkurrierende Schreiber für denselben Ausgang.
4. Beschreibe einen kurzen Funktionstest mit Eingangsfolge, erwarteten Ausgangswerten und Zeiten. Unterscheide zwischen geprüftem Code und tatsächlich ausgeführten Tests.

## Syntax und Datentypen

- Top-Level-Code läuft einmal beim Start. Nach dem Speichern des Programms mit Strg+S oder dem erneuten Laden der Welt beginnen Variablen, Timer und Ausgänge von vorn.
- Beende Anweisungen mit `;`. Nutze `//` für Kommentare. Nach `if (bedingung)` und `else` sind Einzelanweisungen oder Blöcke erlaubt. Verwende bei mehreren Anweisungen immer geschweifte Klammern.
- `let`, `var` und `const` deklarieren programmweit sichtbare Namen, auch innerhalb von Funktionen. Jede ausgeführte Deklaration initialisiert erneut. Namen eindeutig wählen. Zähler mit `n = n + 1;` erhöhen.
- Zahlen mit Dezimalpunkt. Operatoren sind `+ - * / %`, `== != < <= > >=`, `! && ||`. In Bedingungen ist 0 falsch, jeder andere Zahlenwert wahr. `true` und `false` entsprechen 1 und 0. Vor Division durch null schützen.
- Texte in einfachen oder doppelten Anführungszeichen. Mit `+` verketten, mit `==` und `!=` vergleichen. `log("Leistung", watt, "W");` trennt Argumente durch Leerzeichen. Nur bei relevanten Änderungen loggen.
- `function name(a, b) { ... }` als Callback übergeben oder mit `name(x, y);` direkt aufrufen. Bis zu 16 lokale Parameter für Zahlen, Wahrheitswerte, Texte und MQTT-Momentaufnahmen. Fehlende Argumente sind 0. Bis zu 16 direkte Aufrufe verschachteln. `return;` beendet den aktuellen Aufruf ohne Rückgabewert.
- Callback-Formen sind `name`, `function(x) { ... }`, `(x, alt) => { ... }` und `x => analog(D, x)`. Parameter bleiben in verschachtelten Timern erhalten. Programmweite Variablen werden beim Ausführen gelesen.
- Vermeide gewöhnliche JavaScript-Funktionen außerhalb dieser Sprache, insbesondere Schleifen, Arrays, Objektliterale, Template-Strings, `Math`, `console.log`, `async/await`, `===`, `++`, `+=` und ternäre Ausdrücke. Verwende feste Portbezeichner wie `A.red` direkt im API-Aufruf.

## Anschlüsse und Signale

| Port | Pin | Lage relativ zur Vorderseite |
| --- | --- | --- |
| A | rot | rechts |
| B | grün | gegenüber |
| C | blau | links |
| D | schwarz | vorne |

Die Pinfarbe kennzeichnet den Anschluss. Die Busfarbe wählt eine von 16 unabhängigen Adern je Anschluss. `A` entspricht `A.black`. Für mehrere Farben zwischen PLCs ein Buskabel verwenden.

~~~text
black red green brown blue purple cyan light_gray
gray pink lime yellow light_blue magenta orange white
~~~

| Aufruf | Wirkung |
| --- | --- |
| `read(A.green)` | Liefert den Eingangswert des aktuellen Durchlaufs von 0 bis 1. |
| `analog(D.red, x);` | Begrenzt den Ausgang auf 0 bis 1. Für 75 % verwende 0.75. |
| `digital(D.blue, x);` | Ab 0.5 ein, darunter aus. Verwende bei analogen Eingängen auch im `if` explizit `x >= 0.5`. |
| `release(D.red);` | Gibt die Ader hochohmig frei. `digital(D.red, false);` treibt sie dagegen aktiv auf 0. |

Jede Ader startet hochohmig. Ausgaben bleiben bis zum nächsten Schreiben oder Freigeben erhalten. Pro Ader nur einen aktiven Treiber vorsehen.

## Ereignisse, Zeit und Parallelität

- Registriere `AttachEventHandler(A.red, callback);` auf oberster Ebene. Der Callback erhält zuerst den **aktuellen**, dann den **vorherigen** Wert. Er läuft bei der ersten Messung und bei Änderungen ab 0.000001. Bei einem reinen Flankentrigger die erste Messung gegebenenfalls gesondert behandeln.
- `AttachReadHandler(A.red, callback);` reagiert auf explizites `read(A.red)`. Mehrere Zugriffe auf dieselbe Ader ergeben höchstens ein Leseereignis pro Durchlauf. Die automatische Messung löst keines aus.
- `setTimeout(callback, ms)` läuft einmal, `setInterval(callback, ms)` wiederholt. ID speichern und mit `clearTimeout(id);` bzw. `clearInterval(id);` löschen. Unbekannte IDs sind harmlos. Beim Stoppen auch den Ausgang explizit zurücksetzen. Keinen neuen Intervalltimer in jedem Tick anlegen.
- Alternativ gibt es `start { ... }`, `tick { ... }`, `every(20) { ... }`, `after(20) { ... }`, `onChange(A.red) { ... }` und `onRead(A.red) { ... }`. Hier zählen positive ganzzahlige Tick-Konstanten. `ticks` ist die aktuelle Ticknummer. Ereignisblöcke nutzen `value` und `previous`. Verschachteltes `after` startet bei erneuter Aktivierung derselben Stelle von vorn.
- Bei 20 TPS entspricht ein Tick 50 ms. Timer werden auf volle Millisekunden aufgerundet, mindestens 1 ms. Neue Timer laufen frühestens im Folgetick. Kürzere Intervalle können mehrfach pro Tick laufen. Bei Gleichstand zählt die Registrierungsreihenfolge.
- Verschiedene PLCs laufen parallel. Eine PLC verarbeitet ihre Eingangsfenster asynchron und der Reihe nach. Zuerst laufen fällige Timer, dann passende Programmblöcke in Quelltextreihenfolge, zuletzt Leseereignisse. Alle Lesezugriffe sehen denselben Eingangszustand. Pro Ausgang gewinnt der letzte Schreibzugriff.
- Die Simulation übernimmt frühestens im nächsten Tick ein fertiges Ausgangsfenster. Bis dahin gilt der vorherige Stand. Für sichtbare Impulse Ein- und Ausschalten auf verschiedene Ticks verteilen.
- Grenzen pro PLC sind 128 aktive Timer, 8192 Anweisungen pro Durchlauf, 16 verschachtelte Blockebenen und 32 wartende Fenster je Richtung. Überlast oder ungültige Arithmetik können die PLC stoppen und die Treiber freigeben.

## Beispiel für einen abschaltbaren Blinker

A.black gibt den Blinker frei. D zeigt die Freigabe an. C startet sofort eingeschaltet und wechselt alle 500 ms. Beim Abschalten bleibt C aus. Auch bei mehreren analogen Änderungen oberhalb der Schwelle läuft nur ein Intervall.

```js
let timer = 0;
let enabled = false;
let lit = false;

function toggle() {
    lit = !lit;
    digital(C, lit);
}

digital(C, false);
AttachEventHandler(A.black, (level, oldLevel) => {
    digital(D, level);
    if (level >= 0.5) {
        if (enabled) return;
        enabled = true;
        lit = true;
        digital(C, true);
        timer = setInterval(toggle, 500);
    } else {
        clearInterval(timer);
        enabled = false;
        lit = false;
        digital(C, false);
    }
});
```

Prüfe A mit 0 → 0.7 → 0.9 → 0 → 1. Der Wechsel auf 0.9 darf die Blinkphase nicht neu starten. Nach dem Wechsel auf 0 müssen C und D auch nach mehr als 500 ms aus bleiben. Beim erneuten Einschalten beginnt C wieder mit Licht.

## Geräte und weitere APIs

### Funk

Nutze feste Namen in Anführungszeichen, maximal 64 Namen mit je 1 bis 64 Zeichen. `setWirelessChannel("Licht", x);` sendet dauerhaft einen Wert von 0 bis 1. `getWirelessChannel("Licht")` liefert den höchsten empfangenen Wert oder 0. Änderungen abonnierst du mit `AttachEventHandler(wirelessChannel("Licht"), callback);`. Eigene Sendungen können wieder empfangen werden.

### MQTT-Zähler

IDs mit führenden Nullen als Text schreiben. Verwende eine feste ID oder einen deklarierten ID-Alias. `getMeterData(id)` liefert eine Momentaufnahme. Für frische Daten erneut abfragen oder Ereignisse nutzen. `setMeterOutput(id, true);` schließt den Schalter, `false` öffnet ihn.

```js
const id = "001234";
function report(name, watts) {
    log(name, watts, "W");
}
AttachEventHandler(mqttMeter(id), (data, old) => {
    digital(D, data.available && data.power > 1000);
    if (!data.available) return;
    if (data.power > 1000 && old.power <= 1000)
        report(data.meterName, data.power);
});
```

Prüfe zuerst `available`. Ein fehlender Zähler liefert sonst Nullwerte. `enabled` ist der Schaltzustand. `voltage`, `current` und `power` liefern V, A und W. Strom und Leistung haben ein Vorzeichen. `energy` und `energyKJ` zählen kJ, `energyWh` zählt Wh. Auch `time` in Sekunden kann Ereignisse auslösen. Weitere Felder sind `meterId`, `meterName`, `serverName`, `dimensionName`, `dimension`, `pos`, `x`, `y`, `z`.

### LEDs, Bildschirm und Beschattung

- `getLedBlocks(A)` und `getLedPixels(A)` zählen Streifenblöcke und Pixel. Ein Block hat 16 Pixel. Vor Zugriffen prüfen, ob der Index zwischen 0 und Pixelanzahl minus 1 liegt. `getLedPixel(A, n)` liefert die gepackte RGB-Zahl oder −1 bei ungültigem Zugriff. Änderungen sind im selben Durchlauf lesbar.
- `setLedOf(A, 255, 0, 0);` setzt den ganzen Streifen auf Rot. `setLedPixelOf(A, 0, 0, 255, 0);` setzt Pixel 0 auf Grün. `clearLedOf(A);` löscht den Streifen. RGB-Komponenten reichen von 0 bis 255.
- Flatscreen am PLC Data Cable mit `const ctx = new MonitorContext(A, 64);` initialisieren. Zeichenobjekte einmal erzeugen, später aktualisieren und mit `renderMonitor(A, ctx);` anzeigen. Siehe [Bildschirm-API](docs/flatscreen.md) und [interaktive Demo](docs/flatscreen-demo.js).
- Beschattung über feste Kanalnamen mit `setShadePosition("West", 70);`, `setShadeAngle("West", 45);` oder `setShadePositionAndAngle("West", 70, 45);` steuern. Die kombinierte Variante fährt erst die Position in Prozent an und stellt anschließend den Winkel in Grad ein.

## Prüfen im Repository

Bei unklarer Syntax zuerst im Interpreter und den Tests nachsehen. Neue Programme mit `PlcProgram(source)` parsen und bei Bedarf über mehrere `scan`-Aufrufe mit wechselnden Eingängen prüfen. Für Zeitverhalten auch nach dem Abbruch über den nächsten Fälligkeitstermin hinaus testen. Die vorhandene PLC-Suite läuft mit `./gradlew test --tests "mods.eln.sixnode.plc.*"`. Sie ersetzt keinen gezielten Test eines neu geschriebenen Programms.
