package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;

import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class NativeCommandRegistration {
    public static final Predicate<NativeCommandSource> ALL = source -> true;
    public static final Predicate<NativeCommandSource> GAMEMASTERS = NativeCommandSource::isGameMaster;
    private final BrigadierSourceMapper<NativeCommandSource, CommandSourceStack> mapper;

    public NativeCommandRegistration(CommandDispatcher<CommandSourceStack> dispatcher) {
        mapper = new BrigadierSourceMapper<>(dispatcher,
                new BrigadierSourceMapper.SourceMapping<>(NativeCommandSource::new, NativeCommandSource::source,
                        BrigadierSourceMapper.RequirementMapping.direct(), BrigadierSourceMapper.SuggestionMapping.direct()));
    }

    public static LiteralArgumentBuilder<NativeCommandSource> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    public static <T> RequiredArgumentBuilder<NativeCommandSource, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    public static ArgumentType<String> word() {
        return StringArgumentType.word();
    }

    public static ArgumentType<String> string() {
        return StringArgumentType.string();
    }

    public static ArgumentType<String> greedyString() {
        return StringArgumentType.greedyString();
    }

    public static ArgumentType<Integer> integer() {
        return IntegerArgumentType.integer();
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        return IntegerArgumentType.integer(min, max);
    }

    public static ArgumentType<Long> longArg() {
        return LongArgumentType.longArg();
    }

    public static String getString(CommandContext<?> context, String name) {
        return StringArgumentType.getString(context, name);
    }

    public static int getInteger(CommandContext<?> context, String name) {
        return IntegerArgumentType.getInteger(context, name);
    }

    public static long getLong(CommandContext<?> context, String name) {
        return LongArgumentType.getLong(context, name);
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
}
