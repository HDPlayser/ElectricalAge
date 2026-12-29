# Minecraft Mod - Codename: ELN

Electrical Age (ELN) brings large-scale electrical simulations and advanced automation tools to Minecraft 1.7.10. This fork builds on [age-series/ElectricalAge](https://github.com/age-series/ElectricalAge), maintained by Jared Dunbar (jrddunbr) and Graham Nothup (Grissess). Back up your worlds before testing new builds.

Visit [electrical-age.net](https://electrical-age.net/) for general project info, join the [Discord server](https://discord.gg/YjK2JAD) for support/discussion, and browse the [GitHub wiki](https://github.com/age-series/ElectricalAge/wiki) for extra documentation.

Key highlights:

- True electrical simulation with resistive and capacitive effects
- Machines such as furnaces, solar panels, wind turbines, batteries, and capacitors
- Face-based wiring that packs sensors, actuators, alarms, and other IO on each cube face
- Rich lighting options, interoperability with redstone circuits, and extensive materials/items
- Utility tools including X-ray scanners, flashlights, and portable mining drills

## Änderungen im HDPlayser-Fork

Die Übersicht umfasst den aktuellen Entwicklungsstand des Forks seit dem [Upstream-Stand 6a8cd0df](https://github.com/age-series/ElectricalAge/commit/6a8cd0df).

### Steuerung und Anzeigen

- **Advanced PLC Unit** – Vier Ports nehmen einzelne Signale, Signalbusse mit je 16 Kanälen oder PLC-Datenkabel auf. Programme in JavaScript-Schreibweise steuern analoge und digitale Ausgänge, reagieren auf Ereignisse und lesen Messwerte von MQTT-Zählern sowie Hybridwechselrichtern. Der Editor bietet Codevervollständigung, Tastenkürzel, ein Log und eine Live-Anzeige für Ports und Buskanäle. Rezepte, Anschlüsse und Beispiele stehen in der [PLC-Anleitung](docs/advanced-plc-unit.md).
- **Funk und Präsenz** – Die PLC kann Signale auf benannten Kanälen senden und auf Änderungen empfangener Werte reagieren. Der elektrische Entitiesensor sendet bei eingetragenem Kanal direkt per Funk und gibt sein Signal weiterhin am Kabelanschluss aus. Das [Präsenzskript](docs/advanced-plc-presence.js) zeigt, wie ein Sensor eine Lampe mit Nachlaufzeit sanft ein- und ausdimmt.
- **Interaktiver Flatscreen** – Wandmodule bilden eine gemeinsame rechteckige Anzeige. Die PLC zeichnet Texte, Linien und Flächen und kann Rechtsklicks auf einzelne Elemente als Eingaben verarbeiten. Aufbau und Tanksimulator stehen in der [Flatscreen-Anleitung](docs/flatscreen.md).

<img width="747" height="492" alt="Interaktiver Flatscreen in Minecraft" src="https://github.com/user-attachments/assets/b70743b8-3dd6-4e93-aa40-f21ed999ceb6" />

### Beleuchtung und Beschattung

- **Leuchten und Funkdimmung** – Zusätzliche Lichtsockel erweitern die Auswahl. Unterstützte Weißlicht-LEDs lassen sich in der Leuchte einstellen und über den Kanal der Lichtstromversorgung dimmen. Dazu kommen Verbesserungen bei Einbauspots, Flutlicht, Notbeleuchtung und der Darstellung von Licht und Schatten mit Shadern.
- **RGB-Streifen und LED-Röhren** – Ein LED Controller versorgt bis zu 64 Segmente mit insgesamt 1.024 einzeln steuerbaren RGB-Pixeln. Streifen laufen auch um Ecken. Schwebende Röhren lassen sich zu geraden Leuchten mit Diffusor verbinden. Die Versorgung läuft per Kabel oder über die Lamp Supply. Rezepte und PLC-Befehle stehen in der [LED-Anleitung](docs/led-strip.md).
- **Rollläden, Raffstoren und Markisen** – Kästen lassen sich zu einer Anlage verbinden. Je nach Einbau fahren die Behänge senkrecht vor einem Fenster oder waagerecht als Terrassendach aus. Wandschalter und PLC steuern die Anlage über benannte Kanäle. Bei Raffstoren ist auch der Lamellenwinkel einstellbar. Die [Beschattungsanleitung](docs/advanced-plc-unit.md#rollläden-und-raffstoren) erklärt die Montage und die Kollisionsanzeige. Ein [PLC-Beispiel](docs/advanced-plc-markisen.js) reagiert auf Tageslicht, Regen und Gewitter.

<img width="1125" height="658" alt="LED-Leuchten und Lichtsockel in Minecraft" src="https://github.com/user-attachments/assets/b6584fc9-655f-49d6-b181-9056a448febf" />

### Energie- und Wasserversorgung

- **Dampfkessel für Mittel- und Hochspannung** – Beide Varianten lassen sich herstellen und mit Strom, Wärme über Kupfer-Wärmekabel oder beidem betreiben. Strom wird vorne angeschlossen, Wasser hinten unten und der Dampfauslass oben. Die Bedienoberfläche zeigt unter anderem die Heizleistung sowie den Wasser- und Dampfdurchfluss. Die Kessel haben ein eigenes 3D-Modell und Siedegeräusche.
- **Constant Buck Boost Converter** – Der Gleichspannungswandler kann die Spannung erhöhen oder senken. Ohne Signalkabel hält er einen festen Sollwert. Mit einem Signal am vorderen Anschluss lässt sich die Ausgangsspannung zwischen zwei einstellbaren Grenzen regeln. Die Simulation berücksichtigt Umwandlungsverluste, Kühlung und Überhitzungsschutz. Das 3D-Modell kennzeichnet die Anschlüsse.
- **Hybrid Inverter und Inverter String Module** – Der wandmontierte Wechselrichter verbindet Netz, Verbraucher, PV-Strings und Batteriespeicher. Er stellt die Ausgangsspannung bis 3.200 V ein, regelt den Arbeitspunkt der PV-Strings und beachtet die eingestellte Entladegrenze. Solarstrom versorgt zuerst die Verbraucher, lädt dann die Akkus und kann bei freigegebener Einspeisung ins Netz fließen. Die PLC liest Netzbezug, Einspeisung, Leistungsflüsse, Ladestand und Netzausfallstatus anhand der Geräte-ID. Siehe [Aufbau und Messwerte](docs/advanced-plc-unit.md#hybridwechselrichter), [PV-Übersicht](docs/examples/pv-display-c.js) und [Anzeige der Energieflüsse](docs/examples/pv-dreieck-c.js).
- **LiPo Battery** – Der zwei Blöcke hohe Speicher hat 48 V Nennspannung, 2,5 kW Nennleistung und 5 kWh Kapazität. Über seitliche Pole lassen sich die Akkus in Reihe oder parallel verbinden. Die Kapazität des LiPo-Akkus bleibt fest, wenn der globale Batteriefaktor geändert wird.
- **Submersible Pump** – Die 200-V-Tauchpumpe fördert Wasser aus dem Block unter ihrer Mitte an den rückseitigen Forge-Flüssigkeitsanschluss. Der Durchfluss ist bis 500 mB/t einstellbar. Bei voller Leistung benötigt sie bis zu 2 kW. Das Bedienfeld zeigt Sollwert, Förderung, Leistung und Pufferfüllstand.
- **Bewässerung und Brandschutz** – Der Wasserverteiler nimmt Forge-Wasser auf und versorgt geladene Regner am selben Kanal in derselben Dimension. Zwei seitliche Signaleingänge können die Versorgung schalten. Versenk-, Schlag- und Viereckregner haben einstellbare Beregnungsflächen. Der Deckensprinkler löscht Brände. Die [Sprinkleranleitung](docs/rasensprenger.md) erklärt Kanalwahl, Flächen und Wasserbedarf.

Für die PV-Beispiele den Flatscreen an PLC-Port C anschließen und die Beispiel-ID in `getMeterData(...)` durch die ID des eigenen Wechselrichters ersetzen.

### Aufzüge und Industriebau

- **Elektrischer Aufzug** – Aus Schachtrahmen und Schiebetüren entsteht ein 800-V-Aufzug mit mehreren Haltestellen. Er bietet Ruftaster, ein Kabinenpanel, Lichtschranken, Fahrgeräusch und Etagen-Gong. Kabine und Etagenverkleidungen lassen sich mit Blockvorlagen gestalten. Bei Stromausfall stehen Notlicht und ein Notausstieg über die Dachluke zur Verfügung. Maße, Anschlüsse und Bedienung stehen in der [Aufzugsanleitung](docs/lift.md).
- **Industriezäune und Sicherheitstüren** – Streichbare Industriezäune gibt es als einfache und elektrische Variante. Sicherheitstüren lassen sich von Hand oder über einen Signalbus steuern. Geöffnete Türen sind spannungsfrei. Unter dem Zaun verlegte Leitungen ermöglichen die Verkabelung.
- **Industrie-Stege, Treppen und Stützen** – Stege und Treppen ergänzen die Anlagen. Geländer passen sich an Nachbarblöcke an und lassen sich an einzelnen Kanten mit der Wrench auf automatisch, ein oder aus stellen.


### Simulation und Einstellungen

- **Kabel und Schäden** – Bei Überhitzung kann die Isolierung abbrennen oder der Leiter schmelzen. Beide Effekte lassen sich getrennt einstellen, ebenso Explosionen von Kabeln, Wellen und Maschinen sowie Schäden durch Überstrom, Überspannung, Hitze, Überdrehzahl und unterschiedliche Wellendrehzahlen.
- **Motoren, Generatoren, Turbinen und Wellen** – Die Motorregelung berücksichtigt Versorgungsspannung und Überdrehzahl. Generatoren begrenzen den Strom und bilden den Spannungsabfall unter Last ab. Ein geschlossenes Dampfventil unterbricht das Antriebsmoment sofort. Die Welle läuft durch ihre Trägheit aus. Die Lautstärke großer Turbinen folgt Drehzahl und Last. Ein großer Drehzahlmesser ergänzt die Anzeige für Wellennetze.
- **Stromnetze und Darstellung** – Die Simulation von hintereinandergeschalteten Netztransformatoren wurde überarbeitet. Statische Modelle werden für die Darstellung nach Chunk-Abschnitten zusammengefasst. Für KUDA gibt es ein [Skript zur Anpassung eines vorhandenen Shaderpakets](script/kuda-eln/build.ps1).
- **Spieloptionen** – Unter **Mod Options → Electrical Age** lassen sich Schadensregeln, Kabelbelastbarkeit, Batteriekapazität, Leistung von Solarzellen, Turbinen und Brennstoffgeneratoren, Dampfausbeute und die Umrechnungsfaktoren für EU, RF und OpenComputers anpassen. Auch kostenlose Kabel im Kreativmodus und das direkte Platzieren von Masten sind einstellbar. Im Einzelspieler gelten Änderungen sofort. Im Mehrspieler gelten die Servereinstellungen.

### Entwicklung und Tests

- **Diagnose** – Das [Network Debug Meter](docs/network-probe.md) exportiert elektrische Netze und Wellennetze als JSON. Mit dem [PLC-Probe-Skript](script/plc_probe.py) lassen sich PLC-Zustände auslesen. Das [Basisprofiling](docs/profiling.md) und das [erweiterte Profiling](docs/advanced-profiler.md) erfassen Client- und Serverzeiten.
- **Tests** – Automatisierte Tests decken unter anderem Konfiguration, PLC, Licht, Beschattung, Aufzüge, Zäune, Pumpen, Sprinkler, Spannungswandler, PV-Strings, Akkus, Kabelschäden, Dampfkessel und mechanische Komponenten ab. `runObfClient` stellt die neu gebaute Mod-JAR im Testclient bereit. Unter Windows startet [Start-ElnObf.ps1](Start-ElnObf.ps1) diesen Testlauf offline, wenn die Abhängigkeiten bereits lokal vorliegen.

## Download

The [fork's GitHub releases](https://github.com/HDPlayser/ElectricalAge/releases) list tagged versions. To build the current development version, use Java 25 to launch Gradle from the fork checkout and run `./gradlew build` (`.\gradlew.bat build` in Windows PowerShell). The mod JAR is under `build/libs`. See the [contributing guide](CONTRIBUTING.md#building-from-source-and-adding-new-features) for development client setup.

Upstream releases are available on [GitHub](https://github.com/age-series/ElectricalAge/releases), [Modrinth](https://modrinth.com/mod/electrical-age-jrddunbr-edition), and [CurseForge](https://legacy.curseforge.com/minecraft/mc-mods/electrical-age-eln).

## Getting started

**ElectricalAge is Minecraft 1.7.10 compatible only. Forge is required.**

1. Build this fork or choose a release from the links above.
2. Put the mod JAR into your launcher’s mods folder. Use Forge 1.7.10, revision 1614.
3. Launch the game and enjoy.
4. Optionally, grab the [test world](https://eln.ja13.org/worlds/latest.zip) to explore ready-made examples.

If you want to compile the project yourself, see the [contributing guide](./CONTRIBUTING.md#building-from-source-and-adding-new-features).

## Credits and License

The people who made Electrical Age possible are listed in [docs/credits.md](docs/credits.md). Notable feature contributions in this fork include work by TheBuilderBoy76. The [GitHub contributors graph](https://github.com/age-series/ElectricalAge/graphs/contributors) highlights even more community members.

Source code is available under the terms described in [LICENSE.md](LICENSE.md). Art assets follow the licenses documented alongside those files as detailed in that document.
