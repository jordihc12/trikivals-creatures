package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.render.TileCache;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Cursor;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The map: terrain tiles (one per region file), the region overlay (region = coloured fill, subregion = hatching),
 * partly generated chunks greyed out, chunk and region-file grid lines, the selection and the brush.
 * Mouse (decision 30): middle drag moves the map in every mode, the wheel zooms around the cursor.
 * Select tool: left click selects a chunk (Shift adds, Ctrl adds/removes), left drag selects a rectangle, Esc clears.
 * Brush tool: left paints the brush, right erases it, on fully generated chunks only (decision 29).
 * Area tool: left drag paints the brush on every chunk of a rectangle when the button is released, right drag erases.
 * Selection changes are undo steps too (each dimension keeps its own selection).
 */
public final class MapPanel extends JComponent {

    public enum Tool { SELECT, BRUSH, AREA }

    /** Pixels per block for each zoom level. */
    private static final double[] SCALES = {1 / 16.0, 1 / 8.0, 1 / 4.0, 1 / 2.0, 1, 2, 4, 8, 16};

    private WorldModel model;
    private String dim;
    private DimensionIndex index;
    private TileCache tiles;

    private double centerX, centerZ;
    private int zoom = 4;
    /** The selection of each dimension; {@code selection} is the one shown. */
    private final Map<String, Set<Long>> selections = new HashMap<>();
    private Set<Long> selection = new LinkedHashSet<>();
    private Set<Long> selectionBefore;
    private Tool tool = Tool.SELECT;
    private RegionCatalog.Entry brush;
    private int brushSize = 1;
    private int hoverCx = Integer.MIN_VALUE, hoverCz;

    private Consumer<Set<Long>> onSelection = s -> { };
    private Consumer<long[]> onHover = h -> { };
    private Runnable onZoom = () -> { };
    private Runnable onNoBrush = () -> { };

    private int dragStartX, dragStartY;
    private double dragCenterX, dragCenterZ;
    private boolean panning, rectSelecting;
    private Rectangle selectRect;
    private WorldModel.ChunkCommand stroke;
    private boolean strokeErase;
    private int lastPaintCx, lastPaintCz;
    private boolean areaActive, areaErase;
    private int areaX0, areaZ0, areaX1, areaZ1;
    private final Map<Long, TexturePaint> hatchCache = new HashMap<>();
    private boolean chunkGrid = true, regionGrid = true;
    /** View > Go To: the spot to mark for a moment, or null. */
    private double[] mark;
    private javax.swing.Timer markTimer;
    /** Zoom level of 100% (one pixel per block), for View > Reset Zoom. */
    private static final int DEFAULT_ZOOM = 4;

    public MapPanel() {
        setFocusable(true);
        setOpaque(true);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                dragStartX = e.getX();
                dragStartY = e.getY();
                if (SwingUtilities.isMiddleMouseButton(e)) {
                    panning = true;
                    dragCenterX = centerX;
                    dragCenterZ = centerZ;
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    return;
                }
                if (model == null) return;
                if (tool == Tool.AREA && (SwingUtilities.isLeftMouseButton(e) || SwingUtilities.isRightMouseButton(e))) {
                    if (brush == null) {
                        onNoBrush.run();
                        return;
                    }
                    areaActive = true;
                    areaErase = SwingUtilities.isRightMouseButton(e);
                    areaX0 = areaX1 = chunkAt(screenToBlockX(e.getX()));
                    areaZ0 = areaZ1 = chunkAt(screenToBlockZ(e.getY()));
                    repaint();
                    return;
                }
                if (tool == Tool.SELECT && SwingUtilities.isLeftMouseButton(e)) {
                    selectionBefore = new LinkedHashSet<>(selection);
                }
                if (tool == Tool.BRUSH && (SwingUtilities.isLeftMouseButton(e) || SwingUtilities.isRightMouseButton(e))) {
                    if (brush == null) {
                        onNoBrush.run();
                        return;
                    }
                    stroke = model.new ChunkCommand(dim);
                    strokeErase = SwingUtilities.isRightMouseButton(e);
                    int cx = chunkAt(screenToBlockX(e.getX())), cz = chunkAt(screenToBlockZ(e.getY()));
                    paintAt(cx, cz);
                    lastPaintCx = cx;
                    lastPaintCz = cz;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (panning) {
                    double s = SCALES[zoom];
                    centerX = dragCenterX - (e.getX() - dragStartX) / s;
                    centerZ = dragCenterZ - (e.getY() - dragStartY) / s;
                    repaint();
                } else if (areaActive) {
                    areaX1 = chunkAt(screenToBlockX(e.getX()));
                    areaZ1 = chunkAt(screenToBlockZ(e.getY()));
                    repaint();
                } else if (stroke != null) {
                    int cx = chunkAt(screenToBlockX(e.getX())), cz = chunkAt(screenToBlockZ(e.getY()));
                    // fill the gap between mouse events so a fast stroke has no holes
                    int steps = Math.max(Math.abs(cx - lastPaintCx), Math.abs(cz - lastPaintCz));
                    for (int i = 1; i <= steps; i++) {
                        paintAt(lastPaintCx + Math.round((cx - lastPaintCx) * (float) i / steps),
                                lastPaintCz + Math.round((cz - lastPaintCz) * (float) i / steps));
                    }
                    lastPaintCx = cx;
                    lastPaintCz = cz;
                } else if (tool == Tool.SELECT && SwingUtilities.isLeftMouseButton(e) && index != null) {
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
                if (panning && SwingUtilities.isMiddleMouseButton(e)) {
                    panning = false;
                    setCursor(Cursor.getDefaultCursor());
                    return;
                }
                if (stroke != null) {
                    WorldModel.ChunkCommand done = stroke;
                    stroke = null;
                    model.push(done);
                    return;
                }
                if (areaActive) {
                    areaActive = false;
                    WorldModel.ChunkCommand area = model.new ChunkCommand(dim);
                    for (int z = Math.min(areaZ0, areaZ1); z <= Math.max(areaZ0, areaZ1); z++) {
                        for (int x = Math.min(areaX0, areaX1); x <= Math.max(areaX0, areaX1); x++) {
                            long k = DimensionIndex.key(x, z);
                            if (model.paintable(dim, k)) area.change(k, WorldModel.brushed(model.tags(dim, k), brush, areaErase));
                        }
                    }
                    repaint();
                    model.push(area);
                    return;
                }
                if (tool != Tool.SELECT || !SwingUtilities.isLeftMouseButton(e) || index == null) return;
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
                recordSelection(selectionBefore);
                selectionBefore = null;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover(e.getX(), e.getY());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverCx = Integer.MIN_VALUE;
                repaint();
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

    /** Called when the user paints with the Brush tool but no brush is picked. */
    public void setOnNoBrush(Runnable r) { onNoBrush = r; }

    public void setTool(Tool t) {
        tool = t;
        rectSelecting = false;
        selectRect = null;
        areaActive = false;
        repaint();
    }

    public Tool tool() {
        return tool;
    }

    public void setBrush(RegionCatalog.Entry e) {
        brush = e;
        repaint();
    }

    public void setBrushSize(int n) {
        brushSize = Math.max(1, Math.min(8, n));
        repaint();
    }

    /** Shows a dimension of the model. Keeps the view position if {@code keepView}, otherwise centres on its chunks. */
    public void show(WorldModel m, String dimension, boolean keepView) {
        if (tiles != null) tiles.close();
        if (m != model) selections.clear(); // another world: forget the old selections
        model = m;
        dim = dimension;
        index = m == null || dimension == null ? null : m.indexes.get(dimension);
        selection = dimension == null ? new LinkedHashSet<>() : selections.computeIfAbsent(dimension, d -> new LinkedHashSet<>());
        tiles = index == null ? null : new TileCache(index, () -> SwingUtilities.invokeLater(this::repaint));
        if (index != null && !keepView) centreOnChunks();
        repaint();
        onSelection.accept(Set.copyOf(selection));
    }

    /** A selection change as an undo step (restores the selection of that dimension). */
    private void recordSelection(Set<Long> before) {
        if (before == null || model == null || before.equals(selection)) return;
        String d = dim;
        Set<Long> after = new LinkedHashSet<>(selection);
        Set<Long> was = new LinkedHashSet<>(before);
        model.pushCommand(new com.jordi.trikivalscreatures.regiontool.edit.History.Command() {
            @Override
            public void undo() {
                restoreSelection(d, was);
            }

            @Override
            public void redo() {
                restoreSelection(d, after);
            }
        });
    }

    private void restoreSelection(String d, Set<Long> keys) {
        Set<Long> target = selections.computeIfAbsent(d, x -> new LinkedHashSet<>());
        target.clear();
        target.addAll(keys);
        if (d.equals(dim)) {
            repaint();
            onSelection.accept(Set.copyOf(selection));
        }
    }

    // ---- Selection menu (each one is an undo step) ----

    /** Selection > Select All: every fully generated chunk of this dimension. */
    public void selectAll() {
        changeSelection(all -> all);
    }

    /** Selection > Clear Selection (Esc). */
    public void clearSelection() {
        changeSelection(all -> Set.of());
    }

    /** Selection > Invert Selection: the fully generated chunks that weren't selected. */
    public void invertSelection() {
        Set<Long> was = new LinkedHashSet<>(selection);
        changeSelection(all -> {
            Set<Long> out = new LinkedHashSet<>(all);
            out.removeAll(was);
            return out;
        });
    }

    private void changeSelection(java.util.function.UnaryOperator<Set<Long>> fromFull) {
        if (index == null) return;
        Set<Long> full = new LinkedHashSet<>();
        for (Map.Entry<Long, DimensionIndex.ChunkInfo> e : index.chunks.entrySet()) {
            if (WorldModel.FULL.equals(e.getValue().status())) full.add(e.getKey());
        }
        Set<Long> before = new LinkedHashSet<>(selection);
        Set<Long> next = fromFull.apply(full);
        selection.clear();
        selection.addAll(next);
        repaint();
        onSelection.accept(Set.copyOf(selection));
        recordSelection(before);
    }

    // ---- View menu ----

    /** View > Chunk Grid / Region Grid: off = never drawn; on = drawn when zoomed in enough. */
    public void setGrids(boolean chunks, boolean regions) {
        chunkGrid = chunks;
        regionGrid = regions;
        repaint();
    }

    /** View > Go To: centres the map on a block and marks it for a moment. */
    public void goTo(double blockX, double blockZ) {
        centerX = blockX + 0.5;
        centerZ = blockZ + 0.5;
        mark = new double[]{blockX + 0.5, blockZ + 0.5};
        if (markTimer != null) markTimer.stop();
        markTimer = new javax.swing.Timer(2500, e -> {
            mark = null;
            repaint();
        });
        markTimer.setRepeats(false);
        markTimer.start();
        repaint();
    }

    /** View > Reset Zoom: back to 100%, keeping the centre. */
    public void resetZoom() {
        zoom = DEFAULT_ZOOM;
        repaint();
        onZoom.run();
    }

    /** The block at the centre of the view {x, z}. */
    public double[] centre() {
        return new double[]{centerX, centerZ};
    }

    /** The view (centre and zoom), to put it back after View > Reload World. */
    public double[] view() {
        return new double[]{centerX, centerZ, zoom};
    }

    public void setView(double[] v) {
        centerX = v[0];
        centerZ = v[1];
        zoom = (int) v[2];
        repaint();
        onZoom.run();
    }

    /** Repaint after region data or eyes changed. */
    public void refreshOverlay() {
        repaint();
    }

    public Set<Long> selection() {
        return Set.copyOf(selection);
    }

    public String zoomLabel() {
        double s = SCALES[zoom];
        return s >= 1 ? Math.round(s * 100) + "%" : (Math.round(s * 1000) / 10.0) + "%";
    }

    /** Screen point (inside this panel) of a chunk's centre. Used by the automated UI checks. */
    public java.awt.Point chunkCentre(int cx, int cz) {
        return new java.awt.Point((int) Math.round(blockToScreenX(cx * 16 + 8)), (int) Math.round(blockToScreenZ(cz * 16 + 8)));
    }

    private void paintAt(int cx, int cz) {
        int lo = (brushSize - 1) / 2, hi = brushSize / 2;
        for (int z = cz - lo; z <= cz + hi; z++) {
            for (int x = cx - lo; x <= cx + hi; x++) {
                long k = DimensionIndex.key(x, z);
                if (!model.paintable(dim, k)) continue;
                stroke.change(k, WorldModel.brushed(model.tags(dim, k), brush, strokeErase));
            }
        }
        repaint();
    }

    private void centreOnChunks() {
        if (index.chunks.isEmpty()) {
            centerX = centerZ = 0;
            return;
        }
        long minX = Long.MAX_VALUE, maxX = Long.MIN_VALUE, minZ = Long.MAX_VALUE, maxZ = Long.MIN_VALUE;
        boolean anyFull = index.chunks.values().stream().anyMatch(c -> WorldModel.FULL.equals(c.status()));
        for (DimensionIndex.ChunkInfo c : index.chunks.values()) {
            if (anyFull && !WorldModel.FULL.equals(c.status())) continue;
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
        int cx = chunkAt(screenToBlockX(sx)), cz = chunkAt(screenToBlockZ(sy));
        if (tool != Tool.SELECT && (cx != hoverCx || cz != hoverCz)) {
            hoverCx = cx;
            hoverCz = cz;
            repaint();
        }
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
            // no world: the drop hint in the middle
            if (model == null) {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                String[] lines = {Texts.t("map.empty"), Texts.t("map.dropHint")};
                java.awt.Font[] fonts = {Theme.fontTitle, Theme.font};
                int y = getHeight() / 2 - 14;
                for (int i = 0; i < 2; i++) {
                    g.setFont(fonts[i]);
                    g.setColor(i == 0 ? Theme.TEXT_DIM : Theme.TEXT_FAINT);
                    java.awt.FontMetrics fm = g.getFontMetrics();
                    g.drawString(lines[i], (getWidth() - fm.stringWidth(lines[i])) / 2, y);
                    y += fm.getHeight() + 6;
                }
            }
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

        int cx0 = chunkAt(screenToBlockX(0)) - 1, cx1 = chunkAt(screenToBlockX(getWidth())) + 1;
        int cz0 = chunkAt(screenToBlockZ(0)) - 1, cz1 = chunkAt(screenToBlockZ(getHeight())) + 1;

        // partly generated chunks: greyed out, can't be painted (decision 29)
        g.setColor(Theme.PARTIAL);
        for (long k : model.partial(dim)) {
            int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
            if (x < cx0 || x > cx1 || z < cz0 || z > cz1) continue;
            g.fill(new Rectangle2D.Double(blockToScreenX(x * 16.0), blockToScreenZ(z * 16.0), chunkPx, chunkPx));
        }

        // region overlay: region = coloured fill, subregion = hatching in its colour (no outlines: Jordi, 2026-12-13)
        Composite normal = g.getComposite();
        RegionCatalog catalog = model.catalog;
        for (long k : model.tagged(dim)) {
            int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
            if (x < cx0 || x > cx1 || z < cz0 || z > cz1) continue;
            Rectangle2D r = new Rectangle2D.Double(blockToScreenX(x * 16.0), blockToScreenZ(z * 16.0), chunkPx, chunkPx);
            ChunkTags t = model.tags(dim, k);
            if (t.region() != null) {
                RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.REGION, t.region());
                if (e == null || e.visible) {
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Theme.regionOpacity));
                    g.setColor(e == null ? Color.GRAY : Theme.rgb(e.colour));
                    g.fill(r);
                    g.setComposite(normal);
                }
            }
            int i = 0;
            for (String sub : t.subregions()) {
                RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.SUBREGION, sub);
                int variant = i++ % 4;
                if ((e != null && !e.visible) || chunkPx < 3) continue;
                g.setPaint(hatch(e == null ? 0x9E9E9E : e.colour, variant));
                g.fill(r);
            }
        }

        // grids
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        if (chunkGrid && chunkPx >= 8) {
            g.setColor(Theme.CHUNK_GRID);
            for (int cx = cx0; cx <= cx1; cx++) {
                int x = (int) Math.round(blockToScreenX(cx * 16.0));
                g.drawLine(x, 0, x, getHeight());
            }
            for (int cz = cz0; cz <= cz1; cz++) {
                int z = (int) Math.round(blockToScreenZ(cz * 16.0));
                g.drawLine(0, z, getWidth(), z);
            }
        }
        if (regionGrid && regionPx >= 24) {
            g.setColor(Theme.REGION_GRID);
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
                g.setColor(Theme.withAlpha(Theme.SELECTION.getRGB(), 60));
                g.fill(r);
                if (chunkPx >= 4) {
                    g.setColor(Theme.SELECTION);
                    g.draw(new Rectangle2D.Double(r.getX() + 1, r.getY() + 1, Math.max(1, chunkPx - 2), Math.max(1, chunkPx - 2)));
                }
            }
        }
        if (selectRect != null) {
            g.setColor(Theme.withAlpha(Theme.PREVIEW.getRGB(), 40));
            g.fill(selectRect);
            g.setColor(Theme.PREVIEW);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{4f, 3f}, 0f));
            g.draw(selectRect);
        }

        // area tool: the rectangle that will be painted (or erased, red outline) on release
        if (areaActive) {
            int x0 = Math.min(areaX0, areaX1), x1 = Math.max(areaX0, areaX1), z0 = Math.min(areaZ0, areaZ1), z1 = Math.max(areaZ0, areaZ1);
            Rectangle2D r = new Rectangle2D.Double(blockToScreenX(x0 * 16.0), blockToScreenZ(z0 * 16.0), chunkPx * (x1 - x0 + 1), chunkPx * (z1 - z0 + 1));
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(areaErase ? new Color(0, 0, 0, 70) : Theme.withAlpha(brush.colour, 70));
            g.fill(r);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{6f, 4f}, 0f));
            g.setColor(areaErase ? Theme.ERROR : Theme.PREVIEW);
            g.draw(r);
        }

        // brush footprint (Area tool: one chunk, before dragging)
        if (tool != Tool.SELECT && !areaActive && hoverCx != Integer.MIN_VALUE) {
            int size = tool == Tool.BRUSH ? brushSize : 1;
            int lo = (size - 1) / 2, hi = size / 2;
            Rectangle2D r = new Rectangle2D.Double(blockToScreenX((hoverCx - lo) * 16.0), blockToScreenZ((hoverCz - lo) * 16.0),
                    chunkPx * (lo + hi + 1), chunkPx * (lo + hi + 1));
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int rgb = brush == null ? 0xFFFFFF : brush.colour;
            g.setColor(Theme.withAlpha(rgb, 50));
            g.fill(r);
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{5f, 3f}, 0f));
            g.setColor(Theme.PREVIEW);
            g.draw(r);
        }

        // View > Go To: a target on the spot for a moment
        if (mark != null) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double mx = blockToScreenX(mark[0]), mz = blockToScreenZ(mark[1]);
            for (int pass = 0; pass < 2; pass++) {
                g.setColor(pass == 0 ? new Color(0, 0, 0, 160) : Theme.PREVIEW);
                g.setStroke(new BasicStroke(pass == 0 ? 4f : 2f));
                g.draw(new java.awt.geom.Ellipse2D.Double(mx - 12, mz - 12, 24, 24));
                g.draw(new java.awt.geom.Line2D.Double(mx - 20, mz, mx - 6, mz));
                g.draw(new java.awt.geom.Line2D.Double(mx + 6, mz, mx + 20, mz));
                g.draw(new java.awt.geom.Line2D.Double(mx, mz - 20, mx, mz - 6));
                g.draw(new java.awt.geom.Line2D.Double(mx, mz + 6, mx, mz + 20));
            }
        }
        g.dispose();
    }

    /** Hatching for a subregion: 0 = "/", 1 = "\\", 2 = "|", 3 = "-". Anchored to the world so it doesn't slide when panning. */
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
