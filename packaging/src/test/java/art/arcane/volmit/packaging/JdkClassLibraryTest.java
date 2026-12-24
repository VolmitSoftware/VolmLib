package art.arcane.volmit.packaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class JdkClassLibraryTest {
    private static final int BUILDS = 3;

    @TempDir
    Path cache;

    @Test
    void buildsThatExportAtTheSameTimeShareOneJar() throws Exception {
        CountDownLatch allRead = new CountDownLatch(BUILDS);
        List<Future<File>> exports = new ArrayList<>();
        ExecutorService builds = Executors.newFixedThreadPool(BUILDS);
        for (int build = 0; build < BUILDS; build++) {
            exports.add(builds.submit(() -> exportAndRead(allRead)));
        }
        builds.shutdown();

        File shared = exports.get(0).get();
        for (Future<File> export : exports) {
            assertEquals(shared, export.get());
        }
        try (Stream<Path> files = Files.list(cache)) {
            assertEquals(List.of(shared.toPath()), files.toList());
        }
    }

    /** Keeps the jar open until every build is through, as a running shrinker does. */
    private File exportAndRead(CountDownLatch allRead) throws Exception {
        try {
            File library = JdkClassLibrary.export(cache.toFile());
            try (JarFile jar = new JarFile(library)) {
                assertNotNull(jar.getEntry("java/lang/Object.class"));
                allRead.countDown();
                allRead.await();
            }
            return library;
        } catch (Throwable failure) {
            while (allRead.getCount() > 0) {
                allRead.countDown();
            }
            throw failure;
        }
    }
}
