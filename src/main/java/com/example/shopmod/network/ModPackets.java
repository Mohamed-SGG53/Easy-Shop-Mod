package com.example.shopmod.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class ModPackets {

    // ========================================================================
    // NBT helpers - serialize CompoundTag to/from FriendlyByteBuf
    // (replaces ByteBufCodecs.compoundTagCodec which had type mismatches)
    // ========================================================================

    private static void writeNbt(FriendlyByteBuf buf, CompoundTag tag) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(baos));
            buf.writeByteArray(baos.toByteArray());
        } catch (IOException e) {
            throw new RuntimeException("Failed to write NBT", e);
        }
    }

    private static CompoundTag readNbt(FriendlyByteBuf buf) {
        try {
            byte[] data = buf.readByteArray();
            Tag tag = NbtIo.read(new DataInputStream(new ByteArrayInputStream(data)));
            if (tag == null) return new CompoundTag();
            if (tag instanceof CompoundTag compound) return compound;
            // If NbtIo.read returns CompoundTag directly, cast it
            return (tag instanceof CompoundTag) ? (CompoundTag) tag : new CompoundTag();
        } catch (IOException e) {
            throw new RuntimeException("Failed to read NBT", e);
        }
    }

    // S2C IDs
    public static final CustomPacketPayload.Type<OpenOwnerPayload>  OPEN_OWNER_ID   = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_shop_owner"));
    public static final CustomPacketPayload.Type<OpenBuyerPayload>  OPEN_BUYER_ID   = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_shop_buyer"));
    public static final CustomPacketPayload.Type<OpenPickerPayload> OPEN_PICKER_ID  = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_item_picker"));
    public static final CustomPacketPayload.Type<OpenAmountPayload> OPEN_AMOUNT_ID  = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_amount_input"));
    public static final CustomPacketPayload.Type<SyncShopPayload>   SYNC_SHOP_ID    = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "sync_shop_data"));
    public static final CustomPacketPayload.Type<OpenStoragePayload> OPEN_STORAGE_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_storage"));

    // S2C - Shop List
    public static final CustomPacketPayload.Type<OpenShopsListPayload> OPEN_SHOPS_LIST_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_shops_list"));

    // S2C - Shop navigation data
    public static final CustomPacketPayload.Type<ShopNavPayload> SHOP_NAV_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "shop_nav"));

    // C2S IDs
    public static final CustomPacketPayload.Type<AddTradePayload>       ADD_TRADE_ID        = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "add_trade"));
    public static final CustomPacketPayload.Type<AddEnchantedBookTradePayload> ADD_BOOK_TRADE_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "add_book_trade"));
    public static final CustomPacketPayload.Type<RemoveTradePayload>    REMOVE_TRADE_ID     = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "remove_trade"));
    public static final CustomPacketPayload.Type<DoTradePayload>        DO_TRADE_ID         = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "do_trade"));
    public static final CustomPacketPayload.Type<ReqPickerPayload>      REQ_PICKER_ID       = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "request_item_picker"));
    public static final CustomPacketPayload.Type<ReqAmountPayload>      REQ_AMOUNT_ID       = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "request_amount"));
    public static final CustomPacketPayload.Type<ReqOwnerScreenPayload> REQ_OWNER_SCREEN_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "request_owner_screen"));
    public static final CustomPacketPayload.Type<ReqStoragePayload>     REQ_STORAGE_ID      = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "request_storage"));
    public static final CustomPacketPayload.Type<TakeStoragePayload>    TAKE_STORAGE_ID     = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "take_storage"));
    public static final CustomPacketPayload.Type<OpenShopFromListPayload> OPEN_SHOP_FROM_LIST_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_shop_from_list"));
    public static final CustomPacketPayload.Type<CreateShopFromListPayload> CREATE_SHOP_FROM_LIST_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "create_shop_from_list"));
    public static final CustomPacketPayload.Type<ToggleShopMovePayload> TOGGLE_SHOP_MOVE_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "toggle_shop_move"));

    // C2S - shops screen and inventory button actions
    public static final CustomPacketPayload.Type<ShopActionPayload> SHOP_ACTION_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "shop_action"));
    public record ShopActionPayload(int action) implements CustomPacketPayload {
        public static final int LIST = 0, CLOSE = 1, OPEN = 2, RECOVER = 3, DELETE = 4;
        public static final StreamCodec<FriendlyByteBuf, ShopActionPayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeVarInt(v.action()),
            buf -> new ShopActionPayload(buf.readVarInt()));
        @Override public CustomPacketPayload.Type<ShopActionPayload> type() { return SHOP_ACTION_ID; }
    }

    // S2C - whether this player has the inventory button
    public static final CustomPacketPayload.Type<ShopStatePayload> SHOP_STATE_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "shop_state"));
    public record ShopStatePayload(boolean pinned) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ShopStatePayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeBoolean(v.pinned()),
            buf -> new ShopStatePayload(buf.readBoolean()));
        @Override public CustomPacketPayload.Type<ShopStatePayload> type() { return SHOP_STATE_ID; }
    }

    // Shop entry info for the list
    public record ShopEntryInfo(String ownerName, long uuidMost, long uuidLeast, int offerCount) {}

    // ============================================================
    // S2C Payloads
    // ============================================================

    public record OpenShopsListPayload(
        List<ShopEntryInfo> shops,
        boolean playerHasShop,
        String playerName,
        long playerUuidMost,
        long playerUuidLeast,
        boolean ownOpen,
        boolean hasRecovery
    ) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenShopsListPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.shops().size());
                for (ShopEntryInfo entry : value.shops()) {
                    buf.writeUtf(entry.ownerName());
                    buf.writeLong(entry.uuidMost());
                    buf.writeLong(entry.uuidLeast());
                    buf.writeVarInt(entry.offerCount());
                }
                buf.writeBoolean(value.playerHasShop());
                buf.writeUtf(value.playerName());
                buf.writeLong(value.playerUuidMost());
                buf.writeLong(value.playerUuidLeast());
                buf.writeBoolean(value.ownOpen());
                buf.writeBoolean(value.hasRecovery());
            },
            buf -> {
                int size = buf.readVarInt();
                List<ShopEntryInfo> shops = new ArrayList<>();
                for (int i = 0; i < size; i++) {
                    shops.add(new ShopEntryInfo(
                        buf.readUtf(),
                        buf.readLong(),
                        buf.readLong(),
                        buf.readVarInt()
                    ));
                }
                return new OpenShopsListPayload(
                    shops,
                    buf.readBoolean(),
                    buf.readUtf(),
                    buf.readLong(),
                    buf.readLong(),
                    buf.readBoolean(),
                    buf.readBoolean()
                );
            }
        );
        @Override public CustomPacketPayload.Type<OpenShopsListPayload> type() { return OPEN_SHOPS_LIST_ID; }
    }

    public record OpenOwnerPayload(String shopName, CompoundTag data) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenOwnerPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                writeNbt(buf, v.data());
            },
            buf -> new OpenOwnerPayload(buf.readUtf(), readNbt(buf))
        );
        @Override public CustomPacketPayload.Type<OpenOwnerPayload> type() { return OPEN_OWNER_ID; }
    }

    public record OpenBuyerPayload(String shopName, CompoundTag data) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenBuyerPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                writeNbt(buf, v.data());
            },
            buf -> new OpenBuyerPayload(buf.readUtf(), readNbt(buf))
        );
        @Override public CustomPacketPayload.Type<OpenBuyerPayload> type() { return OPEN_BUYER_ID; }
    }

    public record OpenPickerPayload(String shopName) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenPickerPayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeUtf(v.shopName()),
            buf -> new OpenPickerPayload(buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<OpenPickerPayload> type() { return OPEN_PICKER_ID; }
    }

    public record OpenAmountPayload(String shopName, String itemId) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenAmountPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeUtf(v.itemId());
            },
            buf -> new OpenAmountPayload(buf.readUtf(), buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<OpenAmountPayload> type() { return OPEN_AMOUNT_ID; }
    }

    public record SyncShopPayload(CompoundTag data) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, SyncShopPayload> CODEC = StreamCodec.of(
            (buf, v) -> writeNbt(buf, v.data()),
            buf -> new SyncShopPayload(readNbt(buf))
        );
        @Override public CustomPacketPayload.Type<SyncShopPayload> type() { return SYNC_SHOP_ID; }
    }

    public record OpenStoragePayload(String shopName, CompoundTag data) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenStoragePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                writeNbt(buf, v.data());
            },
            buf -> new OpenStoragePayload(buf.readUtf(), readNbt(buf))
        );
        @Override public CustomPacketPayload.Type<OpenStoragePayload> type() { return OPEN_STORAGE_ID; }
    }

    // ============================================================
    // C2S Payloads
    // ============================================================

    public record OpenShopFromListPayload(String ownerName, int direction) implements CustomPacketPayload {
        // direction: 0 = none (from list), 1 = next, 2 = prev
        public static final StreamCodec<FriendlyByteBuf, OpenShopFromListPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.ownerName());
                buf.writeByte(v.direction());
            },
            buf -> new OpenShopFromListPayload(buf.readUtf(), buf.readByte())
        );
        @Override public CustomPacketPayload.Type<OpenShopFromListPayload> type() { return OPEN_SHOP_FROM_LIST_ID; }
    }

    public record CreateShopFromListPayload() implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, CreateShopFromListPayload> CODEC = StreamCodec.unit(new CreateShopFromListPayload());
        @Override public CustomPacketPayload.Type<CreateShopFromListPayload> type() { return CREATE_SHOP_FROM_LIST_ID; }
    }

    public record AddTradePayload(String shopName, String sellId, int sellCount,
                                  String buyId, int buyCount) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, AddTradePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeUtf(v.sellId());
                buf.writeVarInt(v.sellCount());
                buf.writeUtf(v.buyId());
                buf.writeVarInt(v.buyCount());
            },
            buf -> new AddTradePayload(
                buf.readUtf(),   // shopName
                buf.readUtf(),   // sellId
                buf.readVarInt(), // sellCount
                buf.readUtf(),   // buyId
                buf.readVarInt()  // buyCount
            )
        );
        @Override public CustomPacketPayload.Type<AddTradePayload> type() { return ADD_TRADE_ID; }
    }

    public record RemoveTradePayload(String shopName, int index) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, RemoveTradePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeVarInt(v.index());
            },
            buf -> new RemoveTradePayload(buf.readUtf(), buf.readVarInt())
        );
        @Override public CustomPacketPayload.Type<RemoveTradePayload> type() { return REMOVE_TRADE_ID; }
    }

    public record DoTradePayload(String shopName, int index) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, DoTradePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeVarInt(v.index());
            },
            buf -> new DoTradePayload(buf.readUtf(), buf.readVarInt())
        );
        @Override public CustomPacketPayload.Type<DoTradePayload> type() { return DO_TRADE_ID; }
    }

    public record ReqPickerPayload(String shopName) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ReqPickerPayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeUtf(v.shopName()),
            buf -> new ReqPickerPayload(buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<ReqPickerPayload> type() { return REQ_PICKER_ID; }
    }

    public record ReqAmountPayload(String shopName, String itemId) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ReqAmountPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeUtf(v.itemId());
            },
            buf -> new ReqAmountPayload(buf.readUtf(), buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<ReqAmountPayload> type() { return REQ_AMOUNT_ID; }
    }

    public record ReqOwnerScreenPayload(String shopName) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ReqOwnerScreenPayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeUtf(v.shopName()),
            buf -> new ReqOwnerScreenPayload(buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<ReqOwnerScreenPayload> type() { return REQ_OWNER_SCREEN_ID; }
    }

    public record ReqStoragePayload(String shopName) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ReqStoragePayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeUtf(v.shopName()),
            buf -> new ReqStoragePayload(buf.readUtf())
        );
        @Override public CustomPacketPayload.Type<ReqStoragePayload> type() { return REQ_STORAGE_ID; }
    }

    public record TakeStoragePayload(String shopName, int index) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, TakeStoragePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeVarInt(v.index());
            },
            buf -> new TakeStoragePayload(buf.readUtf(), buf.readVarInt())
        );
        @Override public CustomPacketPayload.Type<TakeStoragePayload> type() { return TAKE_STORAGE_ID; }
    }

    public record AddEnchantedBookTradePayload(
        String    shopName,
        CompoundTag sellData,
        CompoundTag buyData
    ) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<AddEnchantedBookTradePayload> ID = ADD_BOOK_TRADE_ID;

        public static final StreamCodec<FriendlyByteBuf, AddEnchantedBookTradePayload> CODEC =
            StreamCodec.of(
                (buf, v) -> {
                    buf.writeUtf(v.shopName());
                    writeNbt(buf, v.sellData());
                    writeNbt(buf, v.buyData());
                },
                buf -> new AddEnchantedBookTradePayload(
                    buf.readUtf(),
                    readNbt(buf),
                    readNbt(buf)
                )
            );

        @Override public CustomPacketPayload.Type<? extends CustomPacketPayload> type() { return ID; }
    }

    public record ToggleShopMovePayload(String shopName, boolean enabled) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ToggleShopMovePayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeUtf(v.shopName());
                buf.writeBoolean(v.enabled());
            },
            buf -> new ToggleShopMovePayload(buf.readUtf(), buf.readBoolean())
        );
        @Override public CustomPacketPayload.Type<ToggleShopMovePayload> type() { return TOGGLE_SHOP_MOVE_ID; }
    }

    public record ShopNavPayload(List<String> ownerNames) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ShopNavPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.ownerNames().size());
                for (String name : value.ownerNames()) {
                    buf.writeUtf(name);
                }
            },
            buf -> {
                int size = buf.readVarInt();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < size; i++) {
                    names.add(buf.readUtf());
                }
                return new ShopNavPayload(names);
            }
        );
        @Override public CustomPacketPayload.Type<ShopNavPayload> type() { return SHOP_NAV_ID; }
    }

    // ============================================================
    // Skin Packets
    // ============================================================

    // C2S - Player uploads their skin PNG to server
    public static final CustomPacketPayload.Type<UploadSkinPayload> UPLOAD_SKIN_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "upload_skin"));

    // C2S - Player requests all other players' skins from server
    public static final CustomPacketPayload.Type<RequestSkinsPayload> REQUEST_SKINS_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "request_skins"));

    // S2C - Server sends one player's skin PNG data to a client
    public static final CustomPacketPayload.Type<SkinDataPayload> SKIN_DATA_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "skin_data"));

    // ============================================================
    // Recovery System Packets
    // ============================================================

    // S2C - Open recovery screen
    public static final CustomPacketPayload.Type<OpenRecoveryPayload> OPEN_RECOVERY_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "open_recovery"));

    // S2C - Send recovery items data
    public static final CustomPacketPayload.Type<RecoveryDataPayload> RECOVERY_DATA_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "recovery_data"));

    // C2S - Claim a recovery item by index
    public static final CustomPacketPayload.Type<ClaimRecoveryItemPayload> CLAIM_RECOVERY_ITEM_ID = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("shopmod", "claim_recovery_item"));

    /**
     * C2S: Client sends their skin PNG bytes to the server.
     * Fields: uuidMost, uuidLeast, pngData (byte[])
     */
    public record UploadSkinPayload(long uuidMost, long uuidLeast, byte[] pngData) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, UploadSkinPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeLong(v.uuidMost());
                buf.writeLong(v.uuidLeast());
                buf.writeByteArray(v.pngData());
            },
            buf -> new UploadSkinPayload(buf.readLong(), buf.readLong(), buf.readByteArray())
        );
        @Override public CustomPacketPayload.Type<UploadSkinPayload> type() { return UPLOAD_SKIN_ID; }
    }

    /** knownSkins: owner UUID -> SkinData.hash of the copy this client already has. */
    public record RequestSkinsPayload(long uuidMost, long uuidLeast, java.util.Map<java.util.UUID, Long> knownSkins) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, RequestSkinsPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeLong(v.uuidMost());
                buf.writeLong(v.uuidLeast());
                buf.writeVarInt(v.knownSkins().size());
                v.knownSkins().forEach((uuid, hash) -> {
                    buf.writeLong(uuid.getMostSignificantBits());
                    buf.writeLong(uuid.getLeastSignificantBits());
                    buf.writeLong(hash);
                });
            },
            buf -> {
                long most = buf.readLong(), least = buf.readLong();
                int count = Math.min(buf.readVarInt(), com.example.shopmod.data.SkinData.MAX_KNOWN);
                java.util.Map<java.util.UUID, Long> known = new java.util.HashMap<>();
                for (int i = 0; i < count; i++) known.put(new java.util.UUID(buf.readLong(), buf.readLong()), buf.readLong());
                return new RequestSkinsPayload(most, least, known);
            }
        );
        @Override public CustomPacketPayload.Type<RequestSkinsPayload> type() { return REQUEST_SKINS_ID; }
    }

    /**
     * S2C: Server sends one skin to a client.
     * Fields: uuidMost, uuidLeast, pngData (byte[])
     */
    public record SkinDataPayload(long uuidMost, long uuidLeast, byte[] pngData) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, SkinDataPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeLong(v.uuidMost());
                buf.writeLong(v.uuidLeast());
                buf.writeByteArray(v.pngData());
            },
            buf -> new SkinDataPayload(buf.readLong(), buf.readLong(), buf.readByteArray())
        );
        @Override public CustomPacketPayload.Type<SkinDataPayload> type() { return SKIN_DATA_ID; }
    }

    // ============================================================
    // Recovery Payloads
    // ============================================================

    /** S2C: Empty payload, triggers RecoveryScreen on client. */
    public record OpenRecoveryPayload() implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, OpenRecoveryPayload> CODEC = StreamCodec.unit(new OpenRecoveryPayload());
        @Override public CustomPacketPayload.Type<OpenRecoveryPayload> type() { return OPEN_RECOVERY_ID; }
    }

    /** S2C: Sends all recovery items as a single CompoundTag with a list of items. */
    public record RecoveryDataPayload(CompoundTag itemsData) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, RecoveryDataPayload> CODEC = StreamCodec.of(
            (buf, v) -> writeNbt(buf, v.itemsData()),
            buf -> new RecoveryDataPayload(readNbt(buf))
        );
        @Override public CustomPacketPayload.Type<RecoveryDataPayload> type() { return RECOVERY_DATA_ID; }
    }

    /** C2S: Player claims a recovery item at the given index. */
    public record ClaimRecoveryItemPayload(int index) implements CustomPacketPayload {
        public static final StreamCodec<FriendlyByteBuf, ClaimRecoveryItemPayload> CODEC = StreamCodec.of(
            (buf, v) -> buf.writeVarInt(v.index()),
            buf -> new ClaimRecoveryItemPayload(buf.readVarInt())
        );
        @Override public CustomPacketPayload.Type<ClaimRecoveryItemPayload> type() { return CLAIM_RECOVERY_ITEM_ID; }
    }

    private ModPackets() {}
}