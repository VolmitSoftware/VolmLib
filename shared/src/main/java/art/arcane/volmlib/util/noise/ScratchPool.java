package art.arcane.volmlib.util.noise;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.ref.SoftReference;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Supplier;

/**
 * Scratch objects leased for one unit of work instead of owned by a thread. An instance is created only when every
 * pooled instance is leased, so the pool grows to the peak number of concurrent leases, not to the number of threads.
 * Idle instances are held softly and reclaimed under heap pressure. A thread retries the slot it leased last, so it
 * usually gets the same instance and keeps what that instance memoized.
 */
final class ScratchPool<T extends ScratchPool.Lease> {
    private final Supplier<T> factory;
    private final ThreadLocal<int[]> homes = ThreadLocal.withInitial(() -> new int[1]);
    private volatile AtomicReferenceArray<SoftReference<T>> slots = new AtomicReferenceArray<>(0);

    ScratchPool(Supplier<T> factory) {
        this.factory = Objects.requireNonNull(factory, "scratch factory");
    }

    T acquire() {
        int[] home = homes.get();
        AtomicReferenceArray<SoftReference<T>> table = slots;
        int length = table.length();
        int index = home[0] < length ? home[0] : 0;
        for (int probe = 0; probe < length; probe++) {
            SoftReference<T> reference = table.get(index);
            T scratch = reference == null ? null : reference.get();
            if (scratch != null && scratch.tryLease()) {
                home[0] = index;
                return scratch;
            }
            index = index + 1 == length ? 0 : index + 1;
        }
        return acquireSlow(home);
    }

    private synchronized T acquireSlow(int[] home) {
        AtomicReferenceArray<SoftReference<T>> table = slots;
        int length = table.length();
        int vacant = -1;
        for (int index = 0; index < length; index++) {
            SoftReference<T> reference = table.get(index);
            T scratch = reference == null ? null : reference.get();
            if (scratch == null) {
                if (vacant < 0) {
                    vacant = index;
                }
            } else if (scratch.tryLease()) {
                home[0] = index;
                return scratch;
            }
        }
        if (vacant >= 0) {
            home[0] = vacant;
            return install(table, vacant);
        }
        AtomicReferenceArray<SoftReference<T>> grown = new AtomicReferenceArray<>(length + 1);
        for (int index = 0; index < length; index++) {
            grown.set(index, table.get(index));
        }
        T created = install(grown, length);
        slots = grown;
        home[0] = length;
        return created;
    }

    private T install(AtomicReferenceArray<SoftReference<T>> table, int index) {
        T created = Objects.requireNonNull(factory.get(), "scratch");
        created.tryLease();
        table.set(index, new SoftReference<>(created));
        return created;
    }

    abstract static class Lease {
        private static final VarHandle LEASED;

        static {
            try {
                LEASED = MethodHandles.lookup().findVarHandle(Lease.class, "leased", int.class);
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
}
