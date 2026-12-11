package com.stablebots.data;

import com.google.gson.*;
import com.stablebots.chat.PhraseBank;
import com.stablebots.team.KitStore;
import com.stablebots.team.Team;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.*;
import java.util.*;

public class Store {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path dir = FabricLoader.getInstance().getConfigDir().resolve("stablebots");

    public Map<String, BotProfile> profiles = new HashMap<>();
    public Map<String, Team> teams = new HashMap<>();
    public PhraseBank phrases = PhraseBank.defaults();
    public Settings settings = new Settings();
    public TradeLists lists = new TradeLists();
    public KitStore kitStore = new KitStore();

    public void load() {
        try {
            Files.createDirectories(dir);
            profiles = read("profiles.json", new com.google.gson.reflect.TypeToken<Map<String, BotProfile>>() {}.getType(), profiles);
            teams = read("teams.json", new com.google.gson.reflect.TypeToken<Map<String, Team>>() {}.getType(), teams);
            phrases = read("phrases.json", PhraseBank.class, phrases);
            phrases.mergeDefaults();
            settings = read("settings.json", Settings.class, settings);
            lists = read("trade.json", TradeLists.class, lists);
            kitStore = read("kits.json", KitStore.class, kitStore);
            if (kitStore.kits == null) kitStore.kits = new java.util.TreeMap<>();
            kitStore.imported = new java.util.TreeMap<>();
        } catch (Exception e) { e.printStackTrace(); }
    }

    public void save() {
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("profiles.json"), GSON.toJson(profiles));
            Files.writeString(dir.resolve("teams.json"), GSON.toJson(teams));
            Files.writeString(dir.resolve("phrases.json"), GSON.toJson(phrases));
            Files.writeString(dir.resolve("settings.json"), GSON.toJson(settings));
            Files.writeString(dir.resolve("trade.json"), GSON.toJson(lists));
            Files.writeString(dir.resolve("kits.json"), GSON.toJson(kitStore));
        } catch (Exception e) { e.printStackTrace(); }
    }

    @SuppressWarnings("unchecked")
    private <T> T read(String file, java.lang.reflect.Type t, T fallback) {
        try {
            Path p = dir.resolve(file);
            if (!Files.exists(p)) return fallback;
            T v = (T) GSON.fromJson(Files.readString(p), t);
            return v == null ? fallback : v;
        } catch (Exception e) { e.printStackTrace(); return fallback; }
    }

    public BotProfile profile(String name, Random r) { return profiles.computeIfAbsent(name, n -> new BotProfile(n, r)); }
    public Team team(String id) { return id == null ? null : teams.get(id.toLowerCase()); }
    public Team teamOrCreate(String id) { return teams.computeIfAbsent(id.toLowerCase(), Team::new); }
}
