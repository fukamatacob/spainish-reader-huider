package net.awkay.spanishreader.diagnostic;

/**
 * Diagnostic configurations.
 *
 * <p>A, B-INT8 and B-FP32 are the accepted configurations and their labels,
 * assets and contracts must not change. B-INT8-ANCHORED is an explicitly
 * selectable experimental mode: it uses the same INT8 model asset as B-INT8,
 * performs exactly the same single MT/ONNX execution, and reports the SimAlign
 * baseline and the anchored candidate as two independent results.
 *
 * <p>The experimental mode is never a default and is never activated implicitly
 * by an existing A/B/C evaluation run; selection is always by explicit label.
 */
public enum Config {
    A("A", "Bergamot Native + U-LONGEST", false, false, null, null),
    B_INT8("B-INT8", "Bergamot + U-LONGEST + SimAlign INT8 ArgMax", true, false,
            "models/simalign/compacted-8layer-int8.onnx",
            "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c"),
    B_FP32("B-FP32", "Bergamot + U-LONGEST + SimAlign FP32 ArgMax", true, false,
            "models/simalign/compacted-8layer-fp32.onnx",
            "21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7"),
    B_INT8_ANCHORED("B-INT8-ANCHORED",
            "Bergamot + U-LONGEST + SimAlign INT8 ArgMax + Anchored (experimental)",
            true, true,
            "models/simalign/compacted-8layer-int8.onnx",
            "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c");

    public final String label;
    public final String description;
    public final boolean usesSimAlign;
    /** True only for the explicitly selected experimental anchored mode. */
    public final boolean usesAnchored;
    public final String onnxAsset;
    public final String onnxSha256;

    Config(String label, String description, boolean usesSimAlign, boolean usesAnchored,
           String onnxAsset, String onnxSha256) {
        this.label = label;
        this.description = description;
        this.usesSimAlign = usesSimAlign;
        this.usesAnchored = usesAnchored;
        this.onnxAsset = onnxAsset;
        this.onnxSha256 = onnxSha256;
    }

    /** The accepted configurations, in their frozen order. */
    public static Config[] accepted() {
        return new Config[]{A, B_INT8, B_FP32};
    }

    /** The configurations the diagnostic UI offers, in its frozen order. */
    public static Config[] selectable() {
        return new Config[]{A, B_INT8, B_FP32, B_INT8_ANCHORED};
    }

    public boolean experimental() {
        return this == B_INT8_ANCHORED;
    }

    public static Config fromLabel(String label) {
        for (Config config : values()) if (config.label.equals(label)) return config;
        return A;
    }
}
