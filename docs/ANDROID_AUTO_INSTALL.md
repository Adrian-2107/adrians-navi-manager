# Optionales lokales Installationswerkzeug
Der Debug-Build benötigt weder Handy noch Installationshelfer zur Laufzeit.
Dieses Skript ist ein separates Entwicklerwerkzeug, keine offizielle Android-Auto-Freischaltung
und kein Ersatz für die Anforderungen einer Store-Veröffentlichung.

## Voraussetzungen
Windows PowerShell, JDK 21, Android SDK mit platform-tools/build-tools,
autorisiertes USB-Debugging, Android 15 (SDK 35) oder neuer.
In der ursprünglichen lokalen Entwicklung wurde der Primärweg auf Android 16 (SDK 36)
verwendet. Für diese Veröffentlichungskopie wurde nichts installiert.

Nach dem Build aus dem Projektordner (Platzhalter durch eigene Gerätekennung ersetzen):
```powershell
.\scripts\Install-AndroidAuto.ps1 -Serial '<GERAETESERIENNUMMER>' -ApkPath '.\app\build\outputs\apk\debug\app-debug.apk' -ExpectedPackage de.meinpanel.arena
```
SdkPath und HelperApkPath sind optionale vorhandene Skriptparameter.
Der Standard-SDK-Pfad unter Windows basiert auf LOCALAPPDATA, nicht auf einem festen Benutzernamen.

Nur der Helfer wird bei Bedarf per adb install -r installiert.
Die Ziel-App wird über einen tatsächlich vorhandenen System-Paketinstaller installiert.
Installieren/Aktualisieren am Handy manuell bestätigen; danach im Skript OK eingeben.
Bei Abbruch ABBRUCH eingeben. Keine Sicherheitsoptionen automatisch ändern.
Das Skript prüft Paket, SDK, Version und Signatur und stoppt bei Konflikten; es deinstalliert nicht.
Die APK dieser Kopie nutzt den lokalen Debug-Schlüssel des jeweiligen Entwicklers.
Sie ist deshalb nicht allgemein als Update einer vorhandenen privaten Installation geeignet.

## Ablauf und Grenzen
aa-install-helper besitzt eine eigene applicationId und Provider-Authority.
Die durch DUMP geschützte Activity nimmt ADB-Aufträge an. Die APK wird aus dem
app-spezifischen externen Eingangsverzeichnis in den privaten Cache kopiert und geprüft.
Der nicht exportierte read-only Provider gibt ausschließlich install.apk mit MIME
application/vnd.android.package-archive heraus. Die Activity erteilt dem geprüften
Systeminstaller ausdrücklich URI-Leserechte. Abschließend werden Freigaben/Dateien bereinigt.
QUERY_ALL_PACKAGES und REQUEST_INSTALL_PACKAGES gehören ausschließlich zum Helfer.
Der Helfer benötigt kein Internet, kein Shizuku und bietet keine beliebigen Shellbefehle.

Der primäre Shell-Start setzt die im Code dokumentierten Installer-/Referrer-Metadaten.
Nur nach abgeschlossener Installation mit unerwarteten Quellen erlaubt das Skript einen
einmaligen alternativen Start aus der Helfer-Activity; bei Abbruch/Fehler keine Schleife.
Eine etwa nötige Freigabe „Aus dieser Quelle zulassen“ erfolgt manuell für den Helfer.
Die Extras können vom System ignoriert werden. Der Alternativweg ist nicht allgemein
geräteübergreifend nachgewiesen.

Version, pm path, Signatur, lastUpdateTime, installingPackageName und initiatingPackageName
werden geprüft; Belege landen lokal unter dem ignorierten artifacts/installations.
Erwartete Indizien sind com.android.vending als installingPackageName und ein Systeminstaller
als initiatingPackageName. Das beweist weder Play-Store-Herkunft noch Android-Auto-Zulassung
oder die tatsächliche Anzeige im Auto.
Nach Verbindungsabbruch kann Bereinigung ausstehen; der nächste init bereinigt alte Sitzungsteile.

Spätere Updates ebenfalls über dieses Skript installieren; gewöhnliches Run/Deploy oder
adb install der Ziel-App kann Installationsquellen verändern.
Nie ungefragt deinstallieren oder Daten löschen. Der Helfer wird nicht bei jedem App-Start benötigt.

## Herkunft
Intent-Ablauf nach UnknownAuto von GitMag, MIT, Commit
f80f1dd0b25a723cb81a793c499e259e337fdd4f:
https://github.com/GitMag/UnknownAuto
Lizenz unverändert in ../third_party/UnknownAuto-LICENSE.txt und den Helfer-Assets.
UnknownAuto selbst wird nicht ausgeführt.
