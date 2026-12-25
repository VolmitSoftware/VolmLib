package art.arcane.volmlib.nativelib.terrain.land;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Takes the parts that cannot be written out of a tree of rules, conditions and density functions and keeps the rest. */
public final class LandRepair {
    private static final Object GONE = new Object();

    private final Parts parts;
    private final String file;
    private final Map<Object, Object> repaired = new IdentityHashMap<>();
    private final Set<LandLoss> losses = new LinkedHashSet<>();

    /** What the walk has to know about the classes of the game. */
    public interface Parts {
        /** Whether this is a rule, a condition or a density function. */
        boolean part(Object node);

        /** Why the game cannot write this part, or null when it can. */
        String problem(Object node);

        /** What stands where a part was taken out. Null takes the part around it out too. */
        Object substitute(Object node);

        /** The value of a registry holder without a key, or null for everything else. */
        Object held(Object holder);

        Object hold(Object value);

        /** The mod or plugin a class belongs to. */
        String owner(Class<?> type);
    }

    public LandRepair(String file, Parts parts) {
        this.file = file;
        this.parts = parts;
    }

    /** The same tree without the broken parts, or null when nothing is left of it. */
    public Object repair(Object tree) {
        Object result = value(tree);
        return result == GONE ? null : result;
    }

    public List<LandLoss> losses() {
        return List.copyOf(losses);
    }

    private Object value(Object value) {
        if (value == null) {
            return null;
        }
        Object known = repaired.get(value);
        if (known != null) {
            return known;
        }
        Object result = parts.part(value) ? part(value) : container(value);
        repaired.put(value, result);
        return result;
    }

    private Object part(Object node) {
        String problem = parts.problem(node);
        if (problem == null) {
            return node;
        }
        Object rebuilt = container(node);
        if (rebuilt != GONE && (rebuilt == node || parts.problem(rebuilt) != null)) {
            losses.add(new LandLoss(file, node.getClass().getName(), parts.owner(node.getClass()), problem));
            rebuilt = GONE;
        }
        if (rebuilt != GONE) {
            return rebuilt;
        }
        Object substitute = parts.substitute(node);
        return substitute == null ? GONE : substitute;
    }

    private Object container(Object value) {
        Object held = parts.held(value);
        if (held != null) {
            Object inner = value(held);
            return inner == GONE ? GONE : inner == held ? value : parts.hold(inner);
        }
        if (value instanceof List<?> list) {
            return list(list);
        }
        if (value instanceof Map<?, ?> map) {
            return map(map);
        }
        if (value instanceof Optional<?> optional && optional.isPresent()) {
            Object inner = value(optional.get());
            return inner == GONE ? Optional.empty() : inner == optional.get() ? value : Optional.of(inner);
        }
        return value instanceof Record record ? record(record) : value;
    }

    private Object list(List<?> list) {
        List<Object> kept = new ArrayList<>(list.size());
        boolean changed = false;
        for (Object element : list) {
            Object result = value(element);
            changed |= result != element;
            if (result != GONE) {
                kept.add(result);
            }
        }
        return changed ? List.copyOf(kept) : list;
    }

    private Object map(Map<?, ?> map) {
        Map<Object, Object> kept = new LinkedHashMap<>();
        boolean changed = false;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Object result = value(entry.getValue());
            changed |= result != entry.getValue();
            if (result != GONE) {
                kept.put(entry.getKey(), result);
            }
        }
        return changed ? kept : map;
    }

    private Object record(Record record) {
        RecordComponent[] components = record.getClass().getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        boolean changed = false;
        try {
            for (int index = 0; index < components.length; index++) {
                types[index] = components[index].getType();
                components[index].getAccessor().setAccessible(true);
                Object before = components[index].getAccessor().invoke(record);
                values[index] = types[index].isPrimitive() ? before : value(before);
                if (values[index] == GONE) {
                    return GONE;
                }
                changed |= values[index] != before;
            }
            if (!changed) {
                return record;
            }
            Constructor<?> constructor = record.getClass().getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        } catch (InvocationTargetException refused) {
            if (refused.getCause() instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            return record;
        } catch (ReflectiveOperationException | RuntimeException refused) {
            return record;
        }
    }
}
