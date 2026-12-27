package art.arcane.volmlib.nativelib.common.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeWorldClock;
import org.bukkit.World;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.OptionalLong;

public final class RuntimeWorldClock implements NativeWorldClock {
    public boolean hasMutableClock(World world) throws ReflectiveOperationException {
        Object handle = invokeNoArg(world, "getHandle");
        if (handle == null) {
            return false;
        }

        Object dimensionTypeHolder = invokeNoArg(handle, "dimensionTypeRegistration");
        Object dimensionType = unwrapDimensionType(dimensionTypeHolder);
        if (dimensionType == null) {
            return false;
        }

        return !dimensionTypeHasFixedTime(dimensionType);
    }

    private static boolean dimensionTypeHasFixedTime(Object dimensionType) throws ReflectiveOperationException {
        Object fixedTimeFlag;
        try {
            fixedTimeFlag = invokeNoArg(dimensionType, "hasFixedTime");
        } catch (NoSuchMethodException ignored) {
            Object fixedTime = invokeNoArg(dimensionType, "fixedTime");
            if (fixedTime instanceof OptionalLong optionalLong) {
                return optionalLong.isPresent();
            }
            if (fixedTime instanceof Optional<?> optional) {
                return optional.isPresent();
            }
            return false;
        }

        return fixedTimeFlag instanceof Boolean && (Boolean) fixedTimeFlag;
    }

    private static Object unwrapDimensionType(Object dimensionTypeHolder) throws ReflectiveOperationException {
        if (dimensionTypeHolder == null) {
            return null;
        }

        Class<?> holderClass = dimensionTypeHolder.getClass();
        if (holderClass.getName().startsWith("net.minecraft.world.level.dimension.")) {
            return dimensionTypeHolder;
        }

        Method valueMethod = holderClass.getMethod("value");
        return valueMethod.invoke(dimensionTypeHolder);
    }

    private static Object invokeNoArg(Object instance, String methodName) throws ReflectiveOperationException {
        Method method = instance.getClass().getMethod(methodName);
        return method.invoke(instance);
    }

}
