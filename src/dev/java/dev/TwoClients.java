package dev;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** A JavaExec lifecycle for two JVMs, including abrupt Gradle cancellation on Windows. */
public final class TwoClients {
    public static void main(String[] args) throws Exception {
        if ("launch".equals(args[0])) {
            Process first = launch("one", "WagerAlpha", args[1]);
            try {
                Process second = launch("two", "WagerBravo", args[1]);
                try {
                    while (first.isAlive() || second.isAlive()) {
                        if (failed(first) || failed(second)) throw new IOException("See the client logs under run/");
                        Thread.sleep(250);
                    }
                    if (failed(first) || failed(second)) throw new IOException("Client failed");
                } finally {
                    second.getOutputStream().close();
                }
            } finally {
                first.getOutputStream().close();
            }
            return;
        }

        // Each child owns a private pipe from the supervisor. Even if the IDE kills
        // JavaExec without running shutdown hooks, both clients receive EOF.
        Thread watcher = new Thread(() -> {
            try {
                while (System.in.read() != -1) { /* wait for cancellation */ }
            } catch (IOException closed) {
                // Broken pipe has the same meaning as EOF.
            }
            try {
                ClassLoader loader = (ClassLoader) Class.forName("net.minecraft.launchwrapper.Launch")
                        .getField("classLoader").get(null);
                Class<?> game = loader.loadClass("net.minecraft.client.Minecraft");
                game.getMethod("shutdown").invoke(game.getMethod("getMinecraft").invoke(null));
            } catch (ReflectiveOperationException | RuntimeException notReady) {
                System.exit(0);
            }
        }, "Development client lifecycle");
        watcher.setDaemon(true);
        watcher.start();
        Class.forName("net.minecraftforge.legacydev.MainClient").getMethod("main", String[].class)
                .invoke(null, (Object) args);
    }

    private static boolean failed(Process child) {
        return !child.isAlive() && child.exitValue() != 0;
    }

    private static Process launch(String suffix, String name, String port) throws IOException {
        File dir = new File("run/client-" + suffix);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir);
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        System.out.println("Launching " + name + " (" + id + ") in " + dir);
        List<String> command = new ArrayList<>(Arrays.asList(
                new File(System.getProperty("java.home"), "bin/java").getAbsolutePath(), "-Xmx1536m",
                "-Dorg.lwjgl.librarypath=" + System.getenv("nativesDirectory"),
                "-cp", System.getProperty("java.class.path"), TwoClients.class.getName(),
                "--username", name, "--uuid", id.toString(), "--width", "854", "--height", "480"));
        if (!port.isEmpty()) command.addAll(Arrays.asList("--server", "127.0.0.1", "--port", port));
        return new ProcessBuilder(command).directory(dir)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
    }
}
