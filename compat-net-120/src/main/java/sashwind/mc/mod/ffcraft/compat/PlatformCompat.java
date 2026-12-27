package sashwind.mc.mod.ffcraft.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import sashwind.mc.mod.ffcraft.server.state.VideoPlayerSavedData;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PlatformCompat {
    public static final ResourceLocation CHANNEL = new ResourceLocation("ffcraft", "main");

    private PlatformCompat() {}

    public static ResourceKey<Level> parseLevelKey(String namespace, String path) {
        return ResourceKey.create(Registries.DIMENSION, new ResourceLocation(namespace, path));
    }

    public static String levelKeyId(ResourceKey<Level> key) {
        return key.location().toString();
    }

    public static Codec<ResourceKey<Level>> levelKeyCodec() {
        return ResourceLocation.CODEC.xmap(
                id -> ResourceKey.create(Registries.DIMENSION, id),
                ResourceKey::location
        );
    }

    public static boolean isOp(ServerPlayer player) {
        return player.level().getServer() != null
                && player.level().getServer().getPlayerList().isOp(player.getGameProfile());
    }

    public static VideoPlayerSavedData getSavedData(ServerLevel overworld) {
        return VideoPlayerSavedData.get(overworld.getDataStorage());
    }

    public static void registerServerNetworking(BiConsumer<String, ServerPlayer> onJson, Consumer<ServerPlayer> onJoin) {
        ServerPlayNetworking.registerGlobalReceiver(CHANNEL, (server, player, handler, buf, responseSender) -> {
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            String json = new String(bytes, StandardCharsets.UTF_8);
            server.execute(() -> onJson.accept(json, player));
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin.accept(handler.player));
    }

    public static void sendToPlayer(ServerPlayer player, String json) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeBytes(json.getBytes(StandardCharsets.UTF_8));
        ServerPlayNetworking.send(player, CHANNEL, buf);
    }

    public static ArgumentType<String> wordArgument() {
        return StringArgumentType.word();
    }

    public static ArgumentType<Integer> integerArgument(int min, int max) {
        return IntegerArgumentType.integer(min, max);
    }

    public static String getWordArgument(CommandContext<CommandSourceStack> ctx, String name) {
        return StringArgumentType.getString(ctx, name);
    }

    public static int getIntegerArgument(CommandContext<CommandSourceStack> ctx, String name) {
        return IntegerArgumentType.getInteger(ctx, name);
    }

    public static SuggestionProvider<CommandSourceStack> dynamicSuggestions(Supplier<Iterable<String>> valuesSupplier) {
        return (ctx, b) -> {
            for (String v : valuesSupplier.get()) b.suggest(v);
            return b.buildFuture();
        };
    }

    public static SuggestionProvider<CommandSourceStack> literalSuggestions(String... values) {
        return (ctx, b) -> {
            for (String v : values) b.suggest(v);
            return b.buildFuture();
        };
    }

    public static void sendToAll(MinecraftServer server, String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            FriendlyByteBuf buf = PacketByteBufs.create();
            buf.writeBytes(bytes);
            ServerPlayNetworking.send(sp, CHANNEL, buf);
        }
    }
}
