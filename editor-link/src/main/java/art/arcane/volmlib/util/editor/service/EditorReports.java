package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorRefusal;
import art.arcane.volmlib.util.editor.EditorTokens;
import java.util.Optional;

/**
 * What becomes of links and tokens. {@link EditorNotices} tells the console and chat; a product with an audit or notices of
 * its own gives another through {@link EditorModule#reports}.
 */
public interface EditorReports<S extends EditorScope> {
    /** A browser at {@code address} paired. */
    void paired(EditorTokens.Token<S> token, String address);

    /** A pair request failed. The console has its line already. */
    default void unpaired(String tokenId, EditorRefusal.Code code, String address) {}

    /** A browser cannot use a link that is still open, or was until now. */
    void refused(EditorTokens.Open<S> link, String why);

    /** {@code cause} ends a sentence, such as {@code by command}. {@code address} is set when the token's own browser ended it. */
    void revoked(EditorTokens.Token<S> token, String cause, Optional<String> address);

    /** A token lost the commands scope and keeps the others. */
    default void commandsDropped(EditorTokens.Token<S> token, String cause) {}
}
