package art.arcane.volmit.packaging;

import org.gradle.api.Action;
import org.gradle.api.NamedDomainObjectContainer;
import org.gradle.api.Project;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

public class PluginPackagingExtension {
    private final NamedDomainObjectContainer<PackagingArtifact> artifacts;
    private final LoggingPolicySpec loggingPolicy;
    private final ListProperty<String> nativeImplementationPackages;
    private final Property<Boolean> nativeBoundaryChecks;

    public PluginPackagingExtension(Project project) {
        artifacts = project.getObjects().domainObjectContainer(PackagingArtifact.class);
        loggingPolicy = new LoggingPolicySpec(project.file("logging-policy-allowlist.txt"));
        nativeImplementationPackages = project.getObjects().listProperty(String.class);
        nativeImplementationPackages.set(NativeImplementationPackages.DEFAULTS);
        nativeBoundaryChecks = project.getObjects().property(Boolean.class);
        nativeBoundaryChecks.convention(project.provider(() -> artifacts.isEmpty()
                || !artifacts.stream().allMatch(PackagingArtifact::isModded)));
    }

    public NamedDomainObjectContainer<PackagingArtifact> getArtifacts() {
        return artifacts;
    }

    public void artifacts(Action<? super NamedDomainObjectContainer<PackagingArtifact>> action) {
        action.execute(artifacts);
    }

    public LoggingPolicySpec getLoggingPolicy() {
        return loggingPolicy;
    }

    public ListProperty<String> getNativeImplementationPackages() {
        return nativeImplementationPackages;
    }

    /**
     * Whether the native boundary checks run. Off by default when every artifact is a mod jar, since mod sources
     * usually call Minecraft directly; a mod build that keeps Minecraft access in implementation packages sets it.
     */
    public Property<Boolean> getNativeBoundaryChecks() {
        return nativeBoundaryChecks;
    }

    public void loggingPolicy(Action<? super LoggingPolicySpec> action) {
        action.execute(loggingPolicy);
    }
}
