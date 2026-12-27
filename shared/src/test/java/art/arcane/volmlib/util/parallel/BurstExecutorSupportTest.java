package art.arcane.volmlib.util.parallel;

import org.junit.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class BurstExecutorSupportTest {
    @Test
    public void completeRunsEveryQueuedTaskBeforeReturning() {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        AtomicInteger completed = new AtomicInteger();
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(executor, 2);
            burst.queue(completed::incrementAndGet);
            burst.queue(completed::incrementAndGet);

            burst.complete();

            assertEquals(2, completed.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void completeWaitsThroughInterruptionAndRestoresInterruptStatus() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch helperStarted = new CountDownLatch(1);
        CountDownLatch allowTaskCompletion = new CountDownLatch(1);
        AtomicBoolean taskCompleted = new AtomicBoolean();
        AtomicBoolean completeReturned = new AtomicBoolean();
        AtomicBoolean interruptRestored = new AtomicBoolean();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        try {
            Thread completionThread = new Thread(() -> {
                BurstExecutorSupport burst = new BurstExecutorSupport(executor, 2, errors::add);
                burst.queue(() -> awaitUninterruptibly(helperStarted));
                burst.queue(() -> {
                    helperStarted.countDown();
                    awaitUninterruptibly(allowTaskCompletion);
                    taskCompleted.set(true);
                });
                Thread.currentThread().interrupt();
                burst.complete();
                interruptRestored.set(Thread.currentThread().isInterrupted());
                completeReturned.set(true);
            }, "burst-complete-test");
            completionThread.start();
            assertTrue(helperStarted.await(5L, TimeUnit.SECONDS));
            completionThread.join(100L);

            assertTrue(completionThread.isAlive());
            assertFalse(completeReturned.get());
            allowTaskCompletion.countDown();
            completionThread.join(1_000L);

            assertFalse(completionThread.isAlive());
            assertTrue(taskCompleted.get());
            assertTrue(completeReturned.get());
            assertTrue(interruptRestored.get());
            assertTrue(errors.isEmpty());
        } finally {
            allowTaskCompletion.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    public void aSingleTaskNeverLeavesTheCaller() {
        AtomicInteger handedOver = new AtomicInteger();
        ExecutorService executor = countingExecutor(handedOver);
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(executor, 1);
            burst.queue(() -> threads.add(Thread.currentThread()));

            burst.complete();

            assertEquals(Set.of(Thread.currentThread()), threads);
            assertEquals(0, handedOver.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void queuedTasksStartWithComplete() {
        AtomicInteger handedOver = new AtomicInteger();
        ExecutorService executor = countingExecutor(handedOver);
        AtomicInteger completed = new AtomicInteger();
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(executor, 2);
            burst.queue(List.of(completed::incrementAndGet, completed::incrementAndGet));
            assertEquals(0, handedOver.get());
            assertEquals(0, completed.get());

            burst.complete();
            burst.complete();

            assertEquals(2, completed.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void idleWorkersAllJoinTheCaller() {
        int parallelism = 4;
        ForkJoinPool pool = new ForkJoinPool(parallelism);
        CountDownLatch everyoneRuns = new CountDownLatch(parallelism + 1);
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(pool, parallelism + 1);
            for (int index = 0; index <= parallelism; index++) {
                burst.queue(() -> {
                    threads.add(Thread.currentThread());
                    everyoneRuns.countDown();
                    awaitUninterruptibly(everyoneRuns);
                });
            }

            burst.complete();

            assertEquals(parallelism + 1, threads.size());
            assertTrue(threads.contains(Thread.currentThread()));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void aWorkerThatCompletesABurstWaitsOnlyForStartedTasks() throws Exception {
        ForkJoinPool pool = new ForkJoinPool(1);
        AtomicInteger completed = new AtomicInteger();
        try {
            pool.submit(() -> {
                BurstExecutorSupport burst = new BurstExecutorSupport(pool, 3);
                for (int index = 0; index < 3; index++) {
                    burst.queue(completed::incrementAndGet);
                }
                burst.complete();
            }).get(5L, TimeUnit.SECONDS);

            assertEquals(3, completed.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    public void aShutDownExecutorLeavesEveryTaskToTheCaller() {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        executor.shutdownNow();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        AtomicInteger completed = new AtomicInteger();
        BurstExecutorSupport burst = new BurstExecutorSupport(executor, 3, errors::add);
        for (int index = 0; index < 3; index++) {
            burst.queue(() -> {
                threads.add(Thread.currentThread());
                completed.incrementAndGet();
            });
        }

        burst.complete();

        assertEquals(3, completed.get());
        assertEquals(Set.of(Thread.currentThread()), threads);
        assertTrue(errors.isEmpty());
    }

    @Test
    public void withoutMulticoreATaskRunsAndFailsWhereItIsQueued() {
        AtomicInteger handedOver = new AtomicInteger();
        ExecutorService executor = countingExecutor(handedOver);
        IllegalStateException failure = new IllegalStateException("failure");
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(executor, 2);
            burst.setMulticore(false);

            assertSame(failure, assertThrows(IllegalStateException.class, () -> burst.queue(() -> {
                throw failure;
            })));
            burst.complete();

            assertEquals(0, handedOver.get());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void completeReportsTheFailureOfATaskAHelperRan() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        CountDownLatch helperStarted = new CountDownLatch(1);
        IllegalStateException failure = new IllegalStateException("failure");
        try {
            BurstExecutorSupport burst = new BurstExecutorSupport(executor, 2, errors::add);
            burst.queue(() -> awaitUninterruptibly(helperStarted));
            burst.queue(() -> {
                helperStarted.countDown();
                throw failure;
            });

            burst.complete();

            assertEquals(1, errors.size());
            assertTrue(errors.get(0) instanceof ExecutionException);
            assertSame(failure, errors.get(0).getCause());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void aBusyPoolIsHandedNoMoreThanItHasWorkers() throws Exception {
        ForkJoinPool pool = new ForkJoinPool(1);
        CountDownLatch workerBusy = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        Set<Thread> threads = ConcurrentHashMap.newKeySet();
        AtomicInteger completed = new AtomicInteger();
        try {
            pool.execute(() -> {
                workerBusy.countDown();
                awaitUninterruptibly(releaseWorker);
            });
            assertTrue(workerBusy.await(5L, TimeUnit.SECONDS));
            Thread caller = Thread.currentThread();
            BurstExecutorSupport burst = new BurstExecutorSupport(pool, 3);
            for (int index = 0; index < 3; index++) {
                burst.queue(() -> {
                    threads.add(Thread.currentThread());
                    completed.incrementAndGet();
                });
            }

            burst.complete();

            assertEquals(3, completed.get());
            assertEquals(Set.of(caller), threads);
            assertEquals(1L, pool.getQueuedSubmissionCount());
            assertEquals(1L, releaseWorker.getCount());
        } finally {
            releaseWorker.countDown();
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void everyTaskRunsExactlyOnceWhenTheCallerAndThePoolShareTheBurst() {
        ForkJoinPool pool = new ForkJoinPool(3);
        int taskCount = 2000;
        AtomicIntegerArray runs = new AtomicIntegerArray(taskCount);
        try {
            for (int round = 0; round < 20; round++) {
                BurstExecutorSupport burst = new BurstExecutorSupport(pool, taskCount / 20);
                for (int index = round * (taskCount / 20); index < (round + 1) * (taskCount / 20); index++) {
                    int task = index;
                    burst.queue(() -> runs.incrementAndGet(task));
                }
                burst.complete();
            }
        } finally {
            pool.shutdownNow();
        }
        for (int index = 0; index < taskCount; index++) {
            assertEquals(1, runs.get(index));
        }
    }

    @Test(timeout = 10000)
    public void callerRunTaskFailureIsReportedLikeAPoolFailure() throws Exception {
        ForkJoinPool pool = new ForkJoinPool(1);
        CountDownLatch workerBusy = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        IllegalStateException failure = new IllegalStateException("caller-run failure");
        try {
            pool.execute(() -> {
                workerBusy.countDown();
                awaitUninterruptibly(releaseWorker);
            });
            assertTrue(workerBusy.await(5L, TimeUnit.SECONDS));
            BurstExecutorSupport burst = new BurstExecutorSupport(pool, 1, errors::add);
            burst.queue(() -> {
                throw failure;
            });

            burst.complete();

            assertEquals(1, errors.size());
            assertTrue(errors.get(0) instanceof ExecutionException);
            assertSame(failure, errors.get(0).getCause());
        } finally {
            releaseWorker.countDown();
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void callerRunTasksDoNotSeeTheCallersInterruptAndItIsRestored() throws Exception {
        ForkJoinPool pool = new ForkJoinPool(1);
        CountDownLatch workerBusy = new CountDownLatch(1);
        CountDownLatch releaseWorker = new CountDownLatch(1);
        AtomicBoolean taskSawInterrupt = new AtomicBoolean(true);
        try {
            pool.execute(() -> {
                workerBusy.countDown();
                awaitUninterruptibly(releaseWorker);
            });
            assertTrue(workerBusy.await(5L, TimeUnit.SECONDS));
            CompletableFuture<Boolean> restored = new CompletableFuture<>();
            Thread completion = new Thread(() -> {
                BurstExecutorSupport burst = new BurstExecutorSupport(pool, 1);
                burst.queue(() -> taskSawInterrupt.set(Thread.currentThread().isInterrupted()));
                Thread.currentThread().interrupt();
                burst.complete();
                restored.complete(Thread.currentThread().isInterrupted());
            }, "burst-help-interrupt-test");
            completion.start();

            assertTrue(restored.get(5L, TimeUnit.SECONDS));
            assertFalse(taskSawInterrupt.get());
        } finally {
            releaseWorker.countDown();
            pool.shutdownNow();
        }
    }

    @Test(timeout = 10000)
    public void runAllThrowsTheFirstFailureOnceEveryTaskIsDone() {
        ForkJoinPool pool = new ForkJoinPool(2);
        CountDownLatch helperStarted = new CountDownLatch(1);
        CountDownLatch callerFailed = new CountDownLatch(1);
        IllegalStateException first = new IllegalStateException("first");
        IllegalStateException second = new IllegalStateException("second");
        AtomicInteger completed = new AtomicInteger();
        try {
            Runnable failing = () -> {
                awaitUninterruptibly(helperStarted);
                CompletableFuture.runAsync(callerFailed::countDown, CompletableFuture.delayedExecutor(50L, TimeUnit.MILLISECONDS));
                throw first;
            };
            Runnable failingLater = () -> {
                helperStarted.countDown();
                awaitUninterruptibly(callerFailed);
                throw second;
            };

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> BurstExecutorSupport.runAll(pool, List.of(failing, failingLater, completed::incrementAndGet)));

            assertSame(first, thrown);
            assertEquals(List.of(second), List.of(thrown.getSuppressed()));
            assertEquals(1, completed.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private static ExecutorService countingExecutor(AtomicInteger handedOver) {
        return new ThreadPoolExecutor(2, 2, 0L, TimeUnit.SECONDS, new LinkedBlockingQueue<>()) {
            @Override
            public void execute(Runnable command) {
                handedOver.incrementAndGet();
                super.execute(command);
            }
        };
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        boolean interrupted = false;
        while (true) {
            try {
                latch.await();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
