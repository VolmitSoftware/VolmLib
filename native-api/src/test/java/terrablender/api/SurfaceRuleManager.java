package terrablender.api;

/** Stand-in with the names that {@code LandPlacement} looks for. */
public final class SurfaceRuleManager {
    public enum RuleCategory { OVERWORLD, NETHER, END }

    private SurfaceRuleManager() {
    }

    public static Object getNamespacedRules(RuleCategory category, Object fallback) {
        return category + " before " + fallback;
    }
}
