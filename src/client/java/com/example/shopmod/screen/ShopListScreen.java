package com.example.shopmod.screen;

import com.example.shopmod.client.SkinHelper;
import com.example.shopmod.client.SkinSync;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.world.entity.player.PlayerSkin;
import com.example.shopmod.data.I18n;
import com.example.shopmod.network.ModPackets;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Environment(EnvType.CLIENT)
public class ShopListScreen extends Screen {

    private final List<ShopEntry> shops = new ArrayList<>();
    /** The shops matching the search box. */
    private final List<ShopEntry> visible = new ArrayList<>();
    private final List<Button> buttons = new ArrayList<>();
    private EditBox search;
    private String query = "";
    private boolean playerHasShop;
    private final String playerName;
    private final UUID playerUuid;
    private final boolean ownOpen;
    private final boolean hasRecovery;
    private int selectedShop = -1;
    private int scrollOffset = 0;
    private long lastClickTime = 0;

    private static final int ROW_HEIGHT = 24, VISIBLE_SHOPS = 6, FACE_SIZE = 18;
    private static final int W = 300, H = 230;
    private static final int LIST_TOP = 48;

    private static class ShopEntry {
        final String ownerName;
        final UUID uuid;
        final int offerCount;
        final boolean isOwnShop;

        ShopEntry(String ownerName, UUID uuid, int offerCount, boolean isOwnShop) {
            this.ownerName = ownerName;
            this.uuid = uuid;
            this.offerCount = offerCount;
            this.isOwnShop = isOwnShop;
        }
    }

    public ShopListScreen(ModPackets.OpenShopsListPayload payload) {
        super(Component.literal(I18n.get("shoplist.title")));
        this.playerHasShop = payload.playerHasShop();
        this.playerName = payload.playerName();
        this.ownOpen = payload.ownOpen();
        this.hasRecovery = payload.hasRecovery();
        this.playerUuid = new UUID(payload.playerUuidMost(), payload.playerUuidLeast());
        for (ModPackets.ShopEntryInfo info : payload.shops()) {
            boolean isOwn = info.ownerName().equals(playerName);
            UUID uuid = (info.uuidMost() != 0 || info.uuidLeast() != 0) ? new UUID(info.uuidMost(), info.uuidLeast()) : null;
            shops.add(new ShopEntry(info.ownerName(), uuid, info.offerCount(), isOwn));
        }
        visible.addAll(shops);
        selectedShop = getTotalEntries() > 0 ? 0 : -1;
    }

    private static void drawBorder(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color) {
        ctx.fill(x, y, x + w, y + 1, color);
        ctx.fill(x, y + h - 1, x + w, y + h, color);
        ctx.fill(x, y, x + 1, y + h, color);
        ctx.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawPlayerAvatar(GuiGraphicsExtractor ctx, UUID uuid, String name, int x, int y) {
        // Your own face is drawn by the game itself, so it always matches your character
        PlayerSkin live = SkinSync.liveSkinFor(uuid);
        if (live != null) {
            ctx.fill(x, y, x + FACE_SIZE, y + FACE_SIZE, 0xFF000000);
            PlayerFaceExtractor.extractRenderState(ctx, live, x + 1, y + 1, FACE_SIZE - 2);
        } else {
            SkinHelper.drawPlayerFace(ctx, uuid, x, y, FACE_SIZE);
        }
    }

    // ==================== Screen Methods ====================

    @Override
    protected void init() {
        int px = (width - W) / 2, py = (height - H) / 2;
        search = new EditBox(font, px + 8, py + 28, W - 16, 16, Component.translatable("shopmod.list.search"));
        search.setHint(Component.translatable("shopmod.list.search"));
        search.setMaxLength(32);
        search.setValue(query);
        search.setResponder(this::filter);
        addRenderableWidget(search);
        buttons.clear();
        refreshButtons();
    }

    private void filter(String text) {
        query = text;
        visible.clear();
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        for (ShopEntry entry : shops) {
            if (entry.ownerName.toLowerCase(Locale.ROOT).contains(wanted)) visible.add(entry);
        }
        scrollOffset = 0;
        // With a search typed, select the first match rather than "Create Your Shop"
        int first = !playerHasShop && !wanted.isEmpty() ? 1 : 0;
        selectedShop = first < getTotalEntries() ? first : -1;
        refreshButtons();
    }

    // Only the buttons are rebuilt, so the search box keeps its focus and cursor
    private void refreshButtons() {
        buttons.forEach(this::removeWidget);
        buttons.clear();
        int px = (width - W) / 2, py = (height - H) / 2;
        if (selectedShop >= 0 && selectedShop < getTotalEntries())
            addButton(Button.builder(!isCreateEntry(selectedShop) ? Component.literal(I18n.get("shoplist.open"))
                        : Component.translatable(hasRecovery ? "shopmod.list.recover_short" : "shopmod.list.create_short"),
                    btn -> openSelected())
                .bounds(px + 8, py + H - 25, 60, 20).build());
        if (playerHasShop) {
            // Closed shops are hidden from everyone else and nothing can be bought from them
            int action = ownOpen ? ModPackets.ShopActionPayload.CLOSE : ModPackets.ShopActionPayload.OPEN;
            addButton(Button.builder(
                    Component.translatable(ownOpen ? "shopmod.list.close_shop" : "shopmod.list.open_shop"),
                    btn -> ClientPlayNetworking.send(new ModPackets.ShopActionPayload(action)))
                .bounds(px + 72, py + H - 25, 100, 20).build());
            addDeleteButton(px + 176, py + H - 25);
        }
        addButton(Button.builder(Component.literal(I18n.get("shoplist.close")), btn -> onClose())
            .bounds(px + W - 60, py + H - 25, 52, 20).build());
    }

    // Deleting cannot be undone, so it takes a second click; it is disabled while offers remain
    private void addDeleteButton(int x, int y) {
        // Only usable while your own shop is the selected row
        ShopEntry selected = selectedShop < 0 ? null : getShopEntry(selectedShop);
        boolean ownSelected = selected != null && selected.isOwnShop;
        boolean hasOffers = ownSelected && selected.offerCount > 0;
        boolean[] confirming = {false};
        Button button = Button.builder(Component.translatable("shopmod.list.delete"), btn -> {
            if (confirming[0]) {
                ClientPlayNetworking.send(new ModPackets.ShopActionPayload(ModPackets.ShopActionPayload.DELETE));
            } else {
                confirming[0] = true;
                btn.setMessage(Component.translatable("shopmod.list.confirm_delete"));
            }
        }).bounds(x, y, 60, 20).build();
        button.active = ownSelected && !hasOffers;
        if (hasOffers) {
            button.setTooltip(Tooltip.create(Component.translatable("message.shopmod.delete_has_offers")));
        }
        addButton(button);
    }

    private void addButton(Button button) {
        buttons.add(addRenderableWidget(button));
    }

    private int getTotalEntries() { return playerHasShop ? visible.size() : visible.size() + 1; }
    private boolean isCreateEntry(int index) { return !playerHasShop && index == 0; }
    private ShopEntry getShopEntry(int displayIndex) {
        int idx = playerHasShop ? displayIndex : displayIndex - 1;
        return (idx < 0 || idx >= visible.size()) ? null : visible.get(idx);
    }

    private void openSelected() {
        if (selectedShop < 0 || selectedShop >= getTotalEntries()) return;
        if (isCreateEntry(selectedShop)) ClientPlayNetworking.send(hasRecovery
            ? new ModPackets.ShopActionPayload(ModPackets.ShopActionPayload.RECOVER)
            : new ModPackets.CreateShopFromListPayload());
        else { ShopEntry e = getShopEntry(selectedShop); if (e != null) ClientPlayNetworking.send(new ModPackets.OpenShopFromListPayload(e.ownerName, 0)); }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx) {
        int mx = ctx.mouseX(), my = ctx.mouseY();
        ctx.fill(0, 0, width, height, 0x88000000);
        int px = (width - W) / 2, py = (height - H) / 2;
        ctx.fill(px, py, px + W, py + H, 0xCC000000);
        drawBorder(ctx, px, py, W, H, 0xFF8B4513);
        ctx.fill(px, py, px + W, py + 24, 0xFF553311);
        ctx.centeredText(font, Component.literal(I18n.get("shoplist.title")), px + W / 2, py + 7, 0xFFFFFFFF);

        int listX = px + 8, listY = py + LIST_TOP, listW = W - 16, listH = VISIBLE_SHOPS * ROW_HEIGHT;
        ctx.fill(listX, listY, listX + listW, listY + listH, 0x88000000);
        drawBorder(ctx, listX, listY, listW, listH, 0xFF666666);

        int totalEntries = getTotalEntries();
        if (totalEntries == 0 && !playerHasShop) {
            ctx.centeredText(font, Component.literal(I18n.get("shoplist.empty")), px + W / 2, listY + listH / 2 - 4, 0xFFFFFFFF);
        } else {
            int endIdx = Math.min(scrollOffset + VISIBLE_SHOPS, totalEntries);
            for (int i = scrollOffset; i < endIdx; i++) {
                int rowY = listY + (i - scrollOffset) * ROW_HEIGHT, rowX = listX + 2, rowW = listW - 4;
                boolean isSelected = (i == selectedShop);
                boolean hovered = mx >= listX && mx < listX + listW && my >= rowY && my < rowY + ROW_HEIGHT;
                if (isSelected) ctx.fill(rowX, rowY, rowX + rowW, rowY + ROW_HEIGHT, 0x80FFD700);
                else if (hovered) ctx.fill(rowX, rowY, rowX + rowW, rowY + ROW_HEIGHT, 0x40FFFFFF);

                int avatarY = rowY + (ROW_HEIGHT - FACE_SIZE) / 2;
                int textX = rowX + FACE_SIZE + 5;
                int textY = rowY + 7;

                if (isCreateEntry(i)) {
                    drawPlayerAvatar(ctx, playerUuid, playerName, rowX + 2, avatarY);
                    ctx.text(font, hasRecovery
                        ? Component.translatable("shopmod.list.recover")
                        : Component.literal(I18n.get("shoplist.create")), textX, textY, 0xFF55FF55);
                    ctx.text(font, Component.literal("+"), rowX + rowW - 16, textY, 0xFF55FF55);
                } else {
                    ShopEntry entry = getShopEntry(i);
                    if (entry != null) {
                        drawPlayerAvatar(ctx, entry.uuid, entry.ownerName, rowX + 2, avatarY);
                        Component title = Component.literal(I18n.get("shoplist.shop_of", entry.ownerName));
                        if (entry.isOwnShop && !ownOpen) {
                            title = title.copy().append(" ").append(Component.translatable("shopmod.list.closed_tag"));
                        }
                        ctx.text(font, title, textX, textY, entry.isOwnShop ? 0xFF55FFFF : 0xFFFFFFFF);
                        String offerComp = entry.offerCount == 1
                            ? I18n.get("shoplist.offer_single", entry.offerCount)
                            : I18n.get("shoplist.offer_plural", entry.offerCount);
                        int offerWidth = font.width(offerComp);
                        ctx.text(font, Component.literal(offerComp), rowX + rowW - offerWidth - 6, rowY + 4, 0xFFAAAAAA);
                    }
                }
            }
            if (totalEntries > VISIBLE_SHOPS) {
                int maxScroll = totalEntries - VISIBLE_SHOPS;
                int thumbH = Math.max(20, listH * VISIBLE_SHOPS / totalEntries);
                int thumbY = listY + (listH - thumbH) * scrollOffset / maxScroll;
                ctx.fill(listX + listW - 5, listY, listX + listW - 2, listY + listH, 0xFF555555);
                ctx.fill(listX + listW - 5, thumbY, listX + listW - 2, thumbY + thumbH, 0xFFAAAAAA);
            }
        }
        ctx.centeredText(font, Component.literal(I18n.get("shoplist.count", visible.size())), px + W / 2, py + H - 36, 0xFFAAAAAA);
        super.extractRenderState(ctx);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int px = (width - W) / 2, py = (height - H) / 2;
        int listX = px + 8, listY = py + LIST_TOP;
        double mx = event.x(), my = event.y();
        int button = event.button();
        if (mx >= listX && mx < listX + W - 16 && my >= listY && my < listY + VISIBLE_SHOPS * ROW_HEIGHT) {
            int clickedIdx = scrollOffset + (int) ((my - listY) / ROW_HEIGHT);
            if (clickedIdx >= 0 && clickedIdx < getTotalEntries()) {
                long now = System.currentTimeMillis();
                if (clickedIdx == selectedShop && (now - lastClickTime) < 400 && button == InputConstants.MOUSE_BUTTON_LEFT) { openSelected(); lastClickTime = 0; }
                else { selectedShop = clickedIdx; lastClickTime = now; }
                setFocused(null); refreshButtons(); return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int maxScroll = Math.max(0, getTotalEntries() - VISIBLE_SHOPS);
        scrollOffset = Math.max(0, Math.min(scrollOffset - (int) verticalAmount, maxScroll));
        if (selectedShop < scrollOffset) selectedShop = scrollOffset;
        if (selectedShop >= scrollOffset + VISIBLE_SHOPS) selectedShop = scrollOffset + VISIBLE_SHOPS - 1;
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
}
