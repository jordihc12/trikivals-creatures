package com.jordi.trikivalscreatures.regiontool.render;

import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rendered region tiles of the dimension on screen, rendered in the background and kept in a small
 * LRU cache. Each tile also keeps a 64 x 64 version for zoomed-out views (faster to draw).
 */
public final class TileCache {

    /** A rendered tile plus its small version. */
    public record Tile(TerrainRenderer.RegionTile full, BufferedImage small) {
    }

    private static final int MAX_TILES = 160;

    private final Dimension dimension;
    private final Map<Long, Path> files;
    private final Runnable onTileReady;
    private final ExecutorService pool;
    private final Set<Long> pending = new HashSet<>();
    private final Map<Long, Tile> tiles = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Tile> eldest) {
            return size() > MAX_TILES;
        }
    };
    private volatile boolean closed;

    /** {@code onTileReady} runs on a background thread when a tile finishes (repaint from it). */
    public TileCache(DimensionIndex index, Runnable onTileReady) {
        this.dimension = index.dimension;
        this.files = Map.copyOf(index.regionFiles);
        this.onTileReady = onTileReady;
        int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
        this.pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "tile-render");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    public boolean hasRegion(int rx, int rz) {
        return files.containsKey(DimensionIndex.key(rx, rz));
    }

    /** The tile, or null if it isn't rendered yet (it's then queued). */
    public synchronized Tile get(int rx, int rz) {
        long key = DimensionIndex.key(rx, rz);
        Tile t = tiles.get(key);
        if (t != null || closed) return t;
        Path f = files.get(key);
        if (f != null && pending.add(key)) {
            pool.submit(() -> {
                Tile made = null;
                try {
                    if (!closed) {
                        TerrainRenderer.RegionTile rt = TerrainRenderer.render(f, dimension);
                        made = new Tile(rt, shrink(rt.image(), 64));
                    }
                } catch (Exception e) {
                    System.err.println("Couldn't render " + f.getFileName() + ": " + e.getMessage());
                }
                synchronized (TileCache.this) {
                    pending.remove(key);
                    if (made != null) tiles.put(key, made);
                }
                if (made != null && !closed) onTileReady.run();
            });
        }
        return null;
    }

    private static BufferedImage shrink(BufferedImage src, int size) {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // two steps keep it from looking grainy
        BufferedImage mid = new BufferedImage(size * 2, size * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gm = mid.createGraphics();
        gm.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        gm.drawImage(src, 0, 0, size * 2, size * 2, null);
        gm.dispose();
        g.drawImage(mid, 0, 0, size, size, null);
        g.dispose();
        return out;
    }

    public void close() {
        closed = true;
        pool.shutdownNow();
    }
}
