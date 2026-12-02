package dev.nooir.desktop.suwayomi;

import java.util.jar.JarFile;

/** Private parent-pipe lifecycle. No network shutdown endpoint or process lookup. */
public final class NooirOwnedBackendLauncher {
    private NooirOwnedBackendLauncher() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Exact verified server JAR required");
        String main;
        try (JarFile jar = new JarFile(args[0])) {
            main = jar.getManifest().getMainAttributes().getValue("Main-Class");
        }
        if (main == null || main.equals(NooirOwnedBackendLauncher.class.getName())) {
            throw new IllegalArgumentException("Missing server entrypoint");
        }
        Thread watcher = new Thread(() -> {
            try {
                while (System.in.read() != -1) { }
                System.out.println("NOOIR: owned parent pipe closed; requesting normal JVM shutdown");
                System.out.flush();
                System.exit(0);
            } catch (java.io.IOException failure) {
                System.err.println("NOOIR: parent pipe failed: " + failure);
                System.exit(1);
            }
        }, "nooir-owned-parent-pipe");
        watcher.setDaemon(true);
        watcher.start();
        Class.forName(main).getMethod("main", String[].class)
            .invoke(null, (Object) new String[0]);
    }
}
