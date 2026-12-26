package art.arcane.volmlib.nativelib.minecraft26_2.land;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Block states by the names that a land gives them. */
final class NativeLandStates {
    private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();

    private NativeLandStates() {
    }

    static BlockState of(String name) {
        BlockState known = STATES.get(name);
        return known != null ? known : STATES.computeIfAbsent(name, NativeLandStates::parse);
    }

    private static BlockState parse(String name) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, name, false).blockState();
        } catch (CommandSyntaxException failure) {
            throw new IllegalArgumentException("Unknown block " + name, failure);
        }
    }
}
