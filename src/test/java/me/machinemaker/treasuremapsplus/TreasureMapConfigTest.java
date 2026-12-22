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

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreasureMapConfigTest {

    @Test
    void testDefaultConfigResolvesVanillaDntAndStellarity() {
        final InputStream stream = TreasureMapConfigTest.class.getResourceAsStream("/config.yml");
        assertNotNull(stream, "config.yml should exist on test classpath");
        final YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        final TreasureMapConfig config = TreasureMapConfig.fromFileConfiguration(yaml, LoggerFactory.getLogger(TreasureMapConfigTest.class));

        // Vanilla 26.3 tags & structures
        assertEquals("minecraft:chests/buried_treasure", config.resolveLootTable("#minecraft:on_treasure_maps").identifier().toString());
        assertEquals("minecraft:entities/elder_guardian", config.resolveLootTable("#minecraft:on_ocean_monument_maps").identifier().toString());
        assertEquals("minecraft:chests/woodland_mansion", config.resolveLootTable("#minecraft:on_woodland_mansion_maps").identifier().toString());
        assertEquals("minecraft:chests/trial_chambers/reward", config.resolveLootTable("#minecraft:on_buried_trial_chambers_maps").identifier().toString());
        assertEquals("minecraft:chests/abandoned_camp_secret_chest", config.resolveLootTable("#minecraft:on_abandoned_camp_cherry_grove").identifier().toString());

        // Legacy pre-26.3 PDC keys without '#' prefix
        assertEquals("minecraft:chests/buried_treasure", config.resolveLootTable("minecraft:on_treasure_maps").identifier().toString());
        assertEquals("minecraft:entities/elder_guardian", config.resolveLootTable("minecraft:on_ocean_monument_maps").identifier().toString());

        // Dungeons and Taverns (exact + wildcard prefix)
        assertEquals("nova_structures:chests/catacomb/catacomb_generic", config.resolveLootTable("nova_structures:catacomb").identifier().toString());
        assertEquals("nova_structures:chests/tavern/tavern_quest_chest", config.resolveLootTable("#nova_structures:taverns").identifier().toString());
        assertEquals("nova_structures:chests/tavern/tavern_quest_chest", config.resolveLootTable("nova_structures:tavern_cherry").identifier().toString());
        assertEquals("nova_structures:chests/nether_skeleton_tower/skeleton_tower_chest", config.resolveLootTable("nova_structures:nether_skeleton_tower_soul").identifier().toString());
        assertEquals("nova_structures:chests/trident_trial_monument/ttm_common_vault", config.resolveLootTable("nova_structures:trident_trial_monument").identifier().toString());

        // Stellarity
        assertEquals("stellarity:floating_treasure", config.resolveLootTable("#stellarity:exploration_map/floating_treasure").identifier().toString());
        assertEquals("stellarity:floating_treasure", config.resolveLootTable("stellarity:floating_treasure").identifier().toString());
        assertEquals("stellarity:chapel/equipment", config.resolveLootTable("stellarity:chapel_of_light").identifier().toString());

        // Unknown custom destination falls back to default
        assertEquals("minecraft:chests/buried_treasure", config.resolveLootTable("some_pack:unknown_structure").identifier().toString());

        // Replacement flags
        assertTrue(config.shouldReplace("#minecraft:on_treasure_maps", false));
        assertTrue(config.shouldReplace("#minecraft:on_ocean_monument_maps", true));
        assertTrue(config.shouldReplace("#minecraft:on_woodland_mansion_maps", true));
        assertTrue(config.shouldReplace("#minecraft:on_buried_trial_chambers_maps", true));
        assertTrue(config.shouldReplace("#minecraft:on_plains_village_maps", true));
        assertTrue(config.shouldReplace("nova_structures:catacomb", true));
        assertFalse(config.respectPaperSetting());
    }
}
