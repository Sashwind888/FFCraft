package sashwind.mc.mod.ffcraft.compat.net;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public final class ClientNetCompat {
    private ClientNetCompat() {}

    public static void registerClientReceiver(Consumer<String> onJson) {
        ClientPlayNetworking.registerGlobalReceiver(PlatformCompat.CHANNEL, (client, handler, buf, responseSender) -> {
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            String json = new String(bytes, StandardCharsets.UTF_8);
            onJson.accept(json);
        });
    }

    public static void sendToServer(String json) {
        if (Minecraft.getInstance().getConnection() == null) return;
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBytes(json.getBytes(StandardCharsets.UTF_8));
        ClientPlayNetworking.send(PlatformCompat.CHANNEL, buf);
    }
}
