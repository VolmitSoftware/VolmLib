package art.arcane.volmit.packaging;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisabledOnOs(OS.WINDOWS)
class BumpScriptTest {
    private static final String SETTINGS = "apply from: 'gradle/volmlib.settings.gradle'\n";

    @TempDir
    Path workspace;

    @BeforeEach
    void copyScript() throws IOException {
        checkout("VolmLib");
    }

    @Test
    void refusesAnythingButFourNumbers() throws Exception {
        write("Gloss/gradle.properties", "volmLibVersion=1.0.0.9\n");
        for (String version : List.of("", "2", "1.0.1", "v1.0.1.0", "1.0.1.0-SNAPSHOT", "1.0.1.0.0", "1.0..1", "1.0.0.x", "1.0.0.010", "01.0.1.0", "1.00.1.0", "1.0.1.0\n")) {
            Result result = bump(version);
            assertEquals(1, result.exitCode(), version);
            assertTrue(result.output().contains("four numbers"), result.output());
        }
        assertEquals(1, bump().exitCode());
        assertEquals(1, bump("1.0.1.0", "1.0.2.0").exitCode());
        assertEquals("volmLibVersion=1.0.0.9\n", read("Gloss/gradle.properties"));
        assertTrue(read("VolmLib/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));
    }

    @Test
    void refusesTheSameAndALowerVersion() throws Exception {
        for (String version : List.of("1.0.0.9", "1.0.0.8", "0.9.9.9", "0.10.0.0")) {
            Result result = bump(version);
            assertEquals(1, result.exitCode(), version);
            assertTrue(result.output().contains(version + " is not higher than 1.0.0.9"), result.output());
        }
        assertTrue(read("VolmLib/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));
    }

    @Test
    void comparesTheFieldsAsNumbers() throws Exception {
        assertEquals(0, bump("1.0.0.10").exitCode());
        assertEquals(1, bump("1.0.0.9").exitCode());
        assertEquals(0, bump("1.0.1.0").exitCode());
        assertEquals(1, bump("1.0.0.99").exitCode());
        assertEquals(0, bump("2.0.0.0").exitCode());
        assertEquals("org.gradle.parallel=true\nvolmLibVersion=2.0.0.0\norg.gradle.caching=true\n", read("VolmLib/gradle.properties"));
    }

    @Test
    void rewritesEveryRepositoryThatNamesTheVersion() throws Exception {
        write("Gloss/gradle.properties", "glossVersion=3.0\nvolmLibVersion=1.0.0.9\n");
        write("Gloss/settings.gradle", SETTINGS);
        write("React/React/gradle.properties", "volmLibVersion=1.0.0.7\norg.gradle.caching=true\n");
        write("React/React/settings.gradle", SETTINGS);

        Result result = bump("1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertTrue(read("VolmLib/gradle.properties").contains("volmLibVersion=1.0.1.0\n"));
        assertEquals("glossVersion=3.0\nvolmLibVersion=1.0.1.0\n", read("Gloss/gradle.properties"));
        assertEquals("volmLibVersion=1.0.1.0\norg.gradle.caching=true\n", read("React/React/gradle.properties"));
        for (String changed : List.of("VolmLib/gradle.properties", "Gloss/gradle.properties", "React/React/gradle.properties")) {
            assertEquals(1, result.output().lines().filter((String line) -> line.endsWith(changed)).count(), result.output());
        }
        assertFalse(result.output().contains("warning"), result.output());
        assertTrue(result.output().endsWith("git tag 1.0.1.0\ngit push origin 1.0.1.0\n"), result.output());
    }

    @Test
    void warnsAboutARepositoryWithoutTheLineAndLeavesItAlone() throws Exception {
        write("Rift/gradle.properties", "org.gradle.caching=true\n");
        write("Rift/settings.gradle", "includeBuild('../VolmLib')\n");
        write("Animus/settings.gradle", SETTINGS);
        write("Reflux/gradle.properties", "refluxVersion=1.0\n");
        write("Reflux/settings.gradle", "rootProject.name = 'Reflux'\n");

        Result result = bump("1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("org.gradle.caching=true\n", read("Rift/gradle.properties"));
        assertFalse(Files.exists(workspace.resolve("Animus/gradle.properties")));
        assertEquals(List.of("Animus", "Rift"), result.output().lines()
                .filter((String line) -> line.startsWith("warning: "))
                .map((String line) -> line.substring("warning: ".length(), line.indexOf(" uses VolmLib")))
                .toList());
    }

    @Test
    void leavesWorktreesBuildOutputAndNestedRepositoriesAlone() throws Exception {
        List<String> untouched = List.of(
                ".worktrees/Gloss/gradle.properties",
                "build/Gloss/gradle.properties",
                "Gloss/.worktrees/gradle.properties",
                "Gloss/.gradle/gradle.properties",
                "Gloss/build/gradle.properties",
                "Gloss/node_modules/gradle.properties",
                "iris-studio/iris/gradle.properties",
                "Gloss/mods/fabric/gradle.properties");
        for (String file : untouched) {
            write(file, "volmLibVersion=1.0.0.9\n");
        }
        write("Gloss/gradle.properties", "volmLibVersion=1.0.0.9\n");
        write("iris-studio/iris/.git", "gitdir: ../.git/modules/iris\n");
        write("iris-studio/iris/settings.gradle", SETTINGS);

        Result result = bump("1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("volmLibVersion=1.0.1.0\n", read("Gloss/gradle.properties"));
        for (String file : untouched) {
            assertEquals("volmLibVersion=1.0.0.9\n", read(file), file);
        }
        assertFalse(result.output().contains("warning"), result.output());
    }

    @Test
    void inAWorktreesFolderWritesOnlyItsOwnVersion() throws Exception {
        checkout("VolmLib/.worktrees/a");
        checkout("VolmLib/.worktrees/b");
        write("VolmLib/.worktrees/Gloss/gradle.properties", "volmLibVersion=1.0.0.9\n");

        Result result = bumpIn("VolmLib/.worktrees/a", Map.of(), "1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertTrue(read("VolmLib/.worktrees/a/gradle.properties").contains("volmLibVersion=1.0.1.0\n"));
        assertTrue(read("VolmLib/.worktrees/b/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));
        assertEquals("volmLibVersion=1.0.0.9\n", read("VolmLib/.worktrees/Gloss/gradle.properties"));
        assertEquals(1, result.output().lines().filter((String line) -> line.startsWith("note: ")).count(), result.output());
    }

    @Test
    void leavesOtherVolmLibCheckoutsAndLinksAlone() throws Exception {
        checkout("VolmLibCopy");
        checkout("tools/VolmLib");
        write("elsewhere/deep/Gloss/gradle.properties", "volmLibVersion=1.0.0.9\n");
        write("React/settings.gradle", "rootProject.name = 'React'\n");
        Files.createSymbolicLink(workspace.resolve("Linked"), workspace.resolve("elsewhere/deep/Gloss"));
        Files.createSymbolicLink(workspace.resolve("React/linked"), workspace.resolve("elsewhere/deep/Gloss"));

        Result result = bump("1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertTrue(read("VolmLibCopy/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));
        assertTrue(read("tools/VolmLib/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));
        assertEquals("volmLibVersion=1.0.0.9\n", read("elsewhere/deep/Gloss/gradle.properties"));
        assertFalse(result.output().contains("warning"), result.output());
    }

    @Test
    void warnsAboutAValueThatIsNotFourNumbersAndLeavesItAlone() throws Exception {
        for (String value : List.of("master-SNAPSHOT", "", "1.0.0", "1.0.0.01", "1.0.0.9-beta")) {
            write("Gloss/gradle.properties", "volmLibVersion=" + value + "\norg.gradle.caching=true\n");
            write("Gloss/settings.gradle", SETTINGS);
            checkout("VolmLib");

            Result result = bump("1.0.1.0");

            assertEquals(0, result.exitCode(), result.output());
            assertEquals("volmLibVersion=" + value + "\norg.gradle.caching=true\n", read("Gloss/gradle.properties"));
            assertWarning(result, "Gloss/gradle.properties", "'" + value + "'");
        }
    }

    @Test
    void warnsAboutAHigherVersionAndLeavesItAlone() throws Exception {
        write("Gloss/gradle.properties", "volmLibVersion=1.0.1.10\n");
        write("Rift/gradle.properties", "volmLibVersion=1.0.1.9\n");

        Result result = bump("1.0.1.9");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("volmLibVersion=1.0.1.10\n", read("Gloss/gradle.properties"));
        assertEquals("volmLibVersion=1.0.1.9\n", read("Rift/gradle.properties"));
        assertWarning(result, "Gloss/gradle.properties", "1.0.1.10");
    }

    @Test
    void keepsBytesThatAreNotUtf8() throws Exception {
        String content = "author=Andr\u00e9\nvolmLibVersion=%s\nlast=\u00fc";
        Path properties = workspace.resolve("Gloss/gradle.properties");
        write("Gloss/gradle.properties", "");
        Files.writeString(properties, content.formatted("1.0.0.9"), StandardCharsets.ISO_8859_1);

        Result result = bumpIn("VolmLib", Map.of("LC_ALL", "en_US.UTF-8"), "1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals(content.formatted("1.0.1.0"), Files.readString(properties, StandardCharsets.ISO_8859_1));
    }

    @Test
    void keepsCrlfLineEndings() throws Exception {
        write("Gloss/gradle.properties", "glossVersion=3.0\r\nvolmLibVersion=1.0.0.9\r\norg.gradle.caching=true\r\n");
        write("VolmLib/gradle.properties", "volmLibVersion=1.0.0.9\r\norg.gradle.caching=true\r\n");

        Result result = bump("1.0.1.0");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("glossVersion=3.0\r\nvolmLibVersion=1.0.1.0\r\norg.gradle.caching=true\r\n", read("Gloss/gradle.properties"));
        assertEquals("volmLibVersion=1.0.1.0\r\norg.gradle.caching=true\r\n", read("VolmLib/gradle.properties"));
    }

    @Test
    void stopsWhenARewriteFailsAndCanBeRepeated() throws Exception {
        for (int exitCode : List.of(0, 1)) {
            checkout("VolmLib");
            write("Gloss/gradle.properties", "volmLibVersion=1.0.0.9\n");
            write("Rift/gradle.properties", "volmLibVersion=1.0.0.9\n");

            Result failed = bumpIn("VolmLib", brokenSed("Rift", exitCode), "1.0.1.0");

            assertEquals(1, failed.exitCode(), failed.output());
            assertFalse(failed.output().contains("git tag"), failed.output());
            assertTrue(failed.output().contains("Rift/gradle.properties could not be rewritten"), failed.output());
            assertEquals("volmLibVersion=1.0.1.0\n", read("Gloss/gradle.properties"));
            assertEquals("volmLibVersion=1.0.0.9\n", read("Rift/gradle.properties"));
            assertTrue(read("VolmLib/gradle.properties").contains("volmLibVersion=1.0.0.9\n"));

            Result repeated = bump("1.0.1.0");

            assertEquals(0, repeated.exitCode(), repeated.output());
            assertEquals("volmLibVersion=1.0.1.0\n", read("Rift/gradle.properties"));
            assertTrue(read("VolmLib/gradle.properties").contains("volmLibVersion=1.0.1.0\n"));
        }
    }

    private void checkout(String folder) throws IOException {
        write(folder + "/gradle.properties", "org.gradle.parallel=true\nvolmLibVersion=1.0.0.9\norg.gradle.caching=true\n");
        write(folder + "/settings.gradle", "rootProject.name = 'VolmLib'\n");
        Path script = workspace.resolve(folder).resolve("bump.sh");
        Files.copy(Path.of("..", "bump.sh"), script, StandardCopyOption.REPLACE_EXISTING);
        assertTrue(script.toFile().setExecutable(true));
    }

    private Map<String, String> brokenSed(String folder, int exitCode) throws IOException {
        write("bin/sed", """
                #!/bin/bash
                [[ $1 != -n && $* == */%s/* ]] && exit %d
                exec /usr/bin/sed "$@"
                """.formatted(folder, exitCode));
        assertTrue(workspace.resolve("bin/sed").toFile().setExecutable(true));
        return Map.of("PATH", workspace.resolve("bin") + ":" + System.getenv("PATH"));
    }

    private static void assertWarning(Result result, String file, String value) {
        List<String> warnings = result.output().lines().filter((String line) -> line.startsWith("warning: ")).toList();
        assertEquals(1, warnings.size(), result.output());
        assertTrue(warnings.get(0).contains(file), result.output());
        assertTrue(warnings.get(0).contains(value), result.output());
    }

    private void write(String file, String content) throws IOException {
        Path target = workspace.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content);
    }

    private String read(String file) throws IOException {
        return Files.readString(workspace.resolve(file));
    }

    private Result bump(String... arguments) throws IOException, InterruptedException {
        return bumpIn("VolmLib", Map.of(), arguments);
    }

    private Result bumpIn(String folder, Map<String, String> environment, String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of(workspace.resolve(folder).resolve("bump.sh").toString()));
        command.addAll(List.of(arguments));
        Path output = workspace.resolve("output.txt");
        ProcessBuilder builder = new ProcessBuilder(command)
                .directory(workspace.toFile())
                .redirectErrorStream(true)
                .redirectOutput(output.toFile());
        builder.environment().putAll(environment);
        Process process = builder.start();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        return new Result(process.exitValue(), Files.readString(output, StandardCharsets.UTF_8));
    }

    private record Result(int exitCode, String output) {
    }
}
