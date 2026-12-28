package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorTokens;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** What the editor tells the console and, in chat, the pairing player and holders of the notify permission. */
public final class EditorNotices<S extends EditorScope> implements EditorReports<S> {
    private final EditorHost host;

    EditorNotices(EditorHost host) { this.host = Objects.requireNonNull(host); }

    /** {@code text} with control characters, line separators and bidirectional overrides as {@code ?}, so it stays one log line that reads as written. */
    public static String printable(String text) {
        StringBuilder printable = new StringBuilder(text.length());
        text.codePoints().forEach((int point) -> {
            int type = Character.getType(point);
            boolean hidden = type == Character.CONTROL || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR
                    || point >= 0x202A && point <= 0x202E || point >= 0x2066 && point <= 0x2069;
            printable.appendCodePoint(hidden ? '?' : point);
        });
        return printable.toString();
    }

    /** {@code tok_x (label)}, the way the console names a token. */
    public static String name(String tokenId, String label) { return label == null || label.isBlank() ? tokenId : tokenId + " (" + label + ")"; }

    /** The player's name, or {@code Console}. */
    public String who(Optional<UUID> admin) { return admin.map(host::playerName).orElse("Console"); }

    @Override
    public void paired(EditorTokens.Token<S> token, String address) {
        String line = who(token.admin()) + "'s editor paired as " + name(token.id(), token.label()) + token.client().map((String client) -> " from " + client).orElse("");
        host.log("Editor " + line);
        host.notice(token.admin(), line);
    }

    @Override
    public void revoked(EditorTokens.Token<S> token, String cause, Optional<String> address) { host.notice(token.admin(), "Editor token " + name(token.id(), token.label()) + " was revoked " + cause); }

    /** Tells the player who made a link, in game, that a browser could not use it. */
    @Override
    public void refused(EditorTokens.Open<S> pairing, String why) { host.notice(pairing.grant().admin(), who(pairing.grant().admin()) + "'s editor could not pair: " + why); }
}
