# PeakGlance

Android-App, die Gipfel, Bahnen, Pisten und Hütten live ins Kamerabild einblendet.

- **Live:** Standort, Kompass und Höhenmodell bestimmen, was wo im Bild steht. Was hinter einem Berg liegt, ist gestrichelt oder ohne Schild.
- **Virtuell:** dieselbe Sicht als berechnetes Panorama, zum Beispiel vom Männlichen, Gornergrat oder Säntis. Geht zu Hause.
- **Hinführen:** Ziel suchen, ein Pfeil zeigt, wohin du dich drehen musst.
- **Fragen:** Gespräch mit Claude über das, was gerade im Bild ist. Auf «Wo ist der Männlichen?» setzt die KI den Pfeil selbst.
- **Gipfelbuch:** Gipfel draussen ins Fadenkreuz nehmen und sammeln. Pro 100 Höhenmeter ein Punkt.

Die Kabinen an den Bahnen sind Schmuck. Ob eine Bahn läuft oder eine Piste offen ist, weiss die App nicht. Sie eignet sich nicht zur Tourenplanung.

## Installieren

Unter **Actions** den neuesten Lauf öffnen und `peakglance-android` herunterladen. Android 8 oder neuer. Welche Version läuft, steht unten in den Einstellungen.

Für «Fragen» braucht es einen eigenen API-Schlüssel von [platform.claude.com](https://platform.claude.com). Er wird in der App eingetragen und mit dem Android Keystore verschlüsselt. Für eine Veröffentlichung im Play Store gehört stattdessen ein eigener Server dazwischen, damit niemand einen Schlüssel braucht. Das Modell `claude-opus-5-6` verlangt 30 Tage Datenaufbewahrung bei Anthropic. Lehnt es eine Frage ab, springt automatisch ein anderes Claude-Modell ein.

## Genauigkeit

Der Kompass im Handy liegt oft 5 bis 15° daneben, in Zug und Gondel auch mehr. Die App sucht darum die berechnete Berglinie im Kamerabild und richtet die Einblendung danach aus. Halte das Handy dafür kurz ruhig auf die Berge. Reicht ein Blick nicht, hilft langsames Schwenken mit kurzen Pausen. Oben steht erst «sucht Berge», dann «ausgerichtet», und die gelbe Linie erscheint für drei Sekunden. Das Bild bleibt dabei auf dem Gerät.

Im Nebel, bei Nacht oder ohne markante Berge klappt das nicht. Dann zieht man mit dem Kreuzpfeil oben die gelbe Linie von Hand auf die echte Berglinie.

## Daten

| Was | Woher | Was der Dienst erfährt |
|---|---|---|
| Gipfel, Bahnen, Pisten, Hütten | OpenStreetMap über Overpass, © OpenStreetMap-Mitwirkende, ODbL | Ort auf rund 5 km gerundet |
| Höhen | [Terrain Tiles](https://registry.opendata.aws/terrain-tiles/) auf AWS | welche Kacheln, rund 7 km gross |
| Antworten | Claude API | Frage, Höhe, Blickrichtung, Objekte in der Nähe, Foto nur auf Wunsch |

Einmal geladene Orte bleiben auf dem Gerät und gehen danach ohne Netz.

## Entwickeln

- `kern/` rechnet ohne Android: `Geo` Richtung und Erdkrümmung, `Gelaende` Höhenmodell, `Panorama` Sichtprüfung und Landschaftsbild, `Blick` Projektion, `Abgleich` Berglinie im Kamerabild, `Szene` alles zusammen
- `Daten` lädt und speichert, `Lage` liest Sensoren, `Bergfuehrer` spricht mit Claude, `ui/Zeichner` malt die Einblendung
- `gradle testDebugUnitTest assembleDebug` prüft und baut. Mit `PEAKGLANCE_BILDER=<Ordner>` rechnet `AussichtTest` zusätzlich die echte Landschaft und legt Bilder ab. Das braucht Internet
