package art.arcane.volmlib.util.editor.service;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/** The answer for a permission node of a player who is not online. */
public final class OfflinePermission {
    /** What a permission plugin says about one node. Vault cannot tell a no from a node nobody set, so its no is {@link #UNSET}. */
    public enum Answer {
        GRANTED, DENIED, UNSET
    }

    private OfflinePermission() {}

    /**
     * {@code byDefault}: the server's own grant, from the operator list and the node's default. {@code plugin}: a permission
     * plugin's answer where the server can ask it offline; its no wins over everything else. {@code parents}: the nodes in the
     * plugin file that bring {@code node} along, which a permission plugin does not know for somebody offline.
     * {@code unseenPlugin}: a permission plugin or mod runs that the server cannot ask offline, which may grant the node where
     * the server cannot see, so a no stays unknown.
     */
    public static EditorHost.Admin held(String node, List<String> parents, Predicate<String> byDefault, Function<String, Optional<Answer>> plugin, boolean unseenPlugin) {
        Optional<Answer> own = plugin.apply(node);
        if (own.filter(Answer.DENIED::equals).isPresent()) return EditorHost.Admin.NOT_ADMIN;
        if (granted(node, byDefault, own) || parents.stream().anyMatch((String parent) -> granted(parent, byDefault, plugin.apply(parent)))) return EditorHost.Admin.ADMIN;
        return own.isPresent() || !unseenPlugin ? EditorHost.Admin.NOT_ADMIN : EditorHost.Admin.UNKNOWN;
    }

    private static boolean granted(String node, Predicate<String> byDefault, Optional<Answer> answer) {
        return switch (answer.orElse(Answer.UNSET)) {
            case GRANTED -> true;
            case DENIED -> false;
            case UNSET -> byDefault.test(node);
        };
    }
}
