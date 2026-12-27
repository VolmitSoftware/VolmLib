package art.arcane.volmlib.nativelib.minecraft26_2.terrain;

import art.arcane.volmlib.nativelib.terrain.NativeDragonCrystal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.function.Consumer;

/** Crystals of a dragon fight that stand where the generator wants them, not on the obsidian pillars of the game. */
public final class NativeDragonCrystals {
    /** For the explosion of a crystal that hurts whoever is near and leaves its tower standing. */
    public static final ExplosionDamageCalculator KEEP_BLOCKS = new ExplosionDamageCalculator() {
        @Override
        public boolean shouldBlockExplode(Explosion explosion, BlockGetter level, BlockPos position, BlockState state, float power) {
            return false;
        }
    };
    /** How long the game takes for one pillar when players summon the dragon. */
    private static final int TICKS = 40;
    /** The game looks for crystals in a box over the full height of the world, so it has to be narrow. */
    private static final int RADIUS = 1;
    private static final BlockPos DRAGON = new BlockPos(0, 128, 0);

    private NativeDragonCrystals() {
    }

    /** Adds the crystals of a new chunk to it. The chunk keeps them until a player comes near. */
    public static void generate(WorldGenRegion region, List<NativeDragonCrystal> crystals) {
        ChunkPos chunk = region.getCenter();
        for (NativeDragonCrystal crystal : crystals) {
            if (crystal.x() >> 4 == chunk.getMinBlockX() >> 4 && crystal.z() >> 4 == chunk.getMinBlockZ() >> 4) {
                region.addFreshEntity(create(region.getLevel(), crystal));
            }
        }
    }

    /** The places where the fight counts crystals, as the game describes them. */
    public static List<EndSpikeFeature.EndSpike> spikes(List<NativeDragonCrystal> crystals) {
        return fight(crystals).stream()
                .map(crystal -> new EndSpikeFeature.EndSpike(crystal.x(), crystal.z(), RADIUS, crystal.y() - 1, false)).toList();
    }

    /**
     * One tick of the stage in which the game builds its pillars again, one after the other. Here only the crystals return.
     *
     * @param summoners the crystals that players placed at the exit portal
     * @param protect   makes a crystal invulnerable
     * @return whether the game has nothing left to do in this tick; after the last crystal it goes on by itself
     */
    public static boolean summon(ServerLevel level, List<EndCrystal> summoners, int time, List<NativeDragonCrystal> crystals,
                                 Consumer<EndCrystal> protect) {
        List<NativeDragonCrystal> fight = fight(crystals);
        if (time / TICKS >= fight.size()) {
            return false;
        }
        NativeDragonCrystal next = fight.get(time / TICKS);
        BlockPos place = new BlockPos(next.x(), next.y(), next.z());
        if (time % TICKS == 0) {
            for (EndCrystal summoner : summoners) {
                summoner.setBeamTarget(place);
            }
        } else if (time % TICKS == TICKS - 1) {
            for (EndCrystal old : level.getEntitiesOfClass(EndCrystal.class, new AABB(place))) {
                if (!summoners.contains(old)) {
                    old.discard();
                }
            }
            EndCrystal crystal = create(level, next);
            crystal.setBeamTarget(DRAGON);
            protect.accept(crystal);
            level.addFreshEntity(crystal);
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, true, crystal.getX(), crystal.getY(), crystal.getZ(), 1, 0D, 0D, 0D, 0D);
            level.playSound(null, crystal.getX(), crystal.getY(), crystal.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 8F, 0.7F);
        }
        return true;
    }

    private static List<NativeDragonCrystal> fight(List<NativeDragonCrystal> crystals) {
        return crystals.stream().filter(NativeDragonCrystal::fight).toList();
    }

    private static EndCrystal create(ServerLevel level, NativeDragonCrystal crystal) {
        return new EndCrystal(level, crystal.x() + 0.5D, crystal.y(), crystal.z() + 0.5D);
    }
}
