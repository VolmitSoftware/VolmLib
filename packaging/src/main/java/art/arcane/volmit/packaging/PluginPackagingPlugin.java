package art.arcane.volmit.packaging;

import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.Task;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.file.FileCollection;
import org.gradle.api.file.RegularFile;
import org.gradle.api.logging.Logger;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.provider.ProviderFactory;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.api.tasks.bundling.AbstractArchiveTask;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.testing.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PluginPackagingPlugin implements Plugin<Project> {
    private static final String SHRINK_PROPERTY = "volmitShrink";
    private static final String SHRINK_VARIABLE = "VOLMIT_SHRINK";
    /** Build metadata that dependencies carry and nothing reads at runtime. */
    private static final List<String> REMOVED_PREFIXES = List.of("META-INF/maven/");

    @Override
    public void apply(Project project) {
        PluginPackagingExtension extension = project.getExtensions().create(
                "pluginPackaging", PluginPackagingExtension.class, project);
        // Multiplexor bounds the whole Gradle process. Its background jobs can spend more
        // than five minutes on a single suite when the host grants them one worker.
        if (!Boolean.parseBoolean(String.valueOf(project.findProperty("multiplexorSandbox")))) {
            project.allprojects(child -> child.getTasks().withType(Test.class).configureEach(task ->
                    task.getTimeout().convention(Duration.ofMinutes(5))));
        }
        project.allprojects(child -> child.getTasks().withType(JavaCompile.class).configureEach(task -> {
            if (!task.getName().toLowerCase(Locale.ROOT).contains("test")) {
                task.getOptions().getDebugOptions().setDebugLevel("source,lines");
                if (!task.getOptions().getCompilerArgs().contains("-parameters")) {
                    task.getOptions().getCompilerArgs().add("-parameters");
                }
            }
        }));
        TaskProvider<Task> verify = project.getTasks().register("verifyPluginJars", task -> {
            task.setGroup("verification");
            task.setDescription("Verifies compact plugin artifacts and size budgets.");
        });
        TaskProvider<VerifyLoggingPolicy> loggingPolicy = project.getTasks().register(
                "verifyLoggingPolicy", VerifyLoggingPolicy.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Fails when main sources bypass the plugin logger; exemptions only shrink.");
                    task.getReport().set(project.getLayout().getBuildDirectory().file("reports/logging-policy.txt"));
                });
        TaskProvider<VerifyNativeBoundary> nativeBoundary = project.getTasks().register(
                "verifyNativeBoundary", VerifyNativeBoundary.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Verifies that native server access stays in declared implementation packages.");
                    task.getNativeImplementationPackages().set(extension.getNativeImplementationPackages());
                    task.getReport().set(project.getLayout().getBuildDirectory().file("reports/native-boundary.txt"));
                });
        TaskProvider<VerifyNativeClassBoundary> nativeClasses = project.getTasks().register(
                "verifyNativeClassBoundary", VerifyNativeClassBoundary.class, task -> {
                    task.setGroup("verification");
                    task.setDescription("Verifies compiled native descriptors and inferred native bindings.");
                    task.getNativeImplementationPackages().set(extension.getNativeImplementationPackages());
                    task.getReport().set(project.getLayout().getBuildDirectory().file("reports/native-class-boundary.txt"));
                    task.dependsOn(nativeBoundary);
                });
        project.allprojects(child -> child.getPlugins().withType(JavaPlugin.class, ignored -> {
            SourceSet main = child.getExtensions().getByType(JavaPluginExtension.class).getSourceSets()
                    .getByName(SourceSet.MAIN_SOURCE_SET_NAME);
            nativeBoundary.configure(task -> task.getSources().from(main.getAllJava()));
            nativeClasses.configure(task -> task.getClasses().from(main.getOutput().getClassesDirs()));
            child.getTasks().named(main.getCompileJavaTaskName()).configure(task -> task.mustRunAfter(nativeBoundary));
        }));
        project.getTasks().matching(task -> task.getName().equals("check"))
                .configureEach(task -> task.dependsOn(verify, loggingPolicy, nativeBoundary, nativeClasses));
        PackagingMode mode = PackagingMode.resolve(project.getProviders());
        project.afterEvaluate(ignored -> {
            for (PackagingArtifact artifact : extension.getArtifacts()) {
                configureArtifact(project, artifact, mode, verify);
            }
            configureLoggingPolicy(project, extension.getLoggingPolicy(), loggingPolicy);
            if (!extension.getNativeBoundaryChecks().get()) {
                nativeBoundary.configure(task -> task.setEnabled(false));
                nativeClasses.configure(task -> task.setEnabled(false));
            }
        });
    }

    private void configureLoggingPolicy(Project project, LoggingPolicySpec policy,
                                        TaskProvider<VerifyLoggingPolicy> task) {
        task.configure(verification -> {
            if (!policy.getSourceDirectories().isEmpty()) {
                List<String> roots = new ArrayList<>();
                for (File directory : policy.getSourceDirectories()) {
                    if (directory.isDirectory()) {
                        verification.getSources().from(project.fileTree(directory, tree -> tree.include("**/*.java")));
                        roots.add(directory.getAbsolutePath());
                    }
                }
                verification.getSourceRoots().set(roots);
            } else {
                SourceSet main = mainSourceSet(project);
                if (main != null) {
                    // The source set itself carries the tasks that generate source directories.
                    verification.getSources().from(main.getJava().matching(tree -> tree.include("**/*.java")));
                    verification.getSourceRoots().set(project.provider(() -> main.getJava().getSrcDirs().stream()
                            .map(File::getAbsolutePath).toList()));
                }
            }
            verification.getForbiddenPatterns().set(policy.getForbiddenPatterns());
            verification.getAllowlist().setFrom(project.files(policy.getAllowlistFile()));
            verification.getAllowlistLocation().set(policy.getAllowlistFile().getAbsolutePath());
        });
    }

    private SourceSet mainSourceSet(Project project) {
        JavaPluginExtension java = project.getExtensions().findByType(JavaPluginExtension.class);
        return java == null ? null : java.getSourceSets().findByName(SourceSet.MAIN_SOURCE_SET_NAME);
    }

    private void configureArtifact(Project project, PackagingArtifact policy, PackagingMode mode,
                                   TaskProvider<Task> verify) {
        if (!policy.isModded() && (policy.getMaximumBytes() == null || policy.getMaximumBytes() <= 0)) {
            throw new GradleException("A positive jar budget is required for " + policy.getName());
        }
        if (!policy.isModded() && policy.getMaximumBytes() > PackagingArtifact.SPIGOT_CAP_BYTES) {
            throw new GradleException("Jar budget for " + policy.getName() + " is " + policy.getMaximumBytes()
                    + " bytes, above the " + PackagingArtifact.SPIGOT_CAP_BYTES
                    + " byte Spigot cap");
        }
        String skipReason = shrinkSkipReason(project, policy, mode);
        TaskProvider<Task> producer = project.getTasks().named(policy.getTaskName());
        Provider<RegularFile> jar = outputJar(producer, policy);
        File reports = project.getLayout().getBuildDirectory().dir("reports/packaging").get().getAsFile();
        File report = new File(reports, policy.getName() + ".json");
        File libraryCache = new File(project.getGradle().getGradleUserHomeDir(), "caches/volmit-packaging");
        File libraryWork = project.getLayout().getBuildDirectory().dir("tmp/packaging/shrink-libraries").get().getAsFile();
        List<Object> librarySources = new ArrayList<>();
        Configuration compileClasspath = project.getConfigurations().findByName("compileClasspath");
        if (compileClasspath != null) {
            librarySources.add(compileClasspath);
        }
        librarySources.add(policy.getShrinkLibraries());
        FileCollection libraries = project.files(librarySources);
        FileCollection authoritativeLibraries = policy.getAuthoritativeShrinkLibraries();
        producer.configure(task -> {
            task.getOutputs().file(report);
            task.getInputs().property("packaging.mode", mode.label());
            task.getInputs().property("packaging.maximumBytes", policy.getMaximumBytes()).optional(true);
            task.getInputs().property("packaging.modded", policy.isModded());
            task.getInputs().property("packaging.intermediate", policy.isIntermediate());
            task.getInputs().property("packaging.stripDirectories", policy.isStripDirectories());
            task.getInputs().property("packaging.stripLocalVariables", policy.isStripLocalVariables());
            task.getInputs().property("packaging.stripParameterNames", policy.isStripParameterNames());
            task.getInputs().property("packaging.parameterNameAnnotations", policy.getParameterNameAnnotations());
            task.getInputs().property("packaging.releaseCompression", policy.isReleaseCompression());
            task.getInputs().property("packaging.prunePrefixes", policy.getPrunePrefixes());
            task.getInputs().property("packaging.keepPrefixes", policy.getKeepPrefixes());
            task.getInputs().property("packaging.requiredEntries", policy.getRequiredEntries());
            task.getInputs().property("packaging.forbiddenPrefixes", policy.getForbiddenPrefixes());
            task.getInputs().property("packaging.shrink", skipReason == null ? "on" : skipReason);
            task.getInputs().property("packaging.shrinkKeep", policy.getShrinkKeep());
            task.getInputs().property("packaging.shrinkDontwarn", policy.getShrinkDontwarn());
            task.getInputs().property("packaging.shrinkRelocations", policy.getShrinkRelocations());
            if (skipReason == null) {
                task.getInputs().files(policy.getShrinkRules()).withPathSensitivity(PathSensitivity.NONE);
                task.getInputs().files(libraries).withPathSensitivity(PathSensitivity.NONE);
                task.getInputs().files(authoritativeLibraries.filter(file -> !task.getOutputs().getFiles().contains(file)))
                        .withPathSensitivity(PathSensitivity.NONE);
                task.getInputs().property("packaging.authoritativeShrinkLibraries", project.provider(() ->
                        authoritativeLibraries.getFiles().stream().map(File::getAbsolutePath).toList()));
                task.dependsOn(libraries, authoritativeLibraries);
            }
            task.doLast(ignored -> optimize(task, jar.get().getAsFile(), policy, mode, report, skipReason, libraries,
                    authoritativeLibraries, libraryCache, libraryWork));
        });
        TaskProvider<Task> check = project.getTasks().register("verify" + capitalize(policy.getName()) + "Packaging", task -> {
            task.setGroup("verification");
            task.dependsOn(producer);
            task.getInputs().file(jar);
            task.doLast(verification -> validate(jar.get().getAsFile(), policy, mode, verification.getLogger()));
        });
        verify.configure(task -> task.dependsOn(check));
        producer.configure(task -> task.finalizedBy(check));
        if (policy.isPacked()) {
            long packedArtifacts = project.getExtensions().getByType(PluginPackagingExtension.class).getArtifacts()
                    .stream().filter(PackagingArtifact::isPacked).count();
            String packedTaskName = packedArtifacts == 1 ? "packedJar" : "packed" + capitalize(policy.getName()) + "Jar";
            if (!(producer.get() instanceof AbstractArchiveTask archive)) {
                throw new GradleException("Packed artifact " + policy.getName() + " needs an archive task, not "
                        + policy.getTaskName());
            }
            File selected = archive.getArchiveFile().get().getAsFile();
            archive.getDestinationDirectory().set(project.getLayout().getBuildDirectory().dir("tmp/packaging/" + policy.getName()));
            TaskProvider<PackedJar> packed = project.getTasks().register(packedTaskName, PackedJar.class, task -> {
                task.setGroup("build");
                task.setDescription("Selects the smaller ordinary or embedded XZ distribution for " + policy.getName() + ".");
                task.dependsOn(check);
                task.getInputJar().set(jar);
                task.getMaximumBytes().unsetConvention();
                Long budget = policy.getEffectiveMaximumBytes();
                task.getMaximumBytes().set(budget != null && mode.development() ? Long.valueOf(Long.MAX_VALUE) : budget);
                if (!mode.development()) {
                    task.getMaximumBootstrapClasses().set(policy.getPackedMaximumBootstrapClasses());
                }
                task.getEntrypoints().set(policy.getPackedEntrypoints());
                task.getJarAccessors().set(policy.getPackedJarAccessors());
                task.getPayloadOnlyPrefixes().set(policy.getPackedPayloadOnlyPrefixes());
                task.getRequiredEntries().set(policy.getRequiredEntries());
                task.getReleaseCompression().set(policy.isReleaseCompression());
                task.getOutputJar().set(selected);
            });
            verify.configure(task -> task.dependsOn(packed));
            project.getTasks().matching(task -> task.getName().equals("assemble"))
                    .configureEach(task -> task.dependsOn(packed));
        }
    }

    private Provider<RegularFile> outputJar(TaskProvider<Task> producer, PackagingArtifact policy) {
        if (policy.getOutputJar().isPresent()) {
            return policy.getOutputJar();
        }
        return producer.flatMap(task -> {
            if (task instanceof AbstractArchiveTask archive) {
                return archive.getArchiveFile();
            }
            throw new GradleException(task.getPath() + " is not an archive task; set outputJar on the "
                    + policy.getName() + " artifact");
        });
    }

    private String shrinkSkipReason(Project project, PackagingArtifact policy, PackagingMode mode) {
        if (policy.isModded()) {
            return "modded profile";
        }
        if (mode.development()) {
            return mode.source();
        }
        ProviderFactory providers = project.getProviders();
        if ("false".equalsIgnoreCase(providers.gradleProperty(SHRINK_PROPERTY).getOrElse("true"))) {
            return SHRINK_PROPERTY + "=false";
        }
        if ("false".equalsIgnoreCase(providers.environmentVariable(SHRINK_VARIABLE).getOrElse("true"))) {
            return SHRINK_VARIABLE + "=false";
        }
        if (!policy.isShrink()) {
            return "shrink=false";
        }
        return null;
    }

    private void optimize(Task task, File artifact, PackagingArtifact policy, PackagingMode mode, File report,
                          String skipReason, FileCollection libraries, FileCollection authoritativeLibraries, File libraryCache, File libraryWork) {
        long before = artifact.length();
        Path compressionCache = libraryCache.toPath().resolve("compression");
        try {
            JarShrinker.ShrinkResult shrink;
            if (skipReason == null) {
                // Debug attributes go before ProGuard, so the class bytes it writes, which compress best, stay as written.
                JarCompactor.compact(artifact, new JarCompactor.CompactionOptions(Set.of(), List.of(), false,
                        policy.isStripLocalVariables(), policy.isStripParameterNames(),
                        Set.copyOf(policy.getParameterNameAnnotations()), false, false, compressionCache));
                shrink = shrink(artifact, policy, report.getParentFile(), libraries, authoritativeLibraries, libraryCache, libraryWork);
            } else {
                shrink = JarShrinker.ShrinkResult.skipped(skipReason, before);
            }
            List<String> roots = new ArrayList<>(policy.getKeepPrefixes());
            for (String required : policy.getRequiredEntries()) {
                if (required.endsWith(".class")) {
                    roots.add(required.substring(0, required.length() - ".class".length()));
                }
            }
            Set<String> removed = JarReachability.unusedClasses(artifact, policy.getPrunePrefixes(), roots);
            Set<String> removedResources = JarReachability.unusedNativeNoise(artifact, removed);
            Set<String> removedEntries = new HashSet<>(removed);
            removedEntries.addAll(removedResources);
            // No shrink rewrites mod jar classes, so compaction rewrites all of them, not only those with tables to drop.
            JarCompactor.compact(artifact, new JarCompactor.CompactionOptions(removedEntries, REMOVED_PREFIXES,
                    policy.isStripDirectories(), policy.isStripLocalVariables(), policy.isStripParameterNames(),
                    Set.copyOf(policy.getParameterNameAnnotations()), policy.isModded(), policy.isReleaseCompression(),
                    compressionCache));
            JarArtifactAudit.write(artifact, policy, mode, report, before, removed, removedResources, shrink);
            task.getLogger().lifecycle("{}: {} -> {} bytes; shrink {} ({} classes, {} tolerated warnings, {} advice classes restored); {} unused dependency classes and {} unused native libraries removed",
                    artifact.getName(), before, artifact.length(), shrink.applied() ? "applied" : shrink.reason(),
                    shrink.removedClasses(), shrink.toleratedWarnings().size(), shrink.restoredClasses().size(),
                    removed.size(), removedResources.size());
        } catch (IOException exception) {
            throw new GradleException("Cannot thin " + artifact, exception);
        }
    }

    private JarShrinker.ShrinkResult shrink(File artifact, PackagingArtifact policy, File reports,
                                            FileCollection libraries, FileCollection authoritativeLibraries, File libraryCache, File libraryWork)
            throws IOException {
        List<File> resolved = new ArrayList<>();
        Set<String> bundled = JarShrinker.classEntries(artifact);
        Set<String> authoritativeClasses = new HashSet<>();
        for (File library : authoritativeLibraries.getFiles()) {
            if (!library.exists()) { throw new IOException("Authoritative shrink library is missing: " + library); }
            if (JarShrinker.overlaps(library, bundled)) { throw new IOException("Authoritative shrink library conflicts with program classes: " + library); }
            for (String name : JarShrinker.classEntries(library)) {
                if (!authoritativeClasses.add(name)) { throw new IOException("Authoritative shrink libraries have competing class owners: " + name); }
            }
            resolved.add(library);
        }
        for (File library : libraries.getFiles()) {
            if (library.exists() && !resolved.contains(library) && !JarShrinker.overlaps(library, bundled)) {
                resolved.add(library);
            }
        }
        List<File> libraryFiles = new ArrayList<>();
        libraryFiles.add(JdkClassLibrary.export(libraryCache));
        libraryFiles.addAll(LibraryRelocator.relocate(resolved, policy.getShrinkRelocations(), libraryWork));
        File output = new File(artifact.getParentFile(), artifact.getName() + ".shrink.jar");
        List<String> dontwarn = new ArrayList<>(ShrinkRules.SHARED_DONTWARN);
        dontwarn.addAll(policy.getShrinkDontwarn());
        return JarShrinker.shrink(new ShrinkRules.ShrinkRequest(artifact, output, policy, libraryFiles, reports,
                policy.getName()), dontwarn);
    }

    private void validate(File artifact, PackagingArtifact policy, PackagingMode mode, Logger logger) {
        try {
            List<String> warnings = JarArtifactAudit.verify(artifact, policy, mode);
            if (mode.development() && policy.isModded()) {
                logger.lifecycle("{}: DEVELOPMENT packaging via {}. Modded distributions have no size budget. Not a release jar.",
                        artifact.getName(), mode.source());
            } else if (mode.development()) {
                logger.lifecycle("{}: DEVELOPMENT packaging via {}. The ProGuard shrink is skipped and the {} byte size budget is advisory. Not a release jar.",
                        artifact.getName(), mode.source(), policy.getEffectiveMaximumBytes());
            }
            for (String warning : warnings) {
                logger.warn("{}: {}", artifact.getName(), warning);
            }
        } catch (IOException exception) {
            throw new GradleException("Invalid plugin artifact " + artifact, exception);
        }
    }

    private String capitalize(String name) {
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }
}
