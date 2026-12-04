package net.awkay.spanishreader.diagnostic;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Minimal read-only reader for the sealed NumPy {@code .npz} archives.
 *
 * <p>An {@code .npz} file is a ZIP of {@code .npy} members, and a {@code .npy}
 * member is a magic string, a version, a header length, a Python-dict header and
 * then the raw C-order array bytes. This reader supports what the frozen Stage D
 * tensors actually contain: little-endian 2-D {@code <f4} and {@code <i8}
 * arrays. Anything else is rejected rather than guessed at.
 *
 * <p>Used only by {@link AnchoredSemdev03Replay}; it never runs on a device.
 */
final class NpzReader {

    private static final byte[] MAGIC = {(byte) 0x93, 'N', 'U', 'M', 'P', 'Y'};

    private final Map<String, float[][]> floats = new HashMap<>();

    private NpzReader() {
    }

    static NpzReader read(Path path) throws IOException {
        NpzReader reader = new NpzReader();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(path))) {
            ZipEntry entry;
            boolean any = false;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                byte[] data = drain(zip);
                reader.parse(entry.getName(), data);
                any = true;
            }
            if (!any) throw new IOException("empty archive: " + path);
        }
        return reader;
    }

    /** The named 2-D {@code <f4} array. */
    float[][] floats(String name) {
        float[][] value = floats.get(name);
        if (value == null) {
            throw new IllegalArgumentException("array " + name + " is missing or not <f4");
        }
        return value;
    }

    private static byte[] drain(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
        byte[] buffer = new byte[1 << 16];
        int read;
        while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
        return out.toByteArray();
    }

    private void parse(String name, byte[] data) throws IOException {
        String member = name.endsWith(".npy") ? name.substring(0, name.length() - 4) : name;
        for (int i = 0; i < MAGIC.length; i++) {
            if (data[i] != MAGIC[i]) {
                throw new IOException(member + ": not a NumPy array");
            }
        }
        int major = data[6];
        if (major != 1 && major != 2) {
            throw new IOException(member + ": unsupported npy version " + major);
        }
        int headerLength = major == 1
                ? (data[8] & 0xff) | ((data[9] & 0xff) << 8)
                : (data[8] & 0xff) | ((data[9] & 0xff) << 8)
                        | ((data[10] & 0xff) << 16) | ((data[11] & 0xff) << 24);
        int headerStart = major == 1 ? 10 : 12;
        String header = new String(data, headerStart, headerLength, StandardCharsets.ISO_8859_1);
        int payloadStart = headerStart + headerLength;

        String dtype = stringField(header, "'descr'");
        if (!"'<f4'".equals(dtype) && !"'<f8'".equals(dtype) && !"'<i8'".equals(dtype)) {
            throw new IOException(member + ": unsupported dtype " + dtype);
        }
        boolean fortran = Boolean.parseBoolean(stringField(header, "'fortran_order'").replace("0", "false"));
        if (fortran) throw new IOException(member + ": Fortran order is not supported");
        int[] shape = shape(header);
        if (shape.length != 2) {
            throw new IOException(member + ": expected a 2-D array, got " + shape.length + "-D");
        }
        int rows = shape[0];
        int columns = shape[1];
        int width = "'<f4'".equals(dtype) ? 4 : 8;
        long expected = (long) rows * columns * width;
        if (data.length - payloadStart < expected) {
            throw new IOException(member + ": truncated payload");
        }
        if (width == 4) {
            float[][] array = new float[rows][columns];
            ByteBuffer buffer = ByteBuffer.wrap(data, payloadStart, (int) expected)
                    .order(ByteOrder.LITTLE_ENDIAN);
            for (int row = 0; row < rows; row++) {
                for (int column = 0; column < columns; column++) {
                    array[row][column] = buffer.getFloat();
                }
            }
            floats.put(member, array);
        }
        // Other dtypes are accepted structurally but only <f4 is read here; the
        // frozen post-slice vectors are <f4 by contract.
    }

    private static String stringField(String header, String key) throws IOException {
        int at = header.indexOf(key);
        if (at < 0) throw new IOException("npy header has no " + key);
        int colon = header.indexOf(':', at);
        int comma = header.indexOf(',', colon);
        int end = comma < 0 ? header.indexOf('}', colon) : comma;
        return header.substring(colon + 1, end).trim();
    }

    private static int[] shape(String header) throws IOException {
        int at = header.indexOf("'shape'");
        if (at < 0) throw new IOException("npy header has no 'shape'");
        int open = header.indexOf('(', at);
        int close = header.indexOf(')', open);
        if (open < 0 || close < 0) throw new IOException("malformed shape");
        String inside = header.substring(open + 1, close).trim();
        if (inside.isEmpty()) return new int[0];
        String[] parts = inside.split(",");
        int[] shape = new int[parts.length];
        int used = 0;
        for (String part : parts) {
            String value = part.trim();
            if (value.isEmpty()) continue;
            shape[used++] = Integer.parseInt(value);
        }
        if (used != shape.length) shape = java.util.Arrays.copyOf(shape, used);
        return shape;
    }
}
