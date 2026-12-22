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
package me.machinemaker.treasuremapsplus.loot;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.Lifecycle;
import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import me.machinemaker.treasuremapsplus.TreasureMapConfig;
import me.machinemaker.treasuremapsplus.Utils;
import net.kyori.adventure.text.Component;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.functions.ExplorationMapFunction;
import net.minecraft.world.level.storage.loot.functions.FilteredFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExplorationMapFunctionOverrideTest {

    @BeforeAll
    static void init() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void testFunctionOverrideAndCodecRoundTrip() {
        final TreasureMapConfig config = new TreasureMapConfig(
            List.of(Component.text("Use to receive treasure!")),
            false,
            true,
            true,
            true,
            true,
            true,
            true,
            BuiltInLootTables.BURIED_TREASURE,
            Map.of(),
            Map.of()
        );
        final ExplorationMapItemFunctionOverride override = new ExplorationMapItemFunctionOverride(
            RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
            config
        );

        final MapCodec<? extends LootItemFunction> oldExploration = ExplorationMapFunction.MAP_CODEC;
        final MapCodec<? extends LootItemFunction> oldFiltered = FilteredFunction.MAP_CODEC;
        assertEquals(
            oldExploration,
            BuiltInRegistries.LOOT_FUNCTION_TYPE.getValueOrThrow(ExplorationMapItemFunctionOverride.EXPLORATION_FUNCTION_KEY),
            "the exploration_map codec in the registry didn't match ExplorationMapFunction.MAP_CODEC"
        );
        assertEquals(
            oldFiltered,
            BuiltInRegistries.LOOT_FUNCTION_TYPE.getValueOrThrow(ExplorationMapItemFunctionOverride.FILTERED_FUNCTION_KEY),
            "the filtered codec in the registry didn't match FilteredFunction.MAP_CODEC"
        );

        override.override();

        assertEquals(
            override.explorationOverride.value(),
            BuiltInRegistries.LOOT_FUNCTION_TYPE.getValueOrThrow(ExplorationMapItemFunctionOverride.EXPLORATION_FUNCTION_KEY),
            "the replacement exploration_map codec wasn't found in the registry"
        );
        assertEquals(
            override.filteredOverride.value(),
            BuiltInRegistries.LOOT_FUNCTION_TYPE.getValueOrThrow(ExplorationMapItemFunctionOverride.FILTERED_FUNCTION_KEY),
            "the replacement filtered codec wasn't found in the registry"
        );

        final RegistryOps<JsonElement> ops = createTestRegistryOps();

        // 1. Decode vanilla 26.3 tag-based exploration_map
        final JsonObject vanillaJson = JsonParser.parseString("""
            {
              "type": "minecraft:exploration_map",
              "decoration": "minecraft:red_x",
              "destination": "#minecraft:on_treasure_maps",
              "skip_existing_chunks": false,
              "zoom": 1
            }
            """).getAsJsonObject();
        final LootItemFunction vanillaFn = LootItemFunctions.TYPED_CODEC.parse(ops, vanillaJson).getOrThrow();
        assertInstanceOf(ExplorationMapItemFunctionOverride.TreasureMapFunction.class, vanillaFn);

        // 2. Decode Dungeons & Taverns direct-structure exploration_map
        final JsonObject dntDirectJson = JsonParser.parseString("""
            {
              "type": "minecraft:exploration_map",
              "decoration": "minecraft:village_snowy",
              "destination": "nova_structures:catacomb",
              "zoom": 1,
              "search_radius": 100,
              "skip_existing_chunks": false
            }
            """).getAsJsonObject();
        final LootItemFunction dntDirectFn = LootItemFunctions.TYPED_CODEC.parse(ops, dntDirectJson).getOrThrow();
        assertInstanceOf(ExplorationMapItemFunctionOverride.TreasureMapFunction.class, dntDirectFn);

        // 3. Decode vanilla 26.3 filtered guard (discard if no minecraft:map_id)
        final JsonObject filteredJson = JsonParser.parseString("""
            {
              "type": "minecraft:filtered",
              "item_filter": {
                "predicates": {
                  "minecraft:map_id": {}
                }
              },
              "on_fail": {
                "type": "minecraft:discard"
              }
            }
            """).getAsJsonObject();
        final LootItemFunction filteredFn = LootItemFunctions.TYPED_CODEC.parse(ops, filteredJson).getOrThrow();
        final ExplorationMapItemFunctionOverride.FilteredFunctionWrapper wrapper =
            assertInstanceOf(ExplorationMapItemFunctionOverride.FilteredFunctionWrapper.class, filteredFn);

        // Bind empty components in standalone unit-test environment (no full server pack load)
        final Holder.Reference<net.minecraft.world.item.Item> mapHolder =
            BuiltInRegistries.ITEM.getOrThrow(BuiltInRegistries.ITEM.getResourceKey(Items.BURIED_TREASURE_MAP).orElseThrow());
        if (!mapHolder.areComponentsBound()) {
            mapHolder.bindComponents(DataComponentMap.EMPTY);
        }

        // Verify a replaced treasure map without map_id is NOT discarded by the filtered guard
        final ItemStack replacedMap = new ItemStack(Items.BURIED_TREASURE_MAP);
        Utils.tagReplacedTreasureMap(replacedMap, "#minecraft:on_treasure_maps", List.of());
        assertTrue(Utils.isReplacedTreasureMap(replacedMap));
        final ItemStack filteredReplaced = wrapper.apply(replacedMap, null);
        assertFalse(filteredReplaced.isEmpty(), "Replaced treasure map must not be discarded by map_id filter");

        // Verify an ordinary un-replaced map without map_id IS still discarded by the filtered guard
        final ItemStack normalMap = new ItemStack(Items.BURIED_TREASURE_MAP);
        final ItemStack filteredNormal = wrapper.apply(normalMap, null);
        assertTrue(filteredNormal.isEmpty(), "Normal map without map_id should still be discarded");

        assertEquals(2, override.replaceCount());
    }

    private static RegistryOps<JsonElement> createTestRegistryOps() {
        final HolderLookup.Provider base = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        final HolderOwner<Structure> owner = new HolderOwner<>() {
        };
        final HolderLookup.RegistryLookup<Structure> fakeStructures = new HolderLookup.RegistryLookup<>() {
            @Override
            public ResourceKey<? extends Registry<? extends Structure>> key() {
                return Registries.STRUCTURE;
            }

            @Override
            public Lifecycle registryLifecycle() {
                return Lifecycle.stable();
            }

            @Override
            public Stream<Holder.Reference<Structure>> listElements() {
                return Stream.empty();
            }

            @Override
            public Stream<HolderSet.Named<Structure>> listTags() {
                return Stream.empty();
            }

            @Override
            public Optional<Structure> getValueForCopying(final ResourceKey<Structure> resourceKey) {
                return Optional.empty();
            }

            @Override
            public Optional<Holder.Reference<Structure>> get(final ResourceKey<Structure> resourceKey) {
                return Optional.of(Holder.Reference.createStandAlone(owner, resourceKey));
            }

            @Override
            public Optional<HolderSet.Named<Structure>> get(final TagKey<Structure> tagKey) {
                return Optional.of(HolderSet.emptyNamed(owner, tagKey));
            }
        };

        final HolderLookup.Provider provider = new HolderLookup.Provider() {
            @Override
            public Stream<ResourceKey<? extends Registry<?>>> listRegistryKeys() {
                return Stream.concat(base.listRegistryKeys(), Stream.of(Registries.STRUCTURE));
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> Optional<HolderLookup.RegistryLookup<T>> lookup(final ResourceKey<? extends Registry<? extends T>> registryKey) {
                if (Registries.STRUCTURE.equals(registryKey)) {
                    return Optional.of((HolderLookup.RegistryLookup<T>) fakeStructures);
                }
                return (Optional<HolderLookup.RegistryLookup<T>>) (Optional<?>) base.lookup(registryKey);
            }
        };
        return RegistryOps.create(JsonOps.INSTANCE, provider);
    }
}
