# Installation für Android Auto

Für diese selbst gebaute App ist eine besondere Installation vorgesehen, damit Android Auto
sie als passende Installationsquelle erkennt. Wähle **einen** der beiden Wege.
Eine gewöhnliche APK-Installation oder Android Studio Run ersetzt diesen Ablauf nicht.
Die Nutzung im Auto muss trotzdem auf dem jeweiligen Gerät geprüft werden.

## Mit Laptop

Voraussetzungen: Windows PowerShell, JDK 21, Android SDK mit platform-tools/build-tools,
autorisiertes USB-Debugging und **Android 15 / SDK 35 oder neuer**.

1. Im Projektordner beide APKs bauen:
   ```powershell
   .\gradlew.bat :app:assembleDebug :aa-install-helper:assembleDebug
   ```
2. Handy verbinden und die eigene Gerätekennung angeben:
   ```powershell
   .\scripts\Install-AndroidAuto.ps1 -Serial '<GERAETESERIENNUMMER>' -ApkPath '.\app\build\outputs\apk\debug\app-debug.apk' -ExpectedPackage de.meinpanel.arena
   ```
3. Installieren/Aktualisieren am Handy bestätigen, anschließend im Skript OK eingeben.
   Bei Abbruch ABBRUCH eingeben.

Das Skript installiert bei Bedarf den separaten aa-install-helper und startet für die Ziel-App
den Systeminstaller. Paket, Version, Signatur und Installationsquellen werden geprüft.
Bei Konflikten hält es an; es deinstalliert nichts und löscht keine App-Daten.
SdkPath und HelperApkPath sind optionale Parameter.
Dieser Weg wurde in der privaten Entwicklung auf Android 16 / SDK 36 verwendet;
die bereinigte Veröffentlichungskopie wurde nur gebaut, nicht installiert.

## Direkt am Handy mit UnknownAuto

Hierfür ist unser aa-install-helper nicht nötig. Verwende stattdessen
[UnknownAuto von GitMag](https://github.com/GitMag/UnknownAuto/) nach dessen aktueller Anleitung:

1. Die gebaute App-APK auf dem Handy bereitstellen. Dieses Repository bietet derzeit
   Quellcode, keinen fertigen APK-Download.
2. UnknownAuto aus dessen offiziellen GitHub-Releases installieren.
3. Shizuku einrichten und starten. Ohne Laptop erfordert das laut UnknownAuto Android 11+
   und die Kopplung über drahtloses Debugging bei aktiver WLAN-Verbindung.
4. UnknownAuto den Shizuku-Zugriff und die erforderliche Installationsfreigabe erteilen.
5. Die Ziel-APK in UnknownAuto auswählen, Paket/Version prüfen und installieren.
   Den Android-Installationsdialog manuell bestätigen.

Nach einem Handy-Neustart muss Shizuku für eine spätere Installation ggf. erneut gestartet werden.
Die genaue Einrichtung und unterstützten Versionen richten sich nach der verlinkten
UnknownAuto-Anleitung. In der privaten Entwicklung berichtete der Nutzer von einem
funktionierenden UnknownAuto-Weg; diese Veröffentlichungskopie wurde damit nicht neu geprüft.

## Updates und Grenzen

Auch spätere Updates über einen dieser beiden Wege installieren.
Der jeweilige Helfer wird nur beim Installieren/Aktualisieren benötigt, nicht bei jedem App-Start.
Gewöhnliches Run/Deploy oder adb install der Ziel-App kann die Installationsquellen verändern.

Eine vorhandene Installation lässt sich nur mit passender Signatur und zulässiger Version
aktualisieren. Diese Kopie enthält keinen privaten Signaturschlüssel; lokal gebaute Debug-APKs
sind nicht allgemein als Update einer fremd signierten Installation geeignet.
Bei einem Konflikt nicht einfach deinstallieren.

Installationsquellen sind technische Indizien, kein Beweis für Play-Store-Herkunft,
Android-Auto-Zertifizierung oder Funktion auf jedem Host. Abschließend im geparkten Auto prüfen,
ob die App erscheint, sich öffnet und Ziele übergibt. Keine automatische Änderung von Sicherheitsoptionen.

## Herkunft und Lizenz

Unser Skript-/Helferablauf basiert auf UnknownAuto, GitMag, MIT, Commit
f80f1dd0b25a723cb81a793c499e259e337fdd4f.
Die vollständigen Hinweise bleiben unter ../third_party/UnknownAuto-LICENSE.txt und
in den Helfer-Assets erhalten. Beim Laptop-Weg wird UnknownAuto nicht ausgeführt.
