package art.arcane.volmit.packaging.runtime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;

public class PackedRuntimeTest {
    @TempDir
    Path directory;

    @Test
    public void nativeArchiveReplacementKeepsClassIdentityAndClosesOwnedHandles() throws Exception {
        Path outer = createArchive("outer.jar", false);
        Path payload = createArchive("payload.jar", true);
        JarFile original = new JarFile(outer.toFile());
        PackedRuntime.RuntimeArchive replacement;
        try (ArchiveLoader loader = new ArchiveLoader(original)) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(Fixture.class.getName()));
            replacement = PackedRuntime.replaceArchive(loader, ArchiveLoader.class.getDeclaredField("jar"), payload, true);
            Class<?> loaded = loader.loadClass(Fixture.class.getName());
            assertSame(loader, loaded.getClassLoader());
            assertEquals("runtime", loaded.getMethod("value").invoke(null));
            assertEquals(1, loader.definitions);
        }
        assertThrows(IllegalStateException.class, original::size);
        assertThrows(IllegalStateException.class, replacement::size);
    }

    @Test
    public void temporaryArchiveCloseLeavesTheSharedOriginalOpen() throws Exception {
        Path outer = createArchive("outer.jar", false);
        Path payload = createArchive("payload.jar", true);
        try (JarFile original = new JarFile(outer.toFile());
             ArchiveLoader loader = new ArchiveLoader(original)) {
            PackedRuntime.RuntimeArchive replacement = PackedRuntime.replaceArchive(
                    loader, ArchiveLoader.class.getDeclaredField("jar"), payload, false);
            replacement.close();
            assertEquals(0, original.size());
            assertThrows(IllegalStateException.class, replacement::size);
        }
    }

    @Test
    public void appendedRuntimeUsesTheExistingUrlClassLoader() throws Exception {
        Path payload = createArchive("payload.jar", true);
        try (URLClassLoader loader = new PluginLoader(new URL[0], ClassLoader.getPlatformClassLoader())) {
            assertThrows(ClassNotFoundException.class, () -> loader.loadClass(Fixture.class.getName()));
            PackedRuntime.appendArchive(loader, payload);
            Class<?> loaded = loader.loadClass(Fixture.class.getName());
            assertSame(loader, loaded.getClassLoader());
            assertEquals("runtime", loaded.getMethod("value").invoke(null));
            assertEquals(payload.toUri().toURL(), loaded.getProtectionDomain().getCodeSource().getLocation());
        }
    }

    @Test
    public void remappedJarUsesTheNormalPluginCache() {
        Path plugins = directory.resolve("plugins");
        assertEquals(plugins.resolve("Example/cache/runtime"),
                PackedRuntime.cacheDirectory(plugins.resolve(".paper-remapped/example.jar"), "Example"));
        assertEquals(plugins.resolve("Example/cache/runtime"),
                PackedRuntime.cacheDirectory(plugins.resolve("example.jar"), "Example"));
    }

    private Path createArchive(String name, boolean withFixture) throws IOException {
        Path path = directory.resolve(name);
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(path))) {
            if (withFixture) {
                String entry = Fixture.class.getName().replace('.', '/') + ".class";
                output.putNextEntry(new JarEntry(entry));
                try (InputStream bytes = getClass().getClassLoader().getResourceAsStream(entry)) {
                    bytes.transferTo(output);
                }
                output.closeEntry();
            }
        }
        return path;
    }

    public static class Fixture {
        public static String value() {
            return "runtime";
        }
    }

    private static final class ArchiveLoader extends URLClassLoader {
        private final JarFile jar;
        private int definitions;

        private ArchiveLoader(JarFile jar) {
            super(new URL[0], ClassLoader.getPlatformClassLoader());
            this.jar = jar;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            JarEntry entry = jar.getJarEntry(name.replace('.', '/') + ".class");
            if (entry == null) {
                throw new ClassNotFoundException(name);
            }
            try (InputStream input = jar.getInputStream(entry)) {
                byte[] bytes = input.readAllBytes();
                definitions++;
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException failure) {
                throw new ClassNotFoundException(name, failure);
            }
        }

        @Override
        public void close() throws IOException {
            try (jar) {
                super.close();
            }
        }
    }
}
