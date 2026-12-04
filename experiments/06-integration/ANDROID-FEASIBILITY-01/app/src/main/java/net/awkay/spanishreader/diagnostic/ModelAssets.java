package net.awkay.spanishreader.diagnostic;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Copies the frozen local model assets out of the APK into app-private files.
 * Every copied byte sequence is hashed and checked against the accepted
 * identity. Only one SimAlign ONNX model is kept on disk at a time to stay
 * within emulator storage.
 */
final class ModelAssets {
    static final String BERGAMOT_MODEL_ASSET = "models/bergamot/model.esen.intgemm.alphas.bin";
    static final String BERGAMOT_VOCAB_ASSET = "models/bergamot/vocab.esen.spm";
    static final String BERGAMOT_SHORTLIST_ASSET = "models/bergamot/lex.50.50.esen.s2t.bin";
    static final String BERGAMOT_MODEL_SHA = "4aed7734152ae0045d1a69ae49c86cfda18f53c61f90e95e1d1de1c7c7c3b033";
    static final String BERGAMOT_VOCAB_SHA = "5ae254fa9b15aa182e70fd2a6186b1333c63a29a48043a9224c6aa4fcac058ad";
    static final String BERGAMOT_SHORTLIST_SHA = "e2610211d3b9577d012638fe7e7e74ed7b4b708ce96b9e792e67c282a6492daa";
    static final String TOKENIZER_SHA = "f4a4d5bf7301717e261fafbe26e1eb967f6ba4cb3ae0ab7a29f4642ec229f386";
    static final String VOCAB_TXT_SHA = "fe0fda7c425b48c516fc8f160d594c8022a0808447475c1a7c6d6479763f310c";
    static final String TOKENIZER_CONFIG_SHA = "0f6d13e6f4da6f9e24f22ada6bc3be571123d858d7c0c05a8a7cd55a9c23c2e8";
    static final String INVENTORY_SHA = "3f5f94e3faca733fa25f7d586c461cdec842fca2f434d68192ce1532c0c4a18e";
    static final String INVENTORY_SOURCE_SHA = "89f8da5a74a997662dc0c6ac55519bc68329afe6b094b269321c9e54ea05e8ae";
    static final long INVENTORY_SOURCE_BYTES = 91212903L;
    static final int INVENTORY_SEQUENCES = 92365;

    private static final String MODEL_DIR = "models/bergamot";
    private static final String SIMALIGN_DIR = "models/simalign";

    interface Progress {
        void onProgress(String message, long bytes, long total);
    }

    private final Context context;
    private final File root;

    ModelAssets(Context context) {
        this.context = context.getApplicationContext();
        this.root = new File(this.context.getFilesDir(), "diagnostic-assets");
    }

    File bergamotModel() {
        return new File(root, MODEL_DIR + "/model.esen.intgemm.alphas.bin");
    }

    File bergamotVocab() {
        return new File(root, MODEL_DIR + "/vocab.esen.spm");
    }

    File bergamotShortlist() {
        return new File(root, MODEL_DIR + "/lex.50.50.esen.s2t.bin");
    }

    File simalignOnnx(Config config) {
        return new File(root, SIMALIGN_DIR + "/" + new File(config.onnxAsset).getName());
    }

    File simalignVocab() {
        return new File(root, SIMALIGN_DIR + "/vocab.txt");
    }

    File simalignTokenizerConfig() {
        return new File(root, SIMALIGN_DIR + "/tokenizer_config.json");
    }

    File simalignTokenizerJson() {
        return new File(root, SIMALIGN_DIR + "/tokenizer.json");
    }

    File configFile() {
        return new File(root, MODEL_DIR + "/config.yml");
    }

    File inventoryFile() {
        return new File(root, "inventory/u_inventory.txt");
    }

    void ensureBergamot(Progress progress) throws IOException {
        ensureDir(bergamotModel().getParentFile());
        copyVerified(BERGAMOT_MODEL_ASSET, bergamotModel(), BERGAMOT_MODEL_SHA, progress);
        copyVerified(BERGAMOT_VOCAB_ASSET, bergamotVocab(), BERGAMOT_VOCAB_SHA, progress);
        copyVerified(BERGAMOT_SHORTLIST_ASSET, bergamotShortlist(), BERGAMOT_SHORTLIST_SHA, progress);
        writeConfig();
    }

    void ensureTokenizer(Progress progress) throws IOException {
        ensureDir(simalignVocab().getParentFile());
        copyVerified("models/simalign/tokenizer.json", simalignTokenizerJson(), TOKENIZER_SHA, progress);
        copyVerified("models/simalign/vocab.txt", simalignVocab(), VOCAB_TXT_SHA, progress);
        copyVerified("models/simalign/tokenizer_config.json", simalignTokenizerConfig(),
                TOKENIZER_CONFIG_SHA, progress);
    }

    void ensureSimAlign(Config config, Progress progress) throws IOException {
        if (!config.usesSimAlign) return;
        ensureTokenizer(progress);
        File target = simalignOnnx(config);
        ensureDir(target.getParentFile());
        for (Config other : Config.selectable()) {
            if (other.usesSimAlign && other != config
                    && !other.onnxAsset.equals(config.onnxAsset)) {
                File otherFile = simalignOnnx(other);
                if (otherFile.exists() && !otherFile.delete()) {
                    throw new IOException("cannot remove previous ONNX model " + otherFile);
                }
            }
        }
        copyVerified(config.onnxAsset, target, config.onnxSha256, progress);
    }

    void ensureInventory(Progress progress) throws IOException {
        ensureDir(inventoryFile().getParentFile());
        copyVerified("inventory/u_inventory.txt", inventoryFile(), INVENTORY_SHA, progress);
        String manifestText;
        try (InputStream in = context.getAssets().open("inventory/u_inventory.manifest.json")) {
            manifestText = Json.readAll(in);
        }
        try {
            org.json.JSONObject manifest = new org.json.JSONObject(manifestText);
            if (!INVENTORY_SHA.equals(manifest.getString("sha256"))) {
                throw new IOException("inventory projection manifest hash mismatch");
            }
            if (!INVENTORY_SOURCE_SHA.equals(manifest.getString("source_sha256"))) {
                throw new IOException("inventory source manifest hash mismatch");
            }
            if (manifest.optInt("sequences", -1) != INVENTORY_SEQUENCES) {
                throw new IOException("inventory sequence count mismatch");
            }
            if (manifest.optLong("source_bytes", -1) != INVENTORY_SOURCE_BYTES) {
                throw new IOException("inventory source byte count mismatch");
            }
        } catch (org.json.JSONException error) {
            throw new IOException("inventory manifest is malformed", error);
        }
    }

    private void writeConfig() throws IOException {
        String model = bergamotModel().getAbsolutePath();
        String vocab = bergamotVocab().getAbsolutePath();
        String shortlist = bergamotShortlist().getAbsolutePath();
        String config = "models:\n"
                + "  - " + model + "\n"
                + "vocabs:\n"
                + "  - " + vocab + "\n"
                + "  - " + vocab + "\n"
                + "shortlist:\n"
                + "  - " + shortlist + "\n"
                + "  - false\n"
                + "beam-size: 1\n"
                + "normalize: 1.0\n"
                + "word-penalty: 0\n"
                + "max-length-break: 128\n"
                + "mini-batch-words: 1024\n"
                + "workspace: 128\n"
                + "max-length-factor: 2.0\n"
                + "skip-cost: true\n"
                + "cpu-threads: 1\n"
                + "quiet: true\n"
                + "quiet-translation: true\n"
                + "gemm-precision: int8shiftAlphaAll\n"
                + "alignment: soft\n";
        Json.writeAtomic(configFile(), config);
    }

    private void copyVerified(String assetName, File target, String expectedSha,
                              Progress progress) throws IOException {
        if (target.exists() && target.length() > 0) {
            File marker = new File(target.getPath() + ".sha256");
            if (marker.exists()) {
                String recorded = new String(readSmall(marker), java.nio.charset.StandardCharsets.UTF_8).trim();
                if (recorded.equals(expectedSha)) return;
            }
            String actual = Json.sha256(target);
            if (actual.equals(expectedSha)) {
                Json.writeAtomic(marker, expectedSha + "\n");
                return;
            }
            if (!target.delete()) throw new IOException("cannot remove corrupt asset " + target);
        }
        long total = assetLength(assetName);
        File temp = new File(target.getPath() + ".part");
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException(e);
        }
        long copied = 0;
        long lastReport = 0;
        try (InputStream in = context.getAssets().open(assetName);
             FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[1024 * 1024];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
                copied += read;
                long now = System.nanoTime();
                if (progress != null && (now - lastReport > 500_000_000L || copied == total)) {
                    lastReport = now;
                    progress.onProgress("copy " + assetName, copied, total);
                }
            }
            out.getFD().sync();
        }
        StringBuilder hash = new StringBuilder(64);
        for (byte b : digest.digest()) hash.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        if (!hash.toString().equals(expectedSha)) {
            temp.delete();
            throw new IOException("asset hash mismatch for " + assetName + ": " + hash);
        }
        if (!temp.renameTo(target)) throw new IOException("cannot install " + target);
        Json.writeAtomic(new File(target.getPath() + ".sha256"), expectedSha + "\n");
    }

    private long assetLength(String assetName) {
        try {
            return context.getAssets().openFd(assetName).getLength();
        } catch (IOException ignored) {
            return -1;
        }
    }

    private static byte[] readSmall(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) Math.min(file.length(), 256)];
            int read = in.read(data);
            if (read < 0) return new byte[0];
            byte[] out = new byte[read];
            System.arraycopy(data, 0, out, 0, read);
            return out;
        }
    }

    private static void ensureDir(File dir) throws IOException {
        if (dir != null && !dir.exists() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
    }

    long apkBytes() {
        try {
            return new File(context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), 0).sourceDir).length();
        } catch (Exception e) {
            return -1;
        }
    }

    String sizeJson() {
        StringBuilder out = new StringBuilder();
        out.append("{\"apk_bytes\":").append(apkBytes());
        appendSize(out, "bergamot_model_bytes", bergamotModel());
        appendSize(out, "bergamot_vocab_bytes", bergamotVocab());
        appendSize(out, "bergamot_shortlist_bytes", bergamotShortlist());
        appendSize(out, "simalign_int8_onnx_bytes", simalignOnnx(Config.B_INT8));
        appendSize(out, "simalign_fp32_onnx_bytes", simalignOnnx(Config.B_FP32));
        appendSize(out, "simalign_vocab_bytes", simalignVocab());
        appendSize(out, "inventory_bytes", inventoryFile());
        out.append("}");
        return out.toString();
    }

    private static void appendSize(StringBuilder out, String name, File file) {
        out.append(",\"").append(name).append("\":").append(file.exists() ? file.length() : -1);
    }
}
