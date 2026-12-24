package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.minecraft26_2.modded.mixin.BoatStateAccess;
import art.arcane.volmlib.nativelib.terrain.NativeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

public final class NativeBoat {
    private static final int MILLIS_PER_TICK = 50;

    private final AbstractBoat boat;
    private final ServerLevel level;
    private final ServerPlayer driver;
    private int chunkX = Integer.MIN_VALUE;
    private int chunkZ = Integer.MIN_VALUE;
    private LevelChunk chunk;

    private NativeBoat(AbstractBoat boat) {
        this.boat = boat;
        this.level = (ServerLevel) boat.level();
        this.driver = boat.getControllingPassenger() instanceof ServerPlayer player ? player : null;
    }

    /** The boat the player sits in, or null. */
    public static NativeBoat riddenBy(NativeProtocolPlayer player) {
        return player.player().getVehicle() instanceof AbstractBoat boat ? new NativeBoat(boat) : null;
    }

    public static void forEachLoaded(NativeWorld world, Consumer<NativeBoat> action) {
        for (Entity entity : ((ServerLevel) world.nativeHandle()).getAllEntities()) {
            if (entity instanceof AbstractBoat boat) {
                action.accept(new NativeBoat(boat));
            }
        }
    }

    public UUID id() {
        return boat.getUUID();
    }

    public NativeWorld world() {
        return new ModdedPlatformWorld(level);
    }

    public double x() {
        return boat.getX();
    }

    public double y() {
        return boat.getY();
    }

    public double z() {
        return boat.getZ();
    }

    public double width() {
        return boat.getBbWidth();
    }

    public double height() {
        return boat.getBbHeight();
    }

    public float yaw() {
        return boat.getYRot();
    }

    /** Vanilla's status name, or null before the boat's first tick. */
    public String status() {
        AbstractBoat.Status status = ((BoatStateAccess) boat).volmlib$status();
        return status == null ? null : status.name();
    }

    /** 1 while the driver paddles forward, -1 backward, 0 otherwise. */
    public int steering() {
        return driver == null ? 0 : steering(driver);
    }

    public boolean jumping() {
        return driver != null && jumping(driver);
    }

    public int latencyTicks() {
        return driver == null ? 0 : driver.connection.latency() / MILLIS_PER_TICK;
    }

    /** The driver's client owns the boat's movement, so a driven boat is pushed there rather than on the server. */
    public void push(double x, double y, double z) {
        Vec3 velocity = new Vec3(x, y, z);
        if (driver == null) {
            boat.setDeltaMovement(velocity);
        } else {
            driver.connection.send(new ClientboundSetEntityMotionPacket(boat.getId(), velocity));
        }
    }

    /** Keeps vanilla from throwing the riders out of a sunken boat this tick. */
    public void holdRiders() {
        ((BoatStateAccess) boat).volmlib$outOfControlTicks(0F);
    }

    public void ejectRiders() {
        boat.ejectPassengers();
    }

    public void collision(int x, int y, int z, BoxConsumer boxes) {
        BlockState state = blockState(x, y, z);
        // Boats break lily pads instead of stopping at them.
        if (state == null || state.isAir() || state.is(Blocks.LILY_PAD)) {
            return;
        }
        List<AABB> shape = state.getCollisionShape(level, new BlockPos(x, y, z)).toAabbs();
        for (AABB box : shape) {
            boxes.accept(x + box.minX, y + box.minY, z + box.minZ, x + box.maxX, y + box.maxY, z + box.maxZ);
        }
    }

    /** Water surface inside one block: 0 when dry, 1 when covered by more water. */
    public double waterHeight(int x, int y, int z) {
        BlockState state = blockState(x, y, z);
        if (state == null) {
            return 0;
        }
        FluidState fluid = state.getFluidState();
        return fluid.is(FluidTags.WATER) ? fluid.getHeight(level, new BlockPos(x, y, z)) : 0;
    }

    /** Matches a block against ids and #tags. */
    public boolean matches(int x, int y, int z, List<String> blocks) {
        BlockState state = blockState(x, y, z);
        if (state == null) {
            return false;
        }
        Identifier block = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        for (String entry : blocks) {
            boolean tagged = entry.startsWith("#");
            Identifier id = Identifier.tryParse((tagged ? entry.substring(1) : entry).toLowerCase(Locale.ROOT));
            if (id != null && (tagged ? state.is(TagKey.create(Registries.BLOCK, id)) : id.equals(block))) {
                return true;
            }
        }
        return false;
    }

    private BlockState blockState(int x, int y, int z) {
        if (chunk == null || x >> 4 != chunkX || z >> 4 != chunkZ) {
            chunkX = x >> 4;
            chunkZ = z >> 4;
            chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        }
        return chunk == null ? null : chunk.getBlockState(new BlockPos(x, y, z));
    }

    private static int steering(ServerPlayer player) {
        boolean forward = player.getLastClientInput().forward();
        return forward == player.getLastClientInput().backward() ? 0 : forward ? 1 : -1;
    }

    private static boolean jumping(ServerPlayer player) {
        return player.getLastClientInput().jump();
    }

    @FunctionalInterface
    public interface BoxConsumer {
        void accept(double minX, double minY, double minZ, double maxX, double maxY, double maxZ);
    }
}
