package com.example.shopmod.command;

import com.example.shopmod.ShopMod;
import com.example.shopmod.ShopService;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import com.example.shopmod.data.I18n;
import com.example.shopmod.data.RecoveryData;
import com.example.shopmod.data.ShopData;
import com.example.shopmod.data.ShopManager;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ShopCommand {

    // Suggests only the owner name (no "'s Shop" suffix) so word() can parse it
    private static final SuggestionProvider<CommandSourceStack> SHOP_SUGGESTIONS =
        SuggestionProviders.serverOnly((server, context, builder) -> {
            ShopManager mgr = ShopManager.get(server);
            Set<String> owners = mgr.getAllOwners();
            String input = builder.getRemaining().toLowerCase();
            for (String owner : owners) {
                if (owner.toLowerCase().startsWith(input)) {
                    builder.suggest(owner);
                }
            }
            return builder.buildFuture();
        });

    // Suggests online players who do NOT already own a shop (for transfer target)
    private static final SuggestionProvider<CommandSourceStack> TRANSFER_TARGET_SUGGESTIONS =
        SuggestionProviders.serverOnly((server, context, builder) -> {
            ShopManager mgr = ShopManager.get(server);
            String input = builder.getRemaining().toLowerCase();
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                String name = p.getName().getString();
                if (!mgr.playerHasShop(name, p.getUUID())
                    && name.toLowerCase().startsWith(input)) {
                    builder.suggest(name);
                }
            }
            return builder.buildFuture();
        });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                CommandBuildContext access,
                                Commands.CommandSelection env) {

        // /shop create - Spawns a Shop NPC (re-spawns if data exists but NPC is gone)
        dispatcher.register(Commands.literal("shop")
            .then(Commands.literal("create")
                .executes(ctx -> {
                    CommandSourceStack source = ctx.getSource();
                    ServerPlayer player  = source.getPlayerOrException();
                    if (!ShopService.requireActivated(player)) return 0;
                    MinecraftServer server     = source.getServer();
                    String playerName          = player.getName().getString();
                    ShopManager mgr            = ShopManager.get(server);

                    // If NPC ID is registered, check if it actually exists in the world
                    if (mgr.hasNpc(playerName)) {
                        UUID npcId = mgr.getNpcId(playerName);
                        for (ServerLevel sw : server.getAllLevels()) {
                            if (sw.getEntity(npcId) instanceof Villager) {
                                player.sendSystemMessage(Component.literal(I18n.get("msg.shop_exists")));
                                return 0;
                            }
                        }
                    }

                    return ShopService.create(player) ? 1 : 0;
                }))
            // /shop close - Remove NPC only (keep shop data intact)
            .then(Commands.literal("close")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!ShopService.requireActivated(player)) return 0;
                    return ShopService.close(player) ? 1 : 0;
                }))
            // /shop open - Bring a closed shop back
            .then(Commands.literal("open")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!ShopService.requireActivated(player)) return 0;
                    ShopManager mgr = ShopManager.get(ctx.getSource().getServer());
                    String playerName = player.getName().getString();
                    if (mgr.get(playerName) == null) {
                        player.sendSystemMessage(Component.literal(I18n.get("msg.shop_not_found")));
                        return 0;
                    }
                    if (mgr.hasNpc(playerName)) {
                        player.sendSystemMessage(Component.literal(I18n.get("msg.shop_exists")));
                        return 0;
                    }
                    return ShopService.open(player) ? 1 : 0;
                }))
            // /shop recover - Load and send recovery items to client
            .then(Commands.literal("recover")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!ShopService.requireActivated(player)) return 0;
                    ShopService.recover(player);
                    return 1;
                }))
        );

        // /shops - Opens GUI with all shops
        dispatcher.register(Commands.literal("shops")
            .executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                if (!ShopService.requireActivated(player)) return 0;
                ShopMod.sendShopsList(player);
                return 1;
            }));

        // /shopadmin - Admin commands (OP only)
        dispatcher.register(Commands.literal("shopadmin")
            .requires(PermissionPredicates.<CommandSourceStack>custom(context ->
                context.get(PermissionContext.ENTITY) instanceof ServerPlayer player
                    && context.get(PermissionContext.SERVER).getPlayerList().isOp(new NameAndId(player.getGameProfile())),
                false))
            .then(Commands.literal("transfer")
                .then(Commands.argument("shopOwner", StringArgument.word())
                    .suggests(SHOP_SUGGESTIONS)
                    .then(Commands.argument("target", StringArgument.word())
                        .suggests(TRANSFER_TARGET_SUGGESTIONS)
                        .executes(ctx -> {
                            CommandSourceStack source = ctx.getSource();
                            MinecraftServer server = source.getServer();
                            String shopOwnerName = StringArgument.getString(ctx, "shopOwner");
                            String targetName = StringArgument.getString(ctx, "target");
                            ShopManager mgr = ShopManager.get(server);

                            // Find shopOwner player (can be offline - look up shop by name)
                            ShopData ownerData = mgr.get(shopOwnerName);
                            if (ownerData == null) {
                                source.sendFailure(Component.literal(I18n.get("msg.no_shop_to_transfer", shopOwnerName)));
                                return 0;
                            }

                            // Find target player: try online first, if offline use name only (UUID null)
                            ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetName);
                            UUID targetUuid = null;

                            if (targetPlayer != null) {
                                targetUuid = targetPlayer.getUUID();
                                targetName = targetPlayer.getName().getString();
                            }
                            // If offline: targetUuid stays null, shop linked by name only

                            // Check target doesn't already have a shop
                            if (mgr.playerHasShop(targetName, targetUuid)) {
                                source.sendFailure(Component.literal(I18n.get("msg.target_has_shop")));
                                return 0;
                            }

                            // Transfer: rename NPC and move data to new owner (keep NPC alive)
                            UUID oldNpcId = mgr.getNpcId(shopOwnerName);

                            // Rename the NPC in the world BEFORE deleting old shop data
                            if (oldNpcId != null) {
                                for (ServerLevel level : server.getAllLevels()) {
                                    var entity = level.getEntity(oldNpcId);
                                    if (entity instanceof Villager villager && villager.isAlive()) {
                                        villager.setCustomName(Component.literal(targetName + "'s Shop"));
                                    }
                                }
                            }

                            // Delete old shop data (removes shops[shopOwnerName] and npcIds[shopOwnerName])
                            mgr.deleteShop(shopOwnerName);

                            // Create new shop data for the target player
                            ShopData targetShop = mgr.getOrCreate(targetName);
                            targetShop.setOwnerUuid(targetUuid);
                            for (ShopData.ShopTrade trade : ownerData.getTrades()) {
                                targetShop.addTrade(trade.sellItem, trade.buyItem);
                            }
                            for (ItemStack s : ownerData.getStorage()) {
                                targetShop.addToStorage(s);
                            }
                            targetShop.setShopMoveEnabled(ownerData.isShopMoveEnabled());

                            // Re-link the same NPC to the new owner
                            if (oldNpcId != null) {
                                mgr.setNpcId(targetName, oldNpcId);
                            }

                            mgr.setDirty();
                            source.sendSuccess(() -> Component.literal(I18n.get("msg.transfer_success")), false);
                            return 1;
                        }))))
            .then(Commands.literal("delete")
                .then(Commands.argument("player", StringArgument.word())
                    .suggests(SHOP_SUGGESTIONS)
                    .executes(ctx -> {
                        CommandSourceStack source = ctx.getSource();
                        MinecraftServer server = source.getServer();
                        String targetName = StringArgument.getString(ctx, "player");
                        ShopManager mgr = ShopManager.get(server);
                        HolderLookup.Provider registries = server.registryAccess();

                        // Find the player's shop (by name or UUID)
                        ShopData shopData = mgr.get(targetName);
                        ServerPlayer targetPlayer = server.getPlayerList().getPlayer(targetName);

                        // Try UUID lookup if player is online and name doesn't match
                        if (shopData == null && targetPlayer != null) {
                            String nameByUuid = mgr.getOwnerNameByUuid(targetPlayer.getUUID());
                            if (nameByUuid != null) {
                                shopData = mgr.get(nameByUuid);
                                targetName = nameByUuid;
                            }
                        }

                        if (shopData == null) {
                            source.sendFailure(Component.literal(I18n.get("msg.shop_not_found_admin", StringArgument.getString(ctx, "player"))));
                            return 0;
                        }

                        // Save all items to recovery (append to existing)
                        UUID ownerUuid = shopData.getOwnerUuid();
                        if (ownerUuid != null) {
                            List<RecoveryData.ItemStackWithSource> recoveryItems = new ArrayList<>();
                            // Load existing recovery items first
                            List<RecoveryData.ItemStackWithSource> existing = RecoveryData.load(ownerUuid, registries);
                            if (existing != null) recoveryItems.addAll(existing);
                            // Add new items from deleted shop
                            for (ShopData.ShopTrade trade : shopData.getTrades()) {
                                recoveryItems.add(new RecoveryData.ItemStackWithSource(trade.sellItem.copy(), "offer"));
                            }
                            for (ItemStack s : shopData.getStorage()) {
                                recoveryItems.add(new RecoveryData.ItemStackWithSource(s.copy(), "storage"));
                            }
                            if (!recoveryItems.isEmpty()) {
                                RecoveryData.save(ownerUuid, recoveryItems, registries);
                            }

                            if (targetPlayer != null) {
                                targetPlayer.sendSystemMessage(Component.literal(I18n.get("msg.shop_deleted_notify")));
                            }
                        }

                        mgr.removeNpcEntity(targetName, server);
                        mgr.deleteShop(targetName);

                        final String deletedName = targetName;
                        source.sendSuccess(() -> Component.literal(I18n.get("msg.shop_deleted_admin", deletedName)), false);
                        return 1;
                    })))
        );
    }
}
