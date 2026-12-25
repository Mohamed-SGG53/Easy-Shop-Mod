package com.example.shopmod.client;

import com.example.shopmod.item.ShopItems;
import com.example.shopmod.mixin.client.ContainerScreenAccessor;
import com.example.shopmod.network.ModPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** The fixed Market Stall slot shown in the inventory once the player has a shop. */
public final class InventoryShopButton extends AbstractWidget {

    /** Sent by the server. */
    public static boolean pinned = false;

    private static final int SIZE = 18;

    private final AbstractContainerScreen<?> screen;

    private InventoryShopButton(AbstractContainerScreen<?> screen) {
        super(0, 0, SIZE, SIZE, Component.translatable("shopmod.button.tooltip"));
        this.screen = screen;
        setTooltip(Tooltip.create(getMessage()));
        place();
        // A hidden widget is not drawn, so it cannot update itself
        ScreenEvents.beforeExtract(screen).register((s, ctx, mouseX, mouseY, delta) -> place());
    }

    public static void register() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> pinned = false);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
                Screens.getWidgets(screen).add(new InventoryShopButton((AbstractContainerScreen<?>) screen));
            }
        });
    }

    // Follows the inventory panel, which moves when the recipe book is opened
    private void place() {
        var position = (ContainerScreenAccessor) screen;
        boolean shown = pinned;
        if (screen instanceof CreativeModeInventoryScreen creative) {
            // Inside the inventory tab, mirroring the off-hand slot on the other side of the player
            setPosition(position.shopmod$leftPos() + 127, position.shopmod$topPos() + 19);
            shown = pinned && creative.isInventoryOpen();
        } else {
            // Right of the recipe book button
            setPosition(position.shopmod$leftPos() + 150, position.shopmod$topPos() + 61);
        }
        // Hidden widgets take no clicks and show no tooltip
        visible = shown;
        active = shown;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        place();
        int x = getX(), y = getY();
        ctx.fill(x, y, x + SIZE, y + SIZE, isHovered() ? 0xFFFFFFFF : 0xFF373737);
        ctx.fill(x + 1, y + 1, x + SIZE - 1, y + SIZE - 1, 0xFF8B8B8B);
        ctx.item(new ItemStack(ShopItems.MARKET_STALL), x + 1, y + 1);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        ClientPlayNetworking.send(new ModPackets.ShopActionPayload(ModPackets.ShopActionPayload.LIST));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
