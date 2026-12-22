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

import java.util.List;
import java.util.Objects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.checkerframework.checker.nullness.qual.Nullable;

public final class Utils {

    private Utils() {
    }

    public static MinecraftServer getServer() {
        return Objects.requireNonNull(MinecraftServer.getServer());
    }

    public static ServerPlayer getNmsPlayer(final Player player) {
        return ((CraftPlayer) player).getHandle();
    }

    public static ItemStack toBukkitCopy(final net.minecraft.world.item.ItemStack stack) {
        return CraftItemStack.asBukkitCopy(stack);
    }

    public static boolean isReplacedTreasureMap(final net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        final @Nullable CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null || !customData.contains(CraftItemStack.PDC_CUSTOM_DATA_KEY)) {
            return false;
        }
        final CompoundTag pdc = customData.copyTag().getCompoundOrEmpty(CraftItemStack.PDC_CUSTOM_DATA_KEY);
        return pdc.contains(TreasureMapsPlus.IS_MAP.asString());
    }

    public static void tagReplacedTreasureMap(
        final net.minecraft.world.item.ItemStack stack,
        final String destinationKey,
        final List<Component> loreLines
    ) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            final CompoundTag pdc = tag.getCompoundOrEmpty(CraftItemStack.PDC_CUSTOM_DATA_KEY).copy();
            pdc.put(TreasureMapsPlus.IS_MAP.asString(), ByteTag.valueOf(true));
            pdc.put(TreasureMapsPlus.MAP_STRUCTURE_TAG_KEY.asString(), StringTag.valueOf(destinationKey));
            tag.put(CraftItemStack.PDC_CUSTOM_DATA_KEY, pdc);
        });
        if (!loreLines.isEmpty()) {
            ItemLore lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
            for (final Component line : loreLines) {
                lore = lore.withLineAdded(line);
            }
            stack.set(DataComponents.LORE, lore);
        }
    }

    public static <T, E extends Throwable> T sneaky(final CheckedSupplier<T, E> supplier) {
        try {
            return supplier.get();
        } catch (final Throwable e) {
            throw new RuntimeException(e);
        }
    }

    @FunctionalInterface
    public interface CheckedSupplier<T, E extends Throwable> {

        T get() throws E;
    }
}
