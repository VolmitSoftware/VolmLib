package art.arcane.volmlib.util.noise;

import org.junit.Test;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ScratchPoolTest {
    @Test
    public void sequentialLeasesOnOneThreadReuseOneInstance() {
        AtomicInteger created = new AtomicInteger();
        ScratchPool<Item> pool = new ScratchPool<>(() -> new Item(created));
        Item first = pool.acquire();
        first.release();
        for (int lease = 0; lease < 10_000; lease++) {
            Item item = pool.acquire();
            assertSame(first, item);
            item.release();
        }
        assertEquals(1, created.get());
    }

    @Test
    public void heldLeasesNeverShareAnInstance() {
        AtomicInteger created = new AtomicInteger();
        ScratchPool<Item> pool = new ScratchPool<>(() -> new Item(created));
        Item outer = pool.acquire();
        Item inner = pool.acquire();
        assertNotSame(outer, inner);
        inner.release();
        outer.release();
        assertEquals(2, created.get());
    }

    @Test(timeout = 60000L)
    public void instanceCountFollowsPeakConcurrencyNotThreadCount() throws Exception {
        AtomicInteger created = new AtomicInteger();
        ScratchPool<Item> pool = new ScratchPool<>(() -> new Item(created));
        for (int concurrency : new int[]{4, 16, 64}) {
            Map<Item, Boolean> leased = holdConcurrently(pool, concurrency);
            assertEquals(concurrency, leased.size());
            assertEquals(concurrency, created.get());
        }
        for (int round = 0; round < 32; round++) {
            holdConcurrently(pool, 8);
        }
        runSequentialThreads(pool, 128);
        assertEquals(64, created.get());
    }

    @Test(timeout = 120000L)
    public void idleInstancesAreReclaimedAndLeasedInstancesSurvive() throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
        command.add("-Xmx64m");
        command.add("-XX:SoftRefLRUPolicyMSPerMB=0");
        command.add("-cp");
        command.add(System.getProperty("volmlib.test.runtimeClasspath", System.getProperty("java.class.path")));
        command.add(ReclaimProbe.class.getName());
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        assertTrue("Probe timed out", process.waitFor(100L, TimeUnit.SECONDS));
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(output, 0, process.exitValue());
    }

    private static Map<Item, Boolean> holdConcurrently(ScratchPool<Item> pool, int concurrency) throws Exception {
        Map<Item, Boolean> leased = new IdentityHashMap<>();
        CyclicBarrier holding = new CyclicBarrier(concurrency + 1);
        CountDownLatch release = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>(concurrency);
        List<Item> items = Collections.synchronizedList(new ArrayList<>());
        for (int thread = 0; thread < concurrency; thread++) {
            Thread worker = new Thread(() -> {
                Item item = pool.acquire();
                items.add(item);
                try {
                    holding.await();
                    release.await();
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                } finally {
                    item.release();
                }
            });
            worker.start();
            threads.add(worker);
        }
        holding.await(30L, TimeUnit.SECONDS);
        for (Item item : items) {
            leased.put(item, Boolean.TRUE);
        }
        release.countDown();
        for (Thread worker : threads) {
            worker.join();
        }
        return leased;
    }

    private static void runSequentialThreads(ScratchPool<Item> pool, int count) throws InterruptedException {
        for (int thread = 0; thread < count; thread++) {
            Thread worker = new Thread(() -> pool.acquire().release());
            worker.start();
            worker.join();
        }
    }

    static final class Item extends ScratchPool.Lease {
        Item(AtomicInteger created) {
            created.incrementAndGet();
        }
    }

    public static final class ReclaimProbe {
        public static void main(String[] args) throws Exception {
            AtomicInteger created = new AtomicInteger();
            ScratchPool<Item> pool = new ScratchPool<>(() -> new Item(created));
            Item held = pool.acquire();
            Item idle = pool.acquire();
            idle.release();
            WeakReference<Item> heldReference = new WeakReference<>(held);
            WeakReference<Item> idleReference = new WeakReference<>(idle);
            idle = null;
            for (int attempt = 0; attempt < 20 && idleReference.get() != null; attempt++) {
                System.gc();
                Thread.sleep(20L);
            }
            assertNull("idle scratch survived collection", idleReference.get());
            assertSame("leased scratch was reclaimed", held, heldReference.get());
            Item replacement = pool.acquire();
            assertNotSame(held, replacement);
            assertEquals(3, created.get());
            replacement.release();
            held.release();
            System.out.println("reclaimed");
        }
    }
}
