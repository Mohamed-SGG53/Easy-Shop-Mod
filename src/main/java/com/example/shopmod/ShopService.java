package com.example.shopmod;

import com.example.shopmod.data.I18n;
import com.example.shopmod.data.RecoveryData;
import com.example.shopmod.data.ShopData;
import com.example.shopmod.data.ShopManager;
import com.example.shopmod.entity.ShopPlacement;
import com.example.shopmod.item.ShopItems;
import com.example.shopmod.network.ModPackets;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;

/** Shop actions shared by the commands, the GUI and the Market Stall item. */
public final class ShopService {

    private ShopService() {}

    private static MinecraftServer server(ServerPlayer player) {
        return ((ServerLevel) player.level()).getServer();
    }

    /** A shop without a villager is closed: hidden from others and nothing can be bought. */
    public static boolean isOpen(ShopManager mgr, String owner) {
        return mgr.hasShop(owner) && mgr.hasNpc(owner);
    }

    public static boolean hasRecovery(ServerPlayer player) {
        List<RecoveryData.ItemStackWithSource> items =
            RecoveryData.load(player.getUUID(), server(player).registryAccess());
        return items != null && !items.isEmpty();
    }

    /** Commands and the shops GUI stay locked until the player has used a Market Stall. */
    public static boolean requireActivated(ServerPlayer player) {
        if (ShopManager.get(server(player)).isActivated(player.getUUID())) return true;
        player.sendSystemMessage(Component.translatable("message.shopmod.need_item"));
        return false;
    }

    public static void useStall(ServerPlayer player) {
        ShopManager mgr = ShopManager.get(server(player));
        mgr.activate(player.getUUID());
        if (mgr.hasShop(player.getName().getString())) pinButton(player, mgr);
        ShopMod.sendShopsList(player);
    }

    /** Takes the Market Stall item away and turns it into the fixed inventory button. */
    private static void pinButton(ServerPlayer player, ShopManager mgr) {
        var inventory = player.getInventory();
        boolean taken = false;
        for (int i = 0; i < inventory.getContainerSize() && !taken; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(ShopItems.MARKET_STALL)) {
                stack.shrink(1);
                taken = true;
            }
        }
        if (taken) {
            inventory.setChanged();
            player.inventoryMenu.broadcastChanges();
        }
        if (!mgr.isPinned(player.getUUID())) {
            mgr.pin(player.getUUID());
            player.sendSystemMessage(Component.translatable("message.shopmod.button_added"));
        }
        sendState(player);
    }

    public static void sendState(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, ModPackets.SHOP_STATE_ID)) {
            ServerPlayNetworking.send(player, new ModPackets.ShopStatePayload(
                ShopManager.get(server(player)).isPinned(player.getUUID())));
        }
    }

    @SuppressWarnings("unchecked")
    private static Villager spawnNpc(ServerLevel level, String owner, BlockPos pos, double x, double y, double z) {
        EntityType<Villager> type = (EntityType<Villager>) BuiltInRegistries.ENTITY_TYPE
            .get(Identifier.fromNamespaceAndPath("minecraft", "villager")).orElseThrow().value();
        Villager npc = type.spawn(level, pos, EntitySpawnReason.COMMAND);
        if (npc == null) return null;
        npc.snapTo(x, y, z);
        npc.setCustomName(Component.literal(owner + "'s Shop"));
        npc.setCustomNameVisible(true);
        npc.setNoAi(true); // Invulnerability handled by EntityInvulnerableMixin
        return npc;
    }

    /** Spawns the shop villager in front of the player. */
    public static boolean create(ServerPlayer player) {
        ShopManager mgr = ShopManager.get(server(player));
        String name = player.getName().getString();
        ServerLevel world = (ServerLevel) player.level();

        BlockPos front = player.blockPosition().relative(player.getDirection());
        OptionalDouble ground = ShopPlacement.groundY(world, front);
        if (ground.isEmpty()) {
            player.sendSystemMessage(Component.literal(I18n.get("msg.no_ground")));
            return false;
        }
        Villager npc = spawnNpc(world, name, front, front.getX() + 0.5, ground.getAsDouble(), front.getZ() + 0.5);
        if (npc == null) {
            player.sendSystemMessage(Component.literal("Failed to spawn shop NPC"));
            return false;
        }
        face(npc, player);

        mgr.setNpcId(name, npc.getUUID());
        ShopData data = mgr.getOrCreate(name);
        data.setOwnerUuid(player.getUUID());
        data.setNpcLocation(world.dimension().identifier().toString(), npc.getX(), npc.getY(), npc.getZ(), npc.getYRot());
        mgr.activate(player.getUUID());
        mgr.setDirty();

        player.sendSystemMessage(Component.translatable("message.shopmod.created", name));
        pinButton(player, mgr);
        return true;
    }

    private static void face(Villager npc, ServerPlayer player) {
        double dx = player.getX() - npc.getX();
        double dz = player.getZ() - npc.getZ();
        float yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
        npc.setYRot(yaw);
        npc.setYHeadRot(yaw);
    }

    /** Removes the villager but keeps the shop. Returns false if there was nothing to close. */
    public static boolean close(ServerPlayer player) {
        MinecraftServer server = server(player);
        ShopManager mgr = ShopManager.get(server);
        String name = player.getName().getString();
        if (!mgr.hasNpc(name)) {
            player.sendSystemMessage(Component.literal(I18n.get("msg.shop_not_found")));
            return false;
        }
        // A villager in an unloaded chunk removes itself when it loads, see syncNpc
        mgr.removeNpcEntity(name, server);
        mgr.removeNpc(name);
        player.sendSystemMessage(Component.literal(I18n.get("msg.shop_closed")));
        return true;
    }

    /** Reopens a closed shop where its villager last stood, or in front of the player. */
    public static boolean open(ServerPlayer player) {
        MinecraftServer server = server(player);
        ShopManager mgr = ShopManager.get(server);
        String name = player.getName().getString();
        ShopData data = mgr.get(name);
        if (data == null || mgr.hasNpc(name)) return false;

        for (ServerLevel level : server.getAllLevels()) {
            if (!level.dimension().identifier().toString().equals(data.getNpcDimension())) continue;
            BlockPos pos = BlockPos.containing(data.getNpcX(), data.getNpcY(), data.getNpcZ());
            OptionalDouble ground = ShopPlacement.groundY(level, pos);
            if (ground.isEmpty()) break;
            Villager npc = spawnNpc(level, name, pos, data.getNpcX(), ground.getAsDouble(), data.getNpcZ());
            if (npc == null) break;
            npc.setYRot(data.getNpcYaw());
            npc.setYHeadRot(data.getNpcYaw());
            mgr.setNpcId(name, npc.getUUID());
            player.sendSystemMessage(Component.translatable("message.shopmod.opened"));
            return true;
        }
        // No usable saved place (shop closed by an older version, or lava there now)
        if (create(player)) return true;
        player.sendSystemMessage(Component.translatable("message.shopmod.open_failed"));
        return false;
    }

    /** Called by every shop villager once a second: drops leftovers and remembers where it stands. */
    public static void syncNpc(Villager npc, String owner) {
        ServerLevel level = (ServerLevel) npc.level();
        ShopManager mgr = ShopManager.get(level.getServer());
        if (mgr.isRetired(npc.getUUID())) {
            npc.discard();
            return;
        }
        ShopData data = mgr.get(owner);
        if (data == null) return;
        if (!npc.getUUID().equals(mgr.getNpcId(owner))) {
            npc.discard();
            return;
        }
        String dimension = level.dimension().identifier().toString();
        double dx = npc.getX() - data.getNpcX(), dy = npc.getY() - data.getNpcY(), dz = npc.getZ() - data.getNpcZ();
        if (!dimension.equals(data.getNpcDimension()) || dx * dx + dy * dy + dz * dz > 0.25) {
            data.setNpcLocation(dimension, npc.getX(), npc.getY(), npc.getZ(), npc.getYRot());
            mgr.setDirty();
        }
    }

    /** The owner deletes their own shop. Only allowed once it has no offers. */
    public static void delete(ServerPlayer player) {
        MinecraftServer server = server(player);
        ShopManager mgr = ShopManager.get(server);
        String name = player.getName().getString();
        ShopData data = mgr.get(name);
        if (data == null) return;
        if (!data.getTrades().isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.shopmod.delete_has_offers"));
            return;
        }
        // Whatever is still in storage is kept for the owner to claim
        if (!data.getStorage().isEmpty()) {
            var registries = server.registryAccess();
            List<RecoveryData.ItemStackWithSource> items = new ArrayList<>();
            List<RecoveryData.ItemStackWithSource> existing = RecoveryData.load(player.getUUID(), registries);
            if (existing != null) items.addAll(existing);
            for (ItemStack stack : data.getStorage()) {
                items.add(new RecoveryData.ItemStackWithSource(stack.copy(), "storage"));
            }
            RecoveryData.save(player.getUUID(), items, registries);
        }
        mgr.removeNpcEntity(name, server);
        mgr.deleteShop(name);
        player.sendSystemMessage(Component.translatable("message.shopmod.deleted"));
    }

    /** Tells the seller about a sale now, or when they next join. */
    public static void notifySale(MinecraftServer server, String seller, String buyer, ItemStack sold, ItemStack price) {
        if (seller.equals(buyer)) return;
        ServerPlayer online = server.getPlayerList().getPlayer(seller);
        if (online != null) {
            online.sendSystemMessage(saleMessage(buyer, sold, price));
            return;
        }
        CompoundTag sale = new CompoundTag();
        sale.putString("buyer", buyer);
        sale.put("sold", ShopData.itemStackToNbt(sold));
        sale.put("price", ShopData.itemStackToNbt(price));
        ShopManager.get(server).addMissedSale(seller, sale);
    }

    public static void deliverMissedSales(ServerPlayer player) {
        MinecraftServer server = server(player);
        List<CompoundTag> sales = ShopManager.get(server).takeMissedSales(player.getName().getString());
        if (sales.isEmpty()) return;
        var registries = server.registryAccess();
        player.sendSystemMessage(Component.translatable("message.shopmod.missed_sales"));
        for (CompoundTag sale : sales) {
            player.sendSystemMessage(saleMessage(sale.getString("buyer").orElse("?"),
                ShopData.itemStackFromNbt(sale.getCompound("sold").orElseGet(CompoundTag::new), registries),
                ShopData.itemStackFromNbt(sale.getCompound("price").orElseGet(CompoundTag::new), registries)));
        }
    }

    // Item names stay translatable, so each player reads them in their own language
    private static Component saleMessage(String buyer, ItemStack sold, ItemStack price) {
        return Component.translatable("message.shopmod.sold", buyer,
            sold.getHoverName(), sold.getCount(), price.getHoverName(), price.getCount());
    }

    public static void recover(ServerPlayer player) {
        var registries = server(player).registryAccess();
        List<RecoveryData.ItemStackWithSource> items = RecoveryData.load(player.getUUID(), registries);
        if (items == null || items.isEmpty()) {
            player.sendSystemMessage(Component.literal(I18n.get("msg.no_recovery_items")));
            return;
        }
        ServerPlayNetworking.send(player, new ModPackets.RecoveryDataPayload(
            RecoveryData.serializeForNetwork(items, registries)));
    }

    /** A request from the client's shops screen or inventory button. */
    public static void handleAction(ServerPlayer player, int action) {
        if (!requireActivated(player)) return;
        switch (action) {
            case ModPackets.ShopActionPayload.LIST -> ShopMod.sendShopsList(player);
            case ModPackets.ShopActionPayload.CLOSE -> {
                close(player);
                ShopMod.sendShopsList(player);
            }
            case ModPackets.ShopActionPayload.OPEN -> {
                open(player);
                ShopMod.sendShopsList(player);
            }
            case ModPackets.ShopActionPayload.RECOVER -> recover(player);
            case ModPackets.ShopActionPayload.DELETE -> {
                delete(player);
                ShopMod.sendShopsList(player);
            }
            default -> {}
        }
    }
}
