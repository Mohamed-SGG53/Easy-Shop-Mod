package com.example.shopmod;

import com.example.shopmod.client.ClientPacketHandler;
import com.example.shopmod.client.InventoryShopButton;
import com.example.shopmod.client.SkinHelper;
import com.example.shopmod.client.SkinSync;
import com.example.shopmod.data.I18n;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;


public class ShopModClient implements ClientModInitializer {

    private static String lastLang = "";

    @Override
    public void onInitializeClient() {
        ClientPacketHandler.register();
        InventoryShopButton.register();

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            try {
                I18n.detectLanguage(client.options.languageCode);
                lastLang = client.options.languageCode;
            } catch (Exception e) {}
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                String lang = client.options.languageCode;
                if (!lang.equals(lastLang)) {
                    lastLang = lang;
                    I18n.detectLanguage(lang);
                }
            } catch (Exception ignored) {}
        });

        // Own skin is detected and uploaded automatically; only missing or changed skins are downloaded
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            SkinHelper.clearCache();
            SkinSync.onJoin(client);
        }));
        ClientTickEvents.END_CLIENT_TICK.register(SkinSync::tick);
    }
}
