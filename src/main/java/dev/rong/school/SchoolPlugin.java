package dev.rong.school;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SchoolPlugin extends JavaPlugin {
    private static final int REQUIRED_STATES = Math.max(0, 0);
    private static final Pattern SERVERSIDE_BLOCKS = Pattern.compile(
            "^\\s*serverside-blocks\\s*:\\s*(\\d+)\\s*$");

    @Override
    public void onLoad() {
        Path plugins = getDataFolder().toPath().getParent();
        if (plugins == null) {
            return;
        }
        Path craftEngine = plugins.resolve("CraftEngine");
        Path resources = craftEngine.resolve("resources");
        Path target = resources.resolve("school");
        try {
            // Old builds renamed the pack to _school_disabled; CE still loads that folder.
            Path stale = resources.resolve("_school_disabled");
            if (Files.exists(stale)) {
                deleteTree(stale);
            }
            int available = readServersideBlocks(craftEngine.resolve("config.yml"));
            if (available < REQUIRED_STATES) {
                disablePack(target);
                getLogger().severe("Chinese-style school and home was NOT installed.");
                getLogger().severe("CraftEngine block.serverside-blocks is " + available
                        + ", but this pack needs at least " + REQUIRED_STATES + ".");
                getLogger().severe("Fix: open plugins/CraftEngine/config.yml, set");
                getLogger().severe("  block:");
                getLogger().severe("    serverside-blocks: " + REQUIRED_STATES);
                getLogger().severe("Then restart the server. If config.yml is missing, start once with CraftEngine alone first.");
                return;
            }
            // Install into a temporary sibling and publish only after every file copied.
            // A failed copy must never leave CraftEngine with a half-written resource pack.
            Path staging = resources.resolve(".school-staging-" + ProcessHandle.current().pid());
            Path backup = resources.resolve(".school-backup-" + ProcessHandle.current().pid());
            if (Files.exists(staging)) deleteTree(staging);
            if (Files.exists(backup)) deleteTree(backup);
            install(staging);
            boolean hadTarget = Files.exists(target);
            if (hadTarget) {
                try {
                    Files.move(target, backup, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException atomicEx) {
                    Files.move(target, backup, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            try {
                try {
                    Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException atomicEx) {
                    Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
                }
                if (Files.exists(backup)) deleteTree(backup);
            } catch (IOException moveFail) {
                if (hadTarget && Files.exists(backup) && !Files.exists(target)) {
                    try { Files.move(backup, target, StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) { }
                }
                throw moveFail;
            }
            getLogger().info("Installed Chinese-style school and home into CraftEngine ("
                    + REQUIRED_STATES + " states, limit " + available + ").");
        } catch (IOException exception) {
            try {
                Path staging = resources.resolve(".school-staging-" + ProcessHandle.current().pid());
                if (Files.exists(staging)) deleteTree(staging);
            } catch (IOException ignored) {
            }
            getLogger().severe("Could not install the CraftEngine pack: " + exception.getMessage());
        }
    }

    private int readServersideBlocks(Path config) throws IOException {
        if (!Files.isRegularFile(config)) {
            return 2000;
        }
        boolean inBlock = false;
        try (BufferedReader reader = Files.newBufferedReader(config, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.strip();
                if (trimmed.startsWith("#") || trimmed.isEmpty()) {
                    continue;
                }
                if (!line.startsWith(" ") && !line.startsWith("\t")) {
                    inBlock = trimmed.equals("block:") || trimmed.startsWith("block:");
                    continue;
                }
                if (!inBlock) {
                    continue;
                }
                Matcher matcher = SERVERSIDE_BLOCKS.matcher(line);
                if (matcher.matches()) {
                    return Integer.parseInt(matcher.group(1));
                }
            }
        }
        return 2000;
    }

    private void disablePack(Path target) throws IOException {
        if (!Files.exists(target)) {
            return;
        }
        Path packYml = target.resolve("pack.yml");
        if (Files.isRegularFile(packYml)) {
            String text = Files.readString(packYml, StandardCharsets.UTF_8);
            text = text.replaceAll("(?m)^enable:\\s*true\\s*$", "enable: false");
            if (!text.contains("enable:")) {
                text = text + "\nenable: false\n";
            }
            Files.writeString(packYml, text, StandardCharsets.UTF_8);
            return;
        }
        deleteTree(target);
    }

    private void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void install(Path target) throws IOException {
        Files.createDirectories(target);
        try (JarFile jar = new JarFile(getFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            String prefix = "content/school/";
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith(prefix) || entry.isDirectory()) {
                    continue;
                }
                Path output = target.resolve(name.substring(prefix.length()));
                Path parent = output.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try (InputStream input = jar.getInputStream(entry)) {
                    Files.copy(input, output, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
