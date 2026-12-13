package compressedge.joshattic.us.compression;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/** Updates the fixed-width QuickTime dates in the export, without remuxing the media. */
public final class Mp4Dates {
    private static final long MP4_EPOCH = 2082844800L;
    private Mp4Dates() {}

    public static void apply(File target, long takenMs, Long modifiedMs) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(target, "rw")) {
            List<long[]> fields = new ArrayList<>();
            if (!scan(raf, 0, raf.length(), 0, fields)) {
                throw new IOException("MP4 movie header has no writable date");
            }
            long taken = Math.floorDiv(takenMs, 1000) + MP4_EPOCH;
            long modified = modifiedMs == null ? taken : Math.floorDiv(modifiedMs, 1000) + MP4_EPOCH;
            for (long[] field : fields) {
                if (taken < 0 || modified < 0 || (field[1] == 0 && (taken > 0xffffffffL || modified > 0xffffffffL))) {
                    throw new IOException("Date is outside the MP4 header's supported range");
                }
            }
            for (long[] field : fields) {
                raf.seek(field[0]);
                if (field[1] == 0) {
                    raf.writeInt((int) taken);
                    raf.writeInt((int) modified);
                } else {
                    raf.writeLong(taken);
                    raf.writeLong(modified);
                }
            }
        }
    }

    // Look only in known ISO BMFF containers; never interpret video/audio payload as boxes.
    private static boolean scan(RandomAccessFile raf, long start, long end, int parent, List<long[]> fields) throws IOException {
        boolean movieHeader = false;
        for (long pos = start; end - pos >= 8;) {
            raf.seek(pos);
            long size = Integer.toUnsignedLong(raf.readInt());
            int type = raf.readInt();
            int header = 8;
            if (size == 1) {
                if (end - pos < 16) throw new IOException("Truncated extended box header");
                size = raf.readLong();
                header = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < header || size > end - pos) throw new IOException("Invalid MP4 box length");
            long body = pos + header;
            long limit = pos + size;
            if (parent == 0 && type == 0x6d6f6f76) { // moov
                movieHeader |= scan(raf, body, limit, type, fields);
            } else if ((parent == 0x6d6f6f76 && type == 0x7472616b) || // moov/trak
                       (parent == 0x7472616b && type == 0x6d646961)) { // trak/mdia
                scan(raf, body, limit, type, fields);
            } else if ((parent == 0x6d6f6f76 && type == 0x6d766864) || // mvhd
                       (parent == 0x7472616b && type == 0x746b6864) || // tkhd
                       (parent == 0x6d646961 && type == 0x6d646864)) { // mdhd
                if (limit - body < 4) throw new IOException("Truncated dated MP4 box");
                raf.seek(body);
                int version = raf.readUnsignedByte();
                if (version > 1 || limit - body < (version == 0 ? 12 : 20)) {
                    throw new IOException("Unsupported or truncated dated MP4 box");
                }
                fields.add(new long[]{body + 4, version});
                if (type == 0x6d766864) movieHeader = true;
            }
            pos = limit;
        }
        return movieHeader;
    }
}
