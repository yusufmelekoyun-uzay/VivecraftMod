package org.vivecraft.util;

public class VLoader {
    static {
        // QuestCraft 6.0.0 APKs ship these natives as libvloader.so, newer builds as libqcxr.so
        try {
            System.loadLibrary("vloader");
        } catch (UnsatisfiedLinkError e) {
            System.loadLibrary("qcxr");
        }
    }

    public static native long getEGLContext();

    public static native long getEGLConfig();

    public static native long getEGLDisplay();

    public static native long getDalvikVM();

    public static native long getDalvikActivity();

    public static native void setupAndroid();
}
