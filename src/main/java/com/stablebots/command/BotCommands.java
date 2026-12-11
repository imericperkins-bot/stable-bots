package com.stablebots.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.stablebots.StableBotsMod;
import com.stablebots.ai.FightStyle;
import com.stablebots.ai.SkillKnob;
import com.stablebots.ai.Trait;
import com.stablebots.ai.SkillLevel;
import com.stablebots.gui.SettingsGui;
import com.stablebots.ai.Technique;
import com.stablebots.bot.BotManager;
import com.stablebots.bot.BotPlayer;
import com.stablebots.chat.PhraseBank;
import com.stablebots.data.BotProfile;
import com.stablebots.data.Settings;
import com.stablebots.team.KitDef;
import com.stablebots.team.Team;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Arrays;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/**
 * /stablebot is the main command (aliases /stablebots and /sb).
 */
public final class BotCommands {
    private BotCommands() {}
    private static final String[] ROOTS = {"stablebot", "stablebots", "stable", "sb"};
    private static BotManager m() { return StableBotsMod.BOTS; }

    /** Version-sensitive: permission checks changed in 1.21.9+. Adjust here if it doesn't compile. */
    private static boolean op(ServerCommandSource s) { return s.hasPermissionLevel(2); }

    public static void register(CommandDispatcher<ServerCommandSource> d) {
        for (String root : ROOTS) d.register(tree(root));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> tree(String root) {
        LiteralArgumentBuilder<ServerCommandSource> r = literal(root).requires(BotCommands::op);

        r.then(literal("spawn").then(argument("name", StringArgumentType.word())
                .executes(c -> spawn(c, null))
                .then(argument("team", StringArgumentType.word()).executes(c -> spawn(c, StringArgumentType.getString(c, "team"))))));

        r.then(literal("remove").then(argument("name", StringArgumentType.word()).executes(c -> {
            String n = StringArgumentType.getString(c, "name");
            if (n.equals("all")) m().removeAll(); else m().remove(n);
            return fb(c, "Removed " + n);
        })));

        r.then(literal("teammassspawn").then(argument("team", StringArgumentType.word())
                .then(argument("count", IntegerArgumentType.integer(1, 100))
                        .executes(c -> mass(c, 8))
                        .then(argument("radius", IntegerArgumentType.integer(1, 100)).executes(c -> mass(c, IntegerArgumentType.getInteger(c, "radius")))))));

        r.then(literal("respawn").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            m().autoRespawn = BoolArgumentType.getBool(c, "on"); return fb(c, "Auto respawn: " + m().autoRespawn);
        })));

        r.then(literal("profile").then(argument("name", StringArgumentType.word()).executes(c -> {
            BotProfile p = m().store.profiles.get(StringArgumentType.getString(c, "name"));
            return fb(c, p == null ? "No such bot." : p.summary());
        })));

        // ---- trade permissions / debugging
        r.then(literal("trade")
                .then(literal("allow").then(argument("player", StringArgumentType.word()).executes(c -> {
                    String p = StringArgumentType.getString(c, "player").toLowerCase();
                    m().store.lists.deny.remove(p); m().store.lists.allow.add(p); m().store.save();
                    return fb(c, p + " may now receive gifts from bots, and trade with them."); })))
                .then(literal("deny").then(argument("player", StringArgumentType.word()).executes(c -> {
                    String p = StringArgumentType.getString(c, "player").toLowerCase();
                    m().store.lists.allow.remove(p); m().store.lists.deny.add(p); m().store.save();
                    return fb(c, p + " is blocked: bots ignore their offers and requests and never give them items."); })))
                .then(literal("clear").then(argument("player", StringArgumentType.word()).executes(c -> {
                    String p = StringArgumentType.getString(c, "player").toLowerCase();
                    m().store.lists.allow.remove(p); m().store.lists.deny.remove(p); m().store.save();
                    return fb(c, p + " removed from both lists."); })))
                .then(literal("list").executes(c -> fb(c, "Allowed: " + m().store.lists.allow + "\nDenied: " + m().store.lists.deny)))
                .then(literal("needs").then(argument("bot", StringArgumentType.word()).executes(c -> {
                    BotPlayer b = m().get(StringArgumentType.getString(c, "bot"));
                    if (b == null) return fb(c, "No such bot.");
                    var l = b.brain.trade.describeNeeds();
                    return fb(c, l.isEmpty() ? "Needs nothing." : "Needs (from its own inventory):\n" + String.join("\n", l)); })))
                .then(literal("status").then(argument("bot", StringArgumentType.word()).executes(c -> {
                    BotPlayer b = m().get(StringArgumentType.getString(c, "bot"));
                    if (b == null) return fb(c, "No such bot.");
                    StringBuilder sb = new StringBuilder("Request memory for " + b.getName().getString() + ":");
                    b.brain.profile.requests.forEach((k, v) -> sb.append("\n").append(k).append(" asks=").append(v.asks)
                            .append(v.unanswered ? " UNANSWERED" : "").append(v.gaveUp ? " gave-up" : "")
                            .append(v.fulfilledBy.isEmpty() ? "" : " last helped by " + v.fulfilledBy));
                    sb.append("\nHelpers: ").append(b.brain.profile.helpers).append(" | items given: ").append(b.brain.profile.given);
                    return fb(c, sb.toString()); }))));

        // ---- free for all: /stablebot ffa <count> [kit] | ffa stop | ffa status
        r.then(literal("ffa")
                .then(literal("stop").executes(c -> { m().stopFfa(); return fb(c, "FFA ended and its bots were removed."); }))
                .then(literal("status").executes(c -> fb(c, m().ffaActive() ? "FFA running, " + m().ffaAlive().size() + " alive: " + m().ffaAlive() : "No FFA running.")))
                .then(argument("players", IntegerArgumentType.integer(2, 40))
                        .executes(c -> ffa(c, null))
                        .then(argument("kit", StringArgumentType.word()).suggests(BotCommands::suggestKits)
                                .executes(c -> ffa(c, StringArgumentType.getString(c, "kit"))))));

        // ---- /stablebot command set: summon, heal, equip, difficulty, style, aggressive, follow, defend, train, traits
        r.then(literal("summon").then(argument("name", StringArgumentType.word())
                .executes(c -> spawn(c, null))
                .then(argument("team", StringArgumentType.word()).executes(c -> spawn(c, StringArgumentType.getString(c, "team"))))));

        r.then(literal("heal").then(argument("name", StringArgumentType.word()).executes(c -> {
            var l = m().select(StringArgumentType.getString(c, "name"));
            if (l.isEmpty()) return fb(c, "No such bot.");
            l.forEach(b -> m().heal(b));
            return fb(c, "Healed " + l.size() + " bot(s)."); })));

        r.then(literal("equip").then(argument("name", StringArgumentType.word())
                .then(argument("kit", StringArgumentType.word()).suggests(BotCommands::suggestKits).executes(c -> {
                    var l = m().select(StringArgumentType.getString(c, "name"));
                    String kit = StringArgumentType.getString(c, "kit");
                    if (l.isEmpty()) return fb(c, "No such bot.");
                    if (m().store.kitStore.get(kit) == null) return fb(c, "No kit called " + kit + ". Kits: " + m().store.kitStore.names());
                    l.forEach(b -> m().equip(b, kit));
                    return fb(c, "Equipped kit " + kit + " on " + l.size() + " bot(s)."); }))));

        r.then(literal("difficulty").then(argument("a", StringArgumentType.word()).suggests(BotCommands::suggestLevels)
                .executes(c -> difficulty(c, null, StringArgumentType.getString(c, "a")))
                .then(argument("b", StringArgumentType.word()).suggests(BotCommands::suggestLevels)
                        .executes(c -> difficulty(c, StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"))))));

        r.then(literal("style").then(argument("a", StringArgumentType.word()).suggests(BotCommands::suggestStyles)
                .executes(c -> style(c, null, StringArgumentType.getString(c, "a")))
                .then(argument("b", StringArgumentType.word()).suggests(BotCommands::suggestStyles)
                        .executes(c -> style(c, StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"))))));

        r.then(literal("aggressive").then(argument("a", StringArgumentType.word())
                .executes(c -> aggressive(c, null, StringArgumentType.getString(c, "a")))
                .then(argument("b", StringArgumentType.word())
                        .executes(c -> aggressive(c, StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"))))));

        for (String mode : new String[]{"follow", "defend"}) {
            boolean defend = mode.equals("defend");
            r.then(literal(mode)
                    .then(literal("stop").executes(c -> stopFollow(c, "all"))
                            .then(argument("bot", StringArgumentType.word()).executes(c -> stopFollow(c, StringArgumentType.getString(c, "bot")))))
                    .then(argument("a", StringArgumentType.word())
                            .executes(c -> follow(c, null, StringArgumentType.getString(c, "a"), defend))
                            .then(argument("b", StringArgumentType.word())
                                    .executes(c -> follow(c, StringArgumentType.getString(c, "a"), StringArgumentType.getString(c, "b"), defend)))));
        }

        r.then(literal("train")
                .then(literal("stop").executes(c -> { m().stopTraining(); return fb(c, "Training stopped."); }))
                .then(argument("name", StringArgumentType.word()).executes(c -> {
                    String n = StringArgumentType.getString(c, "name");
                    return fb(c, m().trainBot(n) ? "Training started: " + n + " is sparring with a partner. Use /stablebot train stop to end it." : "No such bot."); })));

        r.then(literal("traits").then(argument("name", StringArgumentType.word())
                .executes(c -> showTraits(c, StringArgumentType.getString(c, "name")))
                .then(literal("reset").executes(c -> {
                    var l = m().select(StringArgumentType.getString(c, "name"));
                    if (l.isEmpty()) return fb(c, "No such bot.");
                    for (BotPlayer b : l) { var p = b.brain.profile; p.tAggression = 75; p.tReaction = 65; p.tAim = 81; p.tMovement = 80; p.tDefense = 75; p.tAwareness = 85; }
                    m().store.save(); return fb(c, "Traits reset to defaults for " + l.size() + " bot(s)."); }))
                .then(literal("gui").executes(c -> {
                    BotPlayer b = m().get(StringArgumentType.getString(c, "name"));
                    if (b == null) return fb(c, "No such bot.");
                    SettingsGui.openTraits(c.getSource().getPlayerOrThrow(), b.brain.profile); return 1; }))
                .then(argument("trait", StringArgumentType.word()).suggests((c, b) -> {
                            for (Trait t : Trait.values()) b.suggest(t.name().toLowerCase()); return b.buildFuture(); })
                        .then(argument("value", IntegerArgumentType.integer(0, 100)).executes(c -> {
                            Trait t = Trait.parse(StringArgumentType.getString(c, "trait"));
                            if (t == null) return fb(c, "Unknown trait. Use: aggression, reaction, aim, movement, defense, awareness.");
                            var l = m().select(StringArgumentType.getString(c, "name"));
                            if (l.isEmpty()) return fb(c, "No such bot.");
                            int v = IntegerArgumentType.getInteger(c, "value");
                            l.forEach(b -> t.set(b.brain.profile, v));
                            m().store.save();
                            return fb(c, t.label + " = " + v + "% for " + l.size() + " bot(s)."); })))));

        // ---- kits (saved from your inventory, plus kits imported from VexBot's kit file)
        r.then(literal("kit")
                .then(literal("save").then(argument("name", StringArgumentType.word()).executes(c -> saveKit(c))))
                .then(literal("create").then(argument("name", StringArgumentType.word()).executes(c -> saveKit(c))))
                .then(literal("delete").then(argument("name", StringArgumentType.word()).suggests(BotCommands::suggestKits).executes(c -> {
                    String n = StringArgumentType.getString(c, "name").toLowerCase();
                    boolean ok = m().store.kitStore.kits.remove(n) != null; m().store.save();
                    return fb(c, ok ? "Deleted kit " + n : "No saved kit called " + n + " (imported kits can't be deleted here)."); })))
                .then(literal("list").executes(c -> {
                    var ks = m().store.kitStore;
                    return fb(c, "Saved kits: " + ks.kits.keySet() + "\nImported kits: " + ks.imported.keySet()); }))
                .then(literal("reload").executes(c -> {
                    int n = m().store.kitStore.reimport(c.getSource().getServer().getRegistryManager());
                    var p = m().store.kitStore.resolveSource();
                    return fb(c, "Imported " + n + " kit(s) from " + (p == null ? "(no kit file found - use /stablebot kit source <path>)" : p)); }))
                .then(literal("source").then(argument("path", StringArgumentType.greedyString()).executes(c -> {
                    m().store.kitStore.sourceFile = StringArgumentType.getString(c, "path").trim(); m().store.save();
                    int n = m().store.kitStore.reimport(c.getSource().getServer().getRegistryManager());
                    return fb(c, "Kit file set. Imported " + n + " kit(s)."); }))));

        // ---- list / reload / say
        r.then(literal("list").executes(c -> {
            if (m().all().isEmpty()) return fb(c, "No bots spawned.");
            StringBuilder sb = new StringBuilder("Bots (" + m().all().size() + "):");
            for (BotPlayer b : m().all()) {
                var br = b.brain;
                sb.append("\n").append(b.getName().getString()).append(" | team ").append(br.teamId == null ? "-" : br.teamId)
                  .append(br.commander ? " (commander)" : "").append(" | ")
                  .append(br.profile.wins).append("W/").append(br.profile.losses).append("L | skill ")
                  .append((int) (br.profile.skill * 100)).append("% | ").append(br.profile.style);
            }
            return fb(c, sb.toString());
        }));
        r.then(literal("reload").executes(c -> { m().store.load(); return fb(c, "Reloaded profiles, teams, phrases and settings."); }));
        r.then(literal("say").then(argument("name", StringArgumentType.word()).then(argument("text", StringArgumentType.greedyString()).executes(c -> {
            BotPlayer b = m().get(StringArgumentType.getString(c, "name"));
            if (b == null) return fb(c, "No such bot.");
            c.getSource().getServer().getPlayerManager().broadcast(Text.literal("<" + b.getName().getString() + "> " + StringArgumentType.getString(c, "text")), false);
            return 1;
        }))));

        // ---- settings: /stablebots settings [key] [value] | reset
        r.then(literal("settings")
                .executes(c -> {
                    var src = c.getSource();
                    if (src.getPlayer() != null) { SettingsGui.openMain(src.getPlayer()); return 1; }
                    return fb(c, describeSettings());
                })
                .then(literal("list").executes(c -> fb(c, describeSettings())))
                .then(literal("reset").executes(c -> { m().store.settings = new Settings(); m().store.save(); return fb(c, "Settings reset to defaults."); }))
                .then(argument("key", StringArgumentType.word()).suggests((c, b) -> {
                            for (var f : Settings.class.getFields()) b.suggest(f.getName()); return b.buildFuture(); })
                        .executes(c -> fb(c, describeOne(StringArgumentType.getString(c, "key"))))
                        .then(argument("value", StringArgumentType.word()).executes(c -> fb(c,
                                setSetting(StringArgumentType.getString(c, "key"), StringArgumentType.getString(c, "value")))))));

        // ---- training
        r.then(literal("training")
                .then(literal("start").then(argument("pairs", IntegerArgumentType.integer(1, 20))
                        .executes(c -> train(c, 20))
                        .then(argument("radius", IntegerArgumentType.integer(5, 100)).executes(c -> train(c, IntegerArgumentType.getInteger(c, "radius"))))))
                .then(literal("stop").executes(c -> { m().stopTraining(); return fb(c, "Training stopped."); })));

        // ---- phrases
        r.then(literal("phrase")
                .then(literal("add").then(RequiredArgumentBuilder.<ServerCommandSource, String>argument("category", StringArgumentType.word())
                        .suggests((c, b) -> { for (PhraseBank.Category x : PhraseBank.Category.values()) b.suggest(x.name()); return b.buildFuture(); })
                        .then(argument("text", StringArgumentType.greedyString()).executes(c -> {
                            PhraseBank.Category k = category(c); if (k == null) return fb(c, "Unknown category. Use: " + Arrays.toString(PhraseBank.Category.values()));
                            m().store.phrases.add(k, StringArgumentType.getString(c, "text")); m().store.save();
                            return fb(c, "Added to " + k);
                        }))))
                .then(literal("list").then(argument("category", StringArgumentType.word()).executes(c -> {
                    PhraseBank.Category k = category(c); if (k == null) return fb(c, "Unknown category.");
                    var l = m().store.phrases.list(k); StringBuilder sb = new StringBuilder(k + " (" + l.size() + "):");
                    for (int i = 0; i < l.size(); i++) sb.append("\n").append(i).append(": ").append(l.get(i));
                    return fb(c, sb.toString());
                })))
                .then(literal("remove").then(argument("category", StringArgumentType.word()).then(argument("index", IntegerArgumentType.integer(0)).executes(c -> {
                    PhraseBank.Category k = category(c); if (k == null) return fb(c, "Unknown category.");
                    boolean ok = m().store.phrases.remove(k, IntegerArgumentType.getInteger(c, "index")); m().store.save();
                    return fb(c, ok ? "Removed." : "Bad index.");
                })))));

        // ---- teams
        var t = argument("id", StringArgumentType.word());
        t.then(literal("info").executes(c -> { Team x = team(c); return fb(c, "Team " + x.id + "\ntalk=" + (int) (x.talk * 100) + "% skillCap=" + (int) (x.skillCap * 100)
                + "% skillBoost=" + (int) (x.skillBoost * 100) + "% maxFocus=" + x.maxFocus + "\ncommanderChance=" + (int) (x.commanderChance * 100)
                + "%\nkit items=" + x.kit.slots.size() + " commanderKit items=" + x.commanderKit.slots.size() + "\nskill sliders (team overrides)=" + x.knobs + "\ndisabled=" + x.disabled); }));
        t.then(literal("technique").then(argument("name", StringArgumentType.word()).suggests((c, b) -> {
                    for (Technique x : Technique.values()) b.suggest(x.name().toLowerCase()); return b.buildFuture(); })
                .then(argument("on", BoolArgumentType.bool()).executes(c -> {
                    Technique tech = Technique.parse(StringArgumentType.getString(c, "name"));
                    if (tech == null) return fb(c, "Unknown technique. Use: " + Arrays.toString(Technique.values()));
                    Team x = team(c);
                    if (BoolArgumentType.getBool(c, "on")) x.disabled.remove(tech); else x.disabled.add(tech);
                    m().store.save();
                    return fb(c, tech + (BoolArgumentType.getBool(c, "on") ? " enabled" : " disabled") + " for " + x.id);
                }))));
        t.then(literal("talk").then(argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
            team(c).talk = IntegerArgumentType.getInteger(c, "percent") / 100.0; m().store.save(); return fb(c, "Talk level set."); })));
        t.then(literal("skillcap").then(argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
            team(c).skillCap = IntegerArgumentType.getInteger(c, "percent") / 100.0; m().store.save(); return fb(c, "Skill cap set."); })));
        t.then(literal("skillboost").then(argument("percent", IntegerArgumentType.integer(-50, 50)).executes(c -> {
            team(c).skillBoost = IntegerArgumentType.getInteger(c, "percent") / 100.0; m().store.save(); return fb(c, "Skill boost set."); })));
        t.then(literal("skill").then(argument("knob", StringArgumentType.word()).suggests((c, b) -> {
                    for (SkillKnob k : SkillKnob.values()) b.suggest(k.name().toLowerCase()); return b.buildFuture(); })
                .then(argument("value", IntegerArgumentType.integer(0, 100)).executes(c -> {
                    SkillKnob k = SkillKnob.parse(StringArgumentType.getString(c, "knob"));
                    if (k == null) return fb(c, "Unknown knob. Use: " + Arrays.toString(SkillKnob.values()));
                    team(c).knobs.put(k.name(), IntegerArgumentType.getInteger(c, "value")); m().store.save();
                    return fb(c, k + " = " + IntegerArgumentType.getInteger(c, "value") + " for team " + team(c).id);
                }))));
        t.then(literal("skillreset").executes(c -> { team(c).knobs.clear(); m().store.save(); return fb(c, "Team skill sliders now follow the global settings."); }));
        t.then(literal("usekit").then(argument("kit", StringArgumentType.word()).suggests(BotCommands::suggestKits).executes(c -> {
            var k = m().store.kitStore.get(StringArgumentType.getString(c, "kit"));
            if (k == null) return fb(c, "No such kit.");
            team(c).kit = k; m().store.save(); return fb(c, "Team " + team(c).id + " now spawns with kit " + StringArgumentType.getString(c, "kit")); })));
        t.then(literal("usecommanderkit").then(argument("kit", StringArgumentType.word()).suggests(BotCommands::suggestKits).executes(c -> {
            var k = m().store.kitStore.get(StringArgumentType.getString(c, "kit"));
            if (k == null) return fb(c, "No such kit.");
            team(c).commanderKit = k; m().store.save(); return fb(c, "Commander kit set to " + StringArgumentType.getString(c, "kit")); })));
        t.then(literal("maxfocus").then(argument("n", IntegerArgumentType.integer(1, 10)).executes(c -> {
            team(c).maxFocus = IntegerArgumentType.getInteger(c, "n"); m().store.save(); return fb(c, "Max bots per target set."); })));
        t.then(literal("commanderchance").then(argument("percent", IntegerArgumentType.integer(0, 100)).executes(c -> {
            team(c).commanderChance = IntegerArgumentType.getInteger(c, "percent") / 100.0; m().store.save(); return fb(c, "Commander chance set."); })));
        t.then(literal("kit").then(literal("save").executes(c -> {
            ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
            team(c).kit = KitDef.fromPlayer(p, c.getSource().getServer().getRegistryManager()); m().store.save();
            return fb(c, "Team kit saved from your inventory."); })));
        t.then(literal("commanderkit").then(literal("save").executes(c -> {
            ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
            team(c).commanderKit = KitDef.fromPlayer(p, c.getSource().getServer().getRegistryManager()); m().store.save();
            return fb(c, "Commander kit saved from your inventory."); })));
        // ---- team: massspawn / fight / look & feel
        t.then(literal("massspawn").then(argument("count", IntegerArgumentType.integer(1, 100))
                .executes(c -> teamMass(c, 8))
                .then(argument("radius", IntegerArgumentType.integer(1, 100)).executes(c -> teamMass(c, IntegerArgumentType.getInteger(c, "radius"))))));
        t.then(literal("fight").then(argument("other", StringArgumentType.word())
                .executes(c -> teamFight(c, 5, 24))
                .then(argument("count", IntegerArgumentType.integer(1, 50)).executes(c -> teamFight(c, IntegerArgumentType.getInteger(c, "count"), 24))
                        .then(argument("distance", IntegerArgumentType.integer(8, 40)).executes(c -> teamFight(c, IntegerArgumentType.getInteger(c, "count"), IntegerArgumentType.getInteger(c, "distance")))))));
        t.then(literal("settings").executes(c -> { SettingsGui.openTeam(c.getSource().getPlayerOrThrow(), team(c)); return 1; }));
        t.then(literal("friendlyfire").then(argument("on", BoolArgumentType.bool()).executes(c -> {
            Team x = team(c); x.friendlyFire = BoolArgumentType.getBool(c, "on"); m().refreshTeam(x);
            return fb(c, "Friendly fire " + (x.friendlyFire ? "ON" : "OFF") + " for " + x.id); })));
        t.then(literal("nametag").then(argument("visible", BoolArgumentType.bool()).executes(c -> {
            Team x = team(c); x.nameTag = BoolArgumentType.getBool(c, "visible"); m().refreshTeam(x);
            return fb(c, "Name tags " + (x.nameTag ? "visible" : "hidden") + " for " + x.id); })));
        t.then(literal("color").then(argument("name", StringArgumentType.word()).suggests((c, b) -> {
                    for (String n : new String[]{"white","gray","dark_gray","black","red","dark_red","gold","yellow","green","dark_green","aqua","dark_aqua","blue","dark_blue","light_purple","dark_purple"}) b.suggest(n);
                    return b.buildFuture(); })
                .executes(c -> {
                    String col = StringArgumentType.getString(c, "name").toLowerCase();
                    if (!BotManager.isColor(col)) return fb(c, "Unknown colour. Try red, blue, green, gold, aqua, light_purple...");
                    Team x = team(c); x.color = col; m().refreshTeam(x);
                    return fb(c, "Team " + x.id + " colour = " + col); })));
        t.then(literal("level").then(argument("level", StringArgumentType.word()).suggests((c, b) -> {
                    for (String n : new String[]{"beginner","decent","pro","sweaty","auto"}) b.suggest(n); return b.buildFuture(); })
                .executes(c -> {
                    String v = StringArgumentType.getString(c, "level");
                    Team x = team(c);
                    if (v.equalsIgnoreCase("auto")) x.level = null;
                    else { SkillLevel l = SkillLevel.parse(v); if (l == null) return fb(c, "Use beginner, decent, pro, sweaty or auto."); x.level = l; }
                    m().refreshTeam(x);
                    return fb(c, "Team " + x.id + " skill level = " + (x.level == null ? "auto" : x.level)); })));
        r.then(literal("team").then(t));
        return r;
    }

    // ---------------------------------------------------------------- handlers
    private static int spawn(CommandContext<ServerCommandSource> c, String team) throws CommandSyntaxException {
        String name = StringArgumentType.getString(c, "name");
        if (team != null) m().store.teamOrCreate(team);
        try {
            BotPlayer b = m().spawn(c.getSource().getWorld(), name, c.getSource().getPosition(), team == null ? null : team.toLowerCase(), false);
            return fb(c, "Spawned " + b.getName().getString());
        } catch (IllegalArgumentException e) { return fb(c, e.getMessage()); }
    }

    private static int mass(CommandContext<ServerCommandSource> c, int radius) {
        String id = StringArgumentType.getString(c, "team");
        int n = m().massSpawn(c.getSource().getWorld(), c.getSource().getPosition(), id.toLowerCase(), IntegerArgumentType.getInteger(c, "count"), radius);
        return fb(c, "Spawned " + n + " bots for team " + id + " using the team kit.");
    }

    private static int train(CommandContext<ServerCommandSource> c, int radius) {
        m().startTraining(c.getSource().getWorld(), c.getSource().getPosition(), IntegerArgumentType.getInteger(c, "pairs"), radius);
        return fb(c, "Training started. Use training stop to end it.");
    }


    private static int teamMass(CommandContext<ServerCommandSource> c, int radius) {
        Team x = team(c);
        int n = m().massSpawn(c.getSource().getWorld(), c.getSource().getPosition(), x.id, IntegerArgumentType.getInteger(c, "count"), radius);
        m().refreshTeam(x);
        return fb(c, "Spawned " + n + " bots for team " + x.id + (x.kit.isEmpty() ? " (no kit saved, using default kit)." : " with the team kit."));
    }

    private static int teamFight(CommandContext<ServerCommandSource> c, int count, int dist) {
        Team a = team(c);
        String other = StringArgumentType.getString(c, "other").toLowerCase();
        if (other.equals(a.id)) return fb(c, "Pick two different teams.");
        Team b = m().store.teamOrCreate(other);
        var src = c.getSource();
        int n = m().fight(src.getWorld(), src.getPosition(), src.getRotation().y, a.id, b.id, count, dist, 4);
        m().refreshTeam(a); m().refreshTeam(b);
        String warn = (a.kit.isEmpty() ? " Team " + a.id + " has no saved kit." : "") + (b.kit.isEmpty() ? " Team " + b.id + " has no saved kit." : "");
        return fb(c, "Fight started: " + count + " " + a.id + " vs " + count + " " + b.id + " (" + n + " bots)." + warn);
    }


    // ---------------------------------------------------------------- /stablebot handlers
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestKits(
            CommandContext<ServerCommandSource> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        for (String n : m().store.kitStore.names()) b.suggest(n);
        return b.buildFuture();
    }
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestLevels(
            CommandContext<ServerCommandSource> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        for (String n : new String[]{"beginner", "decent", "pro", "sweaty", "auto", "all"}) b.suggest(n);
        return b.buildFuture();
    }
    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> suggestStyles(
            CommandContext<ServerCommandSource> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        for (FightStyle f : FightStyle.values()) b.suggest(f.name().toLowerCase());
        b.suggest("all");
        return b.buildFuture();
    }

    /** One argument = applies to ALL bots; two arguments = <bot> <value>. */
    private static java.util.List<BotPlayer> targets(String name) { return name == null ? m().select("all") : m().select(name); }

    private static SkillLevel level(String s) {
        return switch (s.toLowerCase()) {
            case "easy", "beginner" -> SkillLevel.BEGINNER; case "normal", "medium", "decent" -> SkillLevel.DECENT;
            case "hard", "pro" -> SkillLevel.PRO; case "expert", "insane", "sweaty" -> SkillLevel.SWEATY; default -> null; };
    }

    private static int difficulty(CommandContext<ServerCommandSource> c, String name, String lv) {
        boolean auto = lv.equalsIgnoreCase("auto") || lv.equalsIgnoreCase("default");
        SkillLevel l = level(lv);
        if (l == null && !auto) return fb(c, "Levels: beginner, decent, pro, sweaty, auto.");
        var bots = targets(name);
        if (bots.isEmpty()) return fb(c, name == null ? "No bots spawned." : "No such bot.");
        bots.forEach(b -> b.brain.profile.level = l);
        m().store.save();
        return fb(c, "Difficulty " + (l == null ? "auto" : l) + " for " + bots.size() + " bot(s).");
    }

    private static int style(CommandContext<ServerCommandSource> c, String name, String st) {
        FightStyle f = FightStyle.parse(st);
        if (f == null) return fb(c, "Styles: " + java.util.Arrays.toString(FightStyle.values()).toLowerCase());
        var bots = targets(name);
        if (bots.isEmpty()) return fb(c, name == null ? "No bots spawned." : "No such bot.");
        bots.forEach(b -> b.brain.profile.fightStyle = f);
        m().store.save();
        return fb(c, "Fighting style " + f + " for " + bots.size() + " bot(s).");
    }

    private static int aggressive(CommandContext<ServerCommandSource> c, String name, String v) {
        boolean on;
        if (v.equalsIgnoreCase("on") || v.equalsIgnoreCase("true")) on = true;
        else if (v.equalsIgnoreCase("off") || v.equalsIgnoreCase("false")) on = false;
        else return fb(c, "Use on or off.");
        var bots = targets(name);
        if (bots.isEmpty()) return fb(c, name == null ? "No bots spawned." : "No such bot.");
        bots.forEach(b -> b.brain.profile.aggressive = on);
        m().store.save();
        return fb(c, (on ? "Aggressive: bots hunt enemies" : "Passive: bots only fight back") + " (" + bots.size() + " bot(s)).");
    }

    private static int follow(CommandContext<ServerCommandSource> c, String bot, String player, boolean defend) {
        var bots = targets(bot);
        if (bots.isEmpty()) return fb(c, bot == null ? "No bots spawned." : "No such bot.");
        bots.forEach(b -> { b.brain.followName = player; b.brain.defendMode = defend; });
        return fb(c, bots.size() + " bot(s) now " + (defend ? "defending " : "following ") + player + ".");
    }

    private static int stopFollow(CommandContext<ServerCommandSource> c, String bot) {
        var bots = m().select(bot);
        if (bots.isEmpty()) return fb(c, "No such bot.");
        bots.forEach(b -> { b.brain.followName = null; b.brain.defendMode = false; });
        return fb(c, "Stopped following/defending.");
    }

    private static int saveKit(CommandContext<ServerCommandSource> c) throws CommandSyntaxException {
        ServerPlayerEntity p = c.getSource().getPlayerOrThrow();
        String n = StringArgumentType.getString(c, "name").toLowerCase();
        m().store.kitStore.kits.put(n, KitDef.fromPlayer(p, c.getSource().getServer().getRegistryManager()));
        m().store.save();
        return fb(c, "Saved kit " + n + " from your inventory. Use /stablebot equip <bot> " + n);
    }

    private static int showTraits(CommandContext<ServerCommandSource> c, String name) {
        var bots = m().select(name);
        if (bots.isEmpty()) return fb(c, "No such bot.");
        StringBuilder sb = new StringBuilder();
        for (BotPlayer b : bots) {
            var p = b.brain.profile;
            sb.append("Combat behavior settings - ").append(b.getName().getString())
              .append("  (style ").append(p.fightStyle).append(", difficulty ").append(p.level == null ? "auto" : p.level)
              .append(", ").append(p.aggressive ? "aggressive" : "passive").append(")");
            for (Trait t : Trait.values()) {
                sb.append("\n").append(t.label).append(" ").append(t.get(p)).append("%");
                if (bots.size() == 1) sb.append("\n   ").append(t.description);
                int bonus = p.fightStyle.bonus(t);
                if (bonus != 0) sb.append(bots.size() == 1 ? "" : " ").append(" (").append(bonus > 0 ? "+" : "").append(bonus).append(" from style)");
            }
            sb.append("\n");
        }
        sb.append("Change: /stablebot traits <bot> <aggression|reaction|aim|movement|defense|awareness> <0-100>   or  /stablebot traits <bot> gui");
        return fb(c, sb.toString());
    }


    private static int ffa(CommandContext<ServerCommandSource> c, String kit) {
        if (kit != null && m().store.kitStore.get(kit) == null) return fb(c, "No kit called " + kit + ". Kits: " + m().store.kitStore.names());
        int n = IntegerArgumentType.getInteger(c, "players");
        try {
            m().startFfa(c.getSource().getWorld(), c.getSource().getPosition(), n, kit);
        } catch (IllegalArgumentException e) { return fb(c, e.getMessage()); }
        return fb(c, "Free for all: " + n + " bots with " + (kit == null ? "the default kit" : "kit " + kit) + ". You're a target too. Stop with /stablebot ffa stop.");
    }

    private static Team team(CommandContext<ServerCommandSource> c) { return m().store.teamOrCreate(StringArgumentType.getString(c, "id")); }

    private static PhraseBank.Category category(CommandContext<ServerCommandSource> c) {
        try { return PhraseBank.Category.valueOf(StringArgumentType.getString(c, "category").toUpperCase()); } catch (Exception e) { return null; }
    }


    // ---------------------------------------------------------------- settings via reflection
    private static String describeSettings() {
        StringBuilder sb = new StringBuilder("StableBots settings (/stablebots settings <key> <value>):");
        for (var f : Settings.class.getFields()) sb.append("\n").append(f.getName()).append(" = ").append(get(f));
        return sb.toString();
    }

    private static String describeOne(String key) {
        try { var f = Settings.class.getField(key); return key + " = " + get(f); } catch (Exception e) { return "Unknown setting: " + key; }
    }

    private static Object get(java.lang.reflect.Field f) {
        try { return f.get(m().store.settings); } catch (Exception e) { return "?"; }
    }

    private static String setSetting(String key, String val) {
        try {
            var f = Settings.class.getField(key);
            Class<?> t = f.getType();
            if (t == boolean.class) {
                String v = val.toLowerCase();
                if (v.equals("true") || v.equals("on") || v.equals("yes") || v.equals("1")) f.setBoolean(m().store.settings, true);
                else if (v.equals("false") || v.equals("off") || v.equals("no") || v.equals("0")) f.setBoolean(m().store.settings, false);
                else return "Use on/off (or true/false) for " + key;
            }
            else if (t == int.class) f.setInt(m().store.settings, Settings.clampField(key, Integer.parseInt(val)));
            else if (t == double.class) f.setDouble(m().store.settings, Math.max(0, Math.min(1, Double.parseDouble(val))));
            else return "Unsupported type.";
            m().store.save();
            return key + " = " + get(f);
        } catch (NoSuchFieldException e) { return "Unknown setting: " + key;
        } catch (NumberFormatException e) { return "Invalid value: " + val;
        } catch (Exception e) { return "Could not set " + key; }
    }

    private static int fb(CommandContext<ServerCommandSource> c, String msg) {
        c.getSource().sendFeedback(() -> Text.literal(msg), false);
        return 1;
    }
}
