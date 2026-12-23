# iTrain-Analyse

Prüft iTrain-Projektdateien (.tcdz). Ab Version 3.1 in drei Bereichen:

- **Prüfung ohne KI**: Der Einsteiger-Modus prüft ein neues Projekt in Runden mit höchstens drei Punkten und wertet dazu
  die kopierte iTrain-Diagnose aus (Deutsch, Englisch, Niederländisch, Französisch). Der Fortgeschrittene Modus prüft die
  ganze Layout-Datei auf einmal und erstellt einen Prüfbericht. Beides läuft lokal, ohne KI und ohne Upload.
- **Blockprüfung** (ohne KI): Rechnet für jeden Block, ob ein Zug rechtzeitig hält, zeigt das Ergebnis im Gleisplan,
  schlägt bessere Werte vor und schreibt sie auf Wunsch mit Sicherung in die Layout-Datei.
- **Weitere Prüfungen mit KI**: Stellt alle Dateien für den KI-Analyse-Prompt zusammen: Prompt (von itrainplus.de),
  Layout-Datei (.tcdz entpackt), iTrain-Handbuch als Text mit Seitenangaben und die Release Notes der lokalen
  iTrain-Installation. Dateien und Text für den Chat liegen danach in der Zwischenablage oder werden per Drag & Drop in
  den Chat gezogen. Das Programm ruft selbst keine KI auf.

Beschreibung und Download: https://itrainplus.de/analyse.html

Oberfläche in Deutsch, English, Nederlands, Français, Español und Italiano. Texte zum Bearbeiten im Ordner `texte`.

## Bauen

```
./gradlew run        # starten
./gradlew test       # Tests
./gradlew jpackage   # Installer für das aktuelle Betriebssystem
```

Ein Tag `v*` baut über GitHub Actions die Installer für Windows (.msi), macOS (.dmg) und Linux (.deb) und legt
ein Release an.

iTrain ist ein Produkt von Berros. Dieses Programm ist eine private, unabhängige Entwicklung.
Programm, Prompt und Hilfe wurden in Zusammenarbeit mit [Claude](https://claude.ai) erstellt.
