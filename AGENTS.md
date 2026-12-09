# Veröffentlichungskopie
App-Anzeigename Adrians Navi Manager, applicationId de.meinpanel.arena.
Diese Kopie enthält ausschließlich neutrale Standardziele und keine privaten Bildressourcen.
Originalprojekt und echte Benutzerdaten nicht einlesen, kopieren oder verändern.
Android-Auto-Grid ohne eigenen Titel, Originaldarstellung, kein Ambient, keine Tonkacheln.
Standardnavigation bleibt CarContext.ACTION_NAVIGATE. Handy-Test beweist keine Auto-Übergabe.
Änderungen an bestehenden Daten und Funktionen konservativ behandeln.
Dateien über Android-Studio-MCP lesen/ändern, wenn verfügbar.
Build: JDK 21, ./gradlew :app:assembleDebug :aa-install-helper:assembleDebug.
Keine Installation und keine automatisierten Geräte-/DHU-Tests ohne ausdrücklichen Auftrag.
Falls eine PC-Installation beauftragt wird, ausschließlich scripts/Install-AndroidAuto.ps1
mit expliziten Serial, ApkPath und ExpectedPackage verwenden.
Alternativ ist die manuelle Handy-Installation über UnknownAuto dokumentiert;
sie ersetzt keinen Nachweis der tatsächlichen Auto-Funktion. Siehe docs/ANDROID_AUTO_INSTALL.md.
Keine Deinstallation/Datenlöschung. Lizenzhinweise in docs/LICENSING.md beachten.
Keinen Remote setzen und nichts hochladen ohne ausdrücklichen Auftrag.
