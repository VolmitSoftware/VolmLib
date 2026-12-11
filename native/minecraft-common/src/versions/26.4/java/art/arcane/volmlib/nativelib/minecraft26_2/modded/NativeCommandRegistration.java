package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionProviderCheck;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The server converts every registered command tree into serializable parse and suggestion trees, so requirements
 * become permission checks and suggestions become server-side custom suggestions.
 */
public final class NativeCommandRegistration {
    public static final Predicate<NativeCommandSource> ALL = source -> true;
    public static final Predicate<NativeCommandSource> GAMEMASTERS = NativeCommandSource::isGameMaster;
    private static final Predicate<NativeCommandSource> UNRESTRICTED = LiteralArgumentBuilder.<NativeCommandSource>literal("unrestricted").getRequirement();
    private final BrigadierSourceMapper<NativeCommandSource, CommandSourceStack> mapper;

    public NativeCommandRegistration(CommandDispatcher<CommandSourceStack> dispatcher) {
        mapper = new BrigadierSourceMapper<>(dispatcher,
                new BrigadierSourceMapper.SourceMapping<>(NativeCommandSource::new, NativeCommandSource::source,
                        NativeCommandRegistration::requirement, NativeCommandRegistration::suggestions));
    }

    public static LiteralArgumentBuilder<NativeCommandSource> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    public static <T> RequiredArgumentBuilder<NativeCommandSource, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    /*
     * Raw Brigadier argument types do not survive the server's tree conversion; these are the serializable kinds it
     * accepts.
     */
    public static ArgumentType<String> word() {
        return StringArgument.word();
    }

    public static ArgumentType<String> string() {
        return StringArgument.string();
    }

    public static ArgumentType<String> greedyString() {
        return StringArgument.greedyString();
    }

    public static ArgumentType<Integer> integer() {
        return IntegerArgument.integer();
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        return IntegerArgument.integer(min, max);
    }

    public static ArgumentType<Long> longArg() {
        return LongArgument.longArg();
    }

    public static String getString(CommandContext<?> context, String name) {
        return StringArgument.getString(context, name);
    }

    public static int getInteger(CommandContext<?> context, String name) {
        return IntegerArgument.getInteger(context, name);
    }

    public static long getLong(CommandContext<?> context, String name) {
        return LongArgument.getLong(context, name);
    }

    public LiteralCommandNode<NativeCommandSource> register(LiteralArgumentBuilder<NativeCommandSource> command) {
        return mapper.register(command);
    }

    public static CompletableFuture<Suggestions> suggest(Iterable<String> values, SuggestionsBuilder builder) {
        return SuggestionContext.suggest(values, builder);
    }

    public static CompletableFuture<Suggestions> suggest(Stream<String> values, SuggestionsBuilder builder) {
        return SuggestionContext.suggest(values, builder);
    }

    public static CompletableFuture<Suggestions> suggest(String[] values, SuggestionsBuilder builder) {
        return SuggestionContext.suggest(values, builder);
    }

    private static Predicate<CommandSourceStack> requirement(Predicate<NativeCommandSource> requirement,
            Function<CommandSourceStack, NativeCommandSource> toPublic) {
        if (requirement == GAMEMASTERS) {
            return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);
        }
        if (requirement == ALL || requirement == UNRESTRICTED) {
            return PermissionProviderCheck.ALWAYS_PASS.cast();
        }
        throw new IllegalArgumentException("Command requirements must be NativeCommandRegistration.ALL or GAMEMASTERS");
    }

    private static SuggestionProvider<CommandSourceStack> suggestions(SuggestionProvider<NativeCommandSource> suggestions,
            Function<CommandContext<CommandSourceStack>, CommandContext<NativeCommandSource>> contexts) {
        ServerOnlyCustomSuggestion suggestion = (MinecraftServer server, CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) ->
                suggestions.getSuggestions(suggestionContext(server, context), builder);
        return suggestion.toBrigadier();
    }

    private static CommandContext<NativeCommandSource> suggestionContext(MinecraftServer server,
            CommandContext<? extends SuggestionContext> context) {
        CommandSourceStack source = context.getSource().entity() instanceof ServerPlayer player
                ? player.createCommandSourceStack() : server.createCommandSourceStack();
        Map<String, ParsedArgument<NativeCommandSource, ?>> arguments = new HashMap<>();
        for (ParsedCommandNode<? extends SuggestionContext> node : context.getNodes()) {
            if (node.getNode() instanceof ArgumentCommandNode<?, ?>) {
                String name = node.getNode().getName();
                arguments.put(name, new ParsedArgument<>(node.getRange().getStart(), node.getRange().getEnd(),
                        context.getArgument(name, Object.class)));
            }
        }
        return new CommandContext<>(new NativeCommandSource(source), context.getInput(), arguments, null,
                new RootCommandNode<>(), List.of(), context.getRange(), null, null, false);
    }
}
