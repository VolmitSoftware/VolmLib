package art.arcane.volmlib.util.hotload;

import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.annotations.SerializedName;
import art.arcane.volmlib.util.VolmLog;
import art.arcane.volmlib.util.io.FileStamp;
import art.arcane.volmlib.util.io.FileWatcher;
import art.arcane.volmlib.util.io.FolderWatcher;
import art.arcane.volmlib.util.localization.LanguageDirectory;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Shared support for config hotloading workflows used across plugins.
 * The host plugin remains responsible for applying file-specific reload behavior.
 */
public class ConfigHotloadEngine {
    public static final String MISSING = "<missing>";
    public static final String REMOVED = "<removed>";
    /** Walking whole folder trees costs far more than checking the known files, so it is only a safety net. */
    public static final long DEFAULT_FULL_WATCH_SCAN_WINDOW_MS = 60_000L;
    public static final long DEFAULT_SIGNATURE_SCAN_WINDOW_MS = 5_000L;
    public static final long DEFAULT_HOTLOAD_COOLDOWN_MS = 3_000L;
    /** Language files are watched too, so the largest file read matches the language file limit. */
    private static final long MAX_CONFIG_FILE_BYTES = LanguageDirectory.MAXIMUM_BYTES;
    private static final long RECONCILIATION_TIME_BUDGET_NANOS = TimeUnit.MILLISECONDS.toNanos(10L);
    /** Matches no real signature, so the next check offers the file again. */
    private static final String UNRESOLVED = "unresolved";

    private final Predicate<File> managedConfigFilePredicate;
    private final Supplier<? extends Collection<File>> knownFilesSupplier;
    private final Function<File, String> fileReader;
    private final UnaryOperator<String> normalizer;
    private final long fullWatchScanWindowMs;
    private final long signatureScanWindowMs;
    private final LongSupplier clock;

    private final Object watcherStateLock = new Object();
    private final List<WatchedFile> fileWatchers = new ArrayList<>();
    private final List<WatchedDirectory> directoryWatchers = new ArrayList<>();
    private final Map<WatchKey, WatchedDirectory> directoryWatchKeys = new HashMap<>();
    private final Map<String, WatchKey> directoryWatchKeysByPath = new HashMap<>();
    private final Map<String, String> knownSignatures = new ConcurrentHashMap<>();
    private final Map<String, String> knownContents = new ConcurrentHashMap<>();
    private final Map<String, String> handledNullContentSignatures = new ConcurrentHashMap<>();
    private final Map<String, FileState> rejectedApplies = new ConcurrentHashMap<>();
    private final Map<String, FileState> pendingStates = new HashMap<>();
    private final Map<String, Long> pendingSinceNanos = new HashMap<>();
    private final Map<String, StableContentSnapshot> queuedTouchedSnapshots = new HashMap<>();
    private final Map<String, Long> selfWriteRevisions = new HashMap<>();
    private final Map<String, Object> applicationLocks = new ConcurrentHashMap<>();
    private final Set<String> signatureReconciliationSeenPaths = new HashSet<>();

    private WatchService directoryWatchService;
    private List<File> signatureReconciliationFiles = List.of();
    private int signatureReconciliationIndex;
    private int fullWatchScanEveryPolls = 1;
    private int fullWatchScanCountdown = 0;
    private int signatureScanEveryPolls = 1;
    private int signatureScanCountdown = 0;
    private boolean suppressDirectoryEventDelivery;
    private boolean signatureReconciliationInProgress;
    private boolean contentCheckRequired;
    private boolean comparingAllContents;
    private long reconciliationStartedMillis;
    private long previousReconciliationStartedMillis;
    private long hotloadCooldownNanos = TimeUnit.MILLISECONDS.toNanos(DEFAULT_HOTLOAD_COOLDOWN_MS);
    private long lastTouchedEmissionNanos;
    private boolean emittedTouchedFiles;

    public ConfigHotloadEngine(Predicate<File> managedConfigFilePredicate,
                               Supplier<? extends Collection<File>> knownFilesSupplier,
                               Function<File, String> fileReader,
                               UnaryOperator<String> normalizer) {
        this(
                managedConfigFilePredicate,
                knownFilesSupplier,
                fileReader,
                normalizer,
                DEFAULT_FULL_WATCH_SCAN_WINDOW_MS,
                DEFAULT_SIGNATURE_SCAN_WINDOW_MS
        );
    }

    public ConfigHotloadEngine(Predicate<File> managedConfigFilePredicate,
                               Supplier<? extends Collection<File>> knownFilesSupplier,
                               Function<File, String> fileReader,
                               UnaryOperator<String> normalizer,
                               long fullWatchScanWindowMs,
                               long signatureScanWindowMs) {
        this(
                managedConfigFilePredicate,
                knownFilesSupplier,
                fileReader,
                normalizer,
                fullWatchScanWindowMs,
                signatureScanWindowMs,
                System::nanoTime
        );
    }

    public ConfigHotloadEngine(Predicate<File> managedConfigFilePredicate,
                               Supplier<? extends Collection<File>> knownFilesSupplier,
                               Function<File, String> fileReader,
                               UnaryOperator<String> normalizer,
                               long fullWatchScanWindowMs,
                               long signatureScanWindowMs,
                               LongSupplier clock) {
        this.managedConfigFilePredicate = Objects.requireNonNull(managedConfigFilePredicate, "managedConfigFilePredicate");
        this.knownFilesSupplier = Objects.requireNonNull(knownFilesSupplier, "knownFilesSupplier");
        this.fileReader = Objects.requireNonNull(fileReader, "fileReader");
        this.normalizer = Objects.requireNonNull(normalizer, "normalizer");
        this.fullWatchScanWindowMs = Math.max(100L, fullWatchScanWindowMs);
        this.signatureScanWindowMs = Math.max(100L, signatureScanWindowMs);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void configure(long pollIntervalMs,
                          long hotloadCooldownMs,
                          Collection<File> watchedFiles,
                          Collection<File> watchedDirectories) {
        synchronized (watcherStateLock) {
            configureWatcherState(pollIntervalMs, hotloadCooldownMs, watchedFiles, watchedDirectories);
        }
    }

    public void clear() {
        synchronized (watcherStateLock) {
            clearWatcherState();
        }
    }

    public Set<File> pollTouchedFiles() {
        Set<StableContentSnapshot> snapshots = pollTouchedSnapshots();
        Set<File> files = new HashSet<>(snapshots.size());
        for (StableContentSnapshot snapshot : snapshots) {
            files.add(snapshot.file());
        }
        return files;
    }

    public Set<StableContentSnapshot> pollTouchedSnapshots() {
        synchronized (watcherStateLock) {
            return pollTouchedSnapshotsLocked();
        }
    }

    public void noteSelfWrite(File file, String rawContent) {
        if (file == null || !managedConfigFilePredicate.test(file)) {
            return;
        }

        synchronized (applicationLock(file)) {
            synchronized (watcherStateLock) {
                updateKnownSnapshot(file, normalize(rawContent));
                String path = file.getAbsolutePath();
                selfWriteRevisions.merge(path, 1L, Long::sum);
                pendingStates.remove(path);
                pendingSinceNanos.remove(path);
                queuedTouchedSnapshots.remove(path);
            }
        }
    }

    public <T> T write(File file, FileWrite<T> writer) throws Exception {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(writer, "writer");
        synchronized (applicationLock(file)) {
            Written<T> written = Objects.requireNonNull(writer.write(), "written");
            noteSelfWrite(file, written.content());
            return written.value();
        }
    }

    public void updateTiming(long pollIntervalMs, long hotloadCooldownMs) {
        synchronized (watcherStateLock) {
            updateTimingLocked(pollIntervalMs, hotloadCooldownMs);
        }
    }

    public boolean processFileChange(File file,
                                     Function<File, Boolean> applyChange,
                                     Consumer<ContentDelta> onApplied) {
        if (file == null || !managedConfigFilePredicate.test(file)) {
            return false;
        }

        StableContentSnapshot snapshot;
        synchronized (watcherStateLock) {
            String appliedSignature = signature(file);
            String failure = oversizeFailure(file);
            String now = failure == null ? normalize(fileReader.apply(file)) : null;
            snapshot = new StableContentSnapshot(file, appliedSignature, now, failure, selfWriteRevision(file));
        }
        return processSnapshotChange(snapshot, ignored -> applyChange.apply(file), onApplied);
    }

    public boolean processSnapshotChange(StableContentSnapshot snapshot,
                                         Function<StableContentSnapshot, Boolean> applyChange,
                                         Consumer<ContentDelta> onApplied) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(applyChange, "applyChange");
        synchronized (applicationLock(snapshot.file())) {
            return processSnapshotChangeLocked(snapshot, applyChange, onApplied);
        }
    }

    public void retrySnapshot(StableContentSnapshot snapshot) {
        processSnapshotChange(snapshot, ignored -> {
            throw new RetryLaterException();
        }, null);
    }

    private boolean processSnapshotChangeLocked(StableContentSnapshot snapshot,
                                                Function<StableContentSnapshot, Boolean> applyChange,
                                                Consumer<ContentDelta> onApplied) {
        File file = snapshot.file();
        if (!managedConfigFilePredicate.test(file)) {
            return false;
        }

        String path = file.getAbsolutePath();
        String before;
        synchronized (watcherStateLock) {
            if (snapshot.selfWriteRevision() != selfWriteRevision(file)) {
                return false;
            }
            before = knownContents.get(path);
        }
        String now = snapshot.normalizedContent();
        if (now == null && Objects.equals(handledNullContentSignatures.get(path), snapshot.signature())) {
            knownSignatures.put(path, snapshot.signature());
            return false;
        }
        if (now != null && Objects.equals(before, now)) {
            updateKnownSnapshot(file, snapshot.signature(), now);
            return false;
        }

        boolean applied;
        try {
            applied = snapshot.failure() == null && Boolean.TRUE.equals(applyChange.apply(snapshot));
        } catch (RetryLaterException deferred) {
            FileState afterDeferral = state(file);
            synchronized (watcherStateLock) {
                if (snapshot.selfWriteRevision() == selfWriteRevision(file)) {
                    knownSignatures.put(path, snapshot.signature());
                    queueRetryLocked(snapshot, afterDeferral);
                    recordApplyCompletionLocked();
                }
            }
            return false;
        } catch (RuntimeException failure) {
            FileState afterFailure = state(file);
            synchronized (watcherStateLock) {
                if (snapshot.selfWriteRevision() == selfWriteRevision(file)) {
                    recordRejectedSnapshot(path, snapshot);
                    queueAfterSnapshotApplyLocked(snapshot, afterFailure, false);
                    recordApplyCompletionLocked();
                }
            }
            throw failure;
        }
        FileState after = state(file);
        synchronized (watcherStateLock) {
            if (snapshot.selfWriteRevision() != selfWriteRevision(file)) {
                return false;
            }
            if (applied) {
                updateKnownSnapshot(file, snapshot.signature(), now);
                for (String rejected : rejectedApplies.keySet()) {
                    knownSignatures.put(rejected, UNRESOLVED);
                }
                rejectedApplies.clear();
            } else {
                recordRejectedSnapshot(path, snapshot);
            }
            queueAfterSnapshotApplyLocked(snapshot, after, applied);
            recordApplyCompletionLocked();
        }
        if (!applied) {
            if (snapshot.failure() != null) {
                VolmLog.warning("Hotload", "Skipped hotload of " + path + ": " + snapshot.failure()
                        + ". The last applied version stays active.");
            }
            return false;
        }

        if (onApplied != null) {
            onApplied.accept(new ContentDelta(file, before, now));
        }

        return true;
    }

    void suppressDirectoryEventDelivery(boolean suppress) {
        synchronized (watcherStateLock) {
            suppressDirectoryEventDelivery = suppress;
        }
    }

    boolean isDirectoryEventWatchActive() {
        synchronized (watcherStateLock) {
            return directoryWatchService != null && !directoryWatchKeys.isEmpty();
        }
    }

    private void configureWatcherState(long pollIntervalMs,
                                       long hotloadCooldownMs,
                                       Collection<File> watchedFiles,
                                       Collection<File> watchedDirectories) {
        closeDirectoryWatchService();
        closeFileWatchers();
        closeFolderWatchers();
        fileWatchers.clear();
        directoryWatchers.clear();
        Map<String, File> knownFiles = managedKnownFiles();
        Set<String> previouslyKnown = new HashSet<>(knownContents.keySet());
        previouslyKnown.addAll(handledNullContentSignatures.keySet());
        retainWatcherState(knownFiles.keySet());
        resetSignatureReconciliation();
        reconciliationStartedMillis = System.currentTimeMillis();
        contentCheckRequired = false;
        updateTimingLocked(pollIntervalMs, hotloadCooldownMs);

        if (watchedFiles != null) {
            for (File file : watchedFiles) {
                if (file == null) {
                    continue;
                }
                fileWatchers.add(new WatchedFile(file, new FileWatcher(file)));
            }
        }

        if (watchedDirectories != null) {
            for (File directory : watchedDirectories) {
                if (directory == null) {
                    continue;
                }
                directoryWatchers.add(new WatchedDirectory(directory, new FolderWatcher(directory)));
            }
        }

        initializeDirectoryWatchService();
        reconcileKnownSnapshots(knownFiles.values(), previouslyKnown);
        if (directoryWatchService != null && !directoryWatchKeys.isEmpty()) {
            fullWatchScanCountdown = fullWatchScanEveryPolls;
            signatureScanCountdown = signatureScanEveryPolls;
        }
    }

    private void updateTimingLocked(long pollIntervalMs, long hotloadCooldownMs) {
        hotloadCooldownNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(100L, hotloadCooldownMs));
        long effectivePollInterval = Math.max(100L, pollIntervalMs);
        fullWatchScanEveryPolls = cycleCountForWindow(effectivePollInterval, fullWatchScanWindowMs);
        signatureScanEveryPolls = cycleCountForWindow(effectivePollInterval, signatureScanWindowMs);
        fullWatchScanCountdown = 0;
        signatureScanCountdown = 0;
    }

    private void clearWatcherState() {
        closeDirectoryWatchService();
        closeFileWatchers();
        closeFolderWatchers();
        fileWatchers.clear();
        directoryWatchers.clear();
        knownSignatures.clear();
        knownContents.clear();
        handledNullContentSignatures.clear();
        rejectedApplies.clear();
        pendingStates.clear();
        pendingSinceNanos.clear();
        queuedTouchedSnapshots.clear();
        selfWriteRevisions.clear();
        resetSignatureReconciliation();
        fullWatchScanCountdown = 0;
        signatureScanCountdown = 0;
        lastTouchedEmissionNanos = 0L;
        emittedTouchedFiles = false;
    }

    private Set<StableContentSnapshot> pollTouchedSnapshotsLocked() {
        Set<File> touched = new HashSet<>();
        boolean reconciliationRequired = drainDirectoryEvents(touched);
        boolean fullWatchScan = reconciliationRequired || shouldRunFullWatchScan();
        if (fullWatchScan && directoryWatchService == null) {
            initializeDirectoryWatchService();
        }
        if (fullWatchScan && registerFallbackDirectoryWatchers()) {
            reconciliationRequired = true;
        }

        for (WatchedFile watchedFile : fileWatchers) {
            FileWatcher watcher = watchedFile.watcher();
            boolean changed = fullWatchScan ? watcher.checkModified() : watcher.checkModifiedEvents();
            if (changed) {
                touched.add(watchedFile.file());
            }
        }

        for (WatchedDirectory watchedDirectory : directoryWatchers) {
            FolderWatcher watcher = watchedDirectory.watcher();
            boolean changed = fullWatchScan ? watcher.checkModified() : watcher.checkModifiedEvents();
            if (!changed) {
                continue;
            }

            touched.addAll(watcher.getCreated());
            touched.addAll(watcher.getChanged());
            touched.addAll(watcher.getDeleted());
        }

        contentCheckRequired |= reconciliationRequired;
        if (contentCheckRequired || shouldRunSignatureScan()) {
            startSignatureReconciliation();
        }
        if (signatureReconciliationInProgress) {
            touched.addAll(scanForMissedChanges());
        }

        touched.removeIf(file -> file == null || !managedConfigFilePredicate.test(file));
        Set<StableContentSnapshot> stable = emitStableTouchedSnapshots(touched);
        for (StableContentSnapshot snapshot : stable) {
            queuedTouchedSnapshots.put(snapshot.file().getAbsolutePath(), snapshot);
        }
        if (queuedTouchedSnapshots.isEmpty()) {
            return Set.of();
        }

        long now = clock.getAsLong();
        if (emittedTouchedFiles && now - lastTouchedEmissionNanos < hotloadCooldownNanos) {
            return Set.of();
        }

        Set<StableContentSnapshot> emitted = new HashSet<>(queuedTouchedSnapshots.values());
        queuedTouchedSnapshots.clear();
        lastTouchedEmissionNanos = now;
        emittedTouchedFiles = true;
        return emitted;
    }

    private Set<StableContentSnapshot> emitStableTouchedSnapshots(Set<File> detected) {
        Map<String, File> candidates = new HashMap<>();
        for (File file : detected) {
            if (file != null) {
                candidates.put(file.getAbsolutePath(), file);
            }
        }
        for (String path : new HashSet<>(pendingStates.keySet())) {
            candidates.putIfAbsent(path, new File(path));
        }

        Set<StableContentSnapshot> stable = new HashSet<>();
        Map<String, FileState> stillPending = new HashMap<>();
        long now = clock.getAsLong();
        for (Map.Entry<String, File> entry : candidates.entrySet()) {
            String path = entry.getKey();
            File file = entry.getValue();
            if (file == null || !managedConfigFilePredicate.test(file)) {
                continue;
            }

            FileState currentState = state(file);
            StableContentSnapshot queued = queuedTouchedSnapshots.get(path);
            if (queued != null && !queued.matches(currentState)) {
                queuedTouchedSnapshots.remove(path);
            }
            if (currentState.equals(pendingStates.get(path))) {
                long pendingSince = pendingSinceNanos.getOrDefault(path, now);
                if (currentState.missing() && now - pendingSince < hotloadCooldownNanos) {
                    stillPending.put(path, currentState);
                } else {
                    if (alreadyKnown(path, currentState)) {
                        knownSignatures.put(path, currentState.signature());
                    } else if (!alreadyRejected(path, currentState)) {
                        stable.add(new StableContentSnapshot(file, currentState.signature(), currentState.content(),
                                currentState.failure(), selfWriteRevision(file)));
                    }
                    pendingSinceNanos.remove(path);
                }
            } else {
                stillPending.put(path, currentState);
                pendingSinceNanos.put(path, now);
            }
        }

        pendingStates.clear();
        pendingStates.putAll(stillPending);
        pendingSinceNanos.keySet().retainAll(stillPending.keySet());
        return stable;
    }

    private Map<String, File> managedKnownFiles() {
        Map<String, File> files = new HashMap<>();
        for (File file : safeKnownFiles()) {
            if (file != null && managedConfigFilePredicate.test(file)) {
                files.putIfAbsent(file.getAbsolutePath(), file);
            }
        }
        return files;
    }

    private void retainWatcherState(Set<String> knownPaths) {
        knownSignatures.keySet().retainAll(knownPaths);
        knownContents.keySet().retainAll(knownPaths);
        handledNullContentSignatures.keySet().retainAll(knownPaths);
        rejectedApplies.keySet().retainAll(knownPaths);
        pendingStates.keySet().removeIf(path -> !managedConfigFilePredicate.test(new File(path)));
        pendingSinceNanos.keySet().retainAll(pendingStates.keySet());
        queuedTouchedSnapshots.keySet().removeIf(path -> !managedConfigFilePredicate.test(new File(path)));
        Set<String> revisionPaths = new HashSet<>(knownPaths);
        revisionPaths.addAll(pendingStates.keySet());
        revisionPaths.addAll(queuedTouchedSnapshots.keySet());
        selfWriteRevisions.keySet().retainAll(revisionPaths);
    }

    private void reconcileKnownSnapshots(Collection<File> files, Set<String> previouslyKnown) {
        long now = clock.getAsLong();
        for (File file : files) {
            String path = file.getAbsolutePath();
            if (!previouslyKnown.contains(path)) {
                primeKnownSnapshot(file);
                continue;
            }

            FileState currentState = state(file);
            StableContentSnapshot queued = queuedTouchedSnapshots.get(path);
            if (queued != null && queued.matches(currentState)) {
                continue;
            }
            queuedTouchedSnapshots.remove(path);
            if (alreadyKnown(path, currentState)) {
                knownSignatures.put(path, currentState.signature());
                pendingStates.remove(path);
                pendingSinceNanos.remove(path);
            } else if (!alreadyRejected(path, currentState) && !currentState.equals(pendingStates.get(path))) {
                pendingStates.put(path, currentState);
                pendingSinceNanos.put(path, now);
            }
        }
    }

    private void primeKnownSnapshot(File file) {
        FileState current = state(file);
        updateKnownSnapshot(file, current.signature(), current.content());
    }

    /** Compares what the file system records about each known file; a file is opened only when that cannot decide. */
    private Set<File> scanForMissedChanges() {
        Set<File> changed = new HashSet<>();
        long startedAt = clock.getAsLong();
        long nowMillis = System.currentTimeMillis();
        int checked = 0;
        while (signatureReconciliationIndex < signatureReconciliationFiles.size()) {
            if (checked > 0 && clock.getAsLong() - startedAt >= RECONCILIATION_TIME_BUDGET_NANOS) {
                break;
            }
            File file = signatureReconciliationFiles.get(signatureReconciliationIndex);
            signatureReconciliationIndex++;
            checked++;
            if (file == null || !managedConfigFilePredicate.test(file)) {
                continue;
            }

            String path = file.getAbsolutePath();
            signatureReconciliationSeenPaths.add(path);
            FileStamp stamp = FileStamp.of(file);
            if (!stamp.signature().equals(knownSignatures.get(path))
                    || (needsContentCheck(path, stamp, nowMillis) && contentDiffers(path, file))) {
                changed.add(file);
            }
        }

        if (signatureReconciliationIndex >= signatureReconciliationFiles.size()) {
            for (String path : new HashSet<>(knownSignatures.keySet())) {
                if (signatureReconciliationSeenPaths.contains(path)) {
                    continue;
                }

                String previous = knownSignatures.put(path, "missing");
                if (previous != null && !"missing".equals(previous)) {
                    changed.add(new File(path));
                }
            }
            resetSignatureReconciliation();
        }

        return changed;
    }

    private boolean needsContentCheck(String path, FileStamp stamp, long nowMillis) {
        return comparingAllContents
                || handledNullContentSignatures.containsKey(path)
                || stamp.canHideLaterWrite(previousReconciliationStartedMillis, nowMillis);
    }

    private boolean contentDiffers(String path, File file) {
        try {
            return !Objects.equals(knownContents.get(path), readNormalizedContent(file));
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    private void startSignatureReconciliation() {
        if (signatureReconciliationInProgress) {
            return;
        }
        comparingAllContents = contentCheckRequired;
        contentCheckRequired = false;
        previousReconciliationStartedMillis = reconciliationStartedMillis;
        reconciliationStartedMillis = System.currentTimeMillis();
        signatureReconciliationFiles = new ArrayList<>(safeKnownFiles());
        signatureReconciliationIndex = 0;
        signatureReconciliationSeenPaths.clear();
        signatureReconciliationInProgress = true;
    }

    private void resetSignatureReconciliation() {
        signatureReconciliationFiles = List.of();
        signatureReconciliationIndex = 0;
        signatureReconciliationSeenPaths.clear();
        signatureReconciliationInProgress = false;
    }

    private void initializeDirectoryWatchService() {
        if (directoryWatchers.isEmpty()) {
            return;
        }

        try {
            directoryWatchService = FileSystems.getDefault().newWatchService();
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            directoryWatchService = null;
            return;
        }

        registerFallbackDirectoryWatchers();
    }

    private boolean registerFallbackDirectoryWatchers() {
        if (directoryWatchService == null) {
            return false;
        }

        boolean registered = false;
        for (WatchedDirectory watchedDirectory : directoryWatchers) {
            if (isDirectoryEventWatched(watchedDirectory) || !watchedDirectory.directory().isDirectory()) {
                continue;
            }

            try {
                WatchKey key = watchedDirectory.directory().toPath().register(
                        directoryWatchService,
                        StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_MODIFY,
                        StandardWatchEventKinds.ENTRY_DELETE
                );
                directoryWatchKeys.put(key, watchedDirectory);
                directoryWatchKeysByPath.put(watchPath(watchedDirectory.directory()), key);
                registered = true;
            } catch (IOException | UnsupportedOperationException | SecurityException e) {
                directoryWatchKeysByPath.remove(watchPath(watchedDirectory.directory()));
            }
        }
        return registered;
    }

    private boolean drainDirectoryEvents(Set<File> touched) {
        if (directoryWatchService == null) {
            return false;
        }

        boolean reconciliationRequired = false;
        try {
            WatchKey key;
            while ((key = directoryWatchService.poll()) != null) {
                if (suppressDirectoryEventDelivery) {
                    key.pollEvents();
                    if (!key.reset()) {
                        WatchedDirectory removed = directoryWatchKeys.remove(key);
                        if (removed != null) {
                            directoryWatchKeysByPath.remove(watchPath(removed.directory()));
                        }
                        reconciliationRequired = true;
                    }
                    continue;
                }

                WatchedDirectory watchedDirectory = directoryWatchKeys.get(key);
                if (watchedDirectory == null) {
                    reconciliationRequired = true;
                } else {
                    for (WatchEvent<?> event : key.pollEvents()) {
                        if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                            reconciliationRequired = true;
                            continue;
                        }

                        Object context = event.context();
                        if (context instanceof Path relativePath) {
                            touched.add(watchedDirectory.directory().toPath().resolve(relativePath).toFile());
                        } else {
                            reconciliationRequired = true;
                        }
                    }
                }

                if (!key.reset()) {
                    WatchedDirectory removed = directoryWatchKeys.remove(key);
                    if (removed != null) {
                        directoryWatchKeysByPath.remove(watchPath(removed.directory()));
                    }
                    reconciliationRequired = true;
                }
            }
        } catch (ClosedWatchServiceException e) {
            closeDirectoryWatchService();
            reconciliationRequired = true;
        }

        return reconciliationRequired;
    }

    private boolean isDirectoryEventWatched(WatchedDirectory watchedDirectory) {
        return directoryWatchKeysByPath.containsKey(watchPath(watchedDirectory.directory()));
    }

    private String watchPath(File directory) {
        return directory.getAbsoluteFile().toPath().normalize().toString();
    }

    private void closeDirectoryWatchService() {
        WatchService service = directoryWatchService;
        directoryWatchService = null;
        directoryWatchKeys.clear();
        directoryWatchKeysByPath.clear();
        if (service == null) {
            return;
        }

        try {
            service.close();
        } catch (IOException e) {
            VolmLog.warning("Hotload", "Could not close the configuration directory watcher", e);
        }
    }

    private Collection<File> safeKnownFiles() {
        Collection<File> files = knownFilesSupplier.get();
        return files == null ? List.of() : files;
    }

    private String signature(File file) {
        return FileStamp.of(file).signature();
    }

    private FileState state(File file) {
        String currentSignature = signature(file);
        String failure = oversizeFailure(file);
        if (failure != null) {
            return new FileState(currentSignature, null, failure);
        }
        try {
            return new FileState(currentSignature, normalize(fileReader.apply(file)), null);
        } catch (RuntimeException readFailure) {
            return new FileState(currentSignature, null, describe(readFailure));
        }
    }

    private String readNormalizedContent(File file) {
        if (oversizeFailure(file) != null) {
            return null;
        }
        return normalize(fileReader.apply(file));
    }

    private static String oversizeFailure(File file) {
        if (file != null && file.isFile() && file.length() > MAX_CONFIG_FILE_BYTES) {
            return "the file is larger than " + MAX_CONFIG_FILE_BYTES + " bytes";
        }
        return null;
    }

    private static String describe(RuntimeException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    private void updateKnownSnapshot(File file, String normalizedContent) {
        if (file == null) {
            return;
        }

        updateKnownSnapshot(file, signature(file), normalizedContent);
    }

    private void updateKnownSnapshot(File file, String signature, String normalizedContent) {
        String path = file.getAbsolutePath();
        knownSignatures.put(path, signature);
        rejectedApplies.remove(path);
        if (normalizedContent == null) {
            knownContents.remove(path);
            handledNullContentSignatures.put(path, signature);
        } else {
            knownContents.put(path, normalizedContent);
            handledNullContentSignatures.remove(path);
        }
    }

    private void recordRejectedSnapshot(String path, StableContentSnapshot snapshot) {
        knownSignatures.put(path, snapshot.signature());
        if (snapshot.normalizedContent() == null && !"missing".equals(snapshot.signature())) {
            handledNullContentSignatures.put(path, snapshot.signature());
        }
    }

    private long selfWriteRevision(File file) {
        return selfWriteRevisions.getOrDefault(file.getAbsolutePath(), 0L);
    }

    private Object applicationLock(File file) {
        return applicationLocks.computeIfAbsent(file.getAbsolutePath(), ignored -> new Object());
    }

    private void queueAfterSnapshotApplyLocked(StableContentSnapshot snapshot, FileState after, boolean applied) {
        String path = snapshot.file().getAbsolutePath();
        if (snapshot.matches(after)) {
            if (!applied) {
                rejectedApplies.put(path, new FileState(snapshot.signature(), snapshot.normalizedContent(), snapshot.failure()));
                queuedTouchedSnapshots.remove(path);
            }
            return;
        }

        queuedTouchedSnapshots.remove(path);
        pendingStates.put(path, after);
        pendingSinceNanos.put(path, clock.getAsLong());
    }

    private void queueRetryLocked(StableContentSnapshot snapshot, FileState after) {
        String path = snapshot.file().getAbsolutePath();
        rejectedApplies.remove(path);
        if (snapshot.matches(after)) {
            queuedTouchedSnapshots.put(path, snapshot);
            return;
        }
        queuedTouchedSnapshots.remove(path);
        pendingStates.put(path, after);
        pendingSinceNanos.put(path, clock.getAsLong());
    }

    private boolean alreadyRejected(String path, FileState state) {
        return state.equals(rejectedApplies.get(path));
    }

    private boolean alreadyKnown(String path, FileState state) {
        if (state.content() == null) {
            return state.signature().equals(handledNullContentSignatures.get(path));
        }
        return state.content().equals(knownContents.get(path));
    }

    private void recordApplyCompletionLocked() {
        lastTouchedEmissionNanos = clock.getAsLong();
        emittedTouchedFiles = true;
    }

    private void closeFileWatchers() {
        for (WatchedFile watchedFile : fileWatchers) {
            watchedFile.watcher().close();
        }
    }

    private void closeFolderWatchers() {
        for (WatchedDirectory watchedDirectory : directoryWatchers) {
            watchedDirectory.watcher().close();
        }
    }

    private String normalize(String text) {
        return normalizer.apply(text);
    }

    private int cycleCountForWindow(long pollIntervalMs, long windowMs) {
        long safePoll = Math.max(100L, pollIntervalMs);
        long safeWindow = Math.max(safePoll, windowMs);
        return (int) Math.max(1L, safeWindow / safePoll);
    }

    private boolean shouldRunFullWatchScan() {
        if (fullWatchScanCountdown <= 0) {
            fullWatchScanCountdown = Math.max(1, fullWatchScanEveryPolls) - 1;
            return true;
        }

        fullWatchScanCountdown--;
        return false;
    }

    private boolean shouldRunSignatureScan() {
        if (signatureScanCountdown <= 0) {
            signatureScanCountdown = Math.max(1, signatureScanEveryPolls) - 1;
            return true;
        }

        signatureScanCountdown--;
        return false;
    }

    public static List<DiffEntry> computeStructuredDiff(String before,
                                                        String after,
                                                        Function<String, JsonElement> parser) {
        return computeStructuredDiff(before, after, parser, null);
    }

    public static List<DiffEntry> computeStructuredDiff(String before,
                                                       String after,
                                                       Function<String, JsonElement> parser,
                                                       Type configType) {
        Set<String> setPaths = new HashSet<>();
        Map<String, Leaf> left = flattenForDiff(before, parser, configType, setPaths);
        Map<String, Leaf> right = flattenForDiff(after, parser, configType, setPaths);
        Set<String> keys = new HashSet<>(left.keySet());
        keys.addAll(right.keySet());

        List<String> ordered = new ArrayList<>(keys);
        ordered.sort(String::compareTo);

        List<DiffEntry> changes = new ArrayList<>();
        for (String key : ordered) {
            Leaf oldLeaf = left.get(key);
            Leaf newLeaf = right.get(key);
            if (oldLeaf != null && newLeaf != null && oldLeaf.same(newLeaf)) {
                continue;
            }
            String oldValue = oldLeaf == null ? MISSING : oldLeaf.written();
            String newValue = newLeaf == null ? REMOVED : newLeaf.written();
            if (setPaths.contains(key) && (hasSetMembers(key, left) || hasSetMembers(key, right))) {
                continue;
            }
            changes.add(new DiffEntry(key, oldValue, newValue));
        }

        return changes;
    }

    private static boolean hasSetMembers(String path, Map<String, Leaf> values) {
        String prefix = path + "[";
        for (String key : values.keySet()) {
            if (key.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static String compactValue(String value, int maxLength) {
        if (value == null) {
            return "null";
        }

        String compact = value.replace("\r", "\\r").replace("\n", "\\n");
        if (maxLength < 4 || compact.length() <= maxLength) {
            return compact;
        }

        return compact.substring(0, maxLength - 3) + "...";
    }

    private static Map<String, Leaf> flattenForDiff(String raw,
                                                    Function<String, JsonElement> parser,
                                                    Type configType,
                                                    Set<String> setPaths) {
        JsonElement element = parse(raw, parser);
        if (element == null) {
            Map<String, Leaf> fallback = new HashMap<>();
            if (raw != null && !raw.isBlank()) {
                fallback.put("$", Leaf.of(raw));
            }
            return fallback;
        }

        Map<String, Leaf> out = new HashMap<>();
        flattenJson("$", element, configType, out, setPaths);
        return out;
    }

    private static JsonElement parse(String raw, Function<String, JsonElement> parser) {
        if (raw == null || raw.isBlank()) {
            return null;
        }

        try {
            return parser.apply(raw);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void flattenJson(String path, JsonElement element, Type type,
                                    Map<String, Leaf> out, Set<String> setPaths) {
        if (element == null || element.isJsonNull()) {
            out.put(path, Leaf.of("null"));
            return;
        }

        if (element.isJsonPrimitive()) {
            out.put(path, Leaf.of(element.getAsJsonPrimitive()));
            return;
        }

        if (element.isJsonArray()) {
            if (Set.class.isAssignableFrom(rawType(type))) {
                setPaths.add(path);
                out.put(path, Leaf.of("[]"));
                for (JsonElement member : element.getAsJsonArray()) {
                    String value = canonicalValue(member);
                    out.put(path + "[" + value + "]", Leaf.of(value));
                }
                return;
            }
            if (element.getAsJsonArray().size() == 0) {
                out.put(path, Leaf.of("[]"));
                return;
            }

            for (int i = 0; i < element.getAsJsonArray().size(); i++) {
                flattenJson(path + "[" + i + "]", element.getAsJsonArray().get(i), elementType(type), out, setPaths);
            }
            return;
        }

        JsonObject object = element.getAsJsonObject();
        if (object.entrySet().isEmpty()) {
            out.put(path, Leaf.of("{}"));
            return;
        }

        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            flattenJson(path + "." + entry.getKey(), entry.getValue(), memberType(type, entry.getKey()), out, setPaths);
        }
    }

    private static Class<?> rawType(Type type) {
        if (type instanceof Class<?> raw) {
            return raw;
        }
        if (type instanceof ParameterizedType parameterized) {
            return rawType(parameterized.getRawType());
        }
        return Object.class;
    }

    private static Type elementType(Type type) {
        if (type instanceof Class<?> raw && raw.isArray()) {
            return raw.getComponentType();
        }
        if (type instanceof ParameterizedType parameterized
                && Collection.class.isAssignableFrom(rawType(type))) {
            return parameterized.getActualTypeArguments()[0];
        }
        return null;
    }

    private static Type memberType(Type type, String name) {
        if (type instanceof ParameterizedType parameterized
                && Map.class.isAssignableFrom(rawType(type))) {
            return parameterized.getActualTypeArguments()[1];
        }
        for (Class<?> owner = rawType(type); owner != Object.class && owner != null; owner = owner.getSuperclass()) {
            for (Field field : owner.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                    continue;
                }
                SerializedName serialized = field.getAnnotation(SerializedName.class);
                String serializedName = serialized == null ? field.getName() : serialized.value();
                if (serializedName.equals(name)) {
                    return field.getGenericType();
                }
            }
        }
        return null;
    }

    private static String canonicalValue(JsonElement value) {
        return canonicalElement(value).toString();
    }

    private static JsonElement canonicalElement(JsonElement value) {
        if (value.isJsonArray()) {
            JsonArray array = new JsonArray();
            for (JsonElement element : value.getAsJsonArray()) {
                array.add(canonicalElement(element));
            }
            return array;
        }
        if (!value.isJsonObject()) {
            return value;
        }
        JsonObject sorted = new JsonObject();
        List<String> names = new ArrayList<>(value.getAsJsonObject().keySet());
        names.sort(String::compareTo);
        for (String name : names) {
            sorted.add(name, canonicalElement(value.getAsJsonObject().get(name)));
        }
        return sorted;
    }

    /** One flattened value as written, and its value when it is a JSON number. */
    private record Leaf(String written, BigDecimal number) {
        private static Leaf of(String written) {
            return new Leaf(written, null);
        }

        private static Leaf of(JsonPrimitive value) {
            if (value.isNumber()) {
                try {
                    return new Leaf(value.toString(), new BigDecimal(value.getAsString()));
                } catch (NumberFormatException notDecimal) {
                    return of(value.toString());
                }
            }
            return of(value.toString());
        }

        /** Numbers compare by value, so a save that writes {@code 0.0} as {@code 0} is no change. */
        private boolean same(Leaf other) {
            if (number != null && other.number != null) {
                return number.compareTo(other.number) == 0;
            }
            return number == null && other.number == null && written.equals(other.written);
        }
    }

    private record WatchedFile(File file, FileWatcher watcher) {
    }

    private record WatchedDirectory(File directory, FolderWatcher watcher) {
    }

    private record FileState(String signature, String content, String failure) {
        private boolean missing() {
            return "missing".equals(signature);
        }
    }

    public static final class RetryLaterException extends RuntimeException {
        public RetryLaterException() {
            super(null, null, false, false);
        }
    }

    /**
     * {@code normalizedContent} is null when the file is gone (signature {@code "missing"}) or unreadable;
     * {@code failure} says why an existing file could not be read, such as one over the size limit. A snapshot with a
     * failure never reaches the apply function.
     */
    public record StableContentSnapshot(File file, String signature, String normalizedContent, String failure,
                                        long selfWriteRevision) {
        public StableContentSnapshot {
            file = Objects.requireNonNull(file, "file").getAbsoluteFile();
            signature = Objects.requireNonNull(signature, "signature");
        }

        public StableContentSnapshot(File file, String signature, String normalizedContent, long selfWriteRevision) {
            this(file, signature, normalizedContent, null, selfWriteRevision);
        }

        private boolean matches(FileState state) {
            return signature.equals(state.signature()) && Objects.equals(normalizedContent, state.content())
                    && Objects.equals(failure, state.failure());
        }
    }

    public record ContentDelta(File file, String before, String after) {
    }

    @FunctionalInterface
    public interface FileWrite<T> {
        Written<T> write() throws Exception;
    }

    public record Written<T>(String content, T value) {
    }

    public record DiffEntry(String key, String oldValue, String newValue) {
    }
}
