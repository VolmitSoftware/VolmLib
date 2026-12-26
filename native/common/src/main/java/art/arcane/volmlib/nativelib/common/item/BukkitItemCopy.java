package art.arcane.volmlib.nativelib.common.item;

import net.minecraft.world.item.ItemStack;
import org.bukkit.craftbukkit.inventory.CraftItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/** CraftItemStack.asBukkitCopy takes an ItemInstance on newer Paper, an ItemStack on Spigot, CraftBukkit and older Paper. */
public final class BukkitItemCopy {
    private static final MethodHandle COPY = find(CraftItemStack.class);

    private BukkitItemCopy() {
    }

    public static org.bukkit.inventory.ItemStack of(ItemStack item) {
        try {
            return (org.bukkit.inventory.ItemStack) COPY.invokeExact(item);
        } catch (RuntimeException | Error failed) {
            throw failed;
        } catch (Throwable failed) {
            throw new IllegalStateException("Unable to copy the item.", failed);
        }
    }

    static MethodHandle find(Class<?> craftItemStack) {
        for (Method method : craftItemStack.getMethods()) {
            if (method.getName().equals("asBukkitCopy") && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isAssignableFrom(ItemStack.class)) {
                try {
                    return MethodHandles.publicLookup().unreflect(method)
                            .asType(MethodType.methodType(org.bukkit.inventory.ItemStack.class, ItemStack.class));
                } catch (IllegalAccessException denied) {
                    throw new IllegalStateException("Unable to use " + method + ".", denied);
                }
            }
        }
        throw new IllegalStateException(craftItemStack.getName() + " has no asBukkitCopy for an item stack.");
    }
}
