package com.jordi.trikivalscreatures.regiontool.save;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The world's {@code session.lock}: Minecraft (and a server) hold a lock on it while the world is open. The tool
 * takes the same lock while it writes, so it never writes under a running game, and the game can't open the world
 * halfway through a save (claude/region-tool.md, step 3).
 */
public final class WorldLock implements AutoCloseable {

    private final FileChannel channel;
    private final FileLock lock;

    private WorldLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    /** Takes the lock, or returns null if someone else (Minecraft) has it. */
    public static WorldLock tryLock(Path world) throws IOException {
        FileChannel ch = FileChannel.open(world.resolve("session.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock l;
        try {
            l = ch.tryLock();
        } catch (OverlappingFileLockException | IOException e) {
            l = null;
        }
        if (l == null) {
            ch.close();
            return null;
        }
        return new WorldLock(ch, l);
    }

    /** True if the world is open in Minecraft right now (the lock is taken). */
    public static boolean inUse(Path world) {
        try (WorldLock l = tryLock(world)) {
            return l == null;
        } catch (IOException e) {
            return true;
        }
    }

    @Override
    public void close() throws IOException {
        try {
            lock.release();
        } finally {
            channel.close();
        }
    }
}
