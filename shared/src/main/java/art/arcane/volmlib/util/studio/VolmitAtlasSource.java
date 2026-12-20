package art.arcane.volmlib.util.studio;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Arrays;

/** Shared by the build and Studio. Only the exact archive shipped with this release is accepted. */
public final class VolmitAtlasSource {
    private static final URI REMOTE = URI.create("https://media.volmitsoftware.com/packs/iris/VolmitAtlas.zip");
    private static final String BUNDLED = "/volmit/studio/VolmitAtlas.zip";

    private VolmitAtlasSource() {
    }

    public static byte[] load(boolean online) throws IOException {
        try (InputStream input = VolmitAtlasSource.class.getResourceAsStream(BUNDLED)) {
            if (input == null) {
                throw new IOException("Missing " + BUNDLED);
            }
            byte[] bundled = input.readAllBytes();
            return online ? preferred(bundled, VolmitAtlasSource::download) : bundled;
        }
    }

    @FunctionalInterface
    interface Download {
        byte[] fetch(int size) throws IOException;
    }

    static byte[] preferred(byte[] bundled, Download remote) {
        try {
            byte[] hosted = remote.fetch(bundled.length);
            if (Arrays.equals(bundled, hosted)) {
                return hosted;
            }
        } catch (IOException | RuntimeException unavailable) {
            // A blocked connection or unavailable mirror must not prevent offline use.
        }
        return bundled;
    }

    private static byte[] download(int size) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) REMOTE.toURL().openConnection();
        try {
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(5000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Atlas request failed");
            }
            long length = connection.getContentLengthLong();
            if (length >= 0 && length != size) {
                throw new IOException("Unexpected atlas size");
            }
            try (InputStream input = connection.getInputStream()) {
                return input.readNBytes(size + 1);
            }
        } finally {
            connection.disconnect();
        }
    }
}
