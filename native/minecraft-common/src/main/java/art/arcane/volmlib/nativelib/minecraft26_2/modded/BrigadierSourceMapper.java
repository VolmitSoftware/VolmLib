package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.RedirectModifier;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedArgument;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

public final class BrigadierSourceMapper<S, T> {
    private final CommandDispatcher<T> dispatcher;
    private final SourceMapping<S, T> sources;
    private final Map<CommandNode<S>, CommandNode<T>> mappedNodes = new IdentityHashMap<>();
    private final RootCommandNode<S> publicRoot = new RootCommandNode<>();
    private final Map<String, CommandNode<S>> redirectTargets = new HashMap<>();
    private final Map<Command<T>, Command<S>> originalCommands = new IdentityHashMap<>();
    private final Map<RedirectModifier<T>, RedirectModifier<S>> originalRedirects = new IdentityHashMap<>();

    public BrigadierSourceMapper(CommandDispatcher<T> dispatcher, SourceMapping<S, T> sources) {
        this.dispatcher = dispatcher;
        this.sources = sources;
    }

    public LiteralCommandNode<S> register(LiteralArgumentBuilder<S> builder) {
        LiteralCommandNode<S> original = builder.build();
        publicRoot.addChild(original);
        dispatcher.getRoot().addChild(mapNode(original));
        return original;
    }

    private CommandNode<T> mapNode(CommandNode<S> original) {
        CommandNode<T> existing = mappedNodes.get(original);
        if (existing != null) {
            return existing;
        }
        Command<T> command = original.getCommand() == null ? null
                : context -> original.getCommand().run(mapContext(context));
        if (command != null) {
            originalCommands.put(command, original.getCommand());
        }
        Predicate<T> requirement = sources.requirements().map(original.getRequirement(), sources.toPublic());
        CommandNode<T> redirect = original.getRedirect() == null ? null : mapRedirectTarget(original.getRedirect());
        RedirectModifier<T> modifier = mapRedirect(original.getRedirectModifier());
        CommandNode<T> mapped;
        if (original instanceof LiteralCommandNode<S> literal) {
            mapped = new LiteralCommandNode<>(literal.getLiteral(), command, requirement, redirect,
                    modifier, original.isFork());
        } else if (original instanceof ArgumentCommandNode<S, ?> argument) {
            mapped = mapArgument(argument, command, requirement, redirect, modifier);
        } else if (original instanceof RootCommandNode<S>) {
            mapped = new RootCommandNode<>();
        } else {
            throw new IllegalArgumentException("Unsupported command node " + original.getClass().getName());
        }
        mappedNodes.put(original, mapped);
        for (CommandNode<S> child : original.getChildren()) {
            mapped.addChild(mapNode(child));
        }
        return mapped;
    }

    private CommandNode<T> mapRedirectTarget(CommandNode<S> target) {
        CommandNode<S> existing = redirectTargets.putIfAbsent(target.getName(), target);
        if (existing != null && existing != target) {
            throw new IllegalArgumentException("Two redirect targets share the name " + target.getName());
        }
        return mapNode(target);
    }

    private <A> ArgumentCommandNode<T, A> mapArgument(ArgumentCommandNode<S, A> argument,
            Command<T> command, Predicate<T> requirement, CommandNode<T> redirect, RedirectModifier<T> modifier) {
        SuggestionProvider<S> suggestions = argument.getCustomSuggestions();
        return new ArgumentCommandNode<>(argument.getName(), argument.getType(), command, requirement,
                redirect, modifier, argument.isFork(), suggestions == null ? null
                : sources.suggestions().map(suggestions, this::mapContext));
    }

    private RedirectModifier<T> mapRedirect(RedirectModifier<S> original) {
        if (original == null) {
            return null;
        }
        RedirectModifier<T> mapped = context -> {
            List<T> redirected = new ArrayList<>();
            for (S source : original.apply(mapContext(context))) {
                redirected.add(sources.toNative().apply(source));
            }
            return redirected;
        };
        originalRedirects.put(mapped, original);
        return mapped;
    }

    /*
     * Nodes are resolved by name from the context's root rather than by identity: servers that rebuild the registered
     * tree into their own parse tree hand commands contexts whose nodes are copies of the ones registered here.
     */
    private CommandContext<S> mapContext(CommandContext<T> context) {
        CommandNode<S> root = originalRoot(context.getRootNode());
        CommandNode<S> current = root;
        Map<String, ParsedArgument<S, ?>> arguments = new HashMap<>();
        List<ParsedCommandNode<S>> nodes = new ArrayList<>(context.getNodes().size());
        for (ParsedCommandNode<T> parsed : context.getNodes()) {
            CommandNode<S> original = current.getChild(parsed.getNode().getName());
            if (original == null) {
                throw new IllegalStateException("Command node is outside the registered source mapping");
            }
            nodes.add(new ParsedCommandNode<>(original, parsed.getRange()));
            if (original instanceof ArgumentCommandNode<S, ?>) {
                arguments.put(original.getName(), new ParsedArgument<>(parsed.getRange().getStart(),
                        parsed.getRange().getEnd(), context.getArgument(original.getName(), Object.class)));
            }
            current = original;
        }
        return new CommandContext<>(sources.toPublic().apply(context.getSource()), context.getInput(), arguments,
                originalCommands.get(context.getCommand()), root, nodes,
                context.getRange(), context.getChild() == null ? null : mapContext(context.getChild()),
                originalRedirects.get(context.getRedirectModifier()), context.isForked());
    }

    private CommandNode<S> originalRoot(CommandNode<T> root) {
        if (root instanceof RootCommandNode<T>) {
            return publicRoot;
        }
        CommandNode<S> target = redirectTargets.get(root.getName());
        if (target == null) {
            throw new IllegalStateException("Command node is outside the registered source mapping");
        }
        return target;
    }

    public record SourceMapping<S, T>(Function<T, S> toPublic, Function<S, T> toNative,
            RequirementMapping<S, T> requirements, SuggestionMapping<S, T> suggestions) {
    }

    /** Turns a node requirement on the public source into one the target dispatcher accepts. */
    @FunctionalInterface
    public interface RequirementMapping<S, T> {
        Predicate<T> map(Predicate<S> requirement, Function<T, S> toPublic);

        static <S, T> RequirementMapping<S, T> direct() {
            return (Predicate<S> requirement, Function<T, S> toPublic) -> (T source) -> requirement.test(toPublic.apply(source));
        }
    }

    /** Turns a suggestion provider on the public source into one the target dispatcher accepts. */
    @FunctionalInterface
    public interface SuggestionMapping<S, T> {
        SuggestionProvider<T> map(SuggestionProvider<S> suggestions, Function<CommandContext<T>, CommandContext<S>> contexts);

        static <S, T> SuggestionMapping<S, T> direct() {
            return (SuggestionProvider<S> suggestions, Function<CommandContext<T>, CommandContext<S>> contexts) ->
                    (CommandContext<T> context, SuggestionsBuilder builder) -> suggestions.getSuggestions(contexts.apply(context), builder);
        }
    }
}
