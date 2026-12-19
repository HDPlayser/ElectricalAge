# Flatscreen an der Advanced PLC

Du findest den **Flatscreen** unter **Electrical Age – Signalverarbeitung**. Kombiniere LED Strip, Signal Processor und eine Glasscheibe (Glass Pane) in beliebiger Anordnung.

Setze die flachen Module wie den Industrial Data Logger auf eine senkrechte Wand. Benachbarte Module bilden eine gemeinsame rechteckige Anzeige. Führe das PLC Data Cable auf derselben Wand direkt an eine freie Außenkante. Die letzte Kabelstrecke sollte gerade auf die Kante zulaufen, damit keine Abzweigung entsteht. Der belegte Port der [Advanced PLC](advanced-plc-unit.md) zeigt `MON`.

## Interaktive Demo für 3 × 3 Module

Kopiere [das Tanksimulator-Skript](flatscreen-demo.js) in die Advanced PLC und speichere mit Strg+S. Schließe den Flatscreen an A an. Der Tank füllt sich von 30 auf 80 Prozent. Ein Rechtsklick in den Tank verschiebt die gelbe Zielmarke. Liegt sie unter dem Wasserstand, leert sich der Tank bis zur Marke. Mit **PAUSE** und **START** hältst du die Simulation an und setzt sie fort. **RESET** stellt die Anfangswerte wieder her. Die Demo benötigt keine Sensoren und schaltet keine Ausgänge.

## Beispiel für eine Pegelanzeige

Verbinde den Bildschirm mit A und das Messsignal mit B. Das Beispiel zeichnet alle 250 ms einen Balken und den Messwert. Die Objekte werden beim Programmstart angelegt und danach wiederverwendet.

```javascript
const ctx = new MonitorContext(A, 64);
const bar = ctx.AddRectFilled(0, 0, 0, 20, "#167B63");
const label = ctx.AddText(2, 2, 12, "#FFFFFF");
setInterval(() => {
    const level = read(B);
    bar.Size(ctx.Width * level, 20);
    label.Text(level * 100 + " %");
    renderMonitor(A, ctx);
}, 250);
```

## Koordinaten und Objekte

Der Ursprung liegt links oben. X wächst nach rechts und Y nach unten. Bei 64 Pixeln pro Block hat eine 4 × 3 große Anzeige 256 × 192 Pixel. `Width` und `Height` liefern die Pixelmaße, `WidthBlocks` und `HeightBlocks` die Blockmaße. Bei getrennter Leitung bleiben die zuletzt bekannten Maße erhalten. Vor dem ersten Anschluss sind sie null. Prüfe `ctx.Connected` und die Maße bei Bedarf per Timer.

| Erzeugen | Weitere Methoden |
| --- | --- |
| `ctx.AddText(x, y, sizePx, color)` | `Text("Wert")`, `FontSize(px)` |
| `ctx.AddRect(x1, y1, x2, y2, color, borderPx)` | `Size(w, h)`, `Border(px)` |
| `ctx.AddRectFilled(x1, y1, x2, y2, color)` | `Size(w, h)` |
| `ctx.AddLine(x1, y1, x2, y2, color, thicknessPx)` | `Points(x1, y1, x2, y2)`, `Thickness(px)` |

Alle Objekte unterstützen `Position(x, y)`, `Color("#FF8800")`, `Visible(false)` und `Remove()`. Später erzeugte Objekte liegen vorne. Beim Verschieben und Einblenden bleibt die Reihenfolge erhalten. Änderungen werden erst mit `renderMonitor(A, ctx)` sichtbar.

## Rechtsklick auf Zeichenobjekte

Mit `OnClick` kannst du jedem Zeichenobjekt einen Handler zuweisen. Ein erneuter Aufruf ersetzt dessen bisherigen Handler. Die optionalen Parameter `x` und `y` sind Pixelkoordinaten der gesamten Anzeige. Der Handler läuft im nächsten PLC-Durchlauf. Rufe nach sichtbaren Änderungen wie gewohnt `renderMonitor` auf.

Dieses Beispiel schaltet Ausgang B über eine Schaltfläche auf einem 3 × 3 großen Flatscreen an A.

```javascript
const ctx = new MonitorContext(A, 64);
const button = ctx.AddRectFilled(32, 72, 160, 120, "#902B36");
const label = ctx.AddText(76, 86, 18, "#FFFFFF");
let enabled = 0;
label.Text("AUS");
digital(B, false);

button.OnClick((x, y) => {
    enabled = 1 - enabled;
    digital(B, enabled);
    if (enabled) {
        button.Color("#168358");
        label.Text("EIN");
    } else {
        button.Color("#902B36");
        label.Text("AUS");
    }
    renderMonitor(A, ctx);
});

renderMonitor(A, ctx);
```

Der Rechtsklick trifft das vorderste sichtbare Objekt mit Handler. Deshalb bleibt die Fläche unter der Beschriftung anklickbar. Bei einem Rahmen zählt nur der Rand, bei einer Linie die Strichstärke. Die Textbreite wird auf dem Server anhand der Minecraft-Standardschrift geschätzt. Ohne Verbindung oder bei einem Eingangskonflikt werden keine Klicks weitergegeben.

## Umbau und Verbindung

- Ergänze eine ganze Reihe oder Spalte, um die Fläche zu erweitern. Bis dahin bleiben neue Blöcke schwarz. Eine vollständig entfernte Randreihe oder Randspalte verkleinert die Fläche. Pixelkoordinaten bleiben erhalten.
- Einzelne Lücken lassen die Auflösung unverändert. Eingesetzte Ersatzblöcke zeigen sofort ihren Bildausschnitt.
- Ohne Leitung bleibt die Fläche schwarz. Mehrere belegte Eingänge zeigen „Multiple Inputs“. Sobald genau ein Ausgang verbunden ist, erscheint dessen neuester gerenderter Stand, auch wenn dieser während der Unterbrechung erzeugt wurde.
