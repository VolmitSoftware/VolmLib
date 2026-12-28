package art.arcane.volmlib.nativelib.minecraft26_2.modded;

import art.arcane.volmlib.nativelib.terrain.NativeWorld;
import io.netty.channel.local.LocalAddress;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.UUID;
import java.util.function.Supplier;

public final class NativeCommandSource {
    private final CommandSourceStack source;

    NativeCommandSource(CommandSourceStack source) {
        this.source = source;
    }

    public NativeModdedServer server() {
        return NativeModdedServer.fromHandle(source.getServer());
    }

    public NativeWorld world() {
        return new ModdedPlatformWorld(source.getLevel());
    }

    public UUID playerId() {
        ServerPlayer player = source.getPlayer();
        return player == null ? null : player.getUUID();
    }

    public NativeEditPlayer editingPlayer() {
        ServerPlayer player = source.getPlayer();
        return player == null ? null : new NativeEditPlayer(player);
    }

    public NativeProtocolPlayer player() {
        ServerPlayer player = source.getPlayer();
        return player == null ? null : NativeProtocolPlayer.fromHandle(player);
    }

    /** Whether the server's own console sent the command. RCON, command blocks and functions are not the console. */
    public boolean isConsole() {
        return sentBy(source.getServer());
    }

    /** Whether {@link #player()} sent the command. A command block or a function can also run one as a player. */
    public boolean isPlayer() {
        ServerPlayer player = source.getPlayer();
        return player != null && sentBy(player.commandSource());
    }

    // A function has the sender of whoever started it, but is always silent. The sender itself is private;
    // withSource returns the same object only for the sender it already has.
    private boolean sentBy(CommandSource sender) {
        return !source.isSilent() && source.withSource(sender) == source;
    }

    public Position position() {
        Vec3 position = source.getPosition();
        return new Position(position.x, position.y, position.z);
    }

    public boolean isGameMaster() {
        return Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS).test(source);
    }

    /** Operator level 4, which the console has too. */
    public boolean isOwner() {
        return Commands.hasPermission(CommandPermissionLevels.LEVEL_OWNERS).test(source);
    }

    /** Whether the player sits at the server's own computer: the single player, a LAN host, or a connection over loopback. */
    public boolean isLocal() {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return false;
        }
        SocketAddress address = player.connection.getRemoteAddress();
        return address instanceof LocalAddress
                || address instanceof InetSocketAddress remote && remote.getAddress() != null && remote.getAddress().isLoopbackAddress();
    }

    public void execute(Runnable action) {
        source.getServer().execute(action);
    }

    public void sendSuccess(Supplier<NativeCommandText> text, boolean broadcast) {
        source.sendSuccess(() -> text.get().component(), broadcast);
    }

    public void sendFailure(NativeCommandText text) {
        source.sendFailure(text.component());
    }

    public void playSound(String key, float volume, float pitch) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return;
        }
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.parse(key));
        if (sound != null) {
            player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
        }
    }

    CommandSourceStack source() {
        return source;
    }

    public record Position(double x, double y, double z) {
    }
}
