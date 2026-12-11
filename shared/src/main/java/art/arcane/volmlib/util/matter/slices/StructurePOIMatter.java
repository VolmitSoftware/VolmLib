package art.arcane.volmlib.util.matter.slices;

import art.arcane.volmlib.util.data.palette.Palette;
import art.arcane.volmlib.util.matter.MatterStructurePOI;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class StructurePOIMatter extends RawMatter<MatterStructurePOI> {

    public StructurePOIMatter() {
        this(1, 1, 1);
    }

    public StructurePOIMatter(int width, int height, int depth) {
        super(width, height, depth, MatterStructurePOI.class);
    }

    @Override
    public Palette<MatterStructurePOI> getGlobalPalette() {
        return null;
    }

    @Override
    public void writeNode(MatterStructurePOI b, DataOutputStream dos) throws IOException {
        dos.writeUTF(b.getType());
    }

    @Override
    public MatterStructurePOI readNode(DataInputStream din) throws IOException {
        return MatterStructurePOI.get(din.readUTF());
    }
}
