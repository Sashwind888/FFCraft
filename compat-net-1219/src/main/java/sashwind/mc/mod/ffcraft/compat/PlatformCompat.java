package sashwind.mc.mod.ffcraft.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.Level;
import sashwind.mc.mod.ffcraft.common.net.RawPayload;
import sashwind.mc.mod.ffcraft.server.state.VideoPlayerSavedData;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PlatformCompat {
    private PlatformCompat() {}

    public static ResourceKey<Level> parseLevelKey(String namespace, String path) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(namespace, path));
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
                && player.level().getServer().getPlayerList().isOp(new NameAndId(player.getGameProfile()));
    }

    public static VideoPlayerSavedData getSavedData(ServerLevel overworld) {
        return VideoPlayerSavedData.get(overworld.getDataStorage());
    }

    public static void registerServerNetworking(BiConsumer<String, ServerPlayer> onJson, Consumer<ServerPlayer> onJoin) {
        PayloadTypeRegistry.playC2S().register(RawPayload.TYPE, RawPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(RawPayload.TYPE, RawPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RawPayload.TYPE, (payload, context) -> {
            String json = new String(payload.data(), StandardCharsets.UTF_8);
            onJson.accept(json, context.player());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin.accept(handler.player));
    }

    public static void sendToPlayer(ServerPlayer player, String json) {
        ServerPlayNetworking.send(player, new RawPayload(json.getBytes(StandardCharsets.UTF_8)));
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
        RawPayload p = new RawPayload(json.getBytes(StandardCharsets.UTF_8));
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            ServerPlayNetworking.send(sp, p);
        }
    }
}
