package com.jordi.trikivalscreatures.regiontool.world;

import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtIO;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/** A Minecraft save folder: its name and dimensions. */
public final class WorldSave {

    public final Path folder;
    public final String name;
    public final List<Dimension> dimensions;

    private WorldSave(Path folder, String name, List<Dimension> dimensions) {
        this.folder = folder;
        this.name = name;
        this.dimensions = dimensions;
    }

    /** True if the folder looks like a save (has level.dat). */
    public static boolean isSave(Path folder) {
        return Files.isRegularFile(folder.resolve("level.dat"));
    }

    public static WorldSave open(Path folder) throws IOException {
        if (!isSave(folder)) throw new IOException("No level.dat in " + folder);
        String name = folder.getFileName().toString();
        try (InputStream in = new GZIPInputStream(Files.newInputStream(folder.resolve("level.dat")))) {
            NbtCompound root = NbtIO.read(new DataInputStream(in));
            NbtCompound data = root.getCompound("Data");
            if (data != null && data.getString("LevelName") != null) name = data.getString("LevelName");
        } catch (IOException e) {
            // keep the folder name
        }
        return new WorldSave(folder, name, findDimensions(folder));
    }

    /**
     * Vanilla layout: overworld in "region", Nether in "DIM-1", End in "DIM1"; custom dimensions in
     * "dimensions/<namespace>/<path>/region". A "dimensions/minecraft/overworld" style folder is also
     * accepted for the vanilla ones. Only dimensions with a region folder are listed.
     */
    static List<Dimension> findDimensions(Path folder) throws IOException {
        List<Dimension> dims = new ArrayList<>();
        addIfPresent(dims, Dimension.OVERWORLD, folder.resolve("region"), false);
        addIfPresent(dims, Dimension.NETHER, folder.resolve("DIM-1").resolve("region"), true);
        addIfPresent(dims, Dimension.END, folder.resolve("DIM1").resolve("region"), false);
        Path custom = folder.resolve("dimensions");
        if (Files.isDirectory(custom)) {
            try (Stream<Path> namespaces = Files.list(custom)) {
                for (Path ns : namespaces.filter(Files::isDirectory).sorted().toList()) {
                    try (Stream<Path> paths = Files.walk(ns, 4)) {
                        for (Path region : paths.filter(p -> p.getFileName().toString().equals("region") && Files.isDirectory(p)).sorted().toList()) {
                            String path = ns.relativize(region.getParent()).toString().replace('\\', '/');
                            String id = ns.getFileName() + ":" + path;
                            if (dims.stream().noneMatch(d -> d.id().equals(id))) {
                                dims.add(new Dimension(id, region, id.equals(Dimension.NETHER)));
                            }
                        }
                    }
                }
            }
        }
        return dims;
    }

    private static void addIfPresent(List<Dimension> dims, String id, Path regionDir, boolean ceiling) {
        if (Files.isDirectory(regionDir)) dims.add(new Dimension(id, regionDir, ceiling));
    }

    /** True while Minecraft has the world open (session.lock held by another program). */
    public boolean isOpenInGame() {
        Path lock = folder.resolve("session.lock");
        if (!Files.exists(lock)) return false;
        try (var ch = java.nio.channels.FileChannel.open(lock, java.nio.file.StandardOpenOption.WRITE)) {
            var l = ch.tryLock();
            if (l == null) return true;
            l.release();
            return false;
        } catch (java.nio.channels.OverlappingFileLockException e) {
            return true;
        } catch (IOException e) {
            return true; // can't open it for writing: assume the game holds it
        }
    }
}
