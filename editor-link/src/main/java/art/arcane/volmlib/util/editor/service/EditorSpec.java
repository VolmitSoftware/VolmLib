package art.arcane.volmlib.util.editor.service;

import art.arcane.volmlib.util.editor.EditorProduct;
import java.util.Objects;

/**
 * What sets one product's editor apart from another's. {@code state}, below the data folder, holds {@code identity.json}
 * and {@code tokens.json}.
 */
public record EditorSpec<S extends EditorScope>(EditorProduct product, String state, EditorScopes<S> scopes, EditorPermissions permissions, EditorSettingNames names, EditorFolders folders) {
    public EditorSpec {
        Objects.requireNonNull(product);
        Objects.requireNonNull(state);
        Objects.requireNonNull(scopes);
        Objects.requireNonNull(permissions);
        Objects.requireNonNull(names);
        Objects.requireNonNull(folders);
    }
}
