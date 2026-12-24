package art.arcane.volmlib.util.noise.program;

import art.arcane.volmlib.util.noise.AxisPair;

import java.util.Arrays;

/**
 * Terms that read two axes of one fracture at the same point. The Java batch fills both when it reaches the first, so
 * the lattice cell is looked up once.
 */
final class TermTwins {
    static final int NONE = -1;

    final int[] later;
    final AxisPair[] pair;
    final boolean[] filled;

    TermTwins(NoiseProgram program) {
        int count = program.termCount;
        later = new int[count];
        pair = new AxisPair[count];
        filled = new boolean[count];
        Arrays.fill(later, NONE);
        for (int term = 0; term < count; term++) {
            for (int other = term + 1; other < count && !filled[term] && later[term] == NONE; other++) {
                if (filled[other] || !readsSamePoint(program, term, other)) {
                    continue;
                }
                AxisPair candidate = AxisPair.of(program.nodeSources[program.termNode[term]].getGenerator(),
                        program.nodeSources[program.termNode[other]].getGenerator());
                if (candidate.sharesLattice()) {
                    later[term] = other;
                    pair[term] = candidate;
                    filled[other] = true;
                }
            }
        }
    }

    private static boolean readsSamePoint(NoiseProgram program, int term, int other) {
        int node = program.termNode[term];
        int otherNode = program.termNode[other];
        int mode = program.termMode[term];
        return node != otherNode && mode == program.termMode[other]
                && !program.nodeOpaque[node] && !program.nodeOpaque[otherNode]
                && program.nodeIdentitySigned[node] == program.nodeIdentitySigned[otherNode]
                && !(NoiseProgram.isSigned(mode) && !program.nodeIdentitySigned[node])
                && program.nodeScale[node] == program.nodeScale[otherNode]
                && program.nodeFractureScale[node] == program.nodeFractureScale[otherNode]
                && program.nodeSignedFractureScale[node] == program.nodeSignedFractureScale[otherNode]
                && program.termAxis0[term] == program.termAxis0[other]
                && program.termAxis1[term] == program.termAxis1[other]
                && program.termAxis2[term] == program.termAxis2[other]
                && program.termDep0[term] == program.termDep0[other]
                && program.termDep1[term] == program.termDep1[other]
                && program.termDep2[term] == program.termDep2[other]
                && Arrays.equals(program.termChildren[term], program.termChildren[other]);
    }
}
