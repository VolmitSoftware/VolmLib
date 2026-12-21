package art.arcane.volmlib.util.mojang;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Reads individual files out of Mojang's official client jar with HTTP range requests, so only the
 * requested media is downloaded. Everything fetched is cached under one folder per version.
 */
public final class MojangAssets {
    private static final URI MANIFEST = URI.create("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
    private static final int TAIL = 65_536;
    private static final int GAP = 65_536;
    private static final int SPAN = 8 * 1024 * 1024;

    /** Random access to the client jar. */
    public interface Source {
        long size() throws IOException;

        byte[] read(long offset, int length) throws IOException;
    }

    private record Entry(String name, int method, long crc, int compressed, int size, long offset, long end) {
    }

    private final Source source;
    private final Path root;
    private final Map<String, Entry> entries;

    private MojangAssets(Source source, Path root, Map<String, Entry> entries) {
        this.source = source;
        this.root = root;
        this.entries = entries;
    }

    /** Opens the client jar of a Minecraft version, caching under {@code cache/<version>}. */
    public static MojangAssets open(String version, Path cache) throws IOException {
        if (version == null || !version.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) {
            throw new IOException("Invalid Minecraft version " + version);
        }
        Path root = cache.resolve(version);
        Path client = root.resolve("client.json");
        JsonObject download;
        if (Files.isRegularFile(client)) {
            download = JsonParser.parseString(Files.readString(client)).getAsJsonObject();
        } else {
            download = resolve(version);
            write(client, download.toString().getBytes(StandardCharsets.UTF_8));
        }
        URI url = mojang(download.get("url").getAsString());
        return open(new Http(url, download.get("size").getAsLong()), root);
    }

    /** Opens any jar source, caching under {@code root}. */
    public static MojangAssets open(Source source, Path root) throws IOException {
        long size = source.size();
        Path index = root.resolve("directory.bin");
        byte[] directory = null;
        if (Files.isRegularFile(index)) {
            byte[] cached = Files.readAllBytes(index);
            if (cached.length > 16 && le(cached).getLong(0) == size) {
                directory = cached;
            }
        }
        if (directory == null) {
            directory = directory(source, size);
            write(index, directory);
        }
        return new MojangAssets(source, root, parse(directory));
    }

    /** The newest Minecraft release Mojang lists, rechecked at most daily and remembered for offline use. */
    public static String latestRelease(Path cache) throws IOException {
        Path file = cache.resolve("latest-release.txt");
        boolean fresh = Files.isRegularFile(file)
                && Files.getLastModifiedTime(file).toInstant().isAfter(Instant.now().minus(Duration.ofDays(1)));
        if (!fresh) {
            try {
                JsonObject manifest = JsonParser.parseString(new String(get(MANIFEST), StandardCharsets.UTF_8)).getAsJsonObject();
                write(file, manifest.getAsJsonObject("latest").get("release").getAsString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException offline) {
                if (!Files.isRegularFile(file)) {
                    throw offline instanceof IOException io ? io : new IOException(offline);
                }
            }
        }
        return Files.readString(file).strip();
    }

    /** Every file name in the jar that starts with {@code prefix}, in sorted order. */
    public List<String> names(String prefix) {
        List<String> names = new ArrayList<>();
        for (String name : entries.keySet()) {
            if (name.startsWith(prefix) && !name.endsWith("/")) {
                names.add(name);
            }
        }
        Collections.sort(names);
        return names;
    }

    /** Returns the named files, from cache when valid and otherwise from Mojang. */
    public Map<String, byte[]> fetch(Collection<String> names) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        List<Entry> missing = new ArrayList<>();
        for (String name : names) {
            Entry entry = entries.get(name);
            if (entry == null) {
                throw new IOException("Not in the Minecraft client: " + name);
            }
            Path file = cached(entry);
            if (Files.isRegularFile(file)) {
                byte[] data = Files.readAllBytes(file);
                if (data.length == entry.size && crc(data) == entry.crc) {
                    out.put(name, data);
                    continue;
                }
            }
            missing.add(entry);
        }
        missing.sort(Comparator.comparingLong(Entry::offset));
        int i = 0;
        while (i < missing.size()) {
            Entry first = missing.get(i);
            int j = i + 1;
            long end = first.end;
            while (j < missing.size() && missing.get(j).offset - end <= GAP && missing.get(j).end - first.offset <= SPAN) {
                end = missing.get(j).end;
                j++;
            }
            byte[] block = source.read(first.offset, Math.toIntExact(end - first.offset));
            for (Entry entry : missing.subList(i, j)) {
                byte[] data = extract(entry, block, Math.toIntExact(entry.offset - first.offset));
                write(cached(entry), data);
                out.put(entry.name, data);
            }
            i = j;
        }
        Map<String, byte[]> ordered = new LinkedHashMap<>();
        for (String name : names) {
            ordered.put(name, out.get(name));
        }
        return ordered;
    }

    private Path cached(Entry entry) throws IOException {
        Path files = root.resolve("files").normalize();
        Path file = files.resolve(entry.name).normalize();
        if (!file.startsWith(files)) {
            throw new IOException("Unsafe entry name " + entry.name);
        }
        return file;
    }

    private static byte[] extract(Entry entry, byte[] block, int at) throws IOException {
        ByteBuffer header = le(block);
        if (header.getInt(at) != 0x04034b50) {
            throw new IOException("Bad local header for " + entry.name);
        }
        int start = at + 30 + Short.toUnsignedInt(header.getShort(at + 26)) + Short.toUnsignedInt(header.getShort(at + 28));
        byte[] data;
        if (entry.method == 0) {
            data = Arrays.copyOfRange(block, start, start + entry.size);
        } else if (entry.method == 8) {
            Inflater inflater = new Inflater(true);
            try {
                inflater.setInput(block, start, entry.compressed);
                data = new byte[entry.size];
                int n = 0;
                while (n < data.length && !inflater.finished()) {
                    int got = inflater.inflate(data, n, data.length - n);
                    if (got == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        break;
                    }
                    n += got;
                }
                if (n != data.length) {
                    throw new IOException("Truncated " + entry.name);
                }
            } catch (DataFormatException e) {
                throw new IOException("Corrupt " + entry.name, e);
            } finally {
                inflater.end();
            }
        } else {
            throw new IOException("Unsupported compression for " + entry.name);
        }
        if (crc(data) != entry.crc) {
            throw new IOException("Checksum mismatch for " + entry.name);
        }
        return data;
    }

    /** Cached form: jar size (8 bytes), directory offset (8 bytes), raw central directory. */
    private static byte[] directory(Source source, long size) throws IOException {
        int tail = (int) Math.min(TAIL, size);
        byte[] end = source.read(size - tail, tail);
        ByteBuffer buf = le(end);
        int eocd = -1;
        for (int i = end.length - 22; i >= 0; i--) {
            if (buf.getInt(i) == 0x06054b50) {
                eocd = i;
                break;
            }
        }
        if (eocd < 0) {
            throw new IOException("Not a zip archive");
        }
        long length = Integer.toUnsignedLong(buf.getInt(eocd + 12));
        long offset = Integer.toUnsignedLong(buf.getInt(eocd + 16));
        if (length == 0xFFFFFFFFL || offset == 0xFFFFFFFFL || offset + length > size) {
            throw new IOException("Unsupported zip layout");
        }
        byte[] central = source.read(offset, Math.toIntExact(length));
        ByteBuffer out = le(new byte[16 + central.length]);
        out.putLong(size).putLong(offset).put(central);
        return out.array();
    }

    private static Map<String, Entry> parse(byte[] directory) throws IOException {
        ByteBuffer buf = le(directory);
        long centralOffset = buf.getLong(8);
        List<long[]> raw = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int p = 16;
        while (p + 46 <= directory.length) {
            if (buf.getInt(p) != 0x02014b50) {
                throw new IOException("Bad central directory");
            }
            int nameLength = Short.toUnsignedInt(buf.getShort(p + 28));
            int extra = Short.toUnsignedInt(buf.getShort(p + 30));
            int comment = Short.toUnsignedInt(buf.getShort(p + 32));
            names.add(new String(directory, p + 46, nameLength, StandardCharsets.UTF_8));
            raw.add(new long[]{
                    Short.toUnsignedInt(buf.getShort(p + 10)),
                    Integer.toUnsignedLong(buf.getInt(p + 16)),
                    Integer.toUnsignedLong(buf.getInt(p + 20)),
                    Integer.toUnsignedLong(buf.getInt(p + 24)),
                    Integer.toUnsignedLong(buf.getInt(p + 42))});
            p += 46 + nameLength + extra + comment;
        }
        TreeMap<Long, Long> next = new TreeMap<>();
        for (long[] r : raw) {
            next.put(r[4], r[4]);
        }
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (int i = 0; i < raw.size(); i++) {
            long[] r = raw.get(i);
            if (r[2] > Integer.MAX_VALUE || r[3] > Integer.MAX_VALUE) {
                continue;
            }
            Long following = next.higherKey(r[4]);
            long end = following == null ? centralOffset : following;
            entries.put(names.get(i), new Entry(names.get(i), (int) r[0], r[1], (int) r[2], (int) r[3], r[4], end));
        }
        return entries;
    }

    private static JsonObject resolve(String version) throws IOException {
        JsonObject manifest = JsonParser.parseString(new String(get(MANIFEST), StandardCharsets.UTF_8)).getAsJsonObject();
        for (JsonElement element : manifest.getAsJsonArray("versions")) {
            JsonObject entry = element.getAsJsonObject();
            if (version.equals(entry.get("id").getAsString())) {
                URI url = mojang(entry.get("url").getAsString());
                JsonObject meta = JsonParser.parseString(new String(get(url), StandardCharsets.UTF_8)).getAsJsonObject();
                return meta.getAsJsonObject("downloads").getAsJsonObject("client");
            }
        }
        throw new IOException("Mojang does not list Minecraft " + version);
    }

    private static URI mojang(String url) throws IOException {
        URI uri = URI.create(url);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || host == null || !host.endsWith(".mojang.com")) {
            throw new IOException("Refusing non-Mojang URL " + url);
        }
        return uri;
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private static byte[] get(URI uri) throws IOException {
        return send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).GET().build(), 200);
    }

    private static byte[] send(HttpRequest request, int status) throws IOException {
        try {
            HttpResponse<byte[]> response = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != status) {
                throw new IOException("Mojang returned " + response.statusCode() + " for " + request.uri());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }

    private record Http(URI url, long size) implements Source {
        @Override
        public byte[] read(long offset, int length) throws IOException {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .timeout(Duration.ofSeconds(60))
                    .header("Range", "bytes=" + offset + "-" + (offset + length - 1))
                    .GET()
                    .build();
            byte[] body = send(request, 206);
            if (body.length != length) {
                throw new IOException("Short read from Mojang");
            }
            return body;
        }
    }

    private static long crc(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return crc.getValue();
    }

    private static ByteBuffer le(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void write(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), ".part-", null);
        try {
            Files.write(temp, data);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Build tool entry point: {@code <cache> <output> <prefix> <version>...} copies the files under {@code prefix}
     * into {@code output}. Later versions overwrite earlier ones; {@code latest} is the newest release.
     */
    public static void main(String[] args) throws IOException {
        if (args.length < 4) {
            System.err.println("usage: MojangAssets <cache> <output> <prefix> <version>...");
            System.exit(2);
        }
        Path cache = Path.of(args[0]);
        Path output = Path.of(args[1]).normalize();
        Set<String> versions = new LinkedHashSet<>();
        for (int i = 3; i < args.length; i++) {
            String version = "latest".equals(args[i]) ? latestRelease(cache) : args[i];
            versions.remove(version);
            versions.add(version);
        }
        for (String version : versions) {
            MojangAssets assets = open(version, cache);
            List<String> names = assets.names(args[2]);
            for (Map.Entry<String, byte[]> file : assets.fetch(names).entrySet()) {
                Path target = output.resolve(file.getKey()).normalize();
                if (target.startsWith(output)) {
                    write(target, file.getValue());
                }
            }
            System.out.println(names.size() + " files from Minecraft " + version);
        }
    }
}
