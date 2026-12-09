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
- Separater Installationshelfer für den Laptop-Weg; am Handy alternativ Installation über UnknownAuto.


## Installation für Android Auto

**Die APK muss für die Nutzung in Android Auto über einen der folgenden speziellen
Installationswege installiert werden.** Einfaches Öffnen der APK oder Android Studio Run
ist dafür nicht der hier vorgesehene Weg. Der Helfer wird nur zur Installation und für Updates benötigt.

**Mit Laptop:** Beide Module bauen, Handy per USB verbinden und das beiliegende Skript starten:
```powershell
.\scripts\Install-AndroidAuto.ps1 -Serial '<GERAETESERIENNUMMER>' -ApkPath '.\app\build\outputs\apk\debug\app-debug.apk' -ExpectedPackage de.meinpanel.arena
```
Windows, Android SDK und Android 15+ erforderlich. Dialoge am Handy bestätigen.
[Anleitung zum Laptop-Weg](docs/ANDROID_AUTO_INSTALL.md#mit-laptop).

**Direkt am Handy:** Die APK auf dem Handy bereitstellen und mit
[UnknownAuto von GitMag](https://github.com/GitMag/UnknownAuto/) installieren.
Dafür Shizuku nach dessen Anleitung einrichten und starten, die APK in UnknownAuto auswählen
und die Systeminstallation bestätigen. Der Weg ohne Laptop setzt Android 11+ voraus.
[Anleitung zum Handy-Weg](docs/ANDROID_AUTO_INSTALL.md#direkt-am-handy-mit-unknownauto).

Auch Updates über einen dieser Wege installieren. Die tatsächliche Anzeige und Funktion
in Android Auto hängen weiterhin vom Gerät und Host ab; die besondere Installation ist keine Zertifizierung.

## Selbst bauen

JDK 21, Android SDK Platform 35 und Android Studio; SDK-Pfad lokal konfigurieren:
```powershell
.\gradlew.bat :app:assembleDebug :aa-install-helper:assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. App ab Android 10; die Installationswege
haben die oben genannten zusätzlichen Versionsanforderungen. Eine fertige APK auf dem Handy
erspart den lokalen Build. Derzeit enthält dieses Repository Quellcode, keinen APK-Download.

## Technik, Teststand und Grenzen

Kotlin, Jetpack Compose/Material 3, ViewModel, Coroutines/StateFlow und Car App Library.
Handy und Auto nutzen denselben lokalen Zielspeicher; kein Backend und kein Maps-API-Schlüssel.

Beide Debug-Module dieser Kopie bauen erfolgreich. Frühere lokale Parser-/Speichertests
und Handy-Sichtprüfungen sind dokumentiert; eine vollständige Prüfung des aktuellen Stands
im echten Auto steht aus. [Prüfstand](docs/PUBLICATION_CHECK.md)

Maps-Links werden nicht universell erkannt: Kurzlinks benötigen Netzwerk, manche Formate
müssen manuell ergänzt werden. Ein übernommener Punkt bestätigt keine korrekte Zufahrt.
Handy-Navigationstests ersetzen keinen Auto-Test. Der Host bestimmt Layout und Navigations-App.
Der vorhandene Entwicklungs-Hostvalidator ist vor einer produktiven Veröffentlichung zu prüfen.

Screenshots mit neutralen Daten fehlen noch. KI wurde bei Entwicklung und Dokumentation eingesetzt.
Lizenzwahl für eigenen Code und Symbolherkunft sind noch offen; vorhandene MIT-Hinweise bleiben erhalten.
[Herkunft und Lizenzen](docs/LICENSING.md)
