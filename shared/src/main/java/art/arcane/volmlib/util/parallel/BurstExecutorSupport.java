package art.arcane.volmlib.util.parallel;

import art.arcane.volmlib.util.VolmLog;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Collects tasks that {@link #complete()} runs on the calling thread. Workers of the executor join in while it has room for
 * work, so a burst on a busy machine costs no hand-over. The caller only ever waits for tasks that a worker already started.
 */
public class BurstExecutorSupport {
    private final ExecutorService executor;
    private final Consumer<Throwable> errorHandler;
    private final List<Runnable> tasks;
    @Setter
    private boolean multicore = true;

    public BurstExecutorSupport(ExecutorService executor, int burstSizeEstimate) {
        this(executor, burstSizeEstimate, null);
    }

    public BurstExecutorSupport(ExecutorService executor, int burstSizeEstimate, Consumer<Throwable> errorHandler) {
        this.executor = executor;
        this.errorHandler = errorHandler == null
                ? failure -> VolmLog.severe("BurstExecutor", "Burst task failed", failure)
                : errorHandler;
        tasks = new ArrayList<>(burstSizeEstimate);
    }

    /** Runs all of the work like {@link #complete()}, then throws the first failure with the others suppressed. */
    public static void runAll(ExecutorService executor, List<Runnable> work) {
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        new BurstExecutorSupport(executor, work.size(), failure -> failures.add(failure.getCause())).queue(work).complete();
        Throwable first = failures.poll();
        if (first == null) {
            return;
        }
        for (Throwable other : failures) {
            if (other != first) {
                first.addSuppressed(other);
            }
        }
        if (first instanceof Error error) {
            throw error;
        }
        throw first instanceof RuntimeException runtime ? runtime : new IllegalStateException(first);
    }

    /** Without multicore the task runs right here and its failure is thrown. */
    public void queue(Runnable task) {
        if (multicore) {
            tasks.add(task);
        } else {
            task.run();
        }
    }

    public BurstExecutorSupport queue(List<Runnable> tasks) {
        tasks.forEach(this::queue);
        return this;
    }

    public BurstExecutorSupport queue(Runnable[] tasks) {
        return queue(List.of(tasks));
    }

    public void complete() {
        if (tasks.isEmpty()) {
            return;
        }
        Burst burst = new Burst(tasks.toArray(new Runnable[0]));
        tasks.clear();
        boolean interrupted = Thread.interrupted();
        try {
            burst.run();
            while (!burst.isReleasable()) {
                try {
                    ForkJoinPool.managedBlock(burst);
                } catch (InterruptedException interruption) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private final class Burst implements Runnable, ForkJoinPool.ManagedBlocker {
        private final Runnable[] tasks;
        private final AtomicInteger next = new AtomicInteger();
        private final CountDownLatch unfinished;

        private Burst(Runnable[] tasks) {
            this.tasks = tasks;
            unfinished = new CountDownLatch(tasks.length);
        }

        @Override
        public void run() {
            int task = next.getAndIncrement();
            while (task < tasks.length) {
                if (task + 1 < tasks.length && MultiBurstSupport.canHelp(executor)) {
                    callHelper();
                }
                try {
                    tasks[task].run();
                } catch (Throwable failure) {
                    errorHandler.accept(new ExecutionException(failure));
                } finally {
                    unfinished.countDown();
                }
                task = next.getAndIncrement();
            }
        }

        private void callHelper() {
            try {
                executor.execute(this);
            } catch (RejectedExecutionException closed) {
                // The threads that are here do the work.
            }
        }

        @Override
        public boolean block() throws InterruptedException {
            unfinished.await();
            return true;
        }

        @Override
        public boolean isReleasable() {
            return unfinished.getCount() == 0;
        }
    }
}
