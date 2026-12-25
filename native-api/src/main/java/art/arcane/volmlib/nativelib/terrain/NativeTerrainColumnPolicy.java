package art.arcane.volmlib.nativelib.terrain;

import java.util.Optional;

public interface NativeTerrainColumnPolicy {
    ColumnSession openQuery(Query query);

    String placementKey(String stateKey);

    record Query(int blockX, int blockZ, String operation) {
    }

    interface ColumnSession extends AutoCloseable {
        int runtimeId();

        Optional<? extends NativeBlockColumn> resolvedColumn();

        int height(boolean ignoreFluid);

        @Override
        void close();
    }
}
