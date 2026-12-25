# Network Debug Meter

Im Einzelspieler oder als Operator mit dem Network Debug Meter auf einen Eln-Block rechtsklicken. Das Werkzeug verwendet das Symbol des Universalmeters und ist im Kreativinventar erhältlich. Alternativ in der Spielkonsole `/eln probe 0 100 64 -30` eingeben. Die vier Zahlen stehen für Dimension, X, Y und Z eines geladenen Eln-Knotens.

Der Server ersetzt bei jeder Messung `eln-probes/latest.json` in seinem Arbeitsverzeichnis. Im Entwicklungsclient liegt die Datei unter `run/client/eln-probes/`. Der Chat zeigt die Anzahl der elektrischen Zustände, Bauteile und Wellennetze.

## Aus der Shell messen

Vom Projektverzeichnis aus mit Python 3 aufrufen. Die Koordinaten sind Beispiele.

```powershell
python script/network_probe.py
python script/network_probe.py --at 0 100 64 -30 --full
python script/network_probe.py --at 0 100 64 -30 --samples 20 > messung.jsonl
```

Ohne `--at` liest das Skript die letzte Datei. Mit `--at` muss der aktualisierte Server laufen und die Welt weiter ticken. Für einen anderen Serverordner `--game run/server` ergänzen. Pro Messung entsteht eine JSON-Zeile. Die Kurzfassung markiert Überstrom und Überdrehzahl ab mehr als 1 % über Nennwert.

Der Server prüft alle zehn Ticks die lokale Datei `eln-probes/request.txt` auf vier ganze Zahlen. Er löscht die Anfrage nach dem Schreiben der Antwort. Nur eine Messreihe gleichzeitig ausführen. Nach einem Timeout kann eine Anfrage noch ausstehen. Schreibzugriff auf diesen Ordner erlaubt das Auslesen geladener Netze. Es gibt keinen Netzwerkdienst. Große Netze können beim Export den Servertick verzögern.

## Auswertung

- `rootDimXYZ` und `tick` identifizieren Startpunkt und Weltzeit. IDs gelten innerhalb einer Momentaufnahme. Für Zeitreihen Koordinaten und Typ verwenden.
- `devices` ordnet Maschinen, Temperaturen und elektrische Ports den Zuständen in `states` zu. Bei SixNodes startet die Abfrage auf allen belegten Seiten des Blocks.
- `components[].pins` verweist auf Zustands-IDs. Ein leerer Masseanschluss (null) verbindet keine getrennten Stromkreise bei der Suche. Die Messung folgt allen Anschlüssen einer erreichten Maschine, auch getrennten Steuerkreisen. Die Zugehörigkeit zur Messung bedeutet daher keine leitende Verbindung.
- Bei festen Netztransformatoren und Trafomasten zeigt `transformers` die Werte beider Wicklungen. `voltageV` und `currentA` gehören zur Hochspannungsseite, `secondaryVoltageV` und `secondaryCurrentA` zur Niederspannungsseite. Positive Leistung fließt in den Trafo hinein. `balanceW` ist die Summe von `primaryPowerW` und `secondaryPowerW` und sollte bis auf Rundungsfehler null sein. Leitungsverluste fallen separat an.
- `shafts[].parts` enthält Geräte-IDs und Seiten. Energie und Drehzahl gelten für das ganze Wellennetz. Die Energien der einzelnen Motoranzeigen derselben Welle dürfen nicht addiert werden.
- `motor.inputA` und `inputW` sind bei Stromaufnahme positiv und bei Rückspeisung negativ. Mit `requestedA`, `targetRadS` und `filteredSupplyV` vergleichen. `internalV` ist die interne Quellenspannung. Nicht endliche Werte erscheinen als Zeichenketten.
- Eine Messung erfasst den aktuellen Zustand. Kurze Spitzen zwischen Messungen und bereits vergangene Ereignisse sind daraus nicht sicher rekonstruierbar.

## Advanced PLC lokal programmieren

Der Network Debug Meter exportiert für jede erreichte Advanced PLC zusätzlich `devices[].plc`. Das Konsolenwerkzeug kann eine geladene PLC auch direkt über Dimension, X, Y, Z und Montagefläche auswählen. So sind mehrere PLCs im selben Block eindeutig unterscheidbar. Die folgenden Werte sind Beispiele.

```powershell
python script/plc_probe.py list
python script/plc_probe.py read 0 100 64 -30 ZP
python script/plc_probe.py checkout 0 100 64 -30 ZP steuerung.js
python script/plc_probe.py check steuerung.js
python script/plc_probe.py apply steuerung.js
python script/plc_probe.py read 0 100 64 -30 ZP
```

1. Mit `list` die Adresse ermitteln. Für einen anderen Spielordner vor dem Unterbefehl `--game run/server` angeben. Der Server muss laufen und die Welt weiter ticken.
2. Mit `read` den Stand prüfen. `ports[].channels` liefert A bis D mit je 16 Busfarben. `connected` beschreibt eine elektrische Verbindung. `peers` enthält die verfügbaren Namen der unmittelbaren Nachbarn. `input` bedeutet hochohmig, `output` bedeutet aktiv getrieben, auch bei null. `level` ist der normierte Messwert oder der gesetzte Ausgangswert. `voltageV` ist die tatsächliche Pinspannung. Bei einem Bus bedeutet eine verbundene Ader noch keinen aktiven Sender.
3. `monitor` zeigt erkannte Bildschirmwände, Abmessungen in Blöcken, Konflikte und die Anzeige des angeschlossenen Panels. `frames` enthält die von der PLC ausgegebenen Zeichenbefehle und Objekt-IDs nach Port. `ledPixels` gibt die Größe erkannter LED-Ketten an.
4. `checkout` schreibt den aktiven Quelltext in eine neue UTF-8-Datei und die vollständige Messung in `steuerung.js.plc.json`. Ein auf dem Server gespeicherter fehlerhafter Entwurf steht separat unter `draft`. Noch nicht abgesendete Änderungen im Spiel-Editor sind für den Server unsichtbar.
5. Nur die JS-Datei bearbeiten. Die Sprache ist die [PLC-Teilmenge](advanced-plc-unit.md) mit maximal 4096 Zeichen. `check` prüft Syntax und Versionsstand ohne Ausführung. Ein Konflikt nach Weltwechsel, Neuladen oder parallelem Speichern erfordert ein neues Checkout und einen Abgleich der Änderungen.
6. `apply` sichert den alten Stand in einer Datei mit der Endung `.bak.json`, installiert das geprüfte Programm und vergleicht den zurückgelesenen Quelltext. Wie beim Speichern im Spiel starten Variablen und Timer neu, die Ausgänge werden zunächst freigegeben und ein alter Entwurf wird verworfen. Ein leeres Programm erfordert zusätzlich `--allow-empty`. Nach einigen Ticks mit `read` die Felder `running`, `fault`, `log` und die Ausgänge kontrollieren. Zum Wiederherstellen den Wert von `source` aus der Sicherung in die aktuelle JS-Datei übernehmen, prüfen und erneut anwenden.

Der Server verarbeitet alle zehn Ticks eine lokale Anfrage in `eln-probes/plc-request.json`. Die Antwort steht in `plc-response.json`. Nur einen Client gleichzeitig verwenden. Bei einem Timeout kann eine Anfrage noch ausgeführt werden. Vor erneutem Schreiben den Stand auslesen. Wer im Arbeitsverzeichnis des Servers in diesen Ordner schreiben kann, kann auch PLCs programmieren. Den Ordner nur vertrauenswürdigen Benutzern zugänglich machen.
