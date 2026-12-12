package dev.zyzy.jev.city.economy;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.Map;

/** Actual 1.21.1 codecs with Fabric's package access fix, without game Mixins or a server. */
final class EmeraldCodecTestRuntime {
    private static final Map<String, Class<?>> SUITES = new HashMap<>();
    private static final CodecLoader LOADER = new CodecLoader();

    static synchronized void run(String suiteName, String methodName) throws Throwable {
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        try {
            Class<?> suite = SUITES.get(suiteName);
            if (suite == null) {
                Thread.currentThread().setContextClassLoader(LOADER);
                suite = LOADER.loadClass(suiteName);
                var initialize = suite.getDeclaredMethod("initializeRegistries");
                initialize.setAccessible(true); initialize.invoke(null); SUITES.put(suiteName, suite);
            }
            Thread.currentThread().setContextClassLoader(suite.getClassLoader());
            var constructor = suite.getDeclaredConstructor(); constructor.setAccessible(true);
            var method = suite.getDeclaredMethod(methodName); method.setAccessible(true);
            method.invoke(constructor.newInstance());
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        } finally { Thread.currentThread().setContextClassLoader(previous); }
    }

    private static final class CodecLoader extends ClassLoader {
        CodecLoader() { super(EmeraldCodecTestRuntime.class.getClassLoader()); }
        @Override protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("net.minecraft.") && !name.startsWith("dev.zyzy.jev.city.")
                    && !name.equals("dev.zyzy.jev.village.VillageStoreState")
                    && !name.startsWith("dev.zyzy.jev.village.VillageStoreState$")
                    && !name.equals("dev.zyzy.jev.village.VillageStoreTransfer")
                    && !name.startsWith("dev.zyzy.jev.village.VillageStoreTransfer$")
                    && !name.equals("dev.zyzy.jev.village.VillageFarmHarvest")
                    && !name.startsWith("dev.zyzy.jev.village.VillageFarmHarvest$"))
                return super.loadClass(name, resolve);
            Class<?> result = findLoadedClass(name);
            if (result == null) {
                try (var stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (stream == null) throw new ClassNotFoundException(name);
                    byte[] bytes = stream.readAllBytes();
                    if (name.startsWith("net.minecraft.")) bytes = fixPackageAccess(bytes);
                    result = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException | ReflectiveOperationException failure) {
                    throw new ClassNotFoundException("MC economy codec access fix failed: " + name, failure);
                }
            }
            if (resolve) resolveClass(result); return result;
        }
        private byte[] fixPackageAccess(byte[] bytes) throws ReflectiveOperationException {
            ClassLoader parent = getParent();
            Class<?> readerType = parent.loadClass("org.objectweb.asm.ClassReader");
            Class<?> writerType = parent.loadClass("org.objectweb.asm.ClassWriter");
            Class<?> visitorType = parent.loadClass("org.objectweb.asm.ClassVisitor");
            Class<?> fixerType = parent.loadClass("net.fabricmc.loader.impl.transformer.PackageAccessFixer");
            Object reader = readerType.getConstructor(byte[].class).newInstance((Object) bytes);
            Object writer = writerType.getConstructor(readerType, int.class).newInstance(reader, 0);
            Object fixer = fixerType.getConstructor(int.class, visitorType).newInstance(589824, writer);
            readerType.getMethod("accept", visitorType, int.class).invoke(reader, fixer, 0);
            return (byte[]) writerType.getMethod("toByteArray").invoke(writer);
        }
    }
}
