package me.eren.advancedbans.lang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public final class LangManager {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final File dataFolder;
    private final Logger log;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private YamlConfiguration cfg;

    public LangManager(File dataFolder, Logger log) {
        this.dataFolder = dataFolder;
        this.log = log;
        load();
    }

    public void load() {
        File dir = new File(dataFolder, "lang");
        dir.mkdirs();
        File file = new File(dir, "en.yml");
        if (!file.exists()) {
            try (InputStream in = getClass().getResourceAsStream("/lang/en.yml");
                 BufferedReader reader = in != null ? new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)) : null;
                 OutputStreamWriter out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                if (reader != null) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        out.write(line);
                        out.write("\n");
                    }
                }
            } catch (Exception e) {
                log.warning("Could not write default lang/en.yml: " + e.getMessage());
            }
        }
        cfg = YamlConfiguration.loadConfiguration(file);
    }

    public Component get(String key, TagResolver... resolvers) {
        String raw = cfg.getString(key, null);
        if (raw == null) {
            if (warned.add(key)) {
                log.warning("Missing lang key: " + key);
            }
            return MM.deserialize("<red>Missing message: " + key + "</red>");
        }
        try {
            return MM.deserialize(raw, resolvers);
        } catch (Exception e) {
            if (warned.add(key)) {
                log.warning("Invalid MiniMessage at " + key + ": " + e.getMessage());
            }
            return MM.deserialize("<red>Invalid message: " + key + "</red>");
        }
    }

    public List<String> getStringList(String key) {
        return cfg.getStringList(key);
    }

    public boolean hasScreen(String key) {
        List<String> lines = cfg.getStringList("screens." + key);
        return !lines.isEmpty();
    }

    public Component getWithPrefix(String key, TagResolver... resolvers) {
        String prefix = cfg.getString("prefix", "");
        String raw = cfg.getString(key, null);
        if (raw == null) {
            if (warned.add(key)) {
                log.warning("Missing lang key: " + key);
            }
            return MM.deserialize("<red>Missing message: " + key + "</red>");
        }
        try {
            return MM.deserialize(prefix + raw, resolvers);
        } catch (Exception e) {
            if (warned.add(key)) {
                log.warning("Invalid MiniMessage at " + key + ": " + e.getMessage());
            }
            return MM.deserialize("<red>Invalid message: " + key + "</red>");
        }
    }
}
