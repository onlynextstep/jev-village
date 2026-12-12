package dev.zyzy.jev.city.durability;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.Map;

/**
 * Bare JUnit does not run Knot's development package-access fix: Yarn separates classes
 * which shared an obfuscated package. Run the actual MC codec tests in a private loader
 * applying Fabric Loader's own PackageAccessFixer, without modifying any jar or game output.
 * This does not apply gameplay Mixins or constitute a game-runtime integration test.
 */
final class MinecraftCodecTestRuntime {
    private static final Map<String, Class<?>> SUITES = new HashMap<>();
    // All codec suites use the same fixed-version registry universe; bootstrap Blocks once.
    // run() remains serialized, and each test still creates its own mutable inventories/state.
    private static final CodecLoader LOADER = new CodecLoader();

    static synchronized void run(String suiteName, String methodName) throws Throwable {
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        try {
            Class<?> suite = SUITES.get(suiteName);
            if (suite == null) {
                var loader = LOADER;
                Thread.currentThread().setContextClassLoader(loader);
                suite = loader.loadClass(suiteName);
                var initialize = suite.getDeclaredMethod("initializeRegistries");
                initialize.setAccessible(true);
                initialize.invoke(null);
                SUITES.put(suiteName, suite);
            }
            Thread.currentThread().setContextClassLoader(suite.getClassLoader());
            var constructor = suite.getDeclaredConstructor(); constructor.setAccessible(true);
            var method = suite.getDeclaredMethod(methodName); method.setAccessible(true);
            method.invoke(constructor.newInstance());
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }

    private static final class CodecLoader extends ClassLoader {
        CodecLoader() { super(MinecraftCodecTestRuntime.class.getClassLoader()); }
        @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            boolean isolated = name.startsWith("net.minecraft.")
                    || name.startsWith("dev.zyzy.jev.city.durability.");
            if (!isolated) return super.loadClass(name, resolve);
            Class<?> result = findLoadedClass(name);
            if (result == null) {
                String resource = name.replace('.', '/') + ".class";
                try (var stream = getParent().getResourceAsStream(resource)) {
                    if (stream == null) throw new ClassNotFoundException(name);
                    byte[] bytes = stream.readAllBytes();
                    if (name.startsWith("net.minecraft.")) bytes = fixPackageAccess(bytes);
                    result = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException | ReflectiveOperationException failure) {
                    throw new ClassNotFoundException("MC test runtime access fix failed: " + name, failure);
                }
            }
            if (resolve) resolveClass(result);
            return result;
        }

        private byte[] fixPackageAccess(byte[] original) throws ReflectiveOperationException {
            // Reflection keeps this adapter independent of a second ASM dependency/version.
            ClassLoader parent = getParent();
            Class<?> readerType = parent.loadClass("org.objectweb.asm.ClassReader");
            Class<?> writerType = parent.loadClass("org.objectweb.asm.ClassWriter");
            Class<?> visitorType = parent.loadClass("org.objectweb.asm.ClassVisitor");
            Class<?> fixerType = parent.loadClass("net.fabricmc.loader.impl.transformer.PackageAccessFixer");
            Object reader = readerType.getConstructor(byte[].class).newInstance((Object)original);
            Object writer = writerType.getConstructor(readerType, int.class).newInstance(reader, 0);
            Object fixer = fixerType.getConstructor(int.class, visitorType).newInstance(589824, writer); // ASM9
            readerType.getMethod("accept", visitorType, int.class).invoke(reader, fixer, 0);
            return (byte[])writerType.getMethod("toByteArray").invoke(writer);
        }
    }
}
