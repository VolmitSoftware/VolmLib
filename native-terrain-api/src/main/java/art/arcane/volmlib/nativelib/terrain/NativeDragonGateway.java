package art.arcane.volmlib.nativelib.terrain;

/**
 * An end gateway that opens in a generated End when its dragon dies for the first time, at the block of the gateway itself.
 *
 * @param returnX the block a player's feet are in after coming back through it
 */
public record NativeDragonGateway(int x, int y, int z, int returnX, int returnY, int returnZ) {
}
