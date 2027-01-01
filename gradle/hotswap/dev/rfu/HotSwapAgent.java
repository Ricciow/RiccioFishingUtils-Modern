package dev.rfu;

import java.io.File;
import java.io.IOException;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.CRC32;

/** Runs in the system class loader, outside Fabric's game class loader. */
public final class HotSwapAgent implements ClassFileTransformer {
    private static final String CHANGE = "rfu.hotswap.lastChange";
    private static final String LAST_COUNT = "rfu.hotswap.lastCount";
    private static final String LAST_WARNING = "rfu.hotswap.lastWarning";
    private static final String LAST_WARNING_TIME = "rfu.hotswap.lastWarningTime";
    private static final String LAST_ERROR = "rfu.hotswap.lastError";
    private static final String LAST_ERROR_TIME = "rfu.hotswap.lastErrorTime";
    private static final String CLASSES_PROP = "rfu.hotswap.classes";

    private static final String PACKAGE_PREFIX_DOT = "cloud.glitchdev.rfu.";
    private static final String PACKAGE_PREFIX_SLASH = "cloud/glitchdev/rfu/";
    private static final String MIXIN_PREFIX_DOT = "cloud.glitchdev.rfu.mixin.";

    private static final long POLL_INTERVAL_MS = 250L;
    private static final long QUIET_PERIOD_NS = 400_000_000L;

    private final ConcurrentHashMap<String, ByteDigest> loadedDigests = new ConcurrentHashMap<>();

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
        HotSwapAgent agent = new HotSwapAgent();
        instrumentation.addTransformer(agent);
        agent.startWatcher(instrumentation);
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined,
                            ProtectionDomain domain, byte[] bytes) {
        // Never load game classes or run callbacks while the VM is redefining a batch.
        if (bytes != null) {
            if (redefined != null && redefined.getName().startsWith(PACKAGE_PREFIX_DOT)) {
                loadedDigests.put(redefined.getName(), ByteDigest.of(bytes));
                System.setProperty(CHANGE, Long.toString(System.nanoTime()));
            } else if (name != null && name.startsWith(PACKAGE_PREFIX_SLASH)) {
                loadedDigests.put(name.replace('/', '.'), ByteDigest.of(bytes));
            }
        }
        return null;
    }

    private void startWatcher(Instrumentation instrumentation) {
        List<Path> classDirs = resolveClassDirs();
        if (classDirs.isEmpty()) return;

        Thread watcher = new Thread(() -> watchLoop(instrumentation, classDirs), "RFU-HotSwap-Watcher");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MIN_PRIORITY);
        watcher.start();
    }

    private void watchLoop(Instrumentation instrumentation, List<Path> classDirs) {
        Map<Path, FileStamp> knownStamps = new HashMap<>();
        scanInitial(classDirs, knownStamps);

        Map<String, Path> pendingClasses = new LinkedHashMap<>();
        long lastDetectedNs = 0L;

        while (true) {
            try {
                Thread.sleep(POLL_INTERVAL_MS);
            } catch (InterruptedException ignored) {
                return;
            }

            if (scanChanges(classDirs, knownStamps, pendingClasses)) {
                lastDetectedNs = System.nanoTime();
            }

            if (!pendingClasses.isEmpty() && System.nanoTime() - lastDetectedNs >= QUIET_PERIOD_NS) {
                Map<String, Path> batch = new LinkedHashMap<>(pendingClasses);
                pendingClasses.clear();
                applyBatch(instrumentation, batch);
            }
        }
    }

    private void applyBatch(Instrumentation instrumentation, Map<String, Path> batch) {
        Map<String, byte[]> changedBytes = new LinkedHashMap<>();
        List<String> mixinChanges = new ArrayList<>();

        for (Map.Entry<String, Path> entry : batch.entrySet()) {
            String className = entry.getKey();
            Path path = entry.getValue();
            byte[] bytes = readValidClassFile(path);
            if (bytes == null) continue;

            ByteDigest newDigest = ByteDigest.of(bytes);
            ByteDigest currentDigest = loadedDigests.get(className);
            if (newDigest.equals(currentDigest)) continue;

            changedBytes.put(className, bytes);
            if (className.startsWith(MIXIN_PREFIX_DOT)) {
                mixinChanges.add(simpleName(className));
            }
        }

        if (changedBytes.isEmpty()) return;

        List<ClassDefinition> definitions = new ArrayList<>();
        for (Class<?> loaded : instrumentation.getAllLoadedClasses()) {
            String name = loaded.getName();
            byte[] bytes = changedBytes.get(name);
            if (bytes != null && instrumentation.isModifiableClass(loaded)) {
                definitions.add(new ClassDefinition(loaded, bytes));
            }
        }

        if (definitions.isEmpty()) {
            if (!mixinChanges.isEmpty()) {
                String names = String.join(", ", mixinChanges);
                System.setProperty(LAST_WARNING, "Mixin changes (" + names + ") require a client restart.");
                System.setProperty(LAST_WARNING_TIME, Long.toString(System.nanoTime()));
            }
            return;
        }

        try {
            instrumentation.redefineClasses(definitions.toArray(ClassDefinition[]::new));
            System.setProperty(LAST_COUNT, Integer.toString(definitions.size()));
            System.setProperty(CHANGE, Long.toString(System.nanoTime()));
            if (!mixinChanges.isEmpty()) {
                String names = String.join(", ", mixinChanges);
                System.setProperty(LAST_WARNING, "Mixin changes (" + names + ") require a client restart.");
                System.setProperty(LAST_WARNING_TIME, Long.toString(System.nanoTime()));
            }
        } catch (Throwable failure) {
            System.err.println("[RFU/HotSwap] Failed to redefine " + definitions.size() + " class(es): " + failure);
            failure.printStackTrace(System.err);
            String detail = failure.getMessage();
            String summary = detail == null || detail.isBlank()
                    ? failure.getClass().getSimpleName()
                    : failure.getClass().getSimpleName() + ": " + detail;
            System.setProperty(LAST_ERROR, summary);
            System.setProperty(LAST_ERROR_TIME, Long.toString(System.nanoTime()));
        }
    }

    private static void scanInitial(List<Path> classDirs, Map<Path, FileStamp> knownStamps) {
        for (Path root : classDirs) {
            File pkgDir = root.resolve("cloud").resolve("glitchdev").resolve("rfu").toFile();
            walkClassFiles(pkgDir, file -> knownStamps.put(file.toPath(), new FileStamp(file.lastModified(), file.length())));
        }
    }

    private static boolean scanChanges(List<Path> classDirs, Map<Path, FileStamp> knownStamps, Map<String, Path> pending) {
        boolean foundAny = false;
        for (Path root : classDirs) {
            File pkgDir = root.resolve("cloud").resolve("glitchdev").resolve("rfu").toFile();
            if (!pkgDir.isDirectory()) continue;
            List<File> changed = new ArrayList<>();
            walkClassFiles(pkgDir, file -> {
                Path path = file.toPath();
                FileStamp stamp = new FileStamp(file.lastModified(), file.length());
                FileStamp previous = knownStamps.put(path, stamp);
                if (!stamp.equals(previous)) {
                    changed.add(file);
                }
            });
            for (File file : changed) {
                String className = toClassName(root, file.toPath());
                if (className != null) {
                    pending.put(className, file.toPath());
                    foundAny = true;
                }
            }
        }
        return foundAny;
    }

    private static void walkClassFiles(File dir, java.util.function.Consumer<File> consumer) {
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                walkClassFiles(child, consumer);
            } else if (child.getName().endsWith(".class")) {
                consumer.accept(child);
            }
        }
    }

    private static String toClassName(Path root, Path classFile) {
        Path rel = root.relativize(classFile);
        String str = rel.toString();
        if (!str.endsWith(".class")) return null;
        return str.substring(0, str.length() - 6).replace(File.separatorChar, '.').replace('/', '.');
    }

    private static String simpleName(String className) {
        int dot = className.lastIndexOf('.');
        return dot >= 0 ? className.substring(dot + 1) : className;
    }

    private static byte[] readValidClassFile(Path path) {
        try {
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length < 4) return null;
            if ((bytes[0] & 0xFF) != 0xCA || (bytes[1] & 0xFF) != 0xFE
                    || (bytes[2] & 0xFF) != 0xBA || (bytes[3] & 0xFF) != 0xBE) {
                return null;
            }
            return bytes;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static List<Path> resolveClassDirs() {
        String prop = System.getProperty(CLASSES_PROP);
        List<Path> dirs = new ArrayList<>();
        if (prop != null && !prop.isBlank()) {
            for (String entry : prop.split(Pattern.quote(File.pathSeparator))) {
                if (!entry.isBlank()) dirs.add(Path.of(entry));
            }
            if (!dirs.isEmpty()) return dirs;
        }
        try {
            Path jarPath = Path.of(HotSwapAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path hotswapDir = jarPath.getParent();
            Path buildDir = hotswapDir != null ? hotswapDir.getParent() : null;
            if (buildDir != null) {
                dirs.add(buildDir.resolve("classes").resolve("kotlin").resolve("main"));
                dirs.add(buildDir.resolve("classes").resolve("java").resolve("main"));
            }
        } catch (Exception ignored) {
        }
        return dirs;
    }

    private record FileStamp(long lastModified, long length) {}

    private record ByteDigest(long fnv64, int crc32, int length) {
        static ByteDigest of(byte[] bytes) {
            long fnv = 0xcbf29ce484222325L;
            for (byte b : bytes) {
                fnv ^= (b & 0xffL);
                fnv *= 0x100000001b3L;
            }
            CRC32 crc = new CRC32();
            crc.update(bytes);
            return new ByteDigest(fnv, (int) crc.getValue(), bytes.length);
        }
    }
}
