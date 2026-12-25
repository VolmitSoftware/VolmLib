package art.arcane.volmlib.nativelib.terrain.land;

import java.util.List;

/** One datapack file. {@code json} is null when nothing of it could be written. */
public record LandPart(String json, List<LandLoss> losses) {
    public LandPart {
        losses = List.copyOf(losses);
    }
}
