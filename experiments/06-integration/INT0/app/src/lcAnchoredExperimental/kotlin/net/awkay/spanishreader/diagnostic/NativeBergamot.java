package net.awkay.spanishreader.diagnostic;

/** JNI bridge to the upstream Bergamot translator pinned at 9271618e. */
public final class NativeBergamot {
    static {
        System.loadLibrary("bergamot_android");
    }

    private NativeBergamot() {}

    public static native String nativeInit(String configPath);

    public static native String nativeTranslate(String sentence);

    public static native String nativeModelInfo();

    public static native void nativeClose();

    public static native String nativeBuildInfo();
}
