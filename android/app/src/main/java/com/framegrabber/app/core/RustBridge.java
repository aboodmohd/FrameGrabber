package com.framegrabber.app.core;

/**
 * The bridge to the Rust frame sampling engine.
 *
 * <p>Every method here is implemented in {@code framegrabber_core}, the Rust library that ships
 * inside the app. The engine owns the sampling plan, the choice of frame, the conversion from
 * the decoder's pixels to JPEG and the naming of the output files.
 */
public final class RustBridge {

    static {
        System.loadLibrary("framegrabber_core");
    }

    private RustBridge() {
    }

    /** The timestamps to capture for a video, in microseconds. Empty when out of range. */
    public static native long[] nativePlanTargets(long durationUs, long intervalMs);

    /** The presentation timestamp of the frame chosen for each requested timestamp. */
    public static native long[] nativeSelectFrames(long[] samplePts, long[] targets);

    /** Converts one decoded frame into a JPEG. */
    public static native byte[] nativeEncodeFrame(
            byte[] yPlane,
            byte[] uPlane,
            byte[] vPlane,
            int width,
            int height,
            int yRowStride,
            int yPixelStride,
            int uRowStride,
            int uPixelStride,
            int vRowStride,
            int vPixelStride,
            int rotationDegrees,
            int quality);

    /** The file name for one captured frame. */
    public static native String nativeFrameFileName(int index, long ptsUs);

    /** A rough estimate of the space an extraction will need, in bytes. */
    public static native long nativeEstimateBytes(int width, int height, int quality);

    /** The version of the engine. */
    public static native String nativeVersion();
}
