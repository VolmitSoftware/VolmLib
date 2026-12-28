package art.arcane.volmlib.util.editor.service;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** What the editor needs from the server it runs on. Every method may be called from any thread and must not block. */
public interface EditorHost {
    /**
     * Whether a player still holds a permission node. {@code UNKNOWN} keeps what the node grants for at most
     * {@link EditorGate#UNCONFIRMED_ADMIN} after the last confirmation.
     */
    enum Admin { ADMIN, NOT_ADMIN, UNKNOWN }

    /** The server software in lower case, such as {@code paper} or {@code fabric}; {@code other} when unknown. */
    String platform();

    /** The release, which may carry more behind it, such as {@code 26.3.build.278-main}. */
    String minecraftVersion();

    /** The product's own version. */
    String version();

    /** The server's own name for itself, used when the {@code serverName} setting is empty; see {@link EditorServerName#fallback}. */
    String serverName();

    /** A player's name for chat lines, or a short id when the server never saw them. */
    String playerName(UUID player);

    /** One INFO line in the server log. */
    void log(String line);

    /** One WARNING line in the server log. */
    void warn(String line);

    /** Reports whether the player holds the node, online or offline where the server can tell, on any thread. */
    void permission(UUID player, String node, Consumer<Admin> result);

    /** What grants the node, in the words of a refusal: the node itself, or on mods {@code operator level 4}. */
    default String grantedBy(String node) { return node; }

    /** The product's own lane for file work, which runs one task at a time and rejects it when full; empty for one the editor makes. */
    default Optional<Executor> files() { return Optional.empty(); }

    /** One chat line to the player, when given and online, and to every holder of the notify permission. */
    void notice(Optional<UUID> player, String line);
}
