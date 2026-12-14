import dalvik.system.PathClassLoader;
import android.os.Build;
import android.os.Looper;
import java.lang.reflect.InvocationTargetException;

/** Invoke context-free instrumentation methods with real ART and Android frameworks. */
public final class EmulatorSmoke {
    private static final String PKG = "com.opencloudgaming.opennow.";
    private static int failures;
    private static void test(ClassLoader loader, String type, String method) {
        try {
            Class<?> suite = loader.loadClass(PKG + type);
            suite.getMethod(method).invoke(suite.getConstructor().newInstance());
            System.out.println("PASS " + type + "." + method);
        } catch (Throwable t) {
            if (t instanceof InvocationTargetException) t = t.getCause();
            System.out.println("FAIL " + type + "." + method + " " + t);
            t.printStackTrace(System.out);
            failures++;
        }
    }
    public static void main(String[] args) {
        Looper.prepare();
        String path = args[0];
        PathClassLoader loader = new PathClassLoader(path + "/suites.jar", path, ClassLoader.getSystemClassLoader());
        Thread.currentThread().setContextClassLoader(loader);
        System.out.println("Emulator " + Build.VERSION.SDK_INT + " " + Build.SUPPORTED_ABIS[0]);
        test(loader, "BaselineDeviceSmokeTest", "bundledNvstLibraryCreatesAndStopsAnIdleHandle");
        if (Build.VERSION.SDK_INT >= 36)
            test(loader, "NativeCodecProbeInstrumentedTest", "android16MetadataProbeSupportsRepeatedQueriesWithoutAllocatingCodecs");
        test(loader, "NvstAudioOutputInstrumentedTest", "idleTicksApplyMuteAndUnmuteWithoutAnotherPacket");
        test(loader, "NvstAudioOutputInstrumentedTest", "finalOpusPacketDrainsWithoutAnotherNetworkPacketAcrossRestart");
        System.exit(failures == 0 ? 0 : 1);
    }
}
