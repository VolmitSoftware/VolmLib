package art.arcane.volmlib.util.noise;

/** Reads a noise by following its graph literally, every fracture once per axis and reader. Slow, and hard to get wrong. */
final class WarpReference {
    private WarpReference() {
    }

    static double noise(CNG node, double x, double z) {
        return post(node, raw(node, x, z), child -> noise(child, x, z));
    }

    static double noise(CNG node, double x, double y, double z) {
        return post(node, raw(node, x, y, z), child -> noise(child, x, y, z));
    }

    static double signed(CNG node, double x, double z) {
        if (!node.isIdentitySignedFastPath()) {
            return (noise(node, x, z) * 2D) - 1D;
        }
        double scale = node.getEffectiveScale();
        if (node.getFracture() == null || node.isNoscale()) {
            return signedOpacity(node, node.getGenerator().noiseSigned(x * scale, z * scale));
        }
        CNG fracture = node.getFracture();
        double reach = node.getSignedFractureScale();
        double u = x + (signed(fracture, x, z) * reach);
        double v = z + (signed(fracture.reseededForAxis(1), x, z) * reach);
        return signedOpacity(node, node.getGenerator().noiseSigned(u * scale, v * scale));
    }

    static double signed(CNG node, double x, double y, double z) {
        if (!node.isIdentitySignedFastPath()) {
            return (noise(node, x, y, z) * 2D) - 1D;
        }
        double scale = node.getEffectiveScale();
        if (node.getFracture() == null || node.isNoscale()) {
            return signedOpacity(node, node.getGenerator().noiseSigned(x * scale, y * scale, z * scale));
        }
        CNG fracture = node.getFracture();
        double reach = node.getSignedFractureScale();
        double u = x + (signed(fracture, x, y, z) * reach);
        double v = y + (signed(fracture.reseededForAxis(1), x, y) * reach);
        double w = z + (signed(fracture.reseededForAxis(2), x, y, z) * reach);
        return signedOpacity(node, node.getGenerator().noiseSigned(u * scale, v * scale, w * scale));
    }

    private static double raw(CNG node, double x, double z) {
        double scale = node.getEffectiveScale();
        if (node.getFracture() == null || node.isNoscale()) {
            return node.getGenerator().noise(x * scale, z * scale) * node.getOpacity();
        }
        CNG fracture = node.getFracture();
        double u = x + ((noise(fracture, x, z) - 0.5D) * node.getFscale());
        double v = z + ((noise(fracture.reseededForAxis(1), x, z) - 0.5D) * node.getFscale());
        return node.getGenerator().noise(u * scale, v * scale) * node.getOpacity();
    }

    private static double raw(CNG node, double x, double y, double z) {
        double scale = node.getEffectiveScale();
        if (node.getFracture() == null || node.isNoscale()) {
            return node.getGenerator().noise(x * scale, y * scale, z * scale) * node.getOpacity();
        }
        CNG fracture = node.getFracture();
        double u = x + ((noise(fracture, x, y, z) - 0.5D) * node.getFscale());
        double v = y + ((noise(fracture.reseededForAxis(1), x, y) - 0.5D) * node.getFscale());
        double w = z + ((noise(fracture.reseededForAxis(2), x, y, z) - 0.5D) * node.getFscale());
        return node.getGenerator().noise(u * scale, v * scale, w * scale) * node.getOpacity();
    }

    private static double signedOpacity(CNG node, double value) {
        return node.getOpacity() == 1D ? value : ((value + 1D) * node.getOpacity()) - 1D;
    }

    private static double post(CNG node, double raw, ChildReader reader) {
        double power = node.getPower();
        double value = power == 1D ? raw : raw < 0D ? -Math.pow(Math.abs(raw), power) : Math.pow(raw, power);
        double weight = 1D;
        if (node.getChildren() != null) {
            for (CNG child : node.getChildren()) {
                double[] combined = node.getInjector().combine(value, reader.read(child));
                value = combined[0];
                weight += combined[1];
            }
        }
        return ((value / weight) - node.getDown() + node.getUp()) * node.getPatch();
    }

    @FunctionalInterface
    private interface ChildReader {
        double read(CNG child);
    }
}
