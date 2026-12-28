package art.arcane.volmlib.util.editor.service;

/** One thing a pairing may do. Products implement it with an enum, in the order the scopes are shown. */
public interface EditorScope {
    /** The name on the wire and in {@code scopes=}, such as {@code apply:commands}. */
    String wireName();

    /** The scope in plain words, as the pairing card shows it. */
    String words();
}
