package art.arcane.volmit.packaging;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.gradle.api.GradleException;
import org.gradle.api.Named;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.ProviderFactory;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class PackagingArtifact implements Named {
    public static final long SPIGOT_CAP_BYTES = 7_500_000L;
    /** Director reads compiled parameter names of command methods whose parameters carry {@code @Param}. */
    public static final String DIRECTOR_PARAMETER = "director/annotations/Param";

    private final String name;
    private final ConfigurableFileCollection shrinkLibraries;
    private final ConfigurableFileCollection authoritativeShrinkLibraries;
    private final RegularFileProperty outputJar;
    private final Property<Boolean> releaseCompression;
    private String taskName = "shadowJar";
    private Long maximumBytes;
    private Integer packedMaximumBootstrapClasses;
    private boolean modded;
    private boolean shrink = true;
    private Boolean stripDirectories;
    private boolean stripLocalVariables = true;
    private boolean stripParameterNames = true;
    private List<String> parameterNameAnnotations = List.of(DIRECTOR_PARAMETER);
    private boolean packed;
    private boolean intermediate;
    private List<String> packedEntrypoints = new ArrayList<>();
    private List<String> packedJarAccessors = new ArrayList<>();
    private List<String> packedPayloadOnlyPrefixes = new ArrayList<>();
    private boolean packedCompactPayload;
    private List<String> prunePrefixes = new ArrayList<>();
    private List<String> keepPrefixes = new ArrayList<>();
    private List<String> requiredEntries = new ArrayList<>();
    private List<String> forbiddenPrefixes = new ArrayList<>();
    private List<String> shrinkKeep = new ArrayList<>();
    private List<String> shrinkDontwarn = new ArrayList<>();
    private List<File> shrinkRules = new ArrayList<>();
    private Map<String, String> shrinkRelocations = new LinkedHashMap<>();

    @Inject
    public PackagingArtifact(String name, ObjectFactory objects, ProviderFactory providers) {
        this.name = name;
        this.shrinkLibraries = objects.fileCollection();
        this.authoritativeShrinkLibraries = objects.fileCollection();
        this.outputJar = objects.fileProperty();
        this.releaseCompression = objects.property(Boolean.class).convention(PackagingMode.releaseCompression(providers));
    }

    @Override
    public String getName() {
        return name;
    }

    public String getTaskName() {
        return taskName;
    }

    public void setTaskName(String taskName) {
        this.taskName = taskName;
    }

    /**
     * The jar {@link #getTaskName()} writes, when that task is not an archive task (Forge's SRG rename, for one).
     * Unset means the task's archive file.
     */
    public RegularFileProperty getOutputJar() {
        return outputJar;
    }

    public void setPolicyName(String policyName) {
        try (InputStream input = PackagingArtifact.class.getResourceAsStream("artifact-policies.json")) {
            if (input == null) {
                throw new GradleException("Packaging policies are missing");
            }
            JsonObject policies = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement candidate : policies.getAsJsonArray("profiles")) {
                JsonObject profile = candidate.getAsJsonObject();
                if (profile.get("name").getAsString().equals(policyName)) {
                    modded = profile.has("modded") && profile.get("modded").getAsBoolean();
                    maximumBytes = modded ? null : profile.get("max_bytes").getAsLong();
                    requiredEntries = readList(profile, "required_entries");
                    forbiddenPrefixes = readList(profile, "forbidden_prefixes");
                    shrinkKeep = readList(profile, "shrink_keep");
                    shrinkDontwarn = readList(profile, "shrink_dontwarn");
                    return;
                }
            }
        } catch (IOException exception) {
            throw new GradleException("Cannot read packaging policy " + policyName, exception);
        }
        throw new GradleException("Unknown packaging policy " + policyName);
    }

    public boolean isModded() {
        return modded;
    }

    public void setModded(boolean modded) {
        this.modded = modded;
    }

    public boolean isShrink() {
        return shrink;
    }

    public void setShrink(boolean shrink) {
        this.shrink = shrink;
    }

    /** Directory entries are dropped by default except from mod jars, whose loaders may list package directories. */
    public boolean isStripDirectories() {
        return stripDirectories != null ? stripDirectories : !modded;
    }

    public void setStripDirectories(boolean stripDirectories) {
        this.stripDirectories = stripDirectories;
    }

    public boolean isStripLocalVariables() {
        return stripLocalVariables;
    }

    public void setStripLocalVariables(boolean stripLocalVariables) {
        this.stripLocalVariables = stripLocalVariables;
    }

    public boolean isStripParameterNames() {
        return stripParameterNames;
    }

    /**
     * By default only methods with an annotation from {@link #getParameterNameAnnotations()} keep their compiled
     * parameter names. {@code true} drops every name, {@code false} keeps every name.
     */
    public void setStripParameterNames(boolean stripParameterNames) {
        this.stripParameterNames = stripParameterNames;
        if (stripParameterNames) {
            this.parameterNameAnnotations = List.of();
        }
    }

    /**
     * Annotations that keep a method's compiled parameter names when {@link #isStripParameterNames()} is set; empty
     * drops every name. Each value is an internal class name or its trailing path segments.
     */
    public List<String> getParameterNameAnnotations() {
        return parameterNameAnnotations;
    }

    public void setParameterNameAnnotations(List<String> parameterNameAnnotations) {
        this.parameterNameAnnotations = List.copyOf(parameterNameAnnotations);
    }

    public boolean isReleaseCompression() {
        return releaseCompression.get();
    }

    public void setReleaseCompression(boolean releaseCompression) {
        this.releaseCompression.set(releaseCompression);
    }

    public boolean isPacked() {
        return packed;
    }

    public void setPacked(boolean packed) {
        this.packed = packed;
    }

    public boolean isIntermediate() {
        return intermediate;
    }

    public void setIntermediate(boolean intermediate) {
        this.intermediate = intermediate;
    }

    public List<String> getPackedEntrypoints() {
        return packedEntrypoints;
    }

    public void setPackedEntrypoints(List<String> packedEntrypoints) {
        this.packedEntrypoints = List.copyOf(packedEntrypoints);
    }

    public List<String> getPackedJarAccessors() {
        return packedJarAccessors;
    }

    public void setPackedJarAccessors(List<String> packedJarAccessors) {
        this.packedJarAccessors = List.copyOf(packedJarAccessors);
    }

    public boolean isPackedCompactPayload() {
        return packedCompactPayload;
    }

    /**
     * Stores the XZ payload without zip headers and without the entries the outer jar already holds; the runtime
     * rebuilds its jar from both on first start. Tools that read the payload must use {@link PackedJar#readRuntime}.
     */
    public void setPackedCompactPayload(boolean packedCompactPayload) {
        this.packedCompactPayload = packedCompactPayload;
    }

    public List<String> getPackedPayloadOnlyPrefixes() {
        return packedPayloadOnlyPrefixes;
    }

    public void setPackedPayloadOnlyPrefixes(List<String> packedPayloadOnlyPrefixes) {
        this.packedPayloadOnlyPrefixes = List.copyOf(packedPayloadOnlyPrefixes);
    }

    public Integer getPackedMaximumBootstrapClasses() {
        return packedMaximumBootstrapClasses;
    }

    public void setPackedMaximumBootstrapClasses(int packedMaximumBootstrapClasses) {
        if (packedMaximumBootstrapClasses < 1) {
            throw new GradleException("Packed bootstrap class budget for " + name + " must be at least 1: "
                    + packedMaximumBootstrapClasses);
        }
        this.packedMaximumBootstrapClasses = packedMaximumBootstrapClasses;
    }

    public Long getMaximumBytes() {
        return modded ? null : maximumBytes;
    }

    public void setMaximumBytes(long maximumBytes) {
        this.maximumBytes = maximumBytes;
    }

    public Long getEffectiveMaximumBytes() {
        return modded ? null : Math.min(maximumBytes, SPIGOT_CAP_BYTES);
    }

    public List<String> getPrunePrefixes() {
        return prunePrefixes;
    }

    public void setPrunePrefixes(List<String> prunePrefixes) {
        this.prunePrefixes = List.copyOf(prunePrefixes);
    }

    public List<String> getKeepPrefixes() {
        return keepPrefixes;
    }

    public void setKeepPrefixes(List<String> keepPrefixes) {
        this.keepPrefixes = List.copyOf(keepPrefixes);
    }

    public List<String> getRequiredEntries() {
        return requiredEntries;
    }

    public void setRequiredEntries(List<String> requiredEntries) {
        this.requiredEntries = List.copyOf(requiredEntries);
    }

    public List<String> getForbiddenPrefixes() {
        return forbiddenPrefixes;
    }

    public void setForbiddenPrefixes(List<String> forbiddenPrefixes) {
        this.forbiddenPrefixes = List.copyOf(forbiddenPrefixes);
    }

    public List<String> getShrinkKeep() {
        return shrinkKeep;
    }

    public void setShrinkKeep(List<String> shrinkKeep) {
        this.shrinkKeep = List.copyOf(shrinkKeep);
    }

    public List<String> getShrinkDontwarn() {
        return shrinkDontwarn;
    }

    public void setShrinkDontwarn(List<String> shrinkDontwarn) {
        this.shrinkDontwarn = List.copyOf(shrinkDontwarn);
    }

    public List<File> getShrinkRules() {
        return shrinkRules;
    }

    public void setShrinkRules(List<File> shrinkRules) {
        this.shrinkRules = List.copyOf(shrinkRules);
    }

    public Map<String, String> getShrinkRelocations() {
        return shrinkRelocations;
    }

    public void setShrinkRelocations(Map<String, ?> shrinkRelocations) {
        Map<String, String> relocations = new LinkedHashMap<>(shrinkRelocations.size());
        for (Map.Entry<String, ?> relocation : shrinkRelocations.entrySet()) {
            relocations.put(relocation.getKey(), String.valueOf(relocation.getValue()));
        }
        this.shrinkRelocations = relocations;
    }

    public ConfigurableFileCollection getShrinkLibraries() {
        return shrinkLibraries;
    }

    public ConfigurableFileCollection getAuthoritativeShrinkLibraries() {
        return authoritativeShrinkLibraries;
    }

    private List<String> readList(JsonObject profile, String key) {
        List<String> entries = new ArrayList<>();
        if (!profile.has(key)) {
            return entries;
        }
        for (JsonElement entry : profile.getAsJsonArray(key)) {
            entries.add(entry.getAsString());
        }
        return List.copyOf(entries);
    }
}
