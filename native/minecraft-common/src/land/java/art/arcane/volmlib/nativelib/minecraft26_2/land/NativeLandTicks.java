package art.arcane.volmlib.nativelib.minecraft26_2.land;

import net.minecraft.core.BlockPos;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickAccess;
import net.minecraft.world.ticks.TickContainerAccess;

/** Scheduled ticks of the world, asked and named at the heights of a view. */
final class NativeLandTicks<T> implements LevelTickAccess<T>, TickContainerAccess<T> {
    private final NativeLandView view;
    private final TickAccess<T> world;

    NativeLandTicks(NativeLandView view, TickAccess<T> world) {
        this.view = view;
        this.world = world;
    }

    @Override
    public void schedule(ScheduledTick<T> tick) {
        world.schedule(new ScheduledTick<>(tick.type(), view.inWorld(tick.pos()), tick.triggerTick(), tick.priority(), tick.subTickOrder()));
    }

    @Override
    public boolean hasScheduledTick(BlockPos position, T type) {
        return world.hasScheduledTick(view.inWorld(position), type);
    }

    @Override
    public boolean willTickThisTick(BlockPos position, T type) {
        return world instanceof LevelTickAccess<T> level && level.willTickThisTick(view.inWorld(position), type);
    }

    @Override
    public int count() {
        return world.count();
    }
}
