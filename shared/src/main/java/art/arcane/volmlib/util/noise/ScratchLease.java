package art.arcane.volmlib.util.noise;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** An object of a {@link ScratchPool}, held by one user at a time. */
abstract class ScratchLease {
    private static final VarHandle LEASED;

    static {
        try {
            LEASED = MethodHandles.lookup().findVarHandle(ScratchLease.class, "leased", int.class);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private volatile int leased;

    final boolean tryLease() {
        return leased == 0 && LEASED.compareAndSet(this, 0, 1);
    }

    final void release() {
        LEASED.setRelease(this, 0);
    }
}
