package com.example.shopmod.item;

import com.example.shopmod.ShopService;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** The Market Stall: using it unlocks the shop system and opens the shops list. */
public final class ShopItems {

    private static final ResourceKey<Item> MARKET_STALL_KEY = ResourceKey.create(
        Registries.ITEM, Identifier.fromNamespaceAndPath("shopmod", "market_stall"));

    public static final Item MARKET_STALL = Registry.register(BuiltInRegistries.ITEM, MARKET_STALL_KEY,
        new Item(new Item.Properties().setId(MARKET_STALL_KEY).stacksTo(1)) {
            @Override
            public InteractionResult use(Level level, Player player, InteractionHand hand) {
                if (player instanceof ServerPlayer serverPlayer) ShopService.useStall(serverPlayer);
                return InteractionResult.SUCCESS;
            }
        });

    private ShopItems() {}

    /** Loads the class so the item is registered during mod initialization. */
    public static void register() {}
}
