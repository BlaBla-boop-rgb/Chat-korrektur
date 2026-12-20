# Chat Korrektur (Fabric, Minecraft Java 26.3)

Korrigiert deine Chat-Nachrichten automatisch, bevor sie gesendet werden:
Rechtschreibung, Grammatik, Groß-/Kleinschreibung und Zeichensetzung (über die kostenlose LanguageTool-API).

## Bauen
Alles in ein GitHub-Repo hochladen → GitHub Actions baut automatisch →
unter *Actions → letzter Lauf → Artifacts* die `chatkorrektur-1.0.0.jar` herunterladen
und zusammen mit der Fabric API in den `mods`-Ordner legen.

## Befehle (`/rechtschreibung` oder kurz `/rs`)
| Befehl | Wirkung |
|---|---|
| `/rs` | Status anzeigen |
| `/rs an` / `/rs aus` | Korrektur ein-/ausschalten |
| `/rs punkt an\|aus` | Punkt am Satzende ergänzen |
| `/rs anzeige an\|aus` | kleinen Hinweis „✎ 2 Korrekturen" zeigen |
| `/rs sprache de-DE` | Sprache (de-DE, de-AT, de-CH, en-US, auto) |
| `/rs ignorieren <Wort>` | Wort nie korrigieren (z. B. Spielernamen) |
| `/rs entfernen <Wort>` | Wort wieder aus der Ignorier-Liste nehmen |
| `/rs test <Text>` | Korrektur ansehen, ohne zu senden |

Befehle (alles mit `/`) werden nie verändert, ebenso Nachrichten, die mit `!` oder `#` beginnen.
Einstellungen liegen in `.minecraft/config/chatkorrektur.json`.

Hinweis: Jede Chat-Nachricht wird zur Prüfung an api.languagetool.org geschickt.
Ist der Dienst nicht erreichbar, geht die Nachricht nach max. ~4 Sekunden unverändert raus.
