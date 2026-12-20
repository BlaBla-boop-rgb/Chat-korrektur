package de.chatkorrektur;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Einstellungen, gespeichert in .minecraft/config/chatkorrektur.json */
public class Einstellungen {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path DATEI = FabricLoader.getInstance().getConfigDir().resolve("chatkorrektur.json");

	/** Korrektur an/aus */
	public boolean aktiv = true;
	/** Sprache für LanguageTool: z. B. "de-DE", "de-AT", "de-CH", "en-US" oder "auto" */
	public String sprache = "de-DE";
	/** Fehlenden Punkt am Satzende ergänzen */
	public boolean punktAmEnde = true;
	/** Kleine graue Info im Chat, wenn etwas korrigiert wurde */
	public boolean anzeige = true;
	/** Wörter, die nie verändert werden (Spielernamen, Abkürzungen ...) */
	public List<String> ignorieren = new ArrayList<>(List.of(
			"gg", "afk", "lol", "xd", "brb", "np", "ty", "thx", "wb", "gl", "hf", "ok", "okay",
			"pvp", "pve", "op", "lag", "spawn", "base", "farm", "craft", "mod", "mods", "plugin",
			"discord", "minecraft", "genshin", "nether", "end", "creeper", "elytra", "netherite",
			"redstone", "mob", "mobs", "lmao", "omg", "wtf", "idk", "irl", "dc", "tp", "tpa"
	));

	public boolean wirdIgnoriert(String wort) {
		String w = wort.toLowerCase(Locale.ROOT);
		for (String i : ignorieren) {
			if (i.toLowerCase(Locale.ROOT).equals(w)) return true;
		}
		return false;
	}

	public static Einstellungen laden() {
		if (Files.exists(DATEI)) {
			try (Reader r = Files.newBufferedReader(DATEI, StandardCharsets.UTF_8)) {
				Einstellungen e = GSON.fromJson(r, Einstellungen.class);
				if (e != null) {
					if (e.ignorieren == null) e.ignorieren = new ArrayList<>();
					if (e.sprache == null || e.sprache.isBlank()) e.sprache = "de-DE";
					return e;
				}
			} catch (Exception ex) {
				ChatKorrekturClient.LOGGER.warn("Konnte chatkorrektur.json nicht lesen, nutze Standardwerte", ex);
			}
		}
		Einstellungen e = new Einstellungen();
		e.speichern();
		return e;
	}

	public void speichern() {
		try {
			Files.createDirectories(DATEI.getParent());
			try (Writer w = Files.newBufferedWriter(DATEI, StandardCharsets.UTF_8)) {
				GSON.toJson(this, w);
			}
		} catch (Exception ex) {
			ChatKorrekturClient.LOGGER.warn("Konnte chatkorrektur.json nicht speichern", ex);
		}
	}
}
