package com.jordi.trikivalscreatures.regiontool.save;

import com.jordi.trikivalscreatures.regiontool.data.Json;
import com.jordi.trikivalscreatures.regiontool.data.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Backups before every save and restore (claude/region-tool.md, step 3, answers C and D). They live in the tool's
 * data folder, one folder per world: {@code backups/<world>-<id>/<date-time>/}, with the files in the same layout as
 * in the world and a {@code backup.json} listing them. The last {@link #KEEP} of each world are kept.
 */
public final class Backups {

    public static final int KEEP = 5;
    private static final String MANIFEST = "backup.json";
    private static final DateTimeFormatter FOLDER = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);

    /** One backup: when, why ("save" / "restore"), the files it holds and the files that didn't exist yet. */
    public record Info(Path dir, String reason, LocalDateTime created, List<String> files, List<String> absent, long bytes) {
    }

    private Backups() {
    }

    public static Path root() {
        return Settings.dataFolder().resolve("backups");
    }

    /** This world's backups folder: its folder name plus a short id of its full path (two worlds can share a name). */
    public static Path worldFolder(Path world) {
        String abs = world.toAbsolutePath().normalize().toString();
        String name = world.getFileName() == null ? "world" : world.getFileName().toString().replaceAll("[^A-Za-z0-9._ -]", "_");
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(abs.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return root().resolve(name + "-" + String.format("%02x%02x%02x%02x", h[0], h[1], h[2], h[3]));
        } catch (Exception e) {
            return root().resolve(name);
        }
    }

    // ---- making one ----

    /** Collects the files of a new backup. Call {@link #add} for each file that will change, then {@link #finish}. */
    public static final class Writer {
        final Path world, dir;
        final String reason;
        final List<String> files = new ArrayList<>(), absent = new ArrayList<>();
        final LocalDateTime created = LocalDateTime.now();

        Writer(Path world, String reason) throws IOException {
            this.world = world;
            this.reason = reason;
            Path base = worldFolder(world);
            Path d = base.resolve(FOLDER.format(created));
            for (int i = 2; Files.exists(d); i++) d = base.resolve(FOLDER.format(created) + "-" + i);
            this.dir = d;
            Files.createDirectories(dir);
        }

        /** Copies a world file into the backup (or notes that it doesn't exist yet, so a restore deletes it). */
        public void add(Path file) throws IOException {
            String rel = relative(world, file);
            if (files.contains(rel) || absent.contains(rel)) return;
            if (Files.isRegularFile(file)) {
                Path to = dir.resolve(rel);
                Files.createDirectories(to.getParent());
                Files.copy(file, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                files.add(rel);
            } else {
                absent.add(rel);
            }
        }

        /** Writes the list and returns the backup. */
        public Info finish() throws IOException {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", world.toAbsolutePath().normalize().toString());
            m.put("created", created.toString());
            m.put("reason", reason);
            m.put("files", new ArrayList<Object>(files));
            m.put("absent", new ArrayList<Object>(absent));
            Files.writeString(dir.resolve(MANIFEST), Json.write(m), StandardCharsets.UTF_8);
            return new Info(dir, reason, created, List.copyOf(files), List.copyOf(absent), size(dir));
        }
    }

    public static Writer start(Path world, String reason) throws IOException {
        return new Writer(world, reason);
    }

    static String relative(Path world, Path file) {
        return world.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
    }

    // ---- listing, restoring, clearing ----

    /** This world's backups, newest first. */
    public static List<Info> list(Path world) {
        List<Info> out = new ArrayList<>();
        Path base = worldFolder(world);
        if (!Files.isDirectory(base)) return out;
        try (Stream<Path> s = Files.list(base)) {
            for (Path d : s.filter(Files::isDirectory).toList()) {
                Info i = read(d);
                if (i != null) out.add(i);
            }
        } catch (IOException e) {
            return out;
        }
        out.sort(Comparator.comparing(Info::created).thenComparing(i -> i.dir().getFileName().toString()).reversed());
        return out;
    }

    static Info read(Path dir) {
        try {
            Map<String, Object> m = Json.obj(Json.parse(Files.readString(dir.resolve(MANIFEST), StandardCharsets.UTF_8)));
            if (m == null) return null;
            List<String> files = strings(m.get("files")), absent = strings(m.get("absent"));
            LocalDateTime created = LocalDateTime.parse(Json.str(m.get("created")));
            return new Info(dir, Json.str(m.get("reason")), created, files, absent, size(dir));
        } catch (Exception e) {
            return null;
        }
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        List<Object> l = Json.arr(o);
        if (l != null) for (Object x : l) if (x instanceof String s) out.add(s);
        return out;
    }

    /** Puts a backup's files back into the world and deletes the files that didn't exist when it was made. */
    public static void restore(Path world, Info b) throws IOException {
        for (String rel : b.files()) {
            Path to = world.resolve(rel);
            Files.createDirectories(to.getParent());
            Path tmp = to.resolveSibling(to.getFileName() + ".tvc-tmp");
            Files.copy(b.dir().resolve(rel), tmp, StandardCopyOption.REPLACE_EXISTING);
            move(tmp, to);
        }
        for (String rel : b.absent()) Files.deleteIfExists(world.resolve(rel));
    }

    /** Every file a backup touches (held or absent), as world paths: what a restore will change. */
    public static List<Path> paths(Path world, Info b) {
        List<Path> out = new ArrayList<>();
        for (String rel : b.files()) out.add(world.resolve(rel));
        for (String rel : b.absent()) out.add(world.resolve(rel));
        return out;
    }

    /** Keeps the newest {@link #KEEP} backups of a world (and never deletes {@code keep}). */
    public static void prune(Path world, Path keep) {
        List<Info> all = list(world);
        int kept = 0;
        for (Info i : all) {
            if (i.dir().equals(keep) || kept < KEEP) {
                kept++;
                continue;
            }
            deleteTree(i.dir());
        }
    }

    public static void clearWorld(Path world) {
        deleteTree(worldFolder(world));
    }

    public static void clearAll() {
        deleteTree(root());
    }

    public static long size(Path p) {
        if (!Files.exists(p)) return 0;
        try (Stream<Path> s = Files.walk(p)) {
            return s.filter(Files::isRegularFile).mapToLong(f -> {
                try {
                    return Files.size(f);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    static void deleteTree(Path p) {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            for (Path f : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
        } catch (IOException e) {
            System.err.println("Couldn't delete " + p + ": " + e.getMessage());
        }
    }

    /** Replace {@code to} with {@code from} in one step where the system allows it. */
    static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
