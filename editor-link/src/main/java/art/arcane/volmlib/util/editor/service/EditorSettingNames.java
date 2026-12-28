package art.arcane.volmlib.util.editor.service;

import java.util.Objects;

/** How a product's messages name its editor settings: {@code [editor] port} in a TOML table, {@code editor.port} in a JSON group. */
public final class EditorSettingNames {
    private final String file, group;
    private final boolean table, limits;

    private EditorSettingNames(String file, String group, boolean table, boolean limits) {
        this.file = Objects.requireNonNull(file);
        this.group = Objects.requireNonNull(group);
        this.table = table;
        this.limits = limits;
    }

    /** A TOML table such as {@code editor} in {@code gloss.toml}, which also holds the request limits. */
    public static EditorSettingNames toml(String file, String table) { return new EditorSettingNames(file, "[" + table + "]", true, true); }

    /** A JSON group such as {@code editor} in {@code iris.json}, whose request limits are fixed. */
    public static EditorSettingNames json(String file, String group) { return new EditorSettingNames(file, group, false, false); }

    public String file() { return file; }

    /** Where the settings stand: {@code [editor]} or {@code editor in iris.json}. */
    String group() { return table ? group : group + " in " + file; }

    /** The setting with its group: {@code [editor] port} or {@code editor.port}. */
    String key(String name) { return table ? group + " " + name : group + "." + name; }

    /** Another setting right after one named by {@link #key}. */
    String also(String name) { return table ? name : key(name); }

    String set(String name, String value) { return "set " + key(name) + (table ? " = " : " to ") + value + " in " + file; }

    /** The same after a setting named by {@link #key}, without the file. */
    String orSet(String name, String value) { return table ? name + " = " + value : key(name) + " to " + value; }

    String limits(EditorServiceSettings settings) {
        return limits ? " (" + key("requestsPerSecond") + " = " + settings.requestsPerSecond() + ", concurrentRequestsPerToken = " + settings.concurrentRequestsPerToken() + ")"
                : " (" + settings.requestsPerSecond() + " a second, " + settings.concurrentRequestsPerToken() + " at once)";
    }
}
