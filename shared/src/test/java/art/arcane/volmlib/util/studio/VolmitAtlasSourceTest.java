package art.arcane.volmlib.util.studio;

import org.junit.Test;

import java.io.IOException;

import static org.junit.Assert.*;

public class VolmitAtlasSourceTest {
    @Test
    public void prefersOnlyTheIdenticalHostedArchive() throws IOException {
        byte[] fallback = VolmitAtlasSource.load(false);
        byte[] hosted = fallback.clone();
        assertSame(hosted, VolmitAtlasSource.preferred(fallback, size -> hosted));
        hosted[hosted.length / 2] ^= 1;
        assertSame(fallback, VolmitAtlasSource.preferred(fallback, size -> hosted));
        assertSame(fallback, VolmitAtlasSource.preferred(fallback, size -> new byte[size - 1]));
        assertSame(fallback, VolmitAtlasSource.preferred(fallback, size -> new byte[size + 1]));
        assertSame(fallback, VolmitAtlasSource.preferred(fallback, size -> { throw new IOException("Offline"); }));
        assertSame(fallback, VolmitAtlasSource.preferred(fallback, size -> { throw new SecurityException("Blocked"); }));
    }
}
