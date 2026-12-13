package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.render.TileCache;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.TexturePaint;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The map: terrain tiles (one per region file), chunk and region-file grid lines, the region overlay
 * (region = coloured fill, subregion = hatching in its colour) and the chunk selection.
 * Mouse: left click selects a chunk (Shift adds, Ctrl adds/removes), left drag selects a rectangle,
 * right or middle drag moves the map, the wheel zooms around the cursor. Esc clears the selection.
 */
public final class MapPanel extends JComponent {

    /** Pixels per block for each zoom level. */
    private static final double[] SCALES = {1 / 16.0, 1 / 8.0, 1 / 4.0, 1 / 2.0, 1, 2, 4, 8, 16};

    private DimensionIndex index;
    private RegionCatalog catalog;
    private TileCache tiles;
    private final List<DimensionIndex.ChunkInfo> tagged = new ArrayList<>();

    private double centerX, centerZ;
    private int zoom = 4;
    private final Set<Long> selection = new LinkedHashSet<>();

    private Consumer<Set<Long>> onSelection = s -> { };
    private Consumer<long[]> onHover = h -> { };
    private Runnable onZoom = () -> { };

    private int dragStartX, dragStartY;
    private double dragCenterX, dragCenterZ;
    private boolean panning, rectSelecting;
    private Rectangle selectRect;
    private final Map<Long, TexturePaint> hatchCache = new HashMap<>();

    public MapPanel() {
        setFocusable(true);
        setOpaque(true);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                dragStartX = e.getX();
                dragStartY = e.getY();
                if (SwingUtilities.isRightMouseButton(e) || SwingUtilities.isMiddleMouseButton(e)) {
                    panning = true;
                    dragCenterX = centerX;
                    dragCenterZ = centerZ;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (panning) {
                    double s = SCALES[zoom];
                    centerX = dragCenterX - (e.getX() - dragStartX) / s;
                    centerZ = dragCenterZ - (e.getY() - dragStartY) / s;
                    repaint();
                } else if (SwingUtilities.isLeftMouseButton(e) && index != null) {
                    if (!rectSelecting && Math.abs(e.getX() - dragStartX) + Math.abs(e.getY() - dragStartY) > 4) rectSelecting = true;
                    if (rectSelecting) {
                        selectRect = new Rectangle(Math.min(dragStartX, e.getX()), Math.min(dragStartY, e.getY()),
                                Math.abs(e.getX() - dragStartX), Math.abs(e.getY() - dragStartY));
                        repaint();
                    }
                }
                hover(e.getX(), e.getY());
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (panning) {
                    panning = false;
                    return;
                }
                if (!SwingUtilities.isLeftMouseButton(e) || index == null) return;
                boolean add = e.isShiftDown(), toggle = e.isControlDown() || e.isMetaDown();
                if (rectSelecting && selectRect != null) {
                    int cx0 = chunkAt(screenToBlockX(selectRect.x)), cz0 = chunkAt(screenToBlockZ(selectRect.y));
                    int cx1 = chunkAt(screenToBlockX(selectRect.x + selectRect.width)), cz1 = chunkAt(screenToBlockZ(selectRect.y + selectRect.height));
                    if (!add && !toggle) selection.clear();
                    for (int cz = cz0; cz <= cz1; cz++) {
                        for (int cx = cx0; cx <= cx1; cx++) {
                            long k = DimensionIndex.key(cx, cz);
                            if (!index.chunks.containsKey(k)) continue;
                            if (toggle) selection.remove(k); else selection.add(k);
                        }
                    }
                } else {
                    int cx = chunkAt(screenToBlockX(e.getX())), cz = chunkAt(screenToBlockZ(e.getY()));
                    long k = DimensionIndex.key(cx, cz);
                    boolean exists = index.chunks.containsKey(k);
                    if (toggle) {
                        if (!selection.remove(k) && exists) selection.add(k);
                    } else if (add) {
                        if (exists) selection.add(k);
                    } else {
                        selection.clear();
                        if (exists) selection.add(k);
                    }
                }
                rectSelecting = false;
                selectRect = null;
                repaint();
                onSelection.accept(Set.copyOf(selection));
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover(e.getX(), e.getY());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                onHover.accept(null);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                zoomAt(e.getWheelRotation() < 0 ? 1 : -1, e.getX(), e.getY());
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_ESCAPE -> {
                        selection.clear();
                        repaint();
                        onSelection.accept(Set.of());
                    }
                    case KeyEvent.VK_PLUS, KeyEvent.VK_ADD, KeyEvent.VK_EQUALS -> zoomAt(1, getWidth() / 2, getHeight() / 2);
                    case KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT -> zoomAt(-1, getWidth() / 2, getHeight() / 2);
                    default -> { }
                }
            }
        });
    }

    public void setOnSelection(Consumer<Set<Long>> c) { onSelection = c; }

    /** Receives {blockX, blockZ} under the cursor, or null when the cursor leaves the map. */
    public void setOnHover(Consumer<long[]> c) { onHover = c; }

    public void setOnZoom(Runnable r) { onZoom = r; }

    /** Shows a dimension. Keeps the view position if {@code keepView}, otherwise centres on its chunks. */
    public void show(DimensionIndex idx, RegionCatalog cat, boolean keepView) {
        if (tiles != null) tiles.close();
        index = idx;
        catalog = cat;
        selection.clear();
        tagged.clear();
        tiles = idx == null ? null : new TileCache(idx, () -> SwingUtilities.invokeLater(this::repaint));
        if (idx != null) {
            for (DimensionIndex.ChunkInfo c : idx.chunks.values()) if (!c.tags().isEmpty()) tagged.add(c);
            if (!keepView) centreOnChunks();
        }
        repaint();
        onSelection.accept(Set.of());
    }

    public void refreshOverlay() {
        repaint();
    }

    public Set<Long> selection() {
        return Set.copyOf(selection);
    }

    /** Screen point (inside this panel) of a chunk's centre. Used by the automated UI checks. */
    public java.awt.Point chunkCentre(int cx, int cz) {
        return new java.awt.Point((int) Math.round(blockToScreenX(cx * 16 + 8)), (int) Math.round(blockToScreenZ(cz * 16 + 8)));
    }

    public String zoomLabel() {
        double s = SCALES[zoom];
        return s >= 1 ? Math.round(s * 100) + "%" : (Math.round(s * 1000) / 10.0) + "%";
    }

    private void centreOnChunks() {
        if (index.chunks.isEmpty()) {
            centerX = centerZ = 0;
            return;
        }
        long minX = Long.MAX_VALUE, maxX = Long.MIN_VALUE, minZ = Long.MAX_VALUE, maxZ = Long.MIN_VALUE;
        boolean anyFull = index.chunks.values().stream().anyMatch(c -> "minecraft:full".equals(c.status()));
        for (DimensionIndex.ChunkInfo c : index.chunks.values()) {
            if (anyFull && !"minecraft:full".equals(c.status())) continue;
            minX = Math.min(minX, c.x()); maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z()); maxZ = Math.max(maxZ, c.z());
        }
        centerX = (minX + maxX + 1) * 8.0;
        centerZ = (minZ + maxZ + 1) * 8.0;
        int w = Math.max(400, getWidth()), h = Math.max(300, getHeight());
        double need = Math.max((maxX - minX + 1) * 16.0 / w, (maxZ - minZ + 1) * 16.0 / h);
        zoom = 0;
        for (int i = SCALES.length - 1; i >= 0; i--) {
            if (1 / SCALES[i] >= need) { zoom = i; break; }
        }
        zoom = Math.min(zoom, 5);
        onZoom.run();
    }

    private void zoomAt(int dir, int sx, int sy) {
        int nz = Math.max(0, Math.min(SCALES.length - 1, zoom + dir));
        if (nz == zoom) return;
        double bx = screenToBlockX(sx), bz = screenToBlockZ(sy);
        zoom = nz;
        double s = SCALES[zoom];
        centerX = bx - (sx - getWidth() / 2.0) / s;
        centerZ = bz - (sy - getHeight() / 2.0) / s;
        repaint();
        onZoom.run();
        hover(sx, sy);
    }

    private void hover(int sx, int sy) {
        if (index == null) return;
        onHover.accept(new long[]{(long) Math.floor(screenToBlockX(sx)), (long) Math.floor(screenToBlockZ(sy))});
    }

    private double screenToBlockX(double sx) { return centerX + (sx - getWidth() / 2.0) / SCALES[zoom]; }
    private double screenToBlockZ(double sy) { return centerZ + (sy - getHeight() / 2.0) / SCALES[zoom]; }
    private double blockToScreenX(double bx) { return (bx - centerX) * SCALES[zoom] + getWidth() / 2.0; }
    private double blockToScreenZ(double bz) { return (bz - centerZ) * SCALES[zoom] + getHeight() / 2.0; }

    private static int chunkAt(double block) {
        return (int) Math.floor(block / 16.0);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setColor(Theme.MAP_BG);
        g.fillRect(0, 0, getWidth(), getHeight());
        if (index == null) {
            g.dispose();
            return;
        }
        double s = SCALES[zoom];
        double regionPx = 512 * s, chunkPx = 16 * s;
        int rx0 = (int) Math.floor(screenToBlockX(0) / 512), rx1 = (int) Math.floor(screenToBlockX(getWidth()) / 512);
        int rz0 = (int) Math.floor(screenToBlockZ(0) / 512), rz1 = (int) Math.floor(screenToBlockZ(getHeight()) / 512);

        // terrain
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, s >= 1 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        for (int rz = rz0; rz <= rz1; rz++) {
            for (int rx = rx0; rx <= rx1; rx++) {
                if (!tiles.hasRegion(rx, rz)) continue;
                int x = (int) Math.floor(blockToScreenX(rx * 512.0)), z = (int) Math.floor(blockToScreenZ(rz * 512.0));
                int size = (int) Math.ceil(regionPx);
                TileCache.Tile t = tiles.get(rx, rz);
                if (t == null) {
                    g.setColor(Theme.PANEL);
                    g.fillRect(x, z, size, size);
                } else {
                    BufferedImage img = regionPx <= 96 ? t.small() : t.full().image();
                    g.drawImage(img, x, z, size, size, null);
                }
            }
        }

        // region overlay: region = coloured fill, subregion = hatching in its colour (no outlines: Jordi, 2026-12-13)
        int cx0 = chunkAt(screenToBlockX(0)) - 1, cx1 = chunkAt(screenToBlockX(getWidth())) + 1;
        int cz0 = chunkAt(screenToBlockZ(0)) - 1, cz1 = chunkAt(screenToBlockZ(getHeight())) + 1;
        Composite normal = g.getComposite();
        for (DimensionIndex.ChunkInfo c : tagged) {
            if (c.x() < cx0 || c.x() > cx1 || c.z() < cz0 || c.z() > cz1) continue;
            Rectangle2D r = new Rectangle2D.Double(blockToScreenX(c.x() * 16.0), blockToScreenZ(c.z() * 16.0), chunkPx, chunkPx);
            ChunkTags t = c.tags();
            if (t.region() != null) {
                RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.REGION, t.region());
                if (e != null && e.visible) {
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.42f));
                    g.setColor(Theme.rgb(e.colour));
                    g.fill(r);
                    g.setComposite(normal);
                }
            }
            int i = 0;
            for (String sub : t.subregions()) {
                RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.SUBREGION, sub);
                int variant = i++ % 4;
                if (e == null || !e.visible || chunkPx < 3) continue;
                g.setPaint(hatch(e.colour, variant));
                g.fill(r);
            }
        }

        // grids
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        if (chunkPx >= 8) {
            g.setColor(new Color(0, 0, 0, 45));
            for (int cx = cx0; cx <= cx1; cx++) {
                int x = (int) Math.round(blockToScreenX(cx * 16.0));
                g.drawLine(x, 0, x, getHeight());
            }
            for (int cz = cz0; cz <= cz1; cz++) {
                int z = (int) Math.round(blockToScreenZ(cz * 16.0));
                g.drawLine(0, z, getWidth(), z);
            }
        }
        if (regionPx >= 24) {
            g.setColor(new Color(0, 0, 0, 110));
            g.setStroke(new BasicStroke(regionPx >= 256 ? 2f : 1f));
            for (int rx = rx0; rx <= rx1 + 1; rx++) {
                int x = (int) Math.round(blockToScreenX(rx * 512.0));
                g.drawLine(x, 0, x, getHeight());
            }
            for (int rz = rz0; rz <= rz1 + 1; rz++) {
                int z = (int) Math.round(blockToScreenZ(rz * 512.0));
                g.drawLine(0, z, getWidth(), z);
            }
        }

        // selection
        if (!selection.isEmpty()) {
            g.setStroke(new BasicStroke(chunkPx >= 6 ? 2f : 1f));
            for (long k : selection) {
                int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
                if (x < cx0 || x > cx1 || z < cz0 || z > cz1) continue;
                Rectangle2D r = new Rectangle2D.Double(blockToScreenX(x * 16.0), blockToScreenZ(z * 16.0), chunkPx, chunkPx);
                g.setColor(new Color(255, 255, 255, 60));
                g.fill(r);
                if (chunkPx >= 4) {
                    g.setColor(Color.WHITE);
                    g.draw(new Rectangle2D.Double(r.getX() + 1, r.getY() + 1, Math.max(1, chunkPx - 2), Math.max(1, chunkPx - 2)));
                }
            }
        }
        if (selectRect != null) {
            g.setColor(new Color(255, 255, 255, 40));
            g.fill(selectRect);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{4f, 3f}, 0f));
            g.draw(selectRect);
        }
        g.dispose();
    }

    /** Hatching for a subregion: 0 = "/", 1 = "\", 2 = "|", 3 = "-". Anchored to the world so it doesn't slide when panning. */
    private TexturePaint hatch(int rgb, int variant) {
        long key = ((long) rgb << 8) | variant;
        TexturePaint base = hatchCache.computeIfAbsent(key, k -> {
            int n = 8;
            BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.withAlpha(rgb, 230));
            g.setStroke(new BasicStroke(1.6f));
            switch (variant) {
                case 0 -> { g.drawLine(0, n, n, 0); g.drawLine(-n, n, n, -n); g.drawLine(0, 2 * n, 2 * n, 0); }
                case 1 -> { g.drawLine(0, 0, n, n); g.drawLine(-n, 0, n, 2 * n); g.drawLine(0, -n, 2 * n, n); }
                case 2 -> g.drawLine(n / 2, 0, n / 2, n);
                default -> g.drawLine(0, n / 2, n, n / 2);
            }
            g.dispose();
            return new TexturePaint(img, new Rectangle(0, 0, n, n));
        });
        double ox = blockToScreenX(0) % 8, oz = blockToScreenZ(0) % 8;
        return new TexturePaint(base.getImage(), new Rectangle2D.Double(ox, oz, 8, 8));
    }
}
