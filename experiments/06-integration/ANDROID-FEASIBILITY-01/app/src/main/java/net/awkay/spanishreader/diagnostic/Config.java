package net.awkay.spanishreader.diagnostic;

public enum Config {
    A("A", "Bergamot Native + U-LONGEST", false, null, null),
    B_INT8("B-INT8", "Bergamot + U-LONGEST + SimAlign INT8 ArgMax", true,
            "models/simalign/compacted-8layer-int8.onnx",
            "41c0e6ffd8386b746c900a971f04b172b64b922e503e6bfaf19d0a35ebc2594c"),
    B_FP32("B-FP32", "Bergamot + U-LONGEST + SimAlign FP32 ArgMax", true,
            "models/simalign/compacted-8layer-fp32.onnx",
            "21dac1f68fb5792c6767c9dbefe0a8443680b53451c61fa5e5b1c2241a3453f7");

    public final String label;
    public final String description;
    public final boolean usesSimAlign;
    public final String onnxAsset;
    public final String onnxSha256;

    Config(String label, String description, boolean usesSimAlign, String onnxAsset, String onnxSha256) {
        this.label = label;
        this.description = description;
        this.usesSimAlign = usesSimAlign;
        this.onnxAsset = onnxAsset;
        this.onnxSha256 = onnxSha256;
    }

    public static Config fromLabel(String label) {
        for (Config config : values()) if (config.label.equals(label)) return config;
        return A;
    }
}
