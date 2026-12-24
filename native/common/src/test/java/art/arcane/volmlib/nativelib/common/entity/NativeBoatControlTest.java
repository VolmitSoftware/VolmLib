package art.arcane.volmlib.nativelib.common.entity;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.bukkit.craftbukkit.entity.CraftBoat;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NativeBoatControlTest {
    private final NativeBoatControl access = new NativeBoatControl();
    private CraftBoat boat;
    private CraftPlayer driver;
    private AbstractBoat vehicle;
    private ServerPlayer player;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        boat = mock(CraftBoat.class);
        driver = mock(CraftPlayer.class);
        vehicle = mock(AbstractBoat.class);
        player = mock(ServerPlayer.class);
        player.connection = mock(ServerGamePacketListenerImpl.class);
        when(boat.getHandle()).thenReturn(vehicle);
        when(driver.getHandle()).thenReturn(player);
        when(vehicle.getId()).thenReturn(42);
    }

    @Test
    void pushReachesTheClientOfThePlayerAtTheOars() {
        when(vehicle.getControllingPassenger()).thenReturn(player);

        assertThat(access.push(boat, driver, 0.5, 0.35, -0.25)).isTrue();

        ArgumentCaptor<ClientboundSetEntityMotionPacket> packet =
                ArgumentCaptor.forClass(ClientboundSetEntityMotionPacket.class);
        verify(player.connection).send(packet.capture());
        assertThat(packet.getValue().id()).isEqualTo(42);
        assertThat(packet.getValue().movement().distanceTo(new Vec3(0.5, 0.35, -0.25))).isCloseTo(0, within(0.001));
    }

    @Test
    void pushIgnoresAPlayerWhoIsNotDriving() {
        assertThat(access.push(boat, driver, 0, 0.35, 0)).isFalse();

        verify(player.connection, never()).send(any());
    }

    @Test
    void keepingRidersRestartsTheSinkingCount() throws ReflectiveOperationException {
        Field count = AbstractBoat.class.getDeclaredField("outOfControlTicks");
        count.setAccessible(true);
        count.setFloat(vehicle, 59F);

        access.keepRiders(boat);

        assertThat(count.getFloat(vehicle)).isZero();
    }
}
