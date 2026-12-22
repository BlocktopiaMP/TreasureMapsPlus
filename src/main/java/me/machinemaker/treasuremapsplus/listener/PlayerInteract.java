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
package me.machinemaker.treasuremapsplus.listener;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import me.machinemaker.treasuremapsplus.TreasureMapsPlus;
import me.machinemaker.treasuremapsplus.Utils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.context.ContextKey;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.bukkit.GameMode;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.checkerframework.checker.nullness.qual.Nullable;

public final class PlayerInteract implements Listener {

    private final TreasureMapsPlus plugin;
    private final Set<ResourceKey<LootTable>> warnedMissingTables = ConcurrentHashMap.newKeySet();

    public PlayerInteract(final TreasureMapsPlus plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEvent(final PlayerInteractEvent event) {
        if (!event.getAction().isRightClick() || event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        final @Nullable ItemStack item = event.getItem();
        if (!isSpecialMap(item)) {
            return;
        }
        if (event.getAction().isRightClick() && event.getClickedBlock() != null && event.useItemInHand() == Event.Result.DENY) {
            return;
        }

        event.setUseItemInHand(Event.Result.DENY);
        event.setUseInteractedBlock(Event.Result.DENY);

        final ServerPlayer serverPlayer = Utils.getNmsPlayer(event.getPlayer());
        final List<net.minecraft.world.item.ItemStack> randomItems = this.rollLootTable(item, serverPlayer);
        if (event.getPlayer().getGameMode() != GameMode.CREATIVE) {
            item.setAmount(item.getAmount() - 1);
        }
        for (final net.minecraft.world.item.ItemStack randomItem : randomItems) {
            if (randomItem.isEmpty()) {
                continue;
            }
            event.getPlayer().getWorld().dropItem(
                event.getPlayer().getLocation(),
                Utils.toBukkitCopy(randomItem),
                dropped -> dropped.setPickupDelay(0)
            );
        }
    }

    private List<net.minecraft.world.item.ItemStack> rollLootTable(final ItemStack item, final ServerPlayer player) {
        final PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        final @Nullable String destinationKey = pdc.get(TreasureMapsPlus.MAP_STRUCTURE_TAG_KEY, PersistentDataType.STRING);
        ResourceKey<LootTable> lootTableKey = this.plugin.getMapConfig().resolveLootTable(destinationKey);

        LootTable table = Utils.getServer().reloadableRegistries().getLootTable(lootTableKey);
        if (table == LootTable.EMPTY) {
            final ResourceKey<LootTable> fallbackKey = this.plugin.getMapConfig().defaultLootTable();
            if (!lootTableKey.equals(fallbackKey)) {
                if (this.warnedMissingTables.add(lootTableKey)) {
                    this.plugin.getSLF4JLogger().warn(
                        "Loot table '{}' (for destination '{}') was not found; falling back to '{}'",
                        lootTableKey.identifier(),
                        destinationKey,
                        fallbackKey.identifier()
                    );
                }
                lootTableKey = fallbackKey;
                table = Utils.getServer().reloadableRegistries().getLootTable(lootTableKey);
            }
        }

        final LootParams params = createParamsForTable(table, player);
        final List<net.minecraft.world.item.ItemStack> items = new ArrayList<>();
        table.getRandomItems(params, items::add);
        return items;
    }

    private static LootParams createParamsForTable(final LootTable table, final ServerPlayer player) {
        final ContextKeySet paramSet = table.getParamSet();
        if (paramSet == LootContextParamSets.ENTITY) {
            return createEntityParams(player);
        }
        if (paramSet == LootContextParamSets.CHEST) {
            return createChestParams(player);
        }

        final LootParams.Builder builder = new LootParams.Builder(player.level())
            .withLuck(player.getLuck());
        final Set<ContextKey<?>> allowed = paramSet.allowed();
        if (allowed.contains(LootContextParams.ORIGIN)) {
            builder.withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(player.blockPosition()));
        }
        if (allowed.contains(LootContextParams.THIS_ENTITY)) {
            builder.withParameter(LootContextParams.THIS_ENTITY, player);
        }
        if (allowed.contains(LootContextParams.TOOL)) {
            builder.withParameter(LootContextParams.TOOL, player.getMainHandItem());
        }
        if (allowed.contains(LootContextParams.DAMAGE_SOURCE)) {
            builder.withParameter(LootContextParams.DAMAGE_SOURCE, player.level().damageSources().playerAttack(player));
        }
        if (allowed.contains(LootContextParams.ATTACKING_ENTITY)) {
            builder.withOptionalParameter(LootContextParams.ATTACKING_ENTITY, player);
        }
        if (allowed.contains(LootContextParams.DIRECT_ATTACKING_ENTITY)) {
            builder.withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player);
        }
        if (allowed.contains(LootContextParams.LAST_DAMAGE_PLAYER)) {
            builder.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player);
        }
        return builder.create(paramSet);
    }

    private static LootParams createChestParams(final ServerPlayer player) {
        return new LootParams.Builder(player.level())
            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(player.blockPosition()))
            .withParameter(LootContextParams.THIS_ENTITY, player)
            .withLuck(player.getLuck())
            .create(LootContextParamSets.CHEST);
    }

    private static LootParams createEntityParams(final ServerPlayer player) {
        final ElderGuardian guardian = new ElderGuardian(EntityTypes.ELDER_GUARDIAN, player.level());
        return new LootParams.Builder(player.level())
            .withParameter(LootContextParams.THIS_ENTITY, guardian)
            .withParameter(LootContextParams.ORIGIN, player.position())
            .withParameter(LootContextParams.DAMAGE_SOURCE, player.level().damageSources().playerAttack(player))
            .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, player)
            .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, player)
            .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player)
            .withLuck(player.getLuck())
            .create(LootContextParamSets.ENTITY);
    }

    private static boolean isSpecialMap(final @Nullable ItemStack stack) {
        return stack != null
            && stack.hasItemMeta()
            && stack.getItemMeta().getPersistentDataContainer().has(TreasureMapsPlus.IS_MAP, PersistentDataType.BYTE);
    }
}
