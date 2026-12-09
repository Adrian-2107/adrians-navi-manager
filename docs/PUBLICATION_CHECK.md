# Prüfung der Veröffentlichungskopie
Stand: 2026-12-09. Nur lokale Vorbereitung, kein Upload.

## Umfang und Bereinigung
- Separater Nachbarordner Adrians-Navi-Manager-Public, keine übernommene Git-Historie.
- Originalprojekt und installierte Handy-App nicht bearbeitet; keine Gerätebefehle ausgeführt.
- Ausgewählte aktuelle Quellverzeichnisse beider Module, Tests, Gradle-Konfiguration,
  Wrapper, Installationsskript und vorhandene MIT-Hinweise übernommen.
- Private Standardziele durch fünf ausdrücklich mit „Beispiel:“ beschriftete öffentliche
  Einrichtungen ersetzt. Keine Zuordnung zu privaten Personen.
- Private Foto-/Stickerressourcen und alle abgeleiteten Corsa-Icons vollständig ausgeschlossen.
  Ohne Bild greift das vorhandene neutrale Ortssymbol; als Launcher-Icon wird dieses ebenfalls genutzt.
- Historische persönliche Spruchtexte in inaktiven Kompatibilitätsfeldern neutralisiert.
  Tonkacheln/Abspieldienst bleiben entfernt.
- Personenbezogene Testadressen und reale Kurzlink-/Marker-Fixture durch eindeutig
  synthetische Parser-Testdaten ersetzt. Diese Fixtures behaupten keine realen Zielpunkte.
- Keine Backups, privaten Screenshots, Statuschroniken, Logs, Exporte, Signaturschlüssel,
  IDE-Konfiguration oder lokale SDK-Datei in der Veröffentlichung.
- Passende .gitignore und .gitattributes; Gradle Wrapper-JAR ausdrücklich enthalten.
- Sichtprüfung der vorgesehenen Dateiliste und musterbasierte Suche nach bisherigen
  Privatadressen/-namen, Gerätekennung, Benutzerpfaden und gängigen Schlüssel-/Tokenmustern:
  keine entsprechenden Treffer in den vorgesehenen Textdateien.
  Das ist eine gezielte lokale Prüfung, keine Garantie vollständiger Secret-Erkennung.

## Tatsächlich ausgeführt
Debug-Build im separaten Ordner mit lokalem JDK 21 und SDK Platform 35:
```powershell
.\gradlew.bat :app:assembleDebug :aa-install-helper:assembleDebug --console=plain
```
Ergebnis: BUILD SUCCESSFUL, beide Module, 66 Tasks, rund 1 Minute 50 Sekunden.
Vorhandene Deprecation-Warnungen der Car-Header- und Installations-APIs; kein Buildfehler.
Build-Ausgaben liegen nur lokal in ignorierten build-Verzeichnissen, nicht im Commit.
Keine Installation und keine neuen automatisierten Funktions-/Gerätetests durchgeführt.
Historische Testbeobachtungen werden in der README ausdrücklich vom aktuellen Prüfumfang getrennt.

## Noch offen vor dem öffentlichen Upload
- Lizenz für eigenen Code festlegen; kein pauschales Lizenzrecht für Fremdmaterial angenommen.
- Herkunft/Attribution der verbleibenden Vektorsymbole klären (docs/LICENSING.md).
- Bei späterer Binärweitergabe transitive Lizenz-/Notice-Pflichten prüfen.
- ALLOW_ALL_HOSTS_VALIDATOR als Entwicklungszustand prüfen, bevor eine produktive
  Android-Auto-Veröffentlichung erwogen wird.
- Neutrale Screenshots ergänzen: Zielliste, Editor, Import-Ladezustand, echte Auto-Ansicht.
- Maps-Import, Seitenablauf, Lifecycle und Navigation/Zufahrt bleiben manuell zu prüfen;
  erfolgreicher Build und gespeicherter Punkt beweisen diese nicht.
- Kein Remote eingerichtet und nichts gepusht. Ein lokaler Anfangscommit dient als prüfbarer Stand.
