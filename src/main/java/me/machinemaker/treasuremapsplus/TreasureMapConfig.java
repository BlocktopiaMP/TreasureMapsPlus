/*
 * GNU General Public License v3
 *
 * TreasureMapsPlus, a plugin to alter treasure maps
 *
 * Copyright (C) 2023 Machine-Maker
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package me.machinemaker.treasuremapsplus;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.slf4j.Logger;

public final class TreasureMapConfig {

    private static final String MONUMENT_TAG = "#minecraft:on_ocean_monument_maps";
    private static final String MANSION_TAG = "#minecraft:on_woodland_mansion_maps";
    private static final String TRIAL_CHAMBERS_TAG = "#minecraft:on_buried_trial_chambers_maps";
    private static final Set<String> EXPLORER_TAGS = Set.of(
        "#minecraft:on_plains_village_maps",
        "#minecraft:on_desert_village_maps",
        "#minecraft:on_savanna_village_maps",
        "#minecraft:on_snowy_village_maps",
        "#minecraft:on_taiga_village_maps",
        "#minecraft:on_swamp_hut_maps",
        "#minecraft:on_jungle_pyramid_maps"
    );

    private final List<Component> mapUseLore;
    private final boolean respectPaperSetting;
    private final boolean replaceChests;
    private final boolean replaceVillagerMonuments;
    private final boolean replaceVillagerMansions;
    private final boolean replaceVillagerTrialChambers;
    private final boolean replaceVillagerExplorer;
    private final boolean replaceVillagerCustom;
    private final ResourceKey<LootTable> defaultLootTable;
    private final Map<String, ResourceKey<LootTable>> exactLootTables;
    private final Map<String, ResourceKey<LootTable>> prefixLootTables;

    public TreasureMapConfig(
        final List<Component> mapUseLore,
        final boolean respectPaperSetting,
        final boolean replaceChests,
        final boolean replaceVillagerMonuments,
        final boolean replaceVillagerMansions,
        final boolean replaceVillagerTrialChambers,
        final boolean replaceVillagerExplorer,
        final boolean replaceVillagerCustom,
        final ResourceKey<LootTable> defaultLootTable,
        final Map<String, ResourceKey<LootTable>> exactLootTables,
        final Map<String, ResourceKey<LootTable>> prefixLootTables
    ) {
        this.mapUseLore = List.copyOf(mapUseLore);
        this.respectPaperSetting = respectPaperSetting;
        this.replaceChests = replaceChests;
        this.replaceVillagerMonuments = replaceVillagerMonuments;
        this.replaceVillagerMansions = replaceVillagerMansions;
        this.replaceVillagerTrialChambers = replaceVillagerTrialChambers;
        this.replaceVillagerExplorer = replaceVillagerExplorer;
        this.replaceVillagerCustom = replaceVillagerCustom;
        this.defaultLootTable = defaultLootTable;
        this.exactLootTables = Map.copyOf(exactLootTables);
        this.prefixLootTables = Collections.unmodifiableMap(new LinkedHashMap<>(prefixLootTables));
    }

    public static TreasureMapConfig fromFileConfiguration(final FileConfiguration config, final Logger logger) {
        final List<Component> lore = readLore(config);
        final boolean respectPaperSetting = config.getBoolean("respect-paper-treasure-maps-setting", false);
        final boolean replaceChests = config.getBoolean("replace.chests", true);
        final boolean replaceMonuments = config.getBoolean("replace.villagers.monument", true);
        final boolean replaceMansions = config.getBoolean("replace.villagers.mansion", true);
        final boolean replaceTrialChambers = config.getBoolean("replace.villagers.trial-chambers", true);
        final boolean replaceExplorer = config.getBoolean("replace.villagers.explorer", true);
        final boolean replaceCustom = config.getBoolean("replace.villagers.custom", true);

        final ResourceKey<LootTable> defaultLootTable = parseLootTableKey(
            config.getString("default-loot-table", BuiltInLootTables.BURIED_TREASURE.identifier().toString()),
            logger
        );
        final ResourceKey<LootTable> effectiveDefault = defaultLootTable != null ? defaultLootTable : BuiltInLootTables.BURIED_TREASURE;

        final Map<String, ResourceKey<LootTable>> exact = new LinkedHashMap<>();
        final Map<String, ResourceKey<LootTable>> prefix = new LinkedHashMap<>();
        final @Nullable ConfigurationSection section = config.getConfigurationSection("loot-tables");
        if (section != null) {
            readLootTableMappings(section, "", exact, prefix, logger);
        }

        return new TreasureMapConfig(
            lore,
            respectPaperSetting,
            replaceChests,
            replaceMonuments,
            replaceMansions,
            replaceTrialChambers,
            replaceExplorer,
            replaceCustom,
            effectiveDefault,
            exact,
            prefix
        );
    }

    private static void readLootTableMappings(
        final ConfigurationSection section,
        final String keyPrefix,
        final Map<String, ResourceKey<LootTable>> exact,
        final Map<String, ResourceKey<LootTable>> prefix,
        final Logger logger
    ) {
        for (final Map.Entry<String, Object> entry : section.getValues(false).entrySet()) {
            final String fullKey = keyPrefix.isEmpty() ? entry.getKey() : keyPrefix + "." + entry.getKey();
            if (entry.getValue() instanceof final ConfigurationSection nested) {
                readLootTableMappings(nested, fullKey, exact, prefix, logger);
            } else if (entry.getValue() instanceof final String value) {
                final @Nullable ResourceKey<LootTable> lootTableKey = parseLootTableKey(value, logger);
                if (lootTableKey == null) {
                    continue;
                }
                final String normalizedKey = fullKey.trim().toLowerCase(Locale.ROOT);
                if (normalizedKey.endsWith("*")) {
                    prefix.put(normalizedKey.substring(0, normalizedKey.length() - 1), lootTableKey);
                } else {
                    exact.put(normalizedKey, lootTableKey);
                }
            }
        }
    }

    private static @Nullable ResourceKey<LootTable> parseLootTableKey(final @Nullable String raw, final Logger logger) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        final @Nullable Identifier id = Identifier.tryParse(raw.trim());
        if (id == null) {
            logger.warn("Invalid loot table identifier in config: \"{}\"", raw);
            return null;
        }
        return ResourceKey.create(Registries.LOOT_TABLE, id);
    }

    private static List<Component> readLore(final FileConfiguration config) {
        final List<String> list = config.getStringList("messages.map.use");
        if (list.isEmpty()) {
            return Collections.emptyList();
        }
        return list.stream()
            .map(MiniMessage.miniMessage()::deserialize)
            .map(c -> c.applyFallbackStyle(TextDecoration.ITALIC.withState(false)))
            .toList();
    }

    public List<Component> mapUseLore() {
        return this.mapUseLore;
    }

    public boolean respectPaperSetting() {
        return this.respectPaperSetting;
    }

    public boolean hasAnyReplacementEnabled() {
        return this.replaceChests
            || this.replaceVillagerMonuments
            || this.replaceVillagerMansions
            || this.replaceVillagerTrialChambers
            || this.replaceVillagerExplorer
            || this.replaceVillagerCustom;
    }

    public boolean shouldReplace(final String destinationKey, final boolean isVillagerTrade) {
        if (!isVillagerTrade) {
            return this.replaceChests;
        }
        final String normalized = normalizeDestinationKey(destinationKey);
        if (MONUMENT_TAG.equals(normalized) || "minecraft:on_ocean_monument_maps".equals(normalized)) {
            return this.replaceVillagerMonuments;
        }
        if (MANSION_TAG.equals(normalized) || "minecraft:on_woodland_mansion_maps".equals(normalized)) {
            return this.replaceVillagerMansions;
        }
        if (TRIAL_CHAMBERS_TAG.equals(normalized) || "minecraft:on_buried_trial_chambers_maps".equals(normalized)) {
            return this.replaceVillagerTrialChambers;
        }
        if (EXPLORER_TAGS.contains(normalized) || EXPLORER_TAGS.contains("#" + normalized)) {
            return this.replaceVillagerExplorer;
        }
        return this.replaceVillagerCustom;
    }

    public ResourceKey<LootTable> defaultLootTable() {
        return this.defaultLootTable;
    }

    public ResourceKey<LootTable> resolveLootTable(final @Nullable String destinationKey) {
        if (destinationKey == null || destinationKey.isBlank()) {
            return this.defaultLootTable;
        }
        final String normalized = normalizeDestinationKey(destinationKey);
        final @Nullable ResourceKey<LootTable> directMatch = this.matchExactOrPrefix(normalized);
        if (directMatch != null) {
            return directMatch;
        }
        // Backwards compatibility with pre-26.3 TreasureMapsPlus maps whose PDC stored tag keys without '#'
        if (!normalized.startsWith("#")) {
            final @Nullable ResourceKey<LootTable> tagMatch = this.matchExactOrPrefix("#" + normalized);
            if (tagMatch != null) {
                return tagMatch;
            }
        }
        return this.defaultLootTable;
    }

    private @Nullable ResourceKey<LootTable> matchExactOrPrefix(final String key) {
        final @Nullable ResourceKey<LootTable> exact = this.exactLootTables.get(key);
        if (exact != null) {
            return exact;
        }
        for (final Map.Entry<String, ResourceKey<LootTable>> entry : this.prefixLootTables.entrySet()) {
            if (key.startsWith(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String normalizeDestinationKey(final String key) {
        return key.trim().toLowerCase(Locale.ROOT);
    }
}
