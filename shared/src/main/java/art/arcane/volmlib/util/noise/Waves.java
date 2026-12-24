package art.arcane.volmlib.util.noise;

/** Sine, cosine and arc tangent from exactly rounded arithmetic. Those of Math may differ in the last bit between processors. */
final class Waves {
    private static final double TURNS = 0.15915494309189535D;
    private static final double QUARTER = Math.PI * 0.5D;

    private Waves() {
    }

    static double sin(double radians) {
        return cosTurn(radians * TURNS - 0.25D);
    }

    static double cos(double radians) {
        return cosTurn(radians * TURNS);
    }

    /** Accurate to 1e-8 and never outside -1 to 1. */
    static double cosTurn(double turns) {
        double s = 0.25D - Math.abs(turns - Math.floor(turns + 0.5D));
        double q = s * s;
        return s * (6.283185047456341D + q * (-41.3416281729847D + q * (81.59932611566553D
                + q * (-76.51181637373381D + q * 39.25530281594042D))));
    }

    /** The angle of a point as in {@link Math#atan2}, accurate to 1e-7. */
    static double angle(double y, double x) {
        double across = Math.abs(x);
        double along = Math.abs(y);
        double longer = Math.max(across, along);
        if (longer == 0D) {
            return 0D;
        }
        double ratio = Math.min(across, along) / longer;
        double q = ratio * ratio;
        double angle = ratio * (1D + q * (-0.3333314528D + q * (0.1999355085D + q * (-0.142088994D + q * (0.1065626393D
                + q * (-0.07528964D + q * (0.0429096138D + q * (-0.0161657367D + q * 0.0028662257D))))))));
        angle = along > across ? QUARTER - angle : angle;
        angle = x < 0D ? Math.PI - angle : angle;
        return y < 0D ? -angle : angle;
    }
}
