# Adrians Navi Manager

Navigationsziele am Handy verwalten und im Auto mit einem Tipp auf eine Bildkachel aufrufen.
Native Android-App mit Android-Auto-Anbindung, lokaler Speicherung und Google-Maps-Import.
Diese Portfolio-Version enthält neutrale Beispielziele und Symbole.

## Funktionen
- Lokale Zielverwaltung: anlegen, bearbeiten, bestätigt löschen, dauerhaft speichern.
- Adresse oder exaktes Dezimalgradpaar als Ziel; Zahlenbereiche werden geprüft.
- Optionale statische PNG-/JPEG-/WebP-Bilder über den System-Photo-Picker mit Fallback.
  Bilder werden geprüft und in privaten App-Speicher kopiert; Originaldateien bleiben erhalten.
- Kompakte Handy-Karten mit Navigations-Test, Bearbeitung und Menü; Umsortieren per
  Position, auf/ab oder ganz nach oben/unten. Sichtbarkeit für Android Auto je Ziel.
- Geteilten text/plain-Inhalt aus Google Maps importieren; Erkennung, Ladezustand,
  begrenzte Kurzlink-Auflösung und manueller Wiederholungsversuch.
  Das Formular bleibt bearbeitbar. Gespeichert wird erst nach Bestätigung.
- Direkt geteilte Koordinaten werden lokal erkannt. Manuell geänderte Felder werden von
  verspäteten Importergebnissen nicht überschrieben; Abbrechen verwirft den Entwurf.
- Android Auto: offizielle GridTemplate-Bildkacheln, sichtbare Beschriftungen,
  Host-Inhaltslimits und eine Seitenübersicht, falls mehr Ziele vorhanden sind.
- Gemeinsame Datenquelle und Aktualisierung während aktiver Verbindung.
- Standardnavigation über CarContext.ACTION_NAVIGATE; Koordinaten werden als geo:lat,lon
  übergeben, reine Adressen als Textsuche. Die Navigations-App wählt Android Auto.
- Installation und Updates direkt am Handy über UnknownAuto.

## Installation direkt am Handy

**Für die Nutzung in Android Auto die APK mit
[UnknownAuto von GitMag](https://github.com/GitMag/UnknownAuto/) installieren.**
Einfaches Öffnen der APK ersetzt diesen besonderen Installationsweg nicht.

1. Die App-APK auf dem Handy bereitstellen.
2. UnknownAuto installieren und Shizuku nach dessen Anleitung einrichten und starten.
3. Die APK in UnknownAuto auswählen und die Android-Installation bestätigen.

Der Weg ohne Laptop setzt Android 11+ voraus. Auch Updates über UnknownAuto installieren;
für den normalen App-Start wird es nicht benötigt. Die tatsächliche Auto-Anzeige bleibt
vom Gerät und Host abhängig. [Ausführliche Anleitung](docs/ANDROID_AUTO_INSTALL.md)

**[APK herunterladen – Version 1.0 (Testversion)](https://github.com/Adrian-2107/adrians-navi-manager/releases/download/v1.0.0-preview/Adrians-Navi-Manager-1.0-debug.apk)**

Debug-APK mit neutralen Beispielzielen, etwa 26,6 MB. Anschließend über UnknownAuto installieren.

## Selbst bauen

JDK 21, Android SDK Platform 35 und Android Studio; SDK-Pfad lokal konfigurieren:
```powershell
.\gradlew.bat :app:assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`.

---

KI wurde bei Entwicklung und Dokumentation eingesetzt.
[Herkunft und Lizenzen](docs/LICENSING.md) · [Dokumentierter Prüfstand](docs/PUBLICATION_CHECK.md)
