package art.arcane.volmlib.nativelib.common.entity;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.bukkit.ChatColor;
import org.bukkit.Server;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.scoreboard.CraftScoreboard;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlowingEntitiesTest {
    private static final int TARGET_ID = 42;
    private static final String TARGET = "Target";

    private final Scoreboard client = new Scoreboard();
    private final SendingScoreboard server = new SendingScoreboard();
    private CraftPlayer viewer;
    private GlowingEntities glow;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ServerPlayer handle = mock(ServerPlayer.class);
        handle.connection = mock(ServerGamePacketListenerImpl.class);
        doAnswer((InvocationOnMock call) -> {
            receive(call.getArgument(0));
            return null;
        }).when(handle.connection).send(any(Packet.class));
        CraftScoreboard board = mock(CraftScoreboard.class);
        when(board.getHandle()).thenReturn(server);
        viewer = mock(CraftPlayer.class);
        when(viewer.getHandle()).thenReturn(handle);
        when(viewer.getScoreboard()).thenReturn(board);
        Plugin plugin = mock(Plugin.class);
        Server bukkit = mock(Server.class);
        when(plugin.getServer()).thenReturn(bukkit);
        when(bukkit.getPluginManager()).thenReturn(mock(PluginManager.class));
        glow = new GlowingEntities(plugin);
    }

    @Test
    void teamMemberStaysInTheirTeamWhileGlowing() throws ReflectiveOperationException {
        PlayerTeam red = team("red");
        server.addPlayerToTeam(TARGET, red);

        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);

        assertThat(clientTeam()).isEqualTo("red");
        server.removePlayerFromTeam(TARGET, red);
        assertThat(clientTeam()).isNull();
    }

    @Test
    void teamMemberCanLeaveTheirTeamAfterTheGlowEnded() throws ReflectiveOperationException {
        PlayerTeam red = team("red");
        server.addPlayerToTeam(TARGET, red);
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);

        glow.unsetGlowing(TARGET_ID, viewer);

        assertThat(clientTeam()).isEqualTo("red");
        server.removePlayerFromTeam(TARGET, red);
        assertThat(clientTeam()).isNull();
    }

    @Test
    void targetWithoutTeamGetsTheColourAndLosesItAgain() throws ReflectiveOperationException {
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);
        String gold = clientTeam();
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.RED);
        String red = clientTeam();

        assertThat(gold).startsWith("glow-");
        assertThat(red).startsWith("glow-").isNotEqualTo(gold);
        glow.unsetGlowing(TARGET_ID, viewer);
        assertThat(clientTeam()).isNull();
    }

    @Test
    void targetThatJoinsATeamKeepsItWhenTheGlowEnds() throws ReflectiveOperationException {
        PlayerTeam red = team("red");
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);

        server.addPlayerToTeam(TARGET, red);
        glow.unsetGlowing(TARGET_ID, viewer);

        assertThat(clientTeam()).isEqualTo("red");
    }

    @Test
    void refreshedGlowLeavesTheNewTeamAlone() throws ReflectiveOperationException {
        PlayerTeam red = team("red");
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);
        server.addPlayerToTeam(TARGET, red);

        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.RED);
        glow.setGlowing(TARGET_ID, TARGET, viewer, null);

        assertThat(clientTeam()).isEqualTo("red");
        server.removePlayerFromTeam(TARGET, red);
        assertThat(clientTeam()).isNull();
    }

    @Test
    void targetThatJoinedAndLeftATeamEndsWithoutOne() throws ReflectiveOperationException {
        PlayerTeam red = team("red");
        glow.setGlowing(TARGET_ID, TARGET, viewer, ChatColor.GOLD);
        server.addPlayerToTeam(TARGET, red);
        server.removePlayerFromTeam(TARGET, red);

        glow.unsetGlowing(TARGET_ID, viewer);

        assertThat(clientTeam()).isNull();
    }

    private PlayerTeam team(String name) {
        PlayerTeam team = server.addPlayerTeam(name);
        receive(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true));
        return team;
    }

    private String clientTeam() {
        PlayerTeam team = client.getPlayersTeam(TARGET);
        return team == null ? null : team.getName();
    }

    /** Applies a team packet the way the game client does, which throws on a removal from the wrong team. */
    private void receive(Packet<?> packet) {
        if (!(packet instanceof ClientboundSetPlayerTeamPacket change)) {
            return;
        }
        PlayerTeam team = change.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.ADD
                ? client.addPlayerTeam(change.getName()) : client.getPlayerTeam(change.getName());
        if (team == null) {
            return;
        }
        for (String member : change.getPlayers()) {
            if (change.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.ADD) {
                client.addPlayerToTeam(member, team);
            } else if (change.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE) {
                client.removePlayerFromTeam(member, team);
            }
        }
        if (change.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.REMOVE) {
            client.removePlayerTeam(team);
        }
    }

    /** The server's scoreboard, which tells the client about every change of members. */
    private final class SendingScoreboard extends Scoreboard {
        @Override
        public boolean addPlayerToTeam(String name, PlayerTeam team) {
            boolean added = super.addPlayerToTeam(name, team);
            receive(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, name, ClientboundSetPlayerTeamPacket.Action.ADD));
            return added;
        }

        @Override
        public void removePlayerFromTeam(String name, PlayerTeam team) {
            super.removePlayerFromTeam(name, team);
            receive(ClientboundSetPlayerTeamPacket.createPlayerPacket(team, name, ClientboundSetPlayerTeamPacket.Action.REMOVE));
        }
    }
}
