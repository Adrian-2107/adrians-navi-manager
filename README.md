# Adrians Navi Manager
Eine native Android-App zum Verwalten persönlicher Navigationsziele am Handy und
zum direkten Aufrufen dieser Ziele über Bildkacheln in Android Auto.

Diese bereinigte Portfolio-Kopie enthält den vorhandenen Funktionsstand mit neutralen
Beispielzielen und einem Ortssymbol statt privater Bilder. Sie ist ein Entwicklungsprojekt,
keine Play-Store-Veröffentlichung und keine zertifizierte Android-Auto-Lösung.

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
- Optionaler separater Installationshelfer für einen lokal erprobten Systeminstaller-Ablauf.

Keine Tonkacheln, kein Ambient-Modus und kein experimenteller erzwungener Maps-Start.

## Technologien und Aufbau
Kotlin 2.0.21, Jetpack Compose/Material 3, AndroidX Lifecycle/ViewModel/SavedStateHandle,
Coroutines und StateFlow, Car App Library 1.7.0. Gradle 8.11.1 / AGP 8.9.1.

| Bereich | Verantwortung |
| --- | --- |
| MainActivity, CompactTargetCard | Handy-Oberfläche und Intent-Empfang |
| TargetsViewModel | Editorentwurf, Importstatus, Abbruch- und Änderungsmarker |
| TargetStore | JSON in privaten SharedPreferences, geordnete Liste, mutex-geschützte Schreibvorgänge |
| TargetImages | Prüfung, speicherschonende Skalierung, private Bildkopien |
| TargetInput, NavigationTarget/Codec | Koordinatenprüfung, Zielmetadaten und Persistenz |
| MapsShareImport, MapsLinkResolver | Erkennung sowie beschränkte HTTPS-Weiterleitungen auf erlaubten Maps-Domains |
| car/ | CarAppService, Session, Grid und begrenzte Seiten-Navigation |
| aa-install-helper, scripts/ | Separates Entwicklerwerkzeug, nicht für den normalen App-Betrieb nötig |

Die Datenhaltung ist bewusst einfach gehalten; es gibt kein Backend und keine kostenpflichtige Maps-API.
Netzwerkzugriff wird nur für die Maps-Kurzlink-Auflösung benötigt.
Die App verwendet keine breite Galerie-/Speicherberechtigung.

## Einrichten und bauen
1. JDK 21 und Android Studio/Android SDK installieren.
2. SDK Platform 35, passende Build Tools und platform-tools bereitstellen.
3. Diesen Ordner in Android Studio öffnen. Die lokale SDK-Konfiguration selbst anlegen
   (local.properties mit sdk.dir) oder ANDROID_HOME auf das installierte SDK setzen.
   Keine fremden absoluten Pfade oder Signaturschlüssel sind enthalten.
4. Debug-Build aus dem Projektordner:
   ```powershell
   .\gradlew.bat :app:assembleDebug :aa-install-helper:assembleDebug
   ```
   Unter macOS/Linux: `sh ./gradlew :app:assembleDebug :aa-install-helper:assembleDebug`.
   Abhängigkeiten/Gradle müssen beim ersten Build ggf. heruntergeladen werden.

APK: app/build/outputs/apk/debug/app-debug.apk.
Die Ziel-App unterstützt Android 10 / API 29 und neuer; compileSdk/targetSdk sind 35.
Der optionale Installer ist erst für Android 15 / API 35 und neuer vorgesehen.
Ein Build installiert nichts. Debug-Signierung erfolgt mit dem lokalen Entwicklerschlüssel;
diese Kopie enthält keinen Signaturschlüssel.

Installation ist optional und separat in [ANDROID_AUTO_INSTALL.md](docs/ANDROID_AUTO_INSTALL.md)
beschrieben. Nicht versehentlich als Update einer fremd signierten oder privaten Installation verwenden.
Das App-Paket bleibt de.meinpanel.arena.

## Teststand
Der ursprüngliche lokale Projektstatus dokumentiert:
- erfolgreiche Debug-Builds und lokale Updates sowie Handy-Start ohne unmittelbaren Absturz;
- Sichtprüfung der kompakten Handy-Zielliste, ohne vollständigen automatisierten Bedienungstest;
- lokale Parser-/Codec-Tests für Koordinaten, Zielmarker, Kameraabgrenzung und Persistenz;
- einen früheren isolierten Gerätetest der Ziel-/Bildspeicherung;
- einen frühen DHU-Navigationsversuch, bei dem eine Navigation übernommen wurde.

Diese historischen Beobachtungen gelten nicht automatisch als vollständige Prüfung des heutigen Stands.
Insbesondere der aktuelle Seitenablauf, der erste Maps-Import unter allen Lifecycle-Bedingungen
und die tatsächliche Zufahrt im echten Auto sind nicht abschließend nachgewiesen.
Private Testprotokolle, Gerätekennungen und Installationsbelege wurden nicht veröffentlicht.

Der Buildstatus dieser bereinigten Kopie steht in [PUBLICATION_CHECK.md](docs/PUBLICATION_CHECK.md).
Es wurden für diesen Auftrag keine Geräte-/Audio-/DHU-Tests und keine Installation durchgeführt.
Vorhandene Tests liegen unter app/src/test und app/src/androidTest.
Instrumentierungstests nur auf einem separaten Testgerät/-emulator ausführen:
ein früherer Gradle-Gerätetest bereinigte unerwartet das Zielpaket.

## Bekannte Grenzen
- Maps-Freigaben unterscheiden sich nach App-Version/Linkformat. Kurzlinks benötigen Netzwerk;
  Weiterleitungen, Zeitbudget und erlaubte Hosts sind begrenzt. Ein Retry nach temporären
  Fehlern ist begrenzt; dauerhafte Fehler müssen manuell ergänzt werden.
- Dokumentierte query-/destination-Parameter werden verwendet. Ein eng abgegrenzter,
  undokumentierter Maps-place-Marker wird zusätzlich erkannt. Das ist kein universeller
  Maps-Link-Decoder; Startpunkte, Zwischenstopps und Kartenmittelpunkte sind keine Zielpunkte.
- Allgemeine Namen sind Textsuchen, keine geografisch bestätigten Punkte.
  Keine automatische Geocodierung. Place IDs werden nicht als erfundene Auto-Extras übergeben.
- Importerfolg beweist weder korrekte Zufahrt noch geografische Richtigkeit.
- Der Handy-Test öffnet eine Routenansicht/Navigation; er beweist keine Android-Auto-Übergabe.
- Der vorhandene CarAppService verwendet ALLOW_ALL_HOSTS_VALIDATOR für die lokale Entwicklung.
  Vor einer produktiven Veröffentlichung ist eine geeignete Host-Prüfung gesondert umzusetzen.
- Android Auto bestimmt Layout, Schrift, Hintergrund und Navigations-App.
  Kein garantierter erzwungener Google-Maps-Start oder garantierter Routen-Ersatz.
- Der Installationshelfer beeinflusst Installer-Metadaten als technische Indizien.
  Das garantiert weder Android-Auto-Anzeige noch Zulassung. Verhalten anderer OEMs ist offen.

## Screenshots
Derzeit keine veröffentlichten Screenshots: vorhandene Aufnahmen enthielten persönliche Ziele
oder hatten keinen nachweislich anonymen Inhalt und wurden daher nicht übernommen.
Noch ergänzen: Handy-Zielliste, Eingabeformular, Import-Ladezustand und echte Android-Auto-Ansicht
mit ausschließlich neutralen Testdaten. Simulatoraufnahmen klar als solche kennzeichnen.

## KI-Unterstützung
Bei Implementierung, Fehlersuche, Überarbeitung und Dokumentation wurde KI-Unterstützung eingesetzt.
Der Code und die Dokumentation sind prüfbare Arbeitsergebnisse; manuelle Geräte-/Auto-Prüfung
und fachliche Verantwortung werden dadurch nicht ersetzt.

## Herkunft und Veröffentlichung
Die private Entwicklungskopie und ihre Git-Historie wurden nicht übernommen oder verändert.
Es gibt keinen Remote und keinen Upload. Diese Kopie erhält einen neuen lokalen Anfangscommit.
Lizenzentscheidungen und offene Symbol-Herkunft sind in [LICENSING.md](docs/LICENSING.md) beschrieben.
Die MIT-Hinweise für UnknownAuto/GitMag bleiben erhalten; eine pauschale Projektlizenz ist noch festzulegen.
