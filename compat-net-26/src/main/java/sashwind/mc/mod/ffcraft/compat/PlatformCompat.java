package sashwind.mc.mod.ffcraft.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(namespace, path));
    }

    public static String levelKeyId(ResourceKey<Level> key) {
        return key.identifier().toString();
    }

    public static Codec<ResourceKey<Level>> levelKeyCodec() {
        return Identifier.CODEC.xmap(
                id -> ResourceKey.create(Registries.DIMENSION, id),
                ResourceKey::identifier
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
        PayloadTypeRegistry.serverboundPlay().register(RawPayload.TYPE, RawPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RawPayload.TYPE, RawPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(RawPayload.TYPE, (payload, context) -> {
            String json = new String(payload.data(), StandardCharsets.UTF_8);
            onJson.accept(json, context.player());
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin.accept(handler.player));
    }

    public static void sendToPlayer(ServerPlayer player, String json) {
        ServerPlayNetworking.send(player, new RawPayload(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static final java.lang.reflect.Method WORD_ARG_METHOD;
    private static final java.lang.reflect.Method INT_ARG_METHOD;
    private static final java.lang.reflect.Method GET_STRING_METHOD;
    private static final java.lang.reflect.Method GET_INT_METHOD;
    private static final Class<?> SERVER_ONLY_SUGGESTION_IFACE;
    private static final java.lang.reflect.Method SERVER_ONLY_FACTORY_METHOD;
    private static final java.lang.reflect.Method SUGGEST_LITERAL_METHOD;

    static {
        java.lang.reflect.Method w = null, i = null, gs = null, gi = null;
        try {
            Class<?> sa = Class.forName("net.minecraft.commands.arguments.StringArgument");
            Class<?> ia = Class.forName("net.minecraft.commands.arguments.IntegerArgument");
            w = sa.getMethod("word");
            gs = sa.getMethod("getString", CommandContext.class, String.class);
            i = ia.getMethod("integer", int.class, int.class);
            gi = ia.getMethod("getInteger", CommandContext.class, String.class);
        } catch (Throwable ignored) {
            // MC 26.1-26.3 use Brigadier StringArgumentType/IntegerArgumentType directly.
        }
        Class<?> soIface = null;
        java.lang.reflect.Method soFactory = null, suggestLit = null;
        try {
            soIface = Class.forName("net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion");
            soFactory = Class.forName("net.minecraft.commands.suggestions.SuggestionProviders").getMethod("serverOnly", soIface);
            suggestLit = Class.forName("net.minecraft.commands.suggestions.SuggestLiteralString").getMethod("suggestLiteral", String[].class);
        } catch (Throwable ignored) {
            // MC 26.1-26.3 use raw Brigadier SuggestionProvider lambdas directly.
        }
        WORD_ARG_METHOD = w;
        INT_ARG_METHOD = i;
        GET_STRING_METHOD = gs;
        GET_INT_METHOD = gi;
        SERVER_ONLY_SUGGESTION_IFACE = soIface;
        SERVER_ONLY_FACTORY_METHOD = soFactory;
        SUGGEST_LITERAL_METHOD = suggestLit;
    }

    @SuppressWarnings("unchecked")
    public static ArgumentType<String> wordArgument() {
        if (WORD_ARG_METHOD != null) {
            try { return (ArgumentType<String>) WORD_ARG_METHOD.invoke(null); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
        return StringArgumentType.word();
    }

    @SuppressWarnings("unchecked")
    public static ArgumentType<Integer> integerArgument(int min, int max) {
        if (INT_ARG_METHOD != null) {
            try { return (ArgumentType<Integer>) INT_ARG_METHOD.invoke(null, min, max); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
        return IntegerArgumentType.integer(min, max);
    }

    public static String getWordArgument(CommandContext<CommandSourceStack> ctx, String name) {
        if (GET_STRING_METHOD != null) {
            try { return (String) GET_STRING_METHOD.invoke(null, ctx, name); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
        return StringArgumentType.getString(ctx, name);
    }

    public static int getIntegerArgument(CommandContext<CommandSourceStack> ctx, String name) {
        if (GET_INT_METHOD != null) {
            try { return (int) GET_INT_METHOD.invoke(null, ctx, name); }
            catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }
        return IntegerArgumentType.getInteger(ctx, name);
    }

    @SuppressWarnings("unchecked")
    public static SuggestionProvider<CommandSourceStack> dynamicSuggestions(Supplier<Iterable<String>> valuesSupplier) {
        if (SERVER_ONLY_SUGGESTION_IFACE != null && SERVER_ONLY_FACTORY_METHOD != null) {
            try {
                Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                        SERVER_ONLY_SUGGESTION_IFACE.getClassLoader(),
                        new Class<?>[]{SERVER_ONLY_SUGGESTION_IFACE},
                        (p, method, args) -> {
                            String name = method.getName();
                            if ("generate".equals(name) && args != null && args.length == 3) {
                                SuggestionsBuilder builder = (SuggestionsBuilder) args[2];
                                for (String v : valuesSupplier.get()) builder.suggest(v);
                                return builder.buildFuture();
                            }
                            if (method.isDefault()) {
                                return java.lang.reflect.InvocationHandler.invokeDefault(p, method, args);
                            }
                            if ("toString".equals(name) && (args == null || args.length == 0)) {
                                return "FFCraftDynamicSuggestions";
                            }
                            if ("hashCode".equals(name) && (args == null || args.length == 0)) {
                                return System.identityHashCode(p);
                            }
                            if ("equals".equals(name) && args != null && args.length == 1) {
                                return p == args[0];
                            }
                            throw new UnsupportedOperationException("Unexpected proxy method: " + method);
                        }
                );
                return (SuggestionProvider<CommandSourceStack>) SERVER_ONLY_FACTORY_METHOD.invoke(null, proxy);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }
        return (ctx, b) -> {
            for (String v : valuesSupplier.get()) b.suggest(v);
            return b.buildFuture();
        };
    }

    @SuppressWarnings("unchecked")
    public static SuggestionProvider<CommandSourceStack> literalSuggestions(String... values) {
        if (SUGGEST_LITERAL_METHOD != null) {
            try {
                return (SuggestionProvider<CommandSourceStack>) SUGGEST_LITERAL_METHOD.invoke(null, (Object) values);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }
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
