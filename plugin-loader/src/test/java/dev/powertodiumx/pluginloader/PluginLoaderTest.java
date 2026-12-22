package dev.powertodiumx.pluginloader;

import dev.powertodiumx.pluginapi.PluginManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginLoaderTest {
    private static final String EVENTS = "powertodiumx.pluginloader.test.events";

    @TempDir
    Path temp;

    @Test
    void loadsDependenciesAndUnloadsInReverseOrder() throws Exception {
        System.clearProperty(EVENTS);
        Path root = temp.resolve("plugins");
        createPlugin(root, "base", "BasePlugin", List.of(), "");
        createPlugin(root, "child", "ChildPlugin", List.of("base"), "");
        PluginManager manager = new PluginManager();
        try (PluginLoader loader = new PluginLoader(root, manager)) {
            loader.loadAll();
            assertEquals(List.of("base", "child"), loader.getLoadOrder());
            assertEquals(2, manager.size());
            assertEquals("base:enable;child:enable;", System.getProperty(EVENTS));
            assertThrows(IllegalStateException.class, () -> loader.unload("base"));
            loader.unload("child");
            assertEquals(List.of("base"), loader.getLoadOrder());
        }
        assertEquals("base:enable;child:enable;child:disable;base:disable;", System.getProperty(EVENTS));
        assertEquals(0, manager.size());
        System.clearProperty(EVENTS);
    }

    @Test
    void rejectsMissingDependenciesAndCycles() throws Exception {
        Path missingRoot = temp.resolve("missing");
        createPlugin(missingRoot, "broken", "BrokenPlugin", List.of("absent"), "");
        PluginLoader missingLoader = new PluginLoader(missingRoot, new PluginManager());
        assertThrows(IOException.class, missingLoader::loadAll);
        missingLoader.close();

        Path cycleRoot = temp.resolve("cycle");
        createPlugin(cycleRoot, "one", "OnePlugin", List.of("two"), "");
        createPlugin(cycleRoot, "two", "TwoPlugin", List.of("one"), "");
        PluginLoader cycleLoader = new PluginLoader(cycleRoot, new PluginManager());
        assertThrows(IOException.class, cycleLoader::loadAll);
        cycleLoader.close();
    }

    @Test
    void rollsBackWhenEnableFails() throws Exception {
        System.clearProperty(EVENTS);
        Path root = temp.resolve("failing");
        createPlugin(root, "failing", "FailingPlugin", List.of(),
                "public void onEnable() { throw new IllegalStateException(\"expected\"); }");
        PluginManager manager = new PluginManager();
        try (PluginLoader loader = new PluginLoader(root, manager)) {
            assertThrows(IllegalStateException.class, loader::loadAll);
            assertEquals(0, manager.size());
            assertTrue(loader.getLoadOrder().isEmpty());
        }
    }

    private void createPlugin(Path root, String name, String className, List<String> depends, String extraMethods)
            throws IOException {
        Path directory = root.resolve(name);
        Files.createDirectories(directory);
        Path sourceDirectory = temp.resolve("src-" + name);
        Path classesDirectory = temp.resolve("classes-" + name);
        Files.createDirectories(sourceDirectory);
        Files.createDirectories(classesDirectory);
        String packageName = "sample." + name;
        String lifecycleMethods = extraMethods.isEmpty()
                ? "  public void onEnable() { System.setProperty(\"" + EVENTS + "\", System.getProperty(\"" + EVENTS + "\", \"\") + \"" + name + ":enable;\"); }\n"
                + "  public void onDisable() { System.setProperty(\"" + EVENTS + "\", System.getProperty(\"" + EVENTS + "\", \"\") + \"" + name + ":disable;\"); }\n"
                : extraMethods;
        String source = "package " + packageName + ";\n"
                + "public class " + className + " implements dev.powertodiumx.pluginapi.Plugin {\n"
                + "  public String getName() { return \"" + name + "\"; }\n"
                + lifecycleMethods + "\n}\n";
        Path sourceFile = sourceDirectory.resolve(className + ".java");
        Files.writeString(sourceFile, source);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException("Tests require a JDK compiler");
        }
        int result = compiler.run(null, null, null, "-classpath", System.getProperty("java.class.path"),
                "-d", classesDirectory.toString(), sourceFile.toString());
        assertEquals(0, result, "Plugin compilation failed");
        Path jar = directory.resolve(name + ".jar");
        try (OutputStream output = Files.newOutputStream(jar);
             JarOutputStream jarOutput = new JarOutputStream(output)) {
            try (Stream<Path> paths = Files.walk(classesDirectory)) {
                for (Path classFile : paths.filter(Files::isRegularFile).toList()) {
                    String entry = classesDirectory.relativize(classFile).toString().replace('\\', '/');
                    jarOutput.putNextEntry(new JarEntry(entry));
                    Files.copy(classFile, jarOutput);
                    jarOutput.closeEntry();
                }
            }
        }
        String dependsJson = depends.stream().map(dependency -> "\"" + dependency + "\"")
                .reduce((left, right) -> left + "," + right).orElse("");
        Files.writeString(directory.resolve("plugin.json"), "{\n"
                + "  \"name\": \"" + name + "\",\n"
                + "  \"version\": \"1.0.0\",\n"
                + "  \"main\": \"" + packageName + "." + className + "\",\n"
                + "  \"api\": \"1.0\",\n"
                + "  \"depends\": [" + dependsJson + "]\n"
                + "}\n");
    }
}
