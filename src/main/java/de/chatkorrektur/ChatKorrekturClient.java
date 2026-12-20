package de.chatkorrektur;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;

public class ChatKorrekturClient implements ClientModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("chatkorrektur");
	private static final int MAX_LAENGE = 256;

	private static Einstellungen cfg;
	/** true, während wir die korrigierte Nachricht selbst senden (damit sie nicht nochmal geprüft wird) */
	private static boolean sendeSelbst = false;
	/** Warteschlange, damit schnell hintereinander geschickte Nachrichten in der richtigen Reihenfolge ankommen */
	private static CompletableFuture<Void> warteschlange = CompletableFuture.completedFuture(null);
	private static boolean fehlerGemeldet = false;

	@Override
	public void onInitializeClient() {
		cfg = Einstellungen.laden();

		ClientSendMessageEvents.ALLOW_CHAT.register(nachricht -> {
			if (sendeSelbst || !cfg.aktiv) return true;
			if (nachricht.isBlank() || nachricht.startsWith("!") || nachricht.startsWith("#")) return true;

			// Nachricht erst einmal zurückhalten, prüfen lassen und dann senden
			warteschlange = warteschlange
					.handle((v, e) -> null)
					.thenCompose(v -> {
						CompletableFuture<Korrektor.Ergebnis> pruefung;
						try {
							pruefung = Korrektor.korrigiere(nachricht, cfg);
						} catch (Throwable t) {
							pruefung = CompletableFuture.failedFuture(t);
						}
						return pruefung.handle((ergebnis, fehler) -> {
							Minecraft.getInstance().execute(() -> senden(nachricht, ergebnis, fehler));
							return (Void) null;
						});
					});
			return false;
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> {
			dispatcher.register(befehl("rechtschreibung"));
			dispatcher.register(befehl("rs"));
		});

		LOGGER.info("Chat Korrektur geladen (Sprache: {})", cfg.sprache);
	}

	private static void senden(String original, Korrektor.Ergebnis ergebnis, Throwable fehler) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener verbindung = mc.getConnection();
		if (verbindung == null) return;

		String text = original;
		if (fehler != null) {
			LOGGER.warn("Korrektur fehlgeschlagen, sende Original", fehler);
			if (!fehlerGemeldet && mc.player != null) {
				mc.player.sendSystemMessage(Component.literal("✎ Korrektur gerade nicht erreichbar – Nachrichten werden unverändert gesendet.")
						.withStyle(ChatFormatting.GRAY));
				fehlerGemeldet = true;
			}
		} else if (ergebnis != null && ergebnis.anzahl() > 0 && ergebnis.text().length() <= MAX_LAENGE) {
			text = ergebnis.text();
			fehlerGemeldet = false;
			if (cfg.anzeige && mc.player != null) {
				mc.player.sendSystemMessage(Component.literal("✎ " + ergebnis.anzahl()
						+ (ergebnis.anzahl() == 1 ? " Korrektur" : " Korrekturen")).withStyle(ChatFormatting.DARK_GRAY));
			}
		}

		sendeSelbst = true;
		try {
			verbindung.sendChat(text);
		} finally {
			sendeSelbst = false;
		}
	}

	// ---------------- Befehle: /rechtschreibung bzw. /rs ----------------

	private static LiteralArgumentBuilder<FabricClientCommandSource> befehl(String name) {
		return ClientCommands.literal(name)
				.executes(ctx -> status(ctx.getSource()))
				.then(ClientCommands.literal("an").executes(ctx -> {
					cfg.aktiv = true; cfg.speichern();
					return info(ctx.getSource(), "Korrektur ist jetzt AN.");
				}))
				.then(ClientCommands.literal("aus").executes(ctx -> {
					cfg.aktiv = false; cfg.speichern();
					return info(ctx.getSource(), "Korrektur ist jetzt AUS.");
				}))
				.then(ClientCommands.literal("punkt")
						.then(ClientCommands.literal("an").executes(ctx -> {
							cfg.punktAmEnde = true; cfg.speichern();
							return info(ctx.getSource(), "Punkt am Satzende wird ergänzt.");
						}))
						.then(ClientCommands.literal("aus").executes(ctx -> {
							cfg.punktAmEnde = false; cfg.speichern();
							return info(ctx.getSource(), "Kein automatischer Punkt mehr.");
						})))
				.then(ClientCommands.literal("anzeige")
						.then(ClientCommands.literal("an").executes(ctx -> {
							cfg.anzeige = true; cfg.speichern();
							return info(ctx.getSource(), "Korrektur-Hinweis im Chat: AN.");
						}))
						.then(ClientCommands.literal("aus").executes(ctx -> {
							cfg.anzeige = false; cfg.speichern();
							return info(ctx.getSource(), "Korrektur-Hinweis im Chat: AUS.");
						})))
				.then(ClientCommands.literal("sprache")
						.then(ClientCommands.argument("code", StringArgumentType.word()).executes(ctx -> {
							cfg.sprache = StringArgumentType.getString(ctx, "code"); cfg.speichern();
							return info(ctx.getSource(), "Sprache: " + cfg.sprache + " (z. B. de-DE, de-AT, de-CH, en-US, auto)");
						})))
				.then(ClientCommands.literal("ignorieren")
						.then(ClientCommands.argument("wort", StringArgumentType.word()).executes(ctx -> {
							String w = StringArgumentType.getString(ctx, "wort");
							if (!cfg.wirdIgnoriert(w)) { cfg.ignorieren.add(w); cfg.speichern(); }
							return info(ctx.getSource(), "\"" + w + "\" wird nicht mehr korrigiert.");
						})))
				.then(ClientCommands.literal("entfernen")
						.then(ClientCommands.argument("wort", StringArgumentType.word()).executes(ctx -> {
							String w = StringArgumentType.getString(ctx, "wort");
							cfg.ignorieren.removeIf(i -> i.equalsIgnoreCase(w)); cfg.speichern();
							return info(ctx.getSource(), "\"" + w + "\" von der Ignorier-Liste entfernt.");
						})))
				.then(ClientCommands.literal("test")
						.then(ClientCommands.argument("text", StringArgumentType.greedyString()).executes(ctx -> {
							String t = StringArgumentType.getString(ctx, "text");
							FabricClientCommandSource quelle = ctx.getSource();
							Korrektor.korrigiere(t, cfg).whenComplete((erg, fehler) -> Minecraft.getInstance().execute(() -> {
								if (fehler != null) {
									quelle.sendError(Component.literal("Korrektur nicht erreichbar: " + fehler.getMessage()));
								} else {
									quelle.sendFeedback(Component.literal("Vorher: ").withStyle(ChatFormatting.GRAY)
											.append(Component.literal(t).withStyle(ChatFormatting.WHITE)));
									quelle.sendFeedback(Component.literal("Nachher: ").withStyle(ChatFormatting.GRAY)
											.append(Component.literal(erg.text()).withStyle(ChatFormatting.GREEN)));
								}
							}));
							return 1;
						})));
	}

	private static int status(FabricClientCommandSource q) {
		q.sendFeedback(Component.literal("── Chat Korrektur ──").withStyle(ChatFormatting.GOLD));
		q.sendFeedback(Component.literal("Status: " + (cfg.aktiv ? "AN" : "AUS")
				+ " | Sprache: " + cfg.sprache
				+ " | Punkt: " + (cfg.punktAmEnde ? "an" : "aus")
				+ " | Hinweis: " + (cfg.anzeige ? "an" : "aus")).withStyle(ChatFormatting.YELLOW));
		q.sendFeedback(Component.literal("/rs an|aus · /rs punkt an|aus · /rs anzeige an|aus · /rs sprache <code>")
				.withStyle(ChatFormatting.GRAY));
		q.sendFeedback(Component.literal("/rs ignorieren <wort> · /rs entfernen <wort> · /rs test <text>")
				.withStyle(ChatFormatting.GRAY));
		return 1;
	}

	private static int info(FabricClientCommandSource q, String text) {
		q.sendFeedback(Component.literal("✎ " + text).withStyle(ChatFormatting.YELLOW));
		return 1;
	}
}
