# ASDS Mobile 2.2.0-rc2 · 221

Entwicklung auf Basis von 2.2.0-rc1 (220). Anwendungs-ID ch.asds.mobile. Keine automatische Freigabe.

## Daten und Synchronisation

Die App erhält drafts_v1 und queue_v1, den lokalen Schlüsselalias und Room v1. Ein fehlendes R1-Dokument wird aus der verschlüsselten Präferenz geladen, in Room verschlüsselt gespeichert und als bestehende Präferenz erhalten. Es gibt kein älteres exportiertes Room-Schema als v1. Vor jeder späteren Schemaänderung eine explizite Migration und Tests gegen die archivierte Datenbank vorsehen.

Eine Übertragung bleibt lokal, wenn eine eindeutige Ziel-ID fehlt. Bei alten Antworten gilt ok=true mit positiver Ziel-ID, wenn Status und optionale Zuordnung nicht widersprechen. R1 verlangt zusätzlich passenden source_key sowie positive Revision. Die Antwortgrösse und Paginierung sind begrenzt. Die App zeigt lokale Fehlermeldungen und übernimmt keine Serverdiagnosen in die Warteschlange.

## Prüfablauf

- JDK 17 und SDK 35 verwenden. Mit ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease bauen.
- Die drei Node-Tests aus .github/workflows/studio-ci.yml ausführen. test_rc2.cjs vergleicht den serialisierten Nacht-Einsatz mit offline-time.txt. Die drei JSON-Antworten in androidTest sind synthetische Antworten der lokalen PHP-Prüfung.
- Ausschliesslich einen isolierten Testemulator ohne Netz mit Flugmodus verwenden. Prüfen, dass kein Standardnetz aktiv ist. Keine produktiven Konten, Entwürfe oder Cookies laden.
- Den 211-Debugstand mit synthetischem Entwurf, R1-Entwurf, Kundenkonfiguration und ausstehendem Auftrag befüllen. Mit demselben Testzertifikat 221 und die Test-APK jeweils mit install -r -t einspielen. Keine Deinstallation, kein Löschen der App-Daten.
- Instrumentierung ch.asds.mobile.test/androidx.test.runner.AndroidJUnitRunner mit -e from211 true starten. RC2RecoveryTest#persistentTransmission danach in drei separaten Aufrufen mit -e phase save, hold, confirm prüfen. Die Aufrufe simulieren die Übertragung mit aufgezeichneten Antworten. Das echte Netz und die Serveranmeldung in einer freigegebenen Testumgebung getrennt testen.

## Signierung und Sperrkriterien

1. Vor der Freigabe die tatsächlich verwendete Installation mit der lokalen Dokumentation abgleichen. Paket ch.asds.mobile und aktuell installierten Versionscode prüfen. Der RC2-Code 221 muss höher sein. Keine Debug-APK auf dem produktiven Gerät installieren.
2. Nach gesonderter Freigabe in Android Studio über Build → Generate Signed App Bundle / APK → APK → app den bisherigen Release-Keystore am Originalort auswählen, richtigen Alias wählen, Passwörter nur im Dialog eingeben und release bauen. Keine Kopie des Keystores oder Zugangsdaten ins Projekt, Repository, Archiv oder Cloud-Verzeichnis legen.
3. Mit apksigner verify --print-certs die Signatur der erzeugten APK prüfen und SHA-256 des Signaturzertifikats exakt mit dem der installierten APK vergleichen. Mit aapt dump badging Paket und Versionscode prüfen. Die separate SHA-256 der Datei ist kein Zertifikatvergleich.
4. Bei Abweichung, unbekannter Signatur oder fehlgeschlagener Prüfung anhalten. Keinesfalls deinstallieren oder App-Daten löschen. Erst mit separater Freigabe auf einem isolierten Referenzgerät das Update der signierten Vorversion mit synthetischen Daten durchspielen. App-Daten, Vorlagen, Warteschlange und Belege prüfen und Wiederherstellung vorbereiten.
5. Vor dem produktiven Wechsel ausstehende Aufträge und Sicherung prüfen. Eine ältere APK ist kein gesicherter Daten-Rollback. Die produktive Verteilung braucht eine eigene Entscheidung.

## Finale technische Vorbereitung

Das Update bleibt 221 über 211. Für die Vergleichsinstallation aus 7720fff nur im isolierten Testprojekt den AndroidJUnitRunner ergänzen, tools/test211/Seed211Test.kt nach app/src/androidTest/java/ch/asds/mobile kopieren und mit demselben Debug-Zertifikat bauen. Zum Upgrade-Test -e from211 true -e pairFixture true angeben. Die Testkopplung verwendet ausschliesslich ein synthetisches, gesichertes Cookie für example.invalid, die lokale Instanz-ID und Testeinstellungen. Bei aktivem Sperrauftrag ist die Entsperrung auch bei abgeschalteter optionaler Biometrie erforderlich. Der Server erhält die Quittung erst nach lokalem Speichern des Auftrags.

LoopbackTest ist ein optionaler Test für einen isolierten Emulator. Im Flugmodus -e loopback save zum Erzeugen und Speichern einer synthetischen Leistung verwenden. Nach Prozessende kann -e loopback send über adb reverse auf dem festen Loopback-Port 43712 die Antworten eines lokalen Testadapters verarbeiten. Der Adapter darf nur die synthetischen Testdaten an den lokalen PHP-Handler weiterleiten. Der Produktivcode bleibt auf HTTPS und die konfigurierte Portaladresse beschränkt. Keine echten Anmeldedaten im Test. Für die UI-Tests ist eine sichtbare Bildschirmtastatur erforderlich.

tools/Sign-ASDS.ps1 benötigt PowerShell 7.2+, JDK 17 und Build Tools 35.0.0. Der Prüflauf mit -UnsignedApk, -ApprovedSha256 und -TestSignedApk prüft Paket, Version, Datei-Hash und lehnt die Testsignatur für den Produktiveinsatz ab. Der echte Vorgang benötigt getrennte ausdrückliche Freigabe, -SignRelease, -Approved und einen neuen lokalen Ausgabepfad -OutputApk. Ausschliesslich in einer lokalen interaktiven Konsole ohne Protokollierung verwenden. Die Routine fragt erst dann nach Keystore und Alias. Passwörter ausschliesslich in den geschützten Dialogen der Originalwerkzeuge eingeben. Ein falsches Zertifikat blockiert die Signierung. Die Ausgabe wird erst nach erneuter Signatur- und Paketprüfung unter dem Zielnamen abgelegt. Übrig gebliebene Dateien mit unverified im Namen nie verwenden.
