package sashwind.mc.mod.ffcraft.compat;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import sashwind.mc.mod.ffcraft.common.net.RawPayload;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public final class ClientNetCompat {
    private ClientNetCompat() {}

    public static void registerClientReceiver(Consumer<String> onJson) {
        ClientPlayNetworking.registerGlobalReceiver(RawPayload.TYPE, (payload, context) -> {
            String json = new String(payload.data(), StandardCharsets.UTF_8);
            onJson.accept(json);
        });
    }

    public static void sendToServer(String json) {
        if (Minecraft.getInstance().getConnection() == null) return;
        ClientPlayNetworking.send(new RawPayload(json.getBytes(StandardCharsets.UTF_8)));
    }
}
