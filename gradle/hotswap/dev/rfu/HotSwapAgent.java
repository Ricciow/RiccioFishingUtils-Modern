package dev.rfu;

import java.io.File;
import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URI;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

/** Runs in the system class loader, outside Fabric's game class loader. */
public final class HotSwapAgent implements ClassFileTransformer {
    private static final String CHANGE = "rfu.hotswap.lastChange";

    public static void premain(String options, Instrumentation instrumentation) throws IOException {
        if ("idea".equals(options)) {
            try (var launcher = new JarFile(System.getProperty("java.class.path"))) {
                String paths = launcher.getManifest().getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
                System.setProperty("java.class.path", Arrays.stream(paths.split(" "))
                        .map(uri -> Path.of(URI.create(uri)).toString())
                        .collect(Collectors.joining(File.pathSeparator)));
            }
        }
        System.setProperty(CHANGE, "0");
        instrumentation.addTransformer(new HotSwapAgent());
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined,
                            ProtectionDomain domain, byte[] bytes) {
        // Never load game classes or run callbacks while the VM is redefining a batch.
        if (redefined != null && redefined.getName().startsWith("cloud.glitchdev.rfu.")) {
            System.setProperty(CHANGE, Long.toString(System.nanoTime()));
        }
        return null;
    }
}
