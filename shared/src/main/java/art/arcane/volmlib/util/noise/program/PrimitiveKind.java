package art.arcane.volmlib.util.noise.program;

public enum PrimitiveKind {
    SIMPLEX,
    PERLIN,
    BILLOW_SIMPLEX,
    FBM_SIMPLEX,
    RIGID_MULTI_SIMPLEX,
    CELLULAR,
    GLOB,
    CELL_HEIGHT,
    VASCULAR,
    WHITE,
    FLAT,
    GENERIC;

    public boolean isKernel() {
        return this != GENERIC;
    }
}
