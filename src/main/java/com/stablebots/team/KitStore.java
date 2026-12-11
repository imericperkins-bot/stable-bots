package com.stablebots.team;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.registry.RegistryWrapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Set;

/**
 * Named kits. Two sources:
 *  - kits you save from your inventory (config/stablebots/kits.json)
 *  - kits imported from another mod's kit file (e.g. VexBot's), re-read on startup and on /stablebot kit reload
 */
public class KitStore {
    public String sourceFile = "";                              // path to the external kit file or folder ("" = auto-detect)
    public Map<String, KitDef> kits = new TreeMap<>();          // saved by this mod
    public transient Map<String, KitDef> imported = new TreeMap<>();

    public KitDef get(String name) {
        String k = name.toLowerCase();
        KitDef d = kits.get(k);
        return d != null ? d : imported.get(k);
    }

    public Set<String> names() {
        Set<String> s = new TreeSet<>(kits.keySet());
        s.addAll(imported.keySet());
        return s;
    }

    /** Where the external kit file is expected. Tries the configured path, then common VexBot locations. */
    public Path resolveSource() {
        Path cfg = FabricLoader.getInstance().getConfigDir();
        if (!sourceFile.isBlank()) {
            Path p = Path.of(sourceFile);
            if (!p.isAbsolute()) p = cfg.resolve(sourceFile);
            return Files.exists(p) ? p : null;
        }
        String[] guesses = {"vexbot/kits.json", "vexbot/kits", "vexbot/kit.json", "vexbot/kits.yml", "VexBot/kits.json", "VexBot/kits", "vexbot-kits.json"};
        for (String g : guesses) { Path p = cfg.resolve(g); if (Files.exists(p) && !g.endsWith(".yml")) return p; }
        return null;
    }

    /** @return number of kits imported */
    public int reimport(RegistryWrapper.WrapperLookup lookup) {
        imported.clear();
        Path p = resolveSource();
        if (p == null) return 0;
        imported.putAll(KitImporter.read(p, lookup));
        return imported.size();
    }
}
