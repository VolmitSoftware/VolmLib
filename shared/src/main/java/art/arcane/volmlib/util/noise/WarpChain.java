package art.arcane.volmlib.util.noise;

import java.util.ArrayList;
import java.util.List;

/**
 * Every fracture below one noise, innermost first. All axes of a level read the same bent point, so walking outwards
 * costs one pair of reads per level, where following the graph would double them with every level.
 */
final class WarpChain {
    private static final int MOST_LEVELS = 512;
    private static final WarpChain NOT_FOLLOWED = new WarpChain(null, null);
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private final CNG bent;
    private final Level[] levels;
    private final int firstSigned;
    private Level own;

    private WarpChain(CNG bent, Level[] levels) {
        this.bent = bent;
        this.levels = levels;
        firstSigned = levels == null ? 0 : firstSigned(levels);
    }

    static WarpChain of(CNG noise) {
        List<Level> levels = new ArrayList<>();
        CNG bent = noise;
        while (bent.getFracture() != null && !bent.isNoscale()) {
            CNG fracture = bent.getFracture();
            if (fracture.getClass() != CNG.class || fracture.getCache() != null) {
                return NOT_FOLLOWED;
            }
            if (levels.size() == MOST_LEVELS) {
                throw new IllegalStateException("A noise must not be bent by itself");
            }
            levels.add(0, new Level(fracture, bent.getFscale(), bent.getSignedFractureScale()));
            bent = fracture;
        }
        return new WarpChain(noise, levels.toArray(Level[]::new));
    }

    /** In a signed read, a level with a curve or children is read unsigned, and so is everything that bends it. */
    private static int firstSigned(Level[] levels) {
        int first = levels.length;
        while (first > 0 && levels[first - 1].plain) {
            first--;
        }
        return first;
    }

    /** False when a fracture samples in a way of its own: a subclass, or one that holds cached cells. */
    boolean isFollowed() {
        return levels != null;
    }

    /** Leaves the bent point in {@code u} and {@code v}. */
    Scratch bend(double x, double z, boolean signed) {
        Scratch scratch = SCRATCH.get();
        double u = x;
        double v = z;
        for (int index = 0; index < levels.length; index++) {
            Level level = levels[index];
            boolean signedLevel = signed && index >= firstSigned;
            boolean signedReader = signed && index + 1 >= firstSigned;
            level.planar.planar(u * level.scale, v * level.scale, signedLevel, scratch.first, scratch.second, 0);
            double first = scratch.first[0];
            double second = scratch.second[0];
            u = x + level.offset(level.finish(level.source, first, x, z, signedLevel), signedLevel, signedReader);
            v = z + level.offset(level.finish(level.secondAxis, second, x, z, signedLevel), signedLevel, signedReader);
        }
        scratch.u = u;
        scratch.v = v;
        return scratch;
    }

    /** As above with the third axis in {@code w}. The second axis is bent by a plane through the first two. */
    Scratch bend(double x, double y, double z, boolean signed) {
        Scratch scratch = SCRATCH.get();
        double planeX = x;
        double u = x;
        double v = y;
        double w = z;
        int last = levels.length - 1;
        for (int index = 0; index <= last; index++) {
            Level level = levels[index];
            double scale = level.scale;
            boolean signedLevel = signed && index >= firstSigned;
            boolean signedReader = signed && index + 1 >= firstSigned;
            double second;
            if (index < last) {
                level.planar.planar(planeX * scale, v * scale, signedLevel, scratch.first, scratch.second, 0);
                second = scratch.second[0];
                planeX = x + level.offset(level.finish(level.source, scratch.first[0], x, y, signedLevel), signedLevel, signedReader);
            } else {
                second = level.readSecondAxis(planeX * scale, v * scale, signedLevel);
            }
            double bentY = y + level.offset(level.finish(level.secondAxis, second, x, y, signedLevel), signedLevel, signedReader);
            level.volume.volume(u * scale, v * scale, w * scale, signedLevel, scratch.first, scratch.second, 0);
            double first = scratch.first[0];
            double third = scratch.second[0];
            u = x + level.offset(level.finish(level.source, first, x, y, z, signedLevel), signedLevel, signedReader);
            w = z + level.offset(level.finish(level.thirdAxis, third, x, y, z, signedLevel), signedLevel, signedReader);
            v = bentY;
        }
        scratch.u = u;
        scratch.v = v;
        scratch.w = w;
        return scratch;
    }

    /** The noise itself and its second axis at one point. */
    void axes(double x, double z, double[] out) {
        Level level = own;
        if (level == null) {
            level = new Level(bent, 0D, 0D);
            own = level;
        }
        Scratch point = bend(x, z, false);
        level.planar.planar(point.u * level.scale, point.v * level.scale, false, point.first, point.second, 0);
        double first = point.first[0];
        double second = point.second[0];
        out[0] = level.finish(level.source, first, x, z, false);
        out[1] = level.finish(level.secondAxis, second, x, z, false);
    }

    static final class Scratch {
        double u;
        double v;
        double w;
        private final double[] first = new double[1];
        private final double[] second = new double[1];
    }

    private static final class Level {
        private final CNG source;
        private final CNG secondAxis;
        private final CNG thirdAxis;
        private final AxisPair planar;
        private final AxisPair volume;
        private final double scale;
        private final double opacity;
        private final boolean plain;
        private final double reach;
        private final double signedReach;

        private Level(CNG source, double reach, double signedReach) {
            this.source = source;
            this.reach = reach;
            this.signedReach = signedReach;
            secondAxis = source.reseededForAxis(1);
            thirdAxis = source.reseededForAxis(2);
            planar = AxisPair.of(source.getGenerator(), secondAxis.getGenerator());
            volume = AxisPair.of(source.getGenerator(), thirdAxis.getGenerator());
            scale = source.getEffectiveScale();
            opacity = source.getOpacity();
            plain = source.isIdentitySignedFastPath();
        }

        private double readSecondAxis(double x, double y, boolean signed) {
            NoiseGenerator generator = secondAxis.getGenerator();
            return signed ? generator.noiseSigned(x, y) : generator.noise(x, y);
        }

        private double finish(CNG axis, double value, double x, double z, boolean signed) {
            if (signed) {
                return signedWithOpacity(value);
            }
            return plain ? value * opacity : axis.applyPost(value * opacity, x, z);
        }

        private double finish(CNG axis, double value, double x, double y, double z, boolean signed) {
            if (signed) {
                return signedWithOpacity(value);
            }
            return plain ? value * opacity : axis.applyPost(value * opacity, x, y, z);
        }

        private double signedWithOpacity(double value) {
            return opacity == 1D ? value : ((value + 1D) * opacity) - 1D;
        }

        private double offset(double value, boolean signedLevel, boolean signedReader) {
            if (!signedReader) {
                return (value - 0.5D) * reach;
            }
            return (signedLevel ? value : (value * 2D) - 1D) * signedReach;
        }
    }
}
