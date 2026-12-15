package art.arcane.volmlib.nativelib.common.entity;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class VirtualPlayerSkinTest {
  @Test
  void defaultSkinMatchesWithoutReusingTheProfile() {
    for (UUID owner : new UUID[]{new UUID(0L, 0L), new UUID(0L, Integer.MIN_VALUE), UUID.randomUUID()}) {
      UUID first = VirtualPlayersImpl.profileIdFor(owner);
      UUID second = VirtualPlayersImpl.profileIdFor(owner);
      assertNotEquals(first, owner);
      assertNotEquals(second, first);
      assertEquals(owner.hashCode(), first.hashCode());
      assertEquals(owner.hashCode(), second.hashCode());
      assertEquals(4, first.version());
      assertEquals(2, first.variant());
    }
  }
}
