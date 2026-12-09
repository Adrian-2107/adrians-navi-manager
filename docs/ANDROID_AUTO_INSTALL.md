# Installation direkt am Handy

Für die Nutzung dieser selbst gebauten App in Android Auto ist ein besonderer
Installationsweg vorgesehen: [UnknownAuto von GitMag](https://github.com/GitMag/UnknownAuto/).
Eine gewöhnliche APK-Installation ersetzt diesen Ablauf nicht.

## Voraussetzungen
- Die App als einzelne APK auf dem Handy.
- UnknownAuto und Shizuku nach der aktuellen Anleitung des verlinkten Projekts.
- Android 11+ für die Shizuku-Einrichtung ohne Laptop über drahtloses Debugging und WLAN.

## Schritte
1. [Die App-APK herunterladen](https://github.com/Adrian-2107/adrians-navi-manager/releases/download/v1.0.0-preview/Adrians-Navi-Manager-1.0-debug.apk)
   (Version 1.0, Debug-Testversion mit neutralen Beispielzielen).
2. UnknownAuto aus dessen offiziellen GitHub-Releases installieren.
3. Shizuku nach der UnknownAuto-Anleitung einrichten und starten.
4. UnknownAuto den Shizuku-Zugriff und die erforderliche Installationsfreigabe erteilen.
5. Die Ziel-APK in UnknownAuto auswählen und Paket sowie Version prüfen.
6. Installieren antippen und den Android-Installationsdialog bestätigen.
7. Im geparkten Auto prüfen, ob die App erscheint, sich öffnet und Ziele übergibt.

Nach einem Handy-Neustart muss Shizuku für eine spätere Installation ggf. erneut gestartet werden.
Die genauen Einrichtungsschritte und unterstützten Versionen richten sich nach der
aktuellen UnknownAuto-Anleitung. Es ist keine automatische Änderung von Sicherheitsoptionen nötig.

## Updates
Auch Updates mit UnknownAuto installieren. Für den normalen App-Start wird es nicht benötigt.
Updates brauchen eine passende Signatur und zulässige Version. Bei einem Konflikt nicht
einfach deinstallieren, da dabei gespeicherte Ziele verloren gehen können.
Diese Veröffentlichungskopie enthält keinen privaten Signaturschlüssel.

## Einordnung und Herkunft
In der privaten Entwicklung berichtete der Nutzer von einem funktionierenden UnknownAuto-Weg.
Diese bereinigte Kopie wurde gebaut, aber nicht erneut mit UnknownAuto oder im Auto geprüft.
Installationsmetadaten garantieren keine Android-Auto-Zertifizierung oder Funktion auf jedem Host.

UnknownAuto stammt von GitMag und steht unter MIT-Lizenz.
Vorhandene Hinweise zum im Quellcode enthaltenen Entwicklerhelfer bleiben unverändert unter
[third_party/UnknownAuto-LICENSE.txt](../third_party/UnknownAuto-LICENSE.txt) erhalten;
für den hier beschriebenen Handy-Weg wird dieser eigene Helfer nicht benötigt.
