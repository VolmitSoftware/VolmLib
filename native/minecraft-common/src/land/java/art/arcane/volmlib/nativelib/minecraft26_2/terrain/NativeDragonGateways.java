package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeDragonGateway;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Gateways that open where the generator wants them when its dragon dies for the first time, all at once. */
public final class NativeDragonGateways {
    private static final int INTERVAL = 10;
    /** The game lets only players this near see and hear that a gateway opens. */
    private static final double SHOWN_BY_THE_GAME = 64D;
    private final Reach reach;
    private int ticks;
    private boolean loaded;

    /** The chunks that the thread of the fight may change. On Folia these are only the ones of its own region. */
    @FunctionalInterface
    public interface Reach {
        boolean covers(int chunkX, int chunkZ);
    }

    public NativeDragonGateways() {
        this((chunkX, chunkZ) -> true);
    }

    public NativeDragonGateways(Reach reach) {
        this.reach = reach;
    }

    /**
     * One tick of a fight whose dragon died before. The first time the chunks of all gateways are loaded in the
     * background, so that they open together. After that only chunks that are loaded anyway are looked at.
     *
     * @return the places where the game has to open a gateway now
     */
    public List<BlockPos> missing(ServerLevel level, Supplier<List<NativeDragonGateway>> generator) {
        if (++ticks % INTERVAL != 0 || level.players().isEmpty()) {
            return List.of();
        }
        List<BlockPos> missing = new ArrayList<>();
        boolean waiting = false;
        for (NativeDragonGateway gateway : generator.get()) {
            BlockPos place = place(gateway);
            if (!isLoaded(level, place)) {
                if (!loaded) {
                    waiting = true;
                    level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, new ChunkPos(place.getX() >> 4, place.getZ() >> 4), 1);
                }
            } else if (level.getBlockState(place).getBlock() != Blocks.END_GATEWAY) {
                missing.add(place);
            }
        }
        if (waiting) {
            return List.of();
        }
        loaded = true;
        missing.forEach(place -> showToDistantPlayers(level, place));
        return missing;
    }

    /** The block a player's feet are in after coming back through the gateway at this place, or null where the game searches. */
    public static BlockPos returnPosition(List<NativeDragonGateway> gateways, BlockPos place) {
        for (NativeDragonGateway gateway : gateways) {
            if (place(gateway).equals(place)) {
                return new BlockPos(gateway.returnX(), gateway.returnY(), gateway.returnZ());
            }
        }
        return null;
    }

    private static BlockPos place(NativeDragonGateway gateway) {
        return new BlockPos(gateway.x(), gateway.y(), gateway.z());
    }

    /** The frame reaches one block to each side, which may be the next chunk. */
    private boolean isLoaded(ServerLevel level, BlockPos place) {
        for (int chunkX = place.getX() - 1 >> 4; chunkX <= place.getX() + 1 >> 4; chunkX++) {
            for (int chunkZ = place.getZ() - 1 >> 4; chunkZ <= place.getZ() + 1 >> 4; chunkZ++) {
                if (level.getChunkSource().getChunkNow(chunkX, chunkZ) == null || !reach.covers(chunkX, chunkZ)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void showToDistantPlayers(ServerLevel level, BlockPos place) {
        ClientboundLevelEventPacket opening = new ClientboundLevelEventPacket(LevelEvent.ANIMATION_END_GATEWAY_SPAWN, place, 0, false);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(Vec3.atLowerCornerOf(place)) >= SHOWN_BY_THE_GAME * SHOWN_BY_THE_GAME) {
                player.connection.send(opening);
            }
        }
    }
}
