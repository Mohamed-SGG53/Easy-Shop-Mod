package com.example.shopmod.client;

import com.example.shopmod.data.SkinData;
import com.example.shopmod.network.ModPackets;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerSkin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLConnection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Finds the skin this player is actually wearing and uploads it to the server.
 * Order: PNG placed by hand in "My Skin" (optional override), the skin the game
 * shows for the player, the skin of the signed-in account, the default skin.
 * All fields are used on the client thread only.
 */
@Environment(EnvType.CLIENT)
public final class SkinSync {

    private static final int FIRST_CHECK_TICKS = 60, CHECK_TICKS = 100, MAX_DOWNLOAD = 1_000_000;

    private static int ticks;
    private static int session;
    private static byte[] manualSkin;
    private static String sentSource;
    /** True while the face comes from a file that differs from the skin the game draws. */
    private static boolean usingOverride;
    private static CompletableFuture<Optional<PlayerSkin>> accountSkin;

    private SkinSync() {}

    public static void onJoin(Minecraft mc) {
        session++;
        ticks = CHECK_TICKS - FIRST_CHECK_TICKS;
        sentSource = null;
        accountSkin = null;
        manualSkin = null;
        if (mc.player == null) return;

        manualSkin = SkinHelper.readMySkinPng(mc.player.getUUID());
        usingOverride = manualSkin != null;
        if (ClientPlayNetworking.canSend(ModPackets.REQUEST_SKINS_ID)) {
            UUID uuid = mc.player.getUUID();
            ClientPlayNetworking.send(new ModPackets.RequestSkinsPayload(
                uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), SkinHelper.cachedSkinHashes()));
        }
    }

    /** The live skin to draw for the local player, or null when the saved file should be used. */
    public static PlayerSkin liveSkinFor(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        if (usingOverride || mc.player == null || !mc.player.getUUID().equals(uuid)) return null;
        return mc.player.getSkin();
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || ++ticks < CHECK_TICKS) return;
        ticks = 0;
        if (!ClientPlayNetworking.canSend(ModPackets.UPLOAD_SKIN_ID)) return;

        if (manualSkin != null) {
            if (!"manual".equals(sentSource)) {
                sentSource = "manual";
                upload(mc, manualSkin);
            }
            return;
        }

        ClientAsset.Texture shown = mc.player.getSkin().body();
        if (shown instanceof ClientAsset.DownloadedTexture downloaded) {
            usingOverride = false;
            download(mc, downloaded.url());
            return;
        }

        // The server may not know the skin (offline mode) although the account has one.
        if (accountSkin == null) accountSkin = mc.getSkinManager().get(mc.getGameProfile());
        if (!accountSkin.isDone()) return;
        Optional<PlayerSkin> own = accountSkin.isCompletedExceptionally() ? Optional.empty() : accountSkin.join();
        if (own.isPresent() && own.get().body() instanceof ClientAsset.DownloadedTexture downloaded) {
            usingOverride = true;
            download(mc, downloaded.url());
            return;
        }

        // No custom skin: use the texture the game draws (default or resource pack skin).
        usingOverride = false;
        String source = shown.texturePath().toString();
        if (source.equals(sentSource)) return;
        sentSource = source;
        try (InputStream in = mc.getResourceManager().open(shown.texturePath())) {
            upload(mc, in.readAllBytes());
        } catch (IOException e) {
            System.out.println("[ShopMod] Could not read skin texture " + source + ": " + e.getMessage());
        }
    }

    private static void download(Minecraft mc, String url) {
        if (url.equals(sentSource)) return;
        sentSource = url;
        int startedIn = session;
        Thread thread = new Thread(() -> {
            try {
                URI uri = URI.create(url);
                if (!"http".equals(uri.getScheme()) && !"https".equals(uri.getScheme())) return;
                URLConnection connection = uri.toURL().openConnection(mc.getProxy());
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(10_000);
                byte[] data;
                try (InputStream in = connection.getInputStream()) {
                    data = in.readNBytes(MAX_DOWNLOAD);
                }
                mc.execute(() -> {
                    if (startedIn == session) upload(mc, data);
                });
            } catch (Exception e) {
                System.out.println("[ShopMod] Could not download own skin: " + e.getMessage());
            }
        }, "ShopMod-SkinDownload");
        thread.setDaemon(true);
        thread.start();
    }

    private static void upload(Minecraft mc, byte[] original) {
        if (mc.player == null || !ClientPlayNetworking.canSend(ModPackets.UPLOAD_SKIN_ID)) return;
        byte[] data = normalize(original);
        if (!SkinData.isValid(data)) {
            System.out.println("[ShopMod] Own skin is not a usable PNG, not uploaded");
            return;
        }
        UUID uuid = mc.player.getUUID();
        SkinHelper.saveOtherSkin(uuid, data);
        ClientPlayNetworking.send(new ModPackets.UploadSkinPayload(
            uuid.getMostSignificantBits(), uuid.getLeastSignificantBits(), data));
    }

    /** Turns legacy 64x32 and HD skins into the 64x64 layout the face renderer expects. */
    static byte[] normalize(byte[] png) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) return png;
            int w = image.getWidth(), h = image.getHeight();
            boolean legacy = w >= 64 && w == h * 2;
            boolean hd = w > 64 && (w == h || legacy);
            if (!legacy && !hd) return png;

            BufferedImage out = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            int scale = w / 64;
            for (int y = 0; y < Math.min(64, h / scale); y++) {
                for (int x = 0; x < 64; x++) out.setRGB(x, y, image.getRGB(x * scale, y * scale));
            }
            if (legacy) clearOpaqueHat(out);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            return png;
        }
    }

    /** Old skins often fill the unused hat layer with a solid colour, which would hide the face. */
    private static void clearOpaqueHat(BufferedImage skin) {
        for (int y = 0; y < 32; y++) {
            for (int x = 32; x < 64; x++) {
                if ((skin.getRGB(x, y) >>> 24) < 128) return;
            }
        }
        for (int y = 0; y < 32; y++) {
            for (int x = 32; x < 64; x++) skin.setRGB(x, y, 0);
        }
    }
}
