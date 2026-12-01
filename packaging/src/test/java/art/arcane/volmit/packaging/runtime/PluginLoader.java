package art.arcane.volmit.packaging.runtime;

import java.net.URL;
import java.net.URLClassLoader;

/** Stands in for a server's plugin class loader, which subclasses URLClassLoader outside java.base. */
public final class PluginLoader extends URLClassLoader {
    public PluginLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }
}
