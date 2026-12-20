package de.chatkorrektur;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Prüft Text über die kostenlose LanguageTool-API
 * (Rechtschreibung, Grammatik, Groß-/Kleinschreibung, Zeichensetzung)
 * und wendet jeweils den ersten Verbesserungsvorschlag an.
 */
public final class Korrektor {
	private static final String API = "https://api.languagetool.org/v2/check";
	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(3))
			.build();

	public record Ergebnis(String text, int anzahl) {}

	private record Aenderung(int start, int laenge, String ersatz) {}

	private Korrektor() {}

	public static CompletableFuture<Ergebnis> korrigiere(String text, Einstellungen cfg) {
		String body = "text=" + enc(text)
				+ "&language=" + enc(cfg.sprache)
				+ ("auto".equalsIgnoreCase(cfg.sprache) ? "&preferredVariants=" + enc("de-DE,en-US") : "");

		HttpRequest req = HttpRequest.newBuilder(URI.create(API))
				.timeout(Duration.ofSeconds(4))
				.header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
				.header("Accept", "application/json")
				.header("User-Agent", "ChatKorrektur-Minecraft-Mod/1.0")
				.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
				.build();

		return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
				.thenApply(antwort -> {
					if (antwort.statusCode() != 200) {
						throw new IllegalStateException("LanguageTool antwortet mit HTTP " + antwort.statusCode());
					}
					return anwenden(text, antwort.body(), cfg);
				});
	}

	private static Ergebnis anwenden(String text, String json, Einstellungen cfg) {
		JsonObject root = JsonParser.parseString(json).getAsJsonObject();
		JsonArray matches = root.getAsJsonArray("matches");
		List<Aenderung> aenderungen = new ArrayList<>();

		if (matches != null) {
			for (JsonElement el : matches) {
				JsonObject m = el.getAsJsonObject();
				int start = m.get("offset").getAsInt();
				int laenge = m.get("length").getAsInt();
				if (start < 0 || start + laenge > text.length()) continue;

				JsonArray vorschlaege = m.getAsJsonArray("replacements");
				if (vorschlaege == null || vorschlaege.isEmpty()) continue;
				String ersatz = vorschlaege.get(0).getAsJsonObject().get("value").getAsString();

				String original = text.substring(start, start + laenge);
				if (original.equals(ersatz)) continue;

				String art = "";
				JsonObject regel = m.getAsJsonObject("rule");
				if (regel != null && regel.has("issueType")) art = regel.get("issueType").getAsString();

				if (sollUebersprungen(original, art, cfg)) continue;
				aenderungen.add(new Aenderung(start, laenge, ersatz));
			}
		}

		// Von hinten nach vorne ersetzen, damit die Positionen stimmen; Überlappungen auslassen
		aenderungen.sort(Comparator.comparingInt(Aenderung::start).reversed());
		StringBuilder sb = new StringBuilder(text);
		int grenze = Integer.MAX_VALUE;
		int anzahl = 0;
		for (Aenderung a : aenderungen) {
			if (a.start() + a.laenge() > grenze) continue;
			sb.replace(a.start(), a.start() + a.laenge(), a.ersatz());
			grenze = a.start();
			anzahl++;
		}

		String ergebnis = sb.toString();
		if (cfg.punktAmEnde) {
			String mitPunkt = punktErgaenzen(ergebnis);
			if (!mitPunkt.equals(ergebnis)) {
				ergebnis = mitPunkt;
				anzahl++;
			}
		}
		return new Ergebnis(ergebnis, anzahl);
	}

	/** Spielernamen, Abkürzungen und Wörter aus der Ignorier-Liste nicht anfassen. */
	private static boolean sollUebersprungen(String original, String art, Einstellungen cfg) {
		String wort = original.trim();
		if (wort.isEmpty()) return false;
		if (cfg.wirdIgnoriert(wort)) return true;

		boolean rechtschreibung = "misspelling".equals(art);
		if (!rechtschreibung) return false;

		// Sieht aus wie ein Spielername: Ziffern, Unterstrich oder GroßBuchstaben mitten im Wort
		boolean ziffer = false, unterstrich = false, grossInnen = false, allesGross = true;
		for (int i = 0; i < wort.length(); i++) {
			char c = wort.charAt(i);
			if (Character.isDigit(c)) ziffer = true;
			if (c == '_') unterstrich = true;
			if (i > 0 && Character.isUpperCase(c)) grossInnen = true;
			if (Character.isLetter(c) && !Character.isUpperCase(c)) allesGross = false;
		}
		if (ziffer || unterstrich) return true;
		if (allesGross && wort.length() >= 2) return true; // Abkürzungen wie AFK, GG
		return grossInnen;
	}

	/** Setzt einen Punkt, wenn der Satz mit einem Buchstaben/einer Zahl endet und mehr als ein Wort hat. */
	private static String punktErgaenzen(String text) {
		String t = text.stripTrailing();
		if (t.isEmpty() || !t.contains(" ")) return text;
		char letztes = t.charAt(t.length() - 1);
		if (!Character.isLetterOrDigit(letztes)) return text;
		// Links nicht mit einem Punkt kaputtmachen
		int letztesLeer = t.lastIndexOf(' ');
		String letztesWort = t.substring(letztesLeer + 1).toLowerCase();
		if (letztesWort.startsWith("http") || letztesWort.startsWith("www.")) return text;
		return t + ".";
	}

	private static String enc(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}
}
