package me.eren.advancedbans.service;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Owns templates.yml: copies the bundled default on first boot, parses it (via the
 * Bukkit-free {@link TemplateManager}) and supports {@code /ab reload}.
 */
public final class Templates {

    private final File dataFolder;
    private final Logger log;
    private final long minDurationMillis;
    private final long maxDurationMillis;
    private final int reasonMaxLength;
    private final long defaultWindowDays;

    private volatile TemplateManager.LoadResult current =
            new TemplateManager.LoadResult(Map.of(), List.of());

    public Templates(File dataFolder, Logger log, long minDurationMillis, long maxDurationMillis,
                     int reasonMaxLength, long defaultWindowDays) {
        this.dataFolder = dataFolder;
        this.log = log;
        this.minDurationMillis = minDurationMillis;
        this.maxDurationMillis = maxDurationMillis;
        this.reasonMaxLength = reasonMaxLength;
        this.defaultWindowDays = defaultWindowDays;
        reload();
    }

    public TemplateManager.LoadResult current() {
        return current;
    }

    public List<String> reload() {
        File file = new File(dataFolder, "templates.yml");
        try {
            if (!file.exists()) {
                dataFolder.mkdirs();
                try (InputStream in = Templates.class.getClassLoader().getResourceAsStream("templates.yml")) {
                    if (in != null) {
                        Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        log.info("Created default templates.yml.");
                    }
                } catch (Exception e) {
                    log.warning("Could not create templates.yml: " + e.getMessage());
                }
            }
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection section = yaml.getConfigurationSection("templates");
            Map<String, Object> tree = section == null ? Map.of() : toMapTree(section);
            TemplateManager.LoadResult result = TemplateManager.parse(tree, log, minDurationMillis,
                    maxDurationMillis, reasonMaxLength, defaultWindowDays);
            current = result;
            if (result.errors().isEmpty()) {
                log.info("Loaded " + result.templates().size() + " punishment templates.");
            } else {
                log.warning("Loaded " + result.templates().size() + " templates with " + result.errors().size()
                        + " error(s): " + String.join("; ", result.errors()));
            }
            return result.errors();
        } catch (Exception e) {
            log.severe("Could not load templates.yml: " + e.getMessage());
            return List.of(e.getMessage());
        }
    }

    private static Map<String, Object> toMapTree(ConfigurationSection section) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            Object value = section.get(key);
            if (value instanceof ConfigurationSection child) {
                map.put(key, toMapTree(child));
            } else if (value instanceof List<?> list) {
                List<Object> items = new ArrayList<>();
                for (Object item : list) {
                    items.add(item instanceof ConfigurationSection cs ? toMapTree(cs) : item);
                }
                map.put(key, items);
            } else {
                map.put(key, value);
            }
        }
        return map;
    }
}
