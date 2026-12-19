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

Die Übersicht fasst die Änderungen gegenüber dem [Upstream-Stand 6a8cd0df](https://github.com/age-series/ElectricalAge/commit/6a8cd0df) zusammen.

### Neue Geräte

- **Advanced PLC Unit** – Die programmierbare Steuerung hat vier Anschlüsse für einzelne Signale oder Busse mit je 16 Kanälen. Programme können auf Signaländerungen reagieren und analoge oder digitale Ausgänge steuern. Der Editor bietet Codevervollständigung, ein Protokoll und eine Live-Anzeige der Spannungen. Die [deutsche PLC-Anleitung](docs/advanced-plc-unit.md) enthält das Rezept und Beispielprogramme.
- **Dampfkessel für Mittel- und Hochspannung** – Beide Varianten lassen sich herstellen und mit Strom, Wärme über Kupfer-Wärmekabel oder beidem betreiben. Strom wird vorne angeschlossen, Wasser hinten unten und der Dampfauslass oben. Die Bedienoberfläche zeigt unter anderem die Heizleistung sowie den Wasser- und Dampfdurchfluss. Die Kessel haben ein eigenes 3D-Modell und Siedegeräusche.
- **Constant Buck Boost Converter** – Der Gleichspannungswandler kann die Spannung erhöhen oder senken. Ohne Signalkabel hält er einen festen Sollwert. Mit einem Signal am vorderen Anschluss lässt sich die Ausgangsspannung zwischen zwei einstellbaren Grenzen regeln. Die Simulation berücksichtigt Umwandlungsverluste, Kühlung und Überhitzungsschutz.
- **Mehr LED** 5 weitere Lichtsockel. Eine davon als LED Streifen Programmierbar
<img width="1125" height="658" alt="image" src="https://github.com/user-attachments/assets/b6584fc9-655f-49d6-b181-9056a448febf" />
- **Interaktive Displays** Über die PLC können interaktive beliebig große Displays entworfen werden
<img width="747" height="492" alt="image" src="https://github.com/user-attachments/assets/b70743b8-3dd6-4e93-aa40-f21ed999ceb6" />


### Simulation und Einstellungen

- **Kabel und Schäden** – Bei Überhitzung kann die Isolierung abbrennen oder der Leiter schmelzen. Beide Effekte lassen sich getrennt einstellen, ebenso Explosionen von Kabeln, Wellen und Maschinen sowie Schäden durch Überstrom, Überspannung, Hitze, Überdrehzahl und unterschiedliche Wellendrehzahlen.
- **Motoren, Generatoren und Turbinen** – Die Motorregelung berücksichtigt Versorgungsspannung und Überdrehzahl. Bei Generatoren sinkt die Spannung unter Last und der Strom wird begrenzt. Ein geschlossenes Dampfventil unterbricht das Antriebsmoment sofort, die Welle läuft durch ihre Trägheit aus. Die Lautstärke großer Turbinen folgt Drehzahl und Last.
- **Spieloptionen** – Unter **Mod Options → Electrical Age** lassen sich die Schadensregeln, Kabelbelastbarkeit, Batteriekapazität, Leistung von Solarzellen, Turbinen und Brennstoffgeneratoren sowie die Umrechnungsfaktoren für EU, RF und OpenComputers anpassen. Auch kostenlose Kabel im Kreativmodus und das direkte Platzieren von Masten sind einstellbar. Im Einzelspieler gelten Änderungen sofort. Im Mehrspieler gelten die Servereinstellungen.

### Entwicklung und Tests

Der Fork ergänzt Sprachdateien und automatisierte Tests für Konfiguration, PLC, Spannungswandler, Kabelschäden, Dampfkessel und mechanische Komponenten. Für lokale Tests stellt `runObfClient` die neu gebaute Mod-JAR im Client bereit. Unter Windows startet [Start-ElnObf.ps1](Start-ElnObf.ps1) diesen Testlauf offline, wenn die Abhängigkeiten bereits lokal vorliegen.

## Download

To use the changes listed above, [build this fork from source](./CONTRIBUTING.md#building-from-source-and-adding-new-features). The download links below point to upstream builds.

Upstream releases are available on [GitHub](https://github.com/age-series/ElectricalAge/releases), [Modrinth](https://modrinth.com/mod/electrical-age-jrddunbr-edition), and [CurseForge](https://legacy.curseforge.com/minecraft/mc-mods/electrical-age-eln).

## Getting started

**ElectricalAge is Minecraft 1.7.10 compatible only. Forge is required.**

1. Build this fork or download a stable [upstream release](https://github.com/age-series/ElectricalAge/releases).
2. Drop the downloaded JAR into your launcher’s mods folder. Use Forge 1.7.10, revision 1614.
3. Launch the game and enjoy.
4. Optionally, grab the [test world](https://eln.ja13.org/worlds/latest.zip) to explore ready-made examples.

If you want to compile the project yourself, see the [contributing guide](./CONTRIBUTING.md#building-from-source-and-adding-new-features).

## Credits and License

The people who made Electrical Age possible are listed in [docs/credits.md](docs/credits.md). Notable feature contributions in this fork include work by TheBuilderBoy76. The [GitHub contributors graph](https://github.com/age-series/ElectricalAge/graphs/contributors) highlights even more community members.

Source code is available under the terms described in [LICENSE.md](LICENSE.md). Art assets follow the licenses documented alongside those files as detailed in that document.
