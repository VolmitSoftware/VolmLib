package art.arcane.volmlib.nativelib.minecraft26_2.land;

import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.FieldVisitor;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeFalse;

/** Datapack land also runs on Spigot and CraftBukkit, which lack what Paper adds to the game. */
public final class LandServersTest {
    private static final List<String> SERVER = List.of("net/minecraft/", "org/bukkit/", "org/spigotmc/");
    private static final String OWN = "art/arcane/";
    private static final List<String> PAPER = List.of("io/papermc/", "ca/spottedleaf/", "com/destroystokyo/", "co/aikar/");
    private static final int FIELD = 9;
    private static final int METHOD = 10;
    private static final int INTERFACE_METHOD = 11;
    private static final int CLASS = 7;

    @Test
    public void onlyNestedClassesForPaperNameItsPackages() throws IOException {
        List<String> found = new ArrayList<>();
        for (ClassReader type : land()) {
            references(type).stream().filter(reference -> isIn(PAPER, reference.owner)).forEach(reference -> found.add(type.getClassName() + ": " + reference));
        }
        assertEquals(List.of(), found);
    }

    /** Needs the servers that BuildTools puts into the local Maven repository. */
    @Test
    public void spigotAndCraftBukkitHaveWhatLandUses() throws IOException {
        List<String> versions = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String version : System.getProperty("volmlib.land.versions").split(",")) {
            List<Path> jars = jars(version);
            if (jars.isEmpty()) {
                continue;
            }
            versions.add(version);
            try (Server server = new Server(jars)) {
                for (ClassReader type : land()) {
                    for (Reference reference : references(type)) {
                        if (!server.has(reference)) {
                            missing.add(version + " for " + type.getClassName() + ": " + reference);
                        }
                    }
                }
            }
        }
        assumeFalse("No server of " + System.getProperty("volmlib.land.versions") + " here", versions.isEmpty());
        assertEquals(List.of(), missing);
    }

    private static List<ClassReader> land() throws IOException {
        List<ClassReader> land = new ArrayList<>();
        Path root;
        try {
            root = Path.of(NativeLandStructures.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException wrong) {
            throw new IOException(wrong);
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(LandServersTest::isLand).sorted().toList()) {
                land.add(new ClassReader(Files.readAllBytes(file)));
            }
        }
        assertFalse(land.isEmpty());
        return land;
    }

    private static boolean isLand(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(".class") && (name.startsWith("NativeLand") || file.getParent().endsWith("land"))
                && !name.substring(name.lastIndexOf('$') + 1).startsWith("Paper");
    }

    private static List<Path> jars(String version) {
        Path repository = Path.of(System.getProperty("user.home"), ".m2", "repository", "org");
        String snapshot = version + "-R0.1-SNAPSHOT";
        for (List<String> names : List.of(List.of("spigotmc/spigot", "spigotmc/spigot-api"), List.of("bukkit/craftbukkit", "bukkit/bukkit"))) {
            List<Path> jars = names.stream().map(name -> repository.resolve(name).resolve(snapshot).resolve(name.substring(name.indexOf('/') + 1) + "-" + snapshot + ".jar")).toList();
            if (jars.stream().allMatch(Files::isRegularFile)) {
                return jars;
            }
        }
        return List.of();
    }

    private static boolean isIn(List<String> packages, String type) {
        return packages.stream().anyMatch(type::startsWith);
    }

    /** All that a class links to, from its constant pool. */
    private static Set<Reference> references(ClassReader type) {
        Set<Reference> references = new HashSet<>();
        char[] buffer = new char[type.getMaxStringLength()];
        for (int i = 1; i < type.getItemCount(); i++) {
            int at = type.getItem(i);
            int tag = at == 0 ? 0 : type.readByte(at - 1);
            if (tag == CLASS) {
                String name = type.readUTF8(at, buffer);
                references.add(new Reference(name.startsWith("[") ? name.replaceAll("^\\[+L?|;$", "") : name, null));
            } else if (tag == FIELD || tag == METHOD || tag == INTERFACE_METHOD) {
                int member = type.getItem(type.readUnsignedShort(at + 2));
                String owner = type.readClass(at, buffer);
                references.add(new Reference(owner, type.readUTF8(member, buffer) + type.readUTF8(member + 2, buffer)));
            }
        }
        return references;
    }

    /** @param member null for the class alone */
    private record Reference(String owner, String member) {
        @Override
        public String toString() {
            return member == null ? owner : owner + "." + member;
        }
    }

    private record Type(Set<String> members, List<String> parents) {
    }

    private static final class Server implements AutoCloseable {
        private final List<JarFile> jars = new ArrayList<>();
        private final Map<String, Type> types = new HashMap<>();

        private Server(List<Path> files) throws IOException {
            for (Path file : files) {
                jars.add(new JarFile(file.toFile()));
            }
        }

        private boolean has(Reference reference) throws IOException {
            if (!reference.owner.startsWith(OWN) && !isIn(SERVER, reference.owner)) {
                return true;
            }
            return reference.member == null ? reference.owner.startsWith(OWN) || type(reference.owner) != null : declares(reference.owner, reference.member);
        }

        private boolean declares(String owner, String member) throws IOException {
            Type type = type(owner);
            if (type == null) {
                return !isIn(SERVER, owner);
            }
            if (type.members.contains(member)) {
                return true;
            }
            for (String parent : type.parents) {
                if (declares(parent, member)) {
                    return true;
                }
            }
            return false;
        }

        private Type type(String name) throws IOException {
            if (!types.containsKey(name)) {
                types.put(name, read(name));
            }
            return types.get(name);
        }

        private Type read(String name) throws IOException {
            byte[] bytes = bytes(name);
            if (bytes == null) {
                return null;
            }
            Set<String> members = new HashSet<>();
            ClassReader reader = new ClassReader(bytes);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public FieldVisitor visitField(int access, String field, String descriptor, String signature, Object value) {
                    members.add(field + descriptor);
                    return null;
                }

                @Override
                public MethodVisitor visitMethod(int access, String method, String descriptor, String signature, String[] exceptions) {
                    members.add(method + descriptor);
                    return null;
                }
            }, ClassReader.SKIP_CODE);
            List<String> parents = new ArrayList<>(List.of(reader.getInterfaces()));
            if (reader.getSuperName() != null) {
                parents.add(reader.getSuperName());
            }
            return new Type(members, parents);
        }

        private byte[] bytes(String name) throws IOException {
            if (!isIn(SERVER, name)) {
                try (InputStream stream = LandServersTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
                    return stream == null ? null : stream.readAllBytes();
                }
            }
            for (JarFile jar : jars) {
                ZipEntry entry = jar.getEntry(name + ".class");
                if (entry != null) {
                    try (InputStream stream = jar.getInputStream(entry)) {
                        return stream.readAllBytes();
                    }
                }
            }
            return null;
        }

        @Override
        public void close() throws IOException {
            for (JarFile jar : jars) {
                jar.close();
            }
        }
    }
}
