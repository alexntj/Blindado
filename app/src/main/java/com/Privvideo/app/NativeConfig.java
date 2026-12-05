package com.Privvideo.app;

/** URLs fornecidas pelo servidor nativo; não manter endpoints em strings Kotlin. */
public final class NativeConfig {
    static {
        System.loadLibrary("ghost");
    }
    private NativeConfig() {}
    public static native String statusUrl();
    public static native String keyValidateUrl();
    public static native String keyStatusUrl();
}
