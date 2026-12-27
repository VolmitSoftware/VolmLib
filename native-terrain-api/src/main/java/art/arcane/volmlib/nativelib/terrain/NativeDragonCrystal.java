package art.arcane.volmlib.nativelib.terrain;

/**
 * An end crystal that heals the dragon of a generated End, at the block it stands in.
 *
 * @param fight whether the dragon fight counts it and brings it back with the dragon
 */
public record NativeDragonCrystal(int x, int y, int z, boolean fight) {
}
