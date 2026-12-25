package art.arcane.volmlib.nativelib.terrain.land;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Reads the biomes that TerraBlender and Fabric API place in code. Neither is on the class path of Iris, so all of it goes
 * by name and every failure is a {@link ReflectiveOperationException} for the caller to report.
 */
public final class LandPlacement {
    private static final String TERRABLENDER_LIST = "terrablender.worldgen.IExtendedParameterList";
    private static final String TERRABLENDER = "terrablender.core.TerraBlender";
    private static final String TERRABLENDER_LEVELS = "terrablender.util.LevelUtils";
    private static final String TERRABLENDER_REGIONS = "terrablender.api.Regions";
    private static final List<String> TERRABLENDER_RULES = List.of("terrablender.api.MaterialRuleManager", "terrablender.api.SurfaceRuleManager");
    private static final String TERRABLENDER_END = "terrablender.api.EndBiomeRegistry";
    private static final String FABRIC_END = "net.fabricmc.fabric.impl.biome.TheEndBiomeData";

    private LandPlacement() {
    }

    /** TerraBlender's division of the world: tiles of {@code 2^(size+2)} blocks and more, each with one region's biomes. */
    public record Regions(int size, List<Region> regions) {
    }

    /** {@code biomes} holds what the region registers, as pairs of parameter point and biome key. */
    public record Region(String name, int weight, List<Object> biomes) {
    }

    /**
     * Biomes that take the place of vanilla's in the End.
     *
     * @param area what they cover, such as {@code highlands}
     * @param of   the key of the biome they replace or surround, null for all of the area
     * @param size the size of a patch in TerraBlender, 0 where there is none
     */
    public record Area(String area, Object of, int size, List<Choice> biomes) {
    }

    public record Choice(Object biome, double weight) {
    }

    /** The regions of a multi-noise parameter list, or null when TerraBlender does not divide it. */
    public static Regions regions(Object parameterList, Object biomeRegistry) throws ReflectiveOperationException {
        Class<?> extension = extension(parameterList.getClass());
        if (extension == null || !(boolean) call(extension, "isInitialized", parameterList)) {
            return null;
        }
        int count = (int) call(extension, "getTreeCount", parameterList);
        Method regionOf = extension.getMethod("getRegion", int.class);
        List<Region> regions = new ArrayList<>(count);
        String type = "";
        for (int index = 0; index < count; index++) {
            Object region;
            try {
                region = regionOf.invoke(parameterList, index);
            } catch (InvocationTargetException empty) {
                // A region without a known biome has no entry; TerraBlender itself fails there with the same exception.
                if (empty.getCause() instanceof NullPointerException) {
                    continue;
                }
                throw empty;
            }
            type = call(region, "getType").toString();
            regions.add(region(region, index == 0, biomeRegistry));
        }
        return new Regions(size(type, extension.getClassLoader()), List.copyOf(regions));
    }

    /**
     * The regions of a dimension that TerraBlender did not set up, because another generator had its place when the server
     * started. Null when TerraBlender would not divide it.
     */
    public static Regions regionsOf(Object dimensionType, Object biomeRegistry, ClassLoader loader) throws ReflectiveOperationException {
        Object type = regionType(dimensionType, loader);
        if (type == null) {
            return null;
        }
        List<Region> regions = new ArrayList<>();
        for (Object region : (List<?>) method(Class.forName(TERRABLENDER_REGIONS, false, loader), "get", 1).invoke(null, type)) {
            regions.add(region(region, regions.isEmpty(), biomeRegistry));
        }
        return new Regions(size(type.toString(), loader), List.copyOf(regions));
    }

    /**
     * The material rule that TerraBlender would have made of {@code rule} for a dimension it did not set up, the same rule
     * when it would have left it alone or had it before.
     */
    public static Object rule(Object dimensionType, boolean end, Object rule, ClassLoader loader) throws ReflectiveOperationException {
        Object type = rule.getClass().getName().startsWith("terrablender.") ? null : end ? "END" : regionType(dimensionType, loader);
        for (String name : type == null ? List.<String>of() : TERRABLENDER_RULES) {
            Class<?> rules = find(name, loader);
            if (rules != null) {
                Object category = Class.forName(name + "$RuleCategory", false, loader).getMethod("valueOf", String.class)
                        .invoke(null, type.toString());
                return method(rules, "getNamespacedRules", 2).invoke(null, category, rule);
            }
        }
        return rule;
    }

    private static Object regionType(Object dimensionType, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> levels = find(TERRABLENDER_LEVELS, loader);
        return levels == null ? null : method(levels, "getRegionTypeForDimension", 1).invoke(null, dimensionType);
    }

    // The first region has the biomes of the dimension itself.
    private static Region region(Object region, boolean first, Object biomeRegistry) throws ReflectiveOperationException {
        List<Object> biomes = new ArrayList<>();
        if (!first) {
            Consumer<Object> collect = biomes::add;
            method(region.getClass(), "addBiomes", 2).invoke(region, biomeRegistry, collect);
        }
        return new Region(call(region, "getName").toString(), number(call(region, "getWeight")).intValue(), biomes);
    }

    private static int size(String type, ClassLoader loader) throws ReflectiveOperationException {
        return setting(loader, type.equalsIgnoreCase("NETHER") ? "netherRegionSize" : "overworldRegionSize");
    }

    /** What the mods behind {@code loader} put into the End, empty without any. */
    public static List<Area> end(ClassLoader loader) throws ReflectiveOperationException {
        List<Area> areas = new ArrayList<>();
        Class<?> terraBlender = find(TERRABLENDER_END, loader);
        if (terraBlender != null) {
            for (String area : List.of("Highlands", "Midlands", "Edge", "Island")) {
                List<Choice> choices = new ArrayList<>();
                for (Object entry : (List<?>) call(terraBlender, "get" + area + "Biomes", null)) {
                    choices.add(new Choice(call(entry, "data"), number(call(entry, "getWeight")).doubleValue()));
                }
                areas.add(new Area(area.toLowerCase(java.util.Locale.ROOT), null, setting(loader, "end" + area + "BiomeSize"),
                        List.copyOf(choices)));
            }
        }
        Class<?> fabric = find(FABRIC_END, loader);
        if (fabric != null) {
            fabric(areas, fabric, "biomes", "END_BIOMES_MAP");
            fabric(areas, fabric, "midlands", "END_MIDLANDS_MAP");
            fabric(areas, fabric, "barrens", "END_BARRENS_MAP");
        }
        return List.copyOf(areas);
    }

    private static void fabric(List<Area> areas, Class<?> data, String area, String map) throws ReflectiveOperationException {
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) field(data, map, null)).entrySet()) {
            List<Choice> choices = new ArrayList<>();
            for (Object choice : (List<?>) field(entry.getValue().getClass(), "entries", entry.getValue())) {
                choices.add(new Choice(call(choice, "entry"), number(call(choice, "weight")).doubleValue()));
            }
            areas.add(new Area(area, entry.getKey(), 0, List.copyOf(choices)));
        }
    }

    private static int setting(ClassLoader loader, String name) throws ReflectiveOperationException {
        Object config = field(Class.forName(TERRABLENDER, false, loader), "CONFIG", null);
        return number(field(config.getClass(), name, config)).intValue();
    }

    private static Class<?> extension(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Class<?> candidate : current.getInterfaces()) {
                if (candidate.getName().equals(TERRABLENDER_LIST)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private static Class<?> find(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException absent) {
            return null;
        }
    }

    // TerraBlender wraps a weight in a class of its own.
    private static Number number(Object value) throws ReflectiveOperationException {
        return value instanceof Number number ? number : (Number) call(value, "asInt");
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        return method(target.getClass(), name, 0).invoke(target);
    }

    private static Object call(Class<?> type, String name, Object target) throws ReflectiveOperationException {
        return method(type, name, 0).invoke(target);
    }

    private static Method method(Class<?> type, String name, int parameters) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameters && !method.isBridge()) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameters) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static Object field(Class<?> type, String name, Object target) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
