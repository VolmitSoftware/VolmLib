package art.arcane.volmlib.util.parallel;

import art.arcane.volmlib.util.VolmLog;
import art.arcane.volmlib.util.collection.KList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;

public class MultiBurstSupport implements ExecutorService {
    private static final ExecutorService SAME_THREAD = new SameThreadExecutorService();
    private static final Path LINUX_PERFORMANCE_CPUS = Path.of("/sys/devices/cpu_core/cpus");
    private static final int PERFORMANCE_PROCESSORS = performanceProcessors(
            Runtime.getRuntime().availableProcessors(), detectPerformanceProcessors());

    private final AtomicLong last;
    private final String name;
    private final int priority;
    private final IntSupplier parallelism;
    private final IntUnaryOperator threadCountResolver;
    private final LongSupplier millis;
    private final Consumer<Throwable> errorHandler;
    private final Consumer<String> infoHandler;
    private final Consumer<String> warnHandler;
    private final long shutdownTimeoutMillis;
    private final Object lock = new Object();
    private final AtomicBoolean fallbackWarned = new AtomicBoolean();
    private volatile ExecutorService service;
    private volatile boolean closed;

    public MultiBurstSupport(String name,
                             int priority,
                             IntSupplier parallelism,
                             IntUnaryOperator threadCountResolver,
                             LongSupplier millis,
                             Consumer<Throwable> errorHandler,
                             Consumer<String> infoHandler,
                             Consumer<String> warnHandler,
                             long shutdownTimeoutMillis) {
        this.name = name;
        this.priority = priority;
        this.parallelism = parallelism;
        this.threadCountResolver = threadCountResolver;
        this.millis = millis;
        this.errorHandler = errorHandler == null
                ? failure -> VolmLog.severe("MultiBurst", "Worker failed in " + name, failure)
                : errorHandler;
        this.infoHandler = infoHandler;
        this.warnHandler = warnHandler;
        this.shutdownTimeoutMillis = shutdownTimeoutMillis;
        this.last = new AtomicLong(millis.getAsLong());
    }

    public static int performanceProcessors() {
        return PERFORMANCE_PROCESSORS;
    }

    static int performanceProcessors(int availableProcessors, int detectedPerformanceProcessors) {
        int available = Math.max(1, availableProcessors);
        if (detectedPerformanceProcessors < 1) {
            return available;
        }
        return Math.min(available, detectedPerformanceProcessors);
    }

    static int countCpuList(String cpuList) {
        if (cpuList == null || cpuList.isBlank()) {
            return 0;
        }
        int count = 0;
        for (String range : cpuList.trim().split(",")) {
            String trimmed = range.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int dash = trimmed.indexOf('-');
            try {
                if (dash < 0) {
                    Integer.parseInt(trimmed);
                    count++;
                } else {
                    int first = Integer.parseInt(trimmed.substring(0, dash).trim());
                    int last = Integer.parseInt(trimmed.substring(dash + 1).trim());
                    if (last < first) {
                        return 0;
                    }
                    count += last - first + 1;
                }
            } catch (NumberFormatException malformed) {
                return 0;
            }
        }
        return count;
    }

    /** Whether new work would find a worker soon. */
    public boolean canHelp() {
        ExecutorService current = service;
        return !closed && (current == null || canHelp(current));
    }

    /** The workers that run a task now. A worker in a managed wait counts only where the pool cannot spare it. */
    public int activeWorkers() {
        return service instanceof ForkJoinPool pool ? pool.getActiveThreadCount() : 0;
    }

    /**
     * Whether a thread of the executor would get to new work soon. A pool takes as much ahead as it has workers, so one that
     * gets free while the callers are busy finds something to do.
     */
    public static boolean canHelp(ExecutorService executor) {
        if (executor instanceof MultiBurstSupport burst) {
            return burst.canHelp();
        }
        if (executor.isShutdown()) {
            return false;
        }
        return !(executor instanceof ForkJoinPool pool)
                || pool.getQueuedSubmissionCount() + pool.getQueuedTaskCount() < pool.getParallelism();
    }

    protected ExecutorService service() {
        return getService();
    }

    public long getLast() {
        return last.get();
    }

    protected ForkJoinPool createPool(
            int parallelism,
            ForkJoinPool.ForkJoinWorkerThreadFactory factory,
            Thread.UncaughtExceptionHandler handler
    ) {
        return new ForkJoinPool(parallelism, factory, handler, true);
    }

    private ExecutorService getService() {
        last.set(millis.getAsLong());
        if (closed) {
            return fallback();
        }

        if (service != null && !service.isShutdown()) {
            return service;
        }

        synchronized (lock) {
            if (closed) {
                return fallback();
            }

            if (service != null && !service.isShutdown()) {
                return service;
            }

            ClassLoader ownerLoader = getClass().getClassLoader();
            service = createPool(threadCountResolver.applyAsInt(parallelism.getAsInt()),
                    new ForkJoinPool.ForkJoinWorkerThreadFactory() {
                        int m = 0;

                        @Override
                        public ForkJoinWorkerThread newThread(ForkJoinPool pool) {
                            final ForkJoinWorkerThread worker = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                            worker.setPriority(priority);
                            worker.setName(name + " " + ++m);
                            worker.setContextClassLoader(ownerLoader);
                            return worker;
                        }
                    },
                    (t, e) -> this.errorHandler.accept(e));
            return service;
        }
    }

    public void burst(Runnable... r) {
        burst(r.length).queue(r).complete();
    }

    public void burst(boolean multicore, Runnable... r) {
        if (multicore) {
            burst(r);
        } else {
            sync(r);
        }
    }

    public void burst(List<Runnable> r) {
        burst(r.size()).queue(r).complete();
    }

    public void burst(boolean multicore, List<Runnable> r) {
        if (multicore) {
            burst(r);
        } else {
            sync(r);
        }
    }

    private void sync(List<Runnable> r) {
        for (Runnable i : new KList<>(r)) {
            i.run();
        }
    }

    public void sync(Runnable... r) {
        for (Runnable i : r) {
            i.run();
        }
    }

    public void sync(KList<Runnable> r) {
        for (Runnable i : r) {
            i.run();
        }
    }

    public BurstExecutorSupport burst(int estimate) {
        return new BurstExecutorSupport(this, estimate, errorHandler);
    }

    public BurstExecutorSupport burst() {
        return burst(16);
    }

    public BurstExecutorSupport burst(boolean multicore) {
        BurstExecutorSupport b = burst();
        b.setMulticore(multicore);
        return b;
    }

    public <T> Future<T> lazySubmit(Callable<T> o) {
        return getService().submit(o);
    }

    public void lazy(Runnable o) {
        getService().execute(o);
    }

    public Future<?> future(Runnable o) {
        return getService().submit(o);
    }

    public Future<?> complete(Runnable o) {
        return getService().submit(o);
    }

    public <T> Future<T> completeValue(Callable<T> o) {
        return getService().submit(o);
    }

    public <T> CompletableFuture<T> completableFuture(Callable<T> o) {
        CompletableFuture<T> f = new CompletableFuture<>();
        getService().submit(() -> {
            try {
                f.complete(o.call());
            } catch (Exception e) {
                f.completeExceptionally(e);
            }
        });
        return f;
    }

    @Override
    public void shutdown() {
        close();
    }

    @Override
    public List<Runnable> shutdownNow() {
        close();
        return List.of();
    }

    @Override
    public boolean isShutdown() {
        return closed || service == null || service.isShutdown();
    }

    @Override
    public boolean isTerminated() {
        return service == null || service.isTerminated();
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return service == null || service.awaitTermination(timeout, unit);
    }

    @Override
    public void execute(Runnable command) {
        getService().execute(command);
    }

    @Override
    public <T> Future<T> submit(Callable<T> task) {
        return getService().submit(task);
    }

    @Override
    public <T> Future<T> submit(Runnable task, T result) {
        return getService().submit(task, result);
    }

    @Override
    public Future<?> submit(Runnable task) {
        return getService().submit(task);
    }

    @Override
    public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks) throws InterruptedException {
        return getService().invokeAll(tasks);
    }

    @Override
    public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit) throws InterruptedException {
        return getService().invokeAll(tasks, timeout, unit);
    }

    @Override
    public <T> T invokeAny(Collection<? extends Callable<T>> tasks) throws InterruptedException, ExecutionException {
        return getService().invokeAny(tasks);
    }

    @Override
    public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
        return getService().invokeAny(tasks, timeout, unit);
    }

    public void close() {
        ExecutorService current;
        synchronized (lock) {
            closed = true;
            current = service;
        }

        if (current != null) {
            close(current, millis, infoHandler, warnHandler, errorHandler, shutdownTimeoutMillis);
        }
    }

    /**
     * Re-arms a closed burster so the next task rebuilds the pool. Call this from the owning
     * plugin's enable path when a closed burster is reused (hotload / re-enable); without it a
     * closed burster runs everything inline on the caller's thread.
     */
    public void reopen() {
        synchronized (lock) {
            if (!closed) {
                return;
            }

            service = null;
            closed = false;
            fallbackWarned.set(false);
        }
    }

    public boolean isClosed() {
        return closed;
    }

    /**
     * Post-close executor. Stragglers that submit work after {@link #close()} used to silently
     * build a brand new full-size ForkJoinPool that nothing would ever shut down; run them inline
     * instead so no threads leak past shutdown.
     */
    private ExecutorService fallback() {
        if (warnHandler != null && fallbackWarned.compareAndSet(false, true)) {
            warnHandler.accept("Burster " + name + " is closed; running submitted work inline on the calling thread.");
        }

        return SAME_THREAD;
    }

    private static int detectPerformanceProcessors() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("mac")) {
                return macPerformanceProcessors();
            }
            if (os.contains("linux") && Files.isReadable(LINUX_PERFORMANCE_CPUS)) {
                return countCpuList(Files.readString(LINUX_PERFORMANCE_CPUS));
            }
        } catch (IOException | RuntimeException failure) {
            VolmLog.fine("MultiBurst", "Performance core detection failed; sizing pools from every available processor", failure);
            return 0;
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            return 0;
        }
        return 0;
    }

    private static int macPerformanceProcessors() throws IOException, InterruptedException {
        Process process = new ProcessBuilder("sysctl", "-n", "hw.perflevel0.logicalcpu")
                .redirectErrorStream(true)
                .start();
        try {
            if (!process.waitFor(2L, TimeUnit.SECONDS) || process.exitValue() != 0) {
                return 0;
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).trim();
            return output.isEmpty() ? 0 : Integer.parseInt(output);
        } catch (NumberFormatException malformed) {
            return 0;
        } finally {
            process.destroy();
        }
    }

    private static final class SameThreadExecutorService extends AbstractExecutorService {
        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return List.of();
        }

        @Override
        public boolean isShutdown() {
            return true;
        }

        @Override
        public boolean isTerminated() {
            return true;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }

        @Override
        public void execute(Runnable command) {
            command.run();
        }
    }

    public static void close(ExecutorService service,
                             LongSupplier millis,
                             Consumer<String> infoHandler,
                             Consumer<String> warnHandler,
                             Consumer<Throwable> errorHandler,
                             long timeoutMillis) {
        service.shutdown();
        long start = millis.getAsLong();
        try {
            while (!service.awaitTermination(1, TimeUnit.SECONDS)) {
                if (infoHandler != null) {
                    infoHandler.accept("Still waiting to shutdown burster...");
                }

                if (millis.getAsLong() - start > timeoutMillis) {
                    if (warnHandler != null) {
                        warnHandler.accept("Forcing Shutdown...");
                    }

                    try {
                        service.shutdownNow();
                    } catch (Throwable ignored) {
                    }

                    break;
                }
            }
        } catch (Throwable e) {
            if (errorHandler != null) {
                errorHandler.accept(e);
            } else {
                VolmLog.severe("MultiBurst", "Executor shutdown failed", e);
            }
        }
    }
}
