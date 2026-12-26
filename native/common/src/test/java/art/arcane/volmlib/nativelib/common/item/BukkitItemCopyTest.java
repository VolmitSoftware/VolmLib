package art.arcane.volmlib.nativelib.common.item;

import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStackTemplate;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.invoke.MethodHandle;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class BukkitItemCopyTest {
    private static final ItemStack COPIED = Mockito.mock(ItemStack.class);
    private static final ItemStack WRONG = Mockito.mock(ItemStack.class);

    @Test
    public void findsTheMethodOfSpigotThatTakesAnItemStack() throws Throwable {
        assertSame(COPIED, copy(BukkitItemCopy.find(Spigot.class)));
    }

    @Test
    public void findsTheMethodOfPaperThatTakesAnItemInstance() throws Throwable {
        assertSame(COPIED, copy(BukkitItemCopy.find(Paper.class)));
    }

    @Test
    public void skipsTheOverloadForTemplates() throws Throwable {
        assertSame(COPIED, copy(BukkitItemCopy.find(PaperWithTemplates.class)));
    }

    @Test
    public void failsWhenTheServerHasNoSuchMethod() {
        assertThrows(IllegalStateException.class, () -> BukkitItemCopy.find(Object.class));
    }

    private static ItemStack copy(MethodHandle copy) throws Throwable {
        return (ItemStack) copy.invokeExact((net.minecraft.world.item.ItemStack) null);
    }

    public static final class Spigot {
        public static ItemStack asBukkitCopy(net.minecraft.world.item.ItemStack item) {
            return COPIED;
        }
    }

    public static final class Paper {
        public static ItemStack asBukkitCopy(ItemInstance item) {
            return COPIED;
        }
    }

    public static final class PaperWithTemplates {
        public static ItemStack asBukkitCopy(ItemStackTemplate item) {
            return WRONG;
        }

        public static ItemStack asBukkitCopy(net.minecraft.world.item.ItemStack item) {
            return COPIED;
        }
    }
}
