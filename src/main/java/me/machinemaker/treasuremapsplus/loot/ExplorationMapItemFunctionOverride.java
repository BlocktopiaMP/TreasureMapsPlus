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

import com.mojang.serialization.MapCodec;
import io.papermc.paper.adventure.PaperAdventure;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import me.machinemaker.treasuremapsplus.RegistryOverride;
import me.machinemaker.treasuremapsplus.TreasureMapConfig;
import me.machinemaker.treasuremapsplus.TreasureMapsPlus;
import me.machinemaker.treasuremapsplus.Utils;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.functions.DiscardItem;
import net.minecraft.world.level.storage.loot.functions.ExplorationMapFunction;
import net.minecraft.world.level.storage.loot.functions.FilteredFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.VisibleForTesting;

public final class ExplorationMapItemFunctionOverride {

    @VisibleForTesting
    static final ResourceKey<MapCodec<? extends LootItemFunction>> EXPLORATION_FUNCTION_KEY =
        ResourceKey.create(Registries.LOOT_FUNCTION_TYPE, Identifier.withDefaultNamespace("exploration_map"));

    @VisibleForTesting
    static final ResourceKey<MapCodec<? extends LootItemFunction>> FILTERED_FUNCTION_KEY =
        ResourceKey.create(Registries.LOOT_FUNCTION_TYPE, Identifier.withDefaultNamespace("filtered"));

    private static final MethodHandle EXPLORATION_DESTINATION;
    private static final MethodHandle CONDITIONAL_CONDITION;
    private static final MethodHandle FILTERED_FILTER;
    private static final MethodHandle FILTERED_ON_PASS;
    private static final MethodHandle FILTERED_ON_FAIL;

    static {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup();

            final MethodHandles.Lookup explorationLookup = MethodHandles.privateLookupIn(ExplorationMapFunction.class, lookup);
            EXPLORATION_DESTINATION = explorationLookup.findGetter(ExplorationMapFunction.class, "destination", HolderSet.class);

            final MethodHandles.Lookup conditionalLookup = MethodHandles.privateLookupIn(LootItemConditionalFunction.class, lookup);
            CONDITIONAL_CONDITION = conditionalLookup.findGetter(LootItemConditionalFunction.class, "condition", Optional.class);

            final MethodHandles.Lookup filteredLookup = MethodHandles.privateLookupIn(FilteredFunction.class, lookup);
            FILTERED_FILTER = filteredLookup.findGetter(FilteredFunction.class, "filter", ItemPredicate.class);
            FILTERED_ON_PASS = filteredLookup.findGetter(FilteredFunction.class, "onPass", Optional.class);
            FILTERED_ON_FAIL = filteredLookup.findGetter(FilteredFunction.class, "onFail", Optional.class);
        } catch (final Throwable ex) {
            throw new RuntimeException("Failed to initialize loot function reflection handles", ex);
        }
    }

    @VisibleForTesting
    final RegistryOverride<MapCodec<? extends LootItemFunction>> explorationOverride;

    @VisibleForTesting
    final RegistryOverride<MapCodec<? extends LootItemFunction>> filteredOverride;

    private final RegistryAccess access;
    private final TreasureMapConfig config;
    private final List<Component> vanillaLore;
    private final AtomicInteger interceptedCount = new AtomicInteger();
    private final MapCodec<TreasureMapFunction> explorationReplacementCodec;
    private final MapCodec<FilteredFunctionWrapper> filteredReplacementCodec;

    public ExplorationMapItemFunctionOverride(final RegistryAccess registryAccess, final TreasureMapsPlus plugin) {
        this(registryAccess, plugin.getMapConfig());
    }

    @VisibleForTesting
    ExplorationMapItemFunctionOverride(final RegistryAccess registryAccess, final TreasureMapConfig config) {
        this.access = registryAccess;
        this.config = config;
        this.vanillaLore = config.mapUseLore().stream().map(PaperAdventure::asVanilla).toList();

        this.explorationReplacementCodec = ExplorationMapFunction.MAP_CODEC.xmap(
            this::wrapExplorationFunction,
            TreasureMapFunction::delegate
        );
        this.filteredReplacementCodec = FilteredFunction.MAP_CODEC.xmap(
            this::wrapFilteredFunction,
            FilteredFunctionWrapper::delegate
        );

        this.explorationOverride = new RegistryOverride<>(
            Registries.LOOT_FUNCTION_TYPE,
            EXPLORATION_FUNCTION_KEY,
            this.explorationReplacementCodec
        );
        this.filteredOverride = new RegistryOverride<>(
            Registries.LOOT_FUNCTION_TYPE,
            FILTERED_FUNCTION_KEY,
            this.filteredReplacementCodec
        );
    }

    public void override() {
        if (this.config.hasAnyReplacementEnabled()) {
            this.explorationOverride.override(this.access);
            this.filteredOverride.override(this.access);
        }
    }

    public int replaceCount() {
        return this.interceptedCount.get();
    }

    public void resetReplaceCount() {
        this.interceptedCount.set(0);
    }

    private TreasureMapFunction wrapExplorationFunction(final ExplorationMapFunction delegate) {
        this.interceptedCount.incrementAndGet();
        return new TreasureMapFunction(delegate, this);
    }

    private FilteredFunctionWrapper wrapFilteredFunction(final FilteredFunction delegate) {
        return new FilteredFunctionWrapper(delegate, this.filteredReplacementCodec);
    }

    @SuppressWarnings("unchecked")
    private static HolderSet<Structure> getDestination(final ExplorationMapFunction function) {
        return Utils.sneaky(() -> (HolderSet<Structure>) EXPLORATION_DESTINATION.invoke(function));
    }

    @SuppressWarnings("unchecked")
    private static Optional<Holder<LootItemCondition>> getCondition(final LootItemConditionalFunction function) {
        return Utils.sneaky(() -> (Optional<Holder<LootItemCondition>>) CONDITIONAL_CONDITION.invoke(function));
    }

    private static ItemPredicate getFilter(final FilteredFunction function) {
        return Utils.sneaky(() -> (ItemPredicate) FILTERED_FILTER.invoke(function));
    }

    @SuppressWarnings("unchecked")
    private static Optional<Holder<LootItemFunction>> getOnPass(final FilteredFunction function) {
        return Utils.sneaky(() -> (Optional<Holder<LootItemFunction>>) FILTERED_ON_PASS.invoke(function));
    }

    @SuppressWarnings("unchecked")
    private static Optional<Holder<LootItemFunction>> getOnFail(final FilteredFunction function) {
        return Utils.sneaky(() -> (Optional<Holder<LootItemFunction>>) FILTERED_ON_FAIL.invoke(function));
    }

    static String extractDestinationKey(final HolderSet<Structure> destination) {
        final Optional<TagKey<Structure>> tagKey = destination.unwrapKey();
        if (tagKey.isPresent()) {
            return "#" + tagKey.get().location();
        }
        for (final Holder<Structure> holder : destination) {
            final Optional<ResourceKey<Structure>> key = holder.unwrapKey();
            if (key.isPresent()) {
                return key.get().identifier().toString();
            }
        }
        return "#minecraft:on_treasure_maps";
    }

    static final class TreasureMapFunction implements LootItemFunction {

        private final ExplorationMapFunction delegate;
        private final ExplorationMapItemFunctionOverride owner;

        TreasureMapFunction(final ExplorationMapFunction delegate, final ExplorationMapItemFunctionOverride owner) {
            this.delegate = delegate;
            this.owner = owner;
        }

        ExplorationMapFunction delegate() {
            return this.delegate;
        }

        @Override
        public MapCodec<? extends LootItemFunction> codec() {
            return this.owner.explorationReplacementCodec;
        }

        @Override
        public void validate(final ValidationContext validationContext) {
            this.delegate.validate(validationContext);
        }

        @Override
        public ItemStack apply(final ItemStack stack, final LootContext context) {
            final Optional<Holder<LootItemCondition>> condition = getCondition(this.delegate);
            if (condition.isPresent() && !condition.get().value().test(context)) {
                return stack;
            }
            if (stack.isEmpty()) {
                return stack;
            }

            final boolean isVillagerTrade = context.hasParameter(LootContextParams.ADDITIONAL_COST_COMPONENT_ALLOWED)
                && context.getOptional(LootContextParams.THIS_ENTITY) instanceof AbstractVillager;

            final String destinationKey = extractDestinationKey(getDestination(this.delegate));
            if (!this.owner.config.shouldReplace(destinationKey, isVillagerTrade)) {
                return this.delegate.apply(stack, context);
            }

            if (this.owner.config.respectPaperSetting()
                && !context.getLevel().paperConfig().environment.treasureMaps.enabled) {
                return isVillagerTrade ? ItemStack.EMPTY : stack;
            }

            Utils.tagReplacedTreasureMap(stack, destinationKey, this.owner.vanillaLore);
            return stack;
        }
    }

    static final class FilteredFunctionWrapper implements LootItemFunction {

        private final FilteredFunction delegate;
        private final MapCodec<FilteredFunctionWrapper> codec;

        FilteredFunctionWrapper(final FilteredFunction delegate, final MapCodec<FilteredFunctionWrapper> codec) {
            this.delegate = delegate;
            this.codec = codec;
        }

        FilteredFunction delegate() {
            return this.delegate;
        }

        @Override
        public MapCodec<? extends LootItemFunction> codec() {
            return this.codec;
        }

        @Override
        public void validate(final ValidationContext validationContext) {
            this.delegate.validate(validationContext);
        }

        @Override
        public ItemStack apply(final ItemStack stack, final LootContext context) {
            if (Utils.isReplacedTreasureMap(stack)) {
                final Optional<Holder<LootItemCondition>> condition = getCondition(this.delegate);
                if (condition.isPresent() && !condition.get().value().test(context)) {
                    return stack;
                }
                final Optional<Holder<LootItemFunction>> onFail = getOnFail(this.delegate);
                if (onFail.isPresent() && onFail.get().value() instanceof DiscardItem && !getFilter(this.delegate).test(stack)) {
                    final Optional<Holder<LootItemFunction>> onPass = getOnPass(this.delegate);
                    return onPass.map(holder -> holder.value().apply(stack, context)).orElse(stack);
                }
            }
            return this.delegate.apply(stack, context);
        }
    }
}
