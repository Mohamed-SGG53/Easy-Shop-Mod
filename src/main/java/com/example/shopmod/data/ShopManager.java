package com.example.shopmod.data;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.*;

public class ShopManager extends SavedData {

    private static final String KEY = "shopmod_shops";

    private static volatile HolderLookup.Provider cachedRegistries = null;

    public static void setCachedRegistries(HolderLookup.Provider reg) { cachedRegistries = reg; }
    public static HolderLookup.Provider getCachedRegistries() { return cachedRegistries; }

    private final Map<String, ShopData> shops  = new LinkedHashMap<>();
    private final Map<String, UUID>     npcIds = new HashMap<>();

    /** Players who have used a Market Stall, and those who now have the inventory button. */
    private final Set<UUID> activated = new HashSet<>();
    private final Set<UUID> pinned    = new HashSet<>();
    /** Villagers that were removed; any that was in an unloaded chunk removes itself later. */
    private final Set<UUID> retired   = new HashSet<>();

    /** Sales made while the seller was offline, told to them when they join. */
    private final List<CompoundTag> missedSales = new ArrayList<>();
    private static final int MAX_MISSED_PER_SELLER = 50;

    public ShopManager() {}

    public void addMissedSale(String seller, CompoundTag sale) {
        sale.putString("seller", seller);
        missedSales.add(sale);
        List<CompoundTag> own = missedSales.stream().filter(s -> seller.equals(s.getString("seller").orElse(""))).toList();
        if (own.size() > MAX_MISSED_PER_SELLER) missedSales.remove(own.get(0));
        setDirty();
    }

    public List<CompoundTag> takeMissedSales(String seller) {
        List<CompoundTag> own = missedSales.stream().filter(s -> seller.equals(s.getString("seller").orElse(""))).toList();
        if (!own.isEmpty()) {
            missedSales.removeAll(own);
            setDirty();
        }
        return own;
    }

    public boolean isRetired(UUID id)   { return retired.contains(id); }
    public boolean isActivated(UUID id) { return activated.contains(id); }
    public void    activate(UUID id)    { if (activated.add(id)) setDirty(); }
    public boolean isPinned(UUID id)    { return pinned.contains(id); }
    public void    pin(UUID id)         { if (pinned.add(id)) setDirty(); }

    private static final Codec<ShopManager> CODEC = new Codec<ShopManager>() {
        @Override
        public <T> DataResult<Pair<ShopManager, T>> decode(DynamicOps<T> ops, T input) {
            try {
                Tag nbtElement = ops.convertTo(NbtOps.INSTANCE, input);
                if (nbtElement instanceof CompoundTag nbt) {
                    HolderLookup.Provider registries = null;
                    try {
                        for (java.lang.reflect.Method m : ops.getClass().getMethods()) {
                            if (m.getParameterCount() == 0
                                && m.getReturnType().isAssignableFrom(HolderLookup.Provider.class)) {
                                Object lookup = m.invoke(ops);
                                if (lookup instanceof HolderLookup.Provider wl) {
                                    registries = wl;
                                    break;
                                }
                            }
                        }
                    } catch (Exception ignored) {}
                    if (registries == null) {
                        registries = cachedRegistries;
                    }
                    return DataResult.success(Pair.of(fromNbtInternal(nbt, registries), input));
                }
                return DataResult.success(Pair.of(new ShopManager(), input));
            } catch (Exception e) {
                return DataResult.success(Pair.of(new ShopManager(), input));
            }
        }

        @Override
        public <T> DataResult<T> encode(ShopManager input, DynamicOps<T> ops, T prefix) {
            try {
                CompoundTag nbt = new CompoundTag();
                input.writeData(nbt);
                T result = NbtOps.INSTANCE.convertTo(ops, nbt);
                return DataResult.success(result);
            } catch (Exception e) {
                return DataResult.success(prefix);
            }
        }
    };

    private static final SavedDataType<ShopManager> TYPE =
        new SavedDataType<>(KEY, ShopManager::new, CODEC, null);

    public static ShopManager get(MinecraftServer server) {
        cachedRegistries = server.registryAccess();
        // In MC 1.21.11, getOrCreate() was replaced by computeIfAbsent()
        return server.overworld()
                     .getDataStorage()
                     .computeIfAbsent(TYPE);
    }

    public ShopData getOrCreate(String owner) { return shops.computeIfAbsent(owner, ShopData::new); }
    public ShopData  get(String owner)        { return shops.get(owner); }
    public boolean   hasShop(String owner)    { return shops.containsKey(owner); }
    public Set<String> getAllOwners()         { return shops.keySet(); }

    public void    setNpcId(String owner, UUID id) { npcIds.put(owner, id); setDirty(); }
    public UUID    getNpcId(String owner)           { return npcIds.get(owner); }
    public boolean hasNpc(String owner)             { return npcIds.containsKey(owner); }
    public void    removeNpc(String owner)          { npcIds.remove(owner); setDirty(); }

    // ==================== UUID-based shop lookup ====================

    public String getOwnerNameByUuid(UUID uuid) {
        if (uuid == null) return null;
        for (Map.Entry<String, ShopData> entry : shops.entrySet()) {
            ShopData data = entry.getValue();
            if (data != null && uuid.equals(data.getOwnerUuid())) {
                return entry.getKey();
            }
        }
        return null;
    }

    public boolean hasShopByUuid(UUID uuid) {
        return getOwnerNameByUuid(uuid) != null;
    }

    public ShopData getByUuid(UUID uuid) {
        String name = getOwnerNameByUuid(uuid);
        return name != null ? shops.get(name) : null;
    }

    /** Check if a player already has shop data (by name OR by UUID). */
    public boolean playerHasShop(String playerName, UUID playerUuid) {
        if (shops.containsKey(playerName)) return true;
        if (playerUuid != null && hasShopByUuid(playerUuid)) return true;
        return false;
    }

    /** Get list of shop owner names whose ownerUUID is null (old shops before UUID migration). */
    public List<String> getShopsWithoutUUID() {
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, ShopData> entry : shops.entrySet()) {
            ShopData data = entry.getValue();
            if (data != null && data.getOwnerUuid() == null) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    /** Repair ownership: link a shop (by ownerName) to the given UUID. */
    public boolean repairOwnership(String ownerName, UUID uuid) {
        ShopData data = shops.get(ownerName);
        if (data == null || uuid == null) return false;
        data.setOwnerUuid(uuid);
        setDirty();
        return true;
    }

    /** Fully delete a player's shop. Returns the deleted ShopData, or null. */
    public ShopData deleteShop(String ownerName) {
        ShopData removed = shops.remove(ownerName);
        npcIds.remove(ownerName);
        if (removed != null) setDirty();
        return removed;
    }

    /** Remove NPC entity from all worlds and remove npcId mapping. */
    public void removeNpcEntity(String ownerName, MinecraftServer server) {
        UUID npcId = npcIds.get(ownerName);
        if (npcId == null) return;
        retired.add(npcId);
        for (ServerLevel level : server.getAllLevels()) {
            var entity = level.getEntity(npcId);
            if (entity instanceof Villager villager) {
                villager.discard();
            }
        }
        npcIds.remove(ownerName);
        setDirty();
    }

    // NOTE: save() override methods were removed in MC 1.21.11.
    // SavedData no longer has save() methods - serialization is handled entirely by the Codec.

    private CompoundTag writeData(CompoundTag nbt) {
        CompoundTag shopMap = new CompoundTag();
        shops.forEach((k, v) -> shopMap.put(k, v.toNbt()));
        nbt.put("shops", shopMap);

        CompoundTag npcMap = new CompoundTag();
        npcIds.forEach((k, v) -> {
            CompoundTag e = new CompoundTag();
            e.putLong("most",  v.getMostSignificantBits());
            e.putLong("least", v.getLeastSignificantBits());
            npcMap.put(k, e);
        });
        nbt.put("npcs", npcMap);
        nbt.putString("activated", join(activated));
        nbt.putString("pinned", join(pinned));
        nbt.putString("retired", join(retired));
        ListTag sales = new ListTag();
        sales.addAll(missedSales);
        nbt.put("sales", sales);
        return nbt;
    }

    private static String join(Set<UUID> ids) {
        return String.join(",", ids.stream().map(UUID::toString).toList());
    }

    private static void readIds(String text, Set<UUID> into) {
        for (String id : text.split(",")) {
            if (!id.isEmpty()) into.add(UUID.fromString(id));
        }
    }

    private static ShopManager fromNbtInternal(CompoundTag nbt, HolderLookup.Provider registries) {
        ShopManager m = new ShopManager();
        if (nbt.contains("shops")) {
            CompoundTag shopMap = nbt.getCompound("shops").orElseGet(CompoundTag::new);
            for (String k : shopMap.keySet()) {
                CompoundTag c = shopMap.getCompound(k).orElseGet(CompoundTag::new);
                m.shops.put(k, ShopData.fromNbt(c, registries));
            }
        }
        if (nbt.contains("npcs")) {
            CompoundTag npcMap = nbt.getCompound("npcs").orElseGet(CompoundTag::new);
            for (String k : npcMap.keySet()) {
                CompoundTag e = npcMap.getCompound(k).orElseGet(CompoundTag::new);
                long most  = e.getLong("most").orElse(0L);
                long least = e.getLong("least").orElse(0L);
                m.npcIds.put(k, new UUID(most, least));
            }
        }
        readIds(nbt.getString("activated").orElse(""), m.activated);
        readIds(nbt.getString("pinned").orElse(""), m.pinned);
        readIds(nbt.getString("retired").orElse(""), m.retired);
        ListTag sales = nbt.getList("sales").orElseGet(ListTag::new);
        for (int i = 0; i < sales.size(); i++) sales.getCompound(i).ifPresent(m.missedSales::add);
        return m;
    }
}
