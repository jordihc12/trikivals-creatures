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
 * Step 4: a multi-filter of regions, sub-regions and groups (the filtered entries in colour, even with their eye
 * closed; the other regions and sub-regions in greys, eyes ignored)
 * and a tooltip with the chunk's data after the cursor rests for a moment.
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
    private Runnable onAreaTooBig = () -> { };
    /**
     * Largest Area rectangle (512 x 512 chunks = 8192 x 8192 blocks). Since every chunk can be painted (also never
     * generated ones), a rectangle dragged far out at a low zoom would otherwise tag millions of chunks.
     */
    public static final int MAX_AREA_CHUNKS = 512 * 512;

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

    /** The region / sub-region filter (decision 7), or null. The filter wins over the eyes. */
    private boolean filterOn;
    private Set<String> filterRegions = Set.of(), filterSubs = Set.of();

    /** One line of the map tooltip: style 0 = title, 1 = normal, 2 = dim; {@code swatch} -1 = no sample. */
    public record TipLine(String text, int style, int swatch, boolean subregion, int pattern) {
    }

    /** Region name labels (step 4 part 2, `L`): one per separate patch of a region, cached per model version. */
    private boolean labelsOn = true;
    /** {@code bx, bz}: the label's centre in block coordinates (the patch's centre, Jordi 2026-12-14). */
    private record Label(String region, int cx, int cz, int runW, int runH, int size, double bx, double bz) {
    }
    /** Names show from this zoom (%) up, the same for every name (Settings > General, 100 by default). */
    private int labelsFromZoom = 100;
    private java.util.List<Label> labels = java.util.List.of();
    private int labelsVersion = -1;
    private String labelsDim;
    /** The model the labels were made for: a reloaded world starts its version at 0 again, so the version alone
     *  could match the old world's cache (Jordi's bug 2026-12-14: an unsaved region's label after Reload). */
    private WorldModel labelsModel;

    /** Pause before the tooltip shows (ms). */
    public static final int TOOLTIP_DELAY = 400;
    private boolean tooltipOn = true;
    private java.util.function.LongFunction<java.util.List<TipLine>> tipSource = k -> java.util.List.of();
    private final javax.swing.Timer tipTimer = new javax.swing.Timer(TOOLTIP_DELAY, e -> showTip());
    private long tipKey;
    private boolean tipShown;
    private int mouseX = -1, mouseY = -1;
    private boolean mouseInside;

    public MapPanel() {
        setFocusable(true);
        setOpaque(true);
        tipTimer.setRepeats(false);
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                hideTip();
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
                    if (!strokeErase) stroke.painted = brush;
                    int cx = chunkAt(screenToBlockX(e.getX())), cz = chunkAt(screenToBlockZ(e.getY()));
                    paintAt(cx, cz);
                    lastPaintCx = cx;
                    lastPaintCz = cz;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                hideTip();
                mouseX = e.getX();
                mouseY = e.getY();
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
                    long w = Math.abs((long) areaX1 - areaX0) + 1, h = Math.abs((long) areaZ1 - areaZ0) + 1;
                    if (w * h > MAX_AREA_CHUNKS) {
                        repaint();
                        onAreaTooBig.run();
                        return;
                    }
                    WorldModel.ChunkCommand area = model.new ChunkCommand(dim);
                    if (!areaErase) area.painted = brush;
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
                mouseInside = true;
                mouseX = e.getX();
                mouseY = e.getY();
                hover(e.getX(), e.getY());
                tipMoved();
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                mouseInside = true;
            }

            @Override
            public void mouseExited(MouseEvent e) {
                mouseInside = false;
                hideTip();
                hoverCx = Integer.MIN_VALUE;
                repaint();
                onHover.accept(null);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                hideTip();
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

    /** Called when an Area rectangle is bigger than {@link #MAX_AREA_CHUNKS} (nothing is painted). */
    public void setOnAreaTooBig(Runnable r) { onAreaTooBig = r; }

    // ---- filter (step 4) ----

    /**
     * The multi-filter: the regions and sub-regions in colour (groups already expanded by the window). {@code on}
     * false = no filter. A filter can be on with nothing in it (an empty group): then everything is grey.
     */
    public void setFilter(boolean on, Set<String> regions, Set<String> subregions) {
        filterOn = on;
        filterRegions = Set.copyOf(regions);
        filterSubs = Set.copyOf(subregions);
        repaint();
    }

    public boolean filtered() {
        return filterOn;
    }

    // ---- creature mode (step 4 part 2, 4b) ----

    /** The creature shown in creature mode, or null. */
    private String creature;
    /** Resolved weight per chunk for the creature, every dimension (only chunks with a matching entry). */
    private Map<String, Map<Long, Integer>> creatureWeights = Map.of();
    private int creatureVersion = -1;
    private String creatureCached;
    private WorldModel creatureModel;
    private int heatMin, heatMax;

    /**
     * Creature mode: every chunk where the creature can spawn gets a heat colour by its resolved weight (one ramp for
     * every creature, from the creature's lowest to highest weight in the world); weight 0 = grey with a "0"; the
     * rest of the map dimmed, regions in grey. Null = back to the region filter.
     */
    public void setCreature(String id) {
        creature = id;
        repaint();
    }

    public String creature() {
        return creature;
    }

    /** Resolved weights of the creature in a dimension (cached per model version). */
    public Map<Long, Integer> creatureWeights(String dimension) {
        if (creature == null || model == null) return Map.of();
        if (model != creatureModel || model.version != creatureVersion || !creature.equals(creatureCached)) {
            Map<String, Map<Long, Integer>> all = new HashMap<>();
            int min = Integer.MAX_VALUE, max = 0;
            for (String d : model.indexes.keySet()) {
                Map<Long, Integer> w = new HashMap<>();
                for (long k : model.tagged(d)) {
                    com.jordi.trikivalscreatures.regiontool.data.SpawnResolver.Result r =
                            com.jordi.trikivalscreatures.regiontool.data.SpawnResolver.resolve(model.catalog, model.creatures, model.tags(d, k), creature);
                    if (r == null) continue;
                    w.put(k, r.weight());
                    if (r.weight() > 0) {
                        min = Math.min(min, r.weight());
                        max = Math.max(max, r.weight());
                    }
                }
                all.put(d, w);
            }
            creatureWeights = all;
            heatMin = max == 0 ? 0 : min;
            heatMax = max;
            creatureModel = model;
            creatureVersion = model.version;
            creatureCached = creature;
        }
        return creatureWeights.getOrDefault(dimension, Map.of());
    }

    /** {lowest, highest} weight above 0 of the creature in the whole world. */
    public int[] heatRange() {
        creatureWeights(dim);
        return new int[]{heatMin, heatMax};
    }

    /** The heat ramp (same for every creature): pale lilac -> magenta -> deep violet; {@code t} 0..1. */
    public static int heat(double t) {
        int[] stops = {0xF3C4FF, 0xD500F9, 0x5E00D6};
        t = Math.max(0, Math.min(1, t));
        double p = t * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) p);
        double f = p - i;
        int a = stops[i], b = stops[i + 1];
        int r = (int) Math.round(((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int g = (int) Math.round(((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = (int) Math.round((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return r << 16 | g << 8 | bl;
    }

    /** Where a weight sits on the ramp (a single weight = full strength). */
    double heatOf(int w) {
        return heatMax <= heatMin ? 1 : 0.15 + 0.85 * (w - heatMin) / (double) (heatMax - heatMin);
    }

    /** Whether a chunk has ANY filtered entry (true when there is no filter). */
    public boolean matchesFilter(ChunkTags t) {
        if (!filterOn) return true;
        if (t.region() != null && filterRegions.contains(t.region())) return true;
        for (String s : t.subregions()) if (filterSubs.contains(s)) return true;
        return false;
    }

    /**
     * Average terrain colour of some chunks of the dimension shown (0xRRGGBB), from the map tiles already drawn
     * (at most 200 chunks sampled); null when none is drawn yet. Used to pick region colours that stand out.
     */
    public Integer averageTerrain(java.util.Collection<Long> keys) {
        if (tiles == null) return null;
        long r = 0, g = 0, b = 0;
        int n = 0;
        for (long k : keys) {
            if (n >= 200) break;
            int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
            TileCache.Tile t = tiles.get(Math.floorDiv(x, 32), Math.floorDiv(z, 32));
            if (t == null) continue;
            BufferedImage img = t.full().image();
            double per = img.getWidth() / 32.0;
            int px = (int) ((Math.floorMod(x, 32) + 0.5) * per), pz = (int) ((Math.floorMod(z, 32) + 0.5) * per);
            int rgb = img.getRGB(Math.min(px, img.getWidth() - 1), Math.min(pz, img.getHeight() - 1));
            if ((rgb >>> 24) == 0) continue;
            r += (rgb >> 16) & 0xFF;
            g += (rgb >> 8) & 0xFF;
            b += rgb & 0xFF;
            n++;
        }
        return n == 0 ? null : (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
    }

    // ---- region labels (step 4 part 2) ----

    public void setLabelsFromZoom(int percent) {
        labelsFromZoom = percent;
        repaint();
    }

    /** View > Labels. */
    public void setLabelsOn(boolean on) {
        labelsOn = on;
        repaint();
    }

    /** The labels that fit and are drawn at the current zoom (UI checks): region ids. */
    public java.util.List<String> labelsShown() {
        return java.util.List.copyOf(shownLabels);
    }

    private final java.util.List<String> shownLabels = new java.util.ArrayList<>();
    private final Map<String, double[]> shownCentres = new HashMap<>();

    /** Block position {x, z} of the centre of a region's (first) name on the map, or null (UI checks). */
    public double[] labelCentre(String region) {
        return shownCentres.get(region);
    }

    /**
     * One label per separate patch (chunks touching side by side) of each region: at the chunk deepest inside the
     * patch (farthest from its edge; ties: nearest the middle), with the patch's run of chunks through it in x and z
     * (the label is drawn only when the name fits there).
     */
    private java.util.List<Label> labels() {
        if (model == labelsModel && model.version == labelsVersion && dim.equals(labelsDim)) return labels;
        Map<String, Set<Long>> byRegion = new HashMap<>();
        for (long k : model.tagged(dim)) {
            String r = model.tags(dim, k).region();
            if (r != null) byRegion.computeIfAbsent(r, x -> new java.util.HashSet<>()).add(k);
        }
        java.util.List<Label> out = new java.util.ArrayList<>();
        for (Map.Entry<String, Set<Long>> en : byRegion.entrySet()) {
            Set<Long> left = new java.util.HashSet<>(en.getValue());
            while (!left.isEmpty()) {
                // one patch
                long start = left.iterator().next();
                Set<Long> patch = new java.util.HashSet<>();
                java.util.ArrayDeque<Long> q = new java.util.ArrayDeque<>();
                q.add(start);
                left.remove(start);
                while (!q.isEmpty()) {
                    long k = q.poll();
                    patch.add(k);
                    for (long n : around(k)) if (left.remove(n)) q.add(n);
                }
                // distance from the edge
                Map<Long, Integer> dist = new HashMap<>();
                java.util.ArrayDeque<Long> bq = new java.util.ArrayDeque<>();
                for (long k : patch) {
                    boolean edge = false;
                    for (long n : around(k)) if (!patch.contains(n)) edge = true;
                    if (edge) {
                        dist.put(k, 1);
                        bq.add(k);
                    }
                }
                while (!bq.isEmpty()) {
                    long k = bq.poll();
                    for (long n : around(k)) {
                        if (patch.contains(n) && !dist.containsKey(n)) {
                            dist.put(n, dist.get(k) + 1);
                            bq.add(n);
                        }
                    }
                }
                double mx = 0, mz = 0;
                for (long k : patch) {
                    mx += DimensionIndex.keyX(k);
                    mz += DimensionIndex.keyZ(k);
                }
                mx /= patch.size();
                mz /= patch.size();
                long best = start;
                int bestD = -1;
                double bestC = Double.MAX_VALUE;
                for (long k : patch) {
                    int d = dist.getOrDefault(k, 1);
                    double c = Math.hypot(DimensionIndex.keyX(k) - mx, DimensionIndex.keyZ(k) - mz);
                    if (d > bestD || (d == bestD && c < bestC)) {
                        best = k;
                        bestD = d;
                        bestC = c;
                    }
                }
                int bx = DimensionIndex.keyX(best), bz = DimensionIndex.keyZ(best);
                int w = 1, h = 1;
                for (int x = bx - 1; patch.contains(DimensionIndex.key(x, bz)); x--) w++;
                for (int x = bx + 1; patch.contains(DimensionIndex.key(x, bz)); x++) w++;
                for (int z = bz - 1; patch.contains(DimensionIndex.key(bx, z)); z--) h++;
                for (int z = bz + 1; patch.contains(DimensionIndex.key(bx, z)); z++) h++;
                // centred on the patch: the middle of its chunks when that point is inside the patch (most shapes),
                // else the middle of the deepest chunk (an L or a ring)
                double cxBlocks = (mx + 0.5) * 16, czBlocks = (mz + 0.5) * 16;
                boolean inside = patch.contains(DimensionIndex.key((int) Math.floor(cxBlocks / 16), (int) Math.floor(czBlocks / 16)));
                out.add(new Label(en.getKey(), bx, bz, w, h, patch.size(),
                        inside ? cxBlocks : bx * 16.0 + 8, inside ? czBlocks : bz * 16.0 + 8));
            }
        }
        labels = out;
        labelsModel = model;
        labelsVersion = model.version;
        labelsDim = dim;
        return out;
    }

    private static long[] around(long k) {
        int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
        return new long[]{DimensionIndex.key(x + 1, z), DimensionIndex.key(x - 1, z), DimensionIndex.key(x, z + 1), DimensionIndex.key(x, z - 1)};
    }

    /**
     * The names, centred on their chunk, white with a thin dark halo (readable on any terrain); while filtering, the
     * regions that aren't in the filter get a grey name. Hidden regions (eye closed, no filter) have no label.
     */
    private void paintLabels(Graphics2D g, double chunkPx, int cx0, int cx1, int cz0, int cz1) {
        shownLabels.clear();
        shownCentres.clear();
        if (!labelsOn) return;
        java.awt.Stroke before = g.getStroke();
        try {
            paintLabelsNow(g, chunkPx, cx0, cx1, cz0, cz1);
        } finally {
            g.setStroke(before); // the names' halo pen must not reach the grid lines (they came out 3 px wide)
        }
    }

    private void paintLabelsNow(Graphics2D g, double chunkPx, int cx0, int cx1, int cz0, int cz1) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        // one zoom for every name (Jordi 2026-12-14): none below it
        if (SCALES[zoom] * 100 < labelsFromZoom - 0.01) return;
        java.awt.Font font = Theme.fontBold;
        java.awt.FontMetrics fm = g.getFontMetrics(font);
        // bigger patches first; a name that would land on one already drawn is skipped
        java.util.List<Label> sorted = new java.util.ArrayList<>(labels());
        sorted.sort((a, b) -> Integer.compare(b.size(), a.size()));
        java.util.List<java.awt.geom.Rectangle2D> taken = new java.util.ArrayList<>();
        for (Label l : sorted) {
            if (l.cx() < cx0 - l.runW() || l.cx() > cx1 + l.runW() || l.cz() < cz0 - l.runH() || l.cz() > cz1 + l.runH()) continue;
            RegionCatalog.Entry e = model.catalog.get(RegionCatalog.Kind.REGION, l.region());
            String name = e == null ? l.region() : e.name;
            if (!filterOn && e != null && !e.visible) continue;
            int tw = fm.stringWidth(name);
            // a small patch gets its name once it's at least half as wide as the name on screen (zoom in for it)
            if (l.runW() * chunkPx < tw / 2.0) continue;
            double x = blockToScreenX(l.bx()) - tw / 2.0;
            double y = blockToScreenZ(l.bz()) + (fm.getAscent() - fm.getDescent()) / 2.0;
            java.awt.geom.Rectangle2D box = new java.awt.geom.Rectangle2D.Double(x - 3, y - fm.getAscent() - 2, tw + 6, fm.getHeight() + 4);
            boolean clash = false;
            for (java.awt.geom.Rectangle2D t : taken) if (t.intersects(box)) clash = true;
            if (clash) continue;
            taken.add(box);
            java.awt.font.TextLayout tl = new java.awt.font.TextLayout(name, font, g.getFontRenderContext());
            java.awt.Shape outline = tl.getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(0, 0, 0, 170));
            g.draw(outline);
            boolean dimmed = filterOn && !filterRegions.contains(l.region());
            g.setColor(dimmed ? new Color(0xC4C8CE) : Color.WHITE);
            g.fill(outline);
            shownLabels.add(l.region());
            shownCentres.putIfAbsent(l.region(), new double[]{l.bx(), l.bz()});
        }
    }

    // ---- tooltip (step 4) ----

    /** View > Tooltip. */
    public void setTooltipOn(boolean on) {
        tooltipOn = on;
        if (!on) hideTip();
    }

    /** The lines for a chunk (key), built by the window (names, spawns). Empty = no tooltip. */
    public void setTooltipSource(java.util.function.LongFunction<java.util.List<TipLine>> source) {
        tipSource = source;
    }

    /** True while the tooltip is on screen (UI checks). */
    public boolean tooltipShowing() {
        return tipShown;
    }

    /** The lines shown now (UI checks). */
    public java.util.List<TipLine> tooltipLines() {
        return tipShown ? tipSource.apply(tipKey) : java.util.List.of();
    }

    private void tipMoved() {
        if (index == null || !tooltipOn) return;
        long k = DimensionIndex.key(chunkAt(screenToBlockX(mouseX)), chunkAt(screenToBlockZ(mouseY)));
        if (tipShown && k == tipKey) {
            repaint(); // follows the cursor inside the same chunk
            return;
        }
        if (tipShown) {
            tipShown = false;
            repaint();
        }
        tipKey = k;
        tipTimer.restart();
    }

    private void showTip() {
        if (!tooltipOn || !mouseInside || index == null || panning || stroke != null || areaActive || rectSelecting) return;
        long k = DimensionIndex.key(chunkAt(screenToBlockX(mouseX)), chunkAt(screenToBlockZ(mouseY)));
        if (k != tipKey || !index.chunks.containsKey(k) || tipSource.apply(k).isEmpty()) return;
        tipShown = true;
        repaint();
    }

    private void hideTip() {
        tipTimer.stop();
        if (tipShown) {
            tipShown = false;
            repaint();
        }
    }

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
        hideTip();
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

        // filter (decision 7): everything dimmed, then the terrain of the chunks of a filtered REGION drawn again (a
        // chunk that is only in the filter by a sub-region keeps the dimmed terrain: its hatching sits on the region
        // grey like its neighbours, Jordi 2026-12-14)
        if (filterOn) {
            g.setColor(Theme.withAlpha(Theme.MAP_BG.getRGB(), 190));
            g.fillRect(0, 0, getWidth(), getHeight());
            for (long k : model.tagged(dim)) {
                int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
                String reg = model.tags(dim, k).region();
                if (x < cx0 || x > cx1 || z < cz0 || z > cz1 || reg == null || !filterRegions.contains(reg)) continue;
                TileCache.Tile t = tiles.get(Math.floorDiv(x, 32), Math.floorDiv(z, 32));
                int dx0 = (int) Math.floor(blockToScreenX(x * 16.0)), dz0 = (int) Math.floor(blockToScreenZ(z * 16.0));
                int dx1 = (int) Math.floor(blockToScreenX(x * 16.0 + 16)), dz1 = (int) Math.floor(blockToScreenZ(z * 16.0 + 16));
                if (t == null) {
                    g.setColor(Theme.PANEL);
                    g.fillRect(dx0, dz0, Math.max(1, dx1 - dx0), Math.max(1, dz1 - dz0));
                    continue;
                }
                BufferedImage img = regionPx <= 96 ? t.small() : t.full().image();
                double per = img.getWidth() / 32.0; // image pixels per chunk
                int sx = (int) Math.round(Math.floorMod(x, 32) * per), sz = (int) Math.round(Math.floorMod(z, 32) * per);
                int sw = Math.max(1, (int) Math.round(per));
                g.drawImage(img, dx0, dz0, Math.max(dx0 + 1, dx1), Math.max(dz0 + 1, dz1), sx, sz, sx + sw, sz + sw, null);
            }
        }

        // region overlay: region = coloured fill, subregion = hatching in its colour (no outlines: Jordi, 2026-12-13)
        // with a filter only the filtered entry is drawn, also when its eye is closed (the filter wins, step 4 answer 1)
        Composite normal = g.getComposite();
        RegionCatalog catalog = model.catalog;
        for (long k : model.tagged(dim)) {
            int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
            if (x < cx0 || x > cx1 || z < cz0 || z > cz1) continue;
            Rectangle2D r = new Rectangle2D.Double(blockToScreenX(x * 16.0), blockToScreenZ(z * 16.0), chunkPx, chunkPx);
            ChunkTags t = model.tags(dim, k);
            if (creature != null) {
                Integer w = creatureWeights(dim).get(k);
                if (w != null && w > 0) {
                    paintFiltered(g, r, ChunkTags.EMPTY, chunkPx);
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.78f));
                    g.setColor(Theme.rgb(heat(heatOf(w))));
                    g.fill(r);
                    g.setComposite(normal);
                } else {
                    paintFiltered(g, r, t, chunkPx);
                    if (w != null) paintBlocked(g, r, chunkPx); // weight 0: blocked here
                }
                continue;
            }
            if (filterOn) {
                paintFiltered(g, r, t, chunkPx);
                continue;
            }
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
                int variant = patternOf(e, i++);
                if ((e != null && !e.visible) || chunkPx < 3) continue;
                g.setPaint(hatch(e == null ? 0x9E9E9E : e.colour, variant));
                g.fill(r);
            }
        }

        // region names (step 4 part 2)
        paintLabels(g, chunkPx, cx0, cx1, cz0, cz1);

        // grids
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        if (chunkGrid && chunkPx >= 8) {
            g.setStroke(new BasicStroke(1f));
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
        if (creature != null) paintLegend(g);
        if (tipShown) paintTip(g);
        g.dispose();
    }

    /**
     * A tagged chunk while filtering (Jordi, 2026-12-14). Filtered entries in their own colour; everything else in
     * greys: regions as one grey fill, sub-regions as hatching (same pattern as normal), near-white on a region and in
     * the region grey without one. Eyes are ignored. Dark themes use a mid grey (the filter's wash is almost black),
     * light themes a darker one.
     */
    private void paintFiltered(Graphics2D g, Rectangle2D r, ChunkTags t, double chunkPx) {
        boolean dark = brightness(Theme.MAP_BG.getRGB()) < 128;
        int regionGrey = dark ? GREY_REGION_DARK : GREY_REGION_LIGHT;
        RegionCatalog catalog = model.catalog;
        Composite normal = g.getComposite();
        if (t.region() != null) {
            boolean in = filterRegions.contains(t.region());
            RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.REGION, t.region());
            float alpha = in ? Theme.regionOpacity : Math.min(1f, Theme.regionOpacity * GREY_STRENGTH);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g.setColor(in ? (e == null ? Color.GRAY : Theme.rgb(e.colour)) : Theme.rgb(regionGrey));
            g.fill(r);
            g.setComposite(normal);
        }
        if (chunkPx < 3) return;
        int i = 0;
        for (String sub : t.subregions()) {
            RegionCatalog.Entry e = catalog.get(RegionCatalog.Kind.SUBREGION, sub);
            int variant = patternOf(e, i++);
            int rgb;
            if (filterSubs.contains(sub)) {
                rgb = e == null ? 0x9E9E9E : e.colour;
            } else {
                rgb = t.region() != null ? GREY_SUBREGION : regionGrey;
            }
            g.setPaint(hatch(rgb, variant));
            g.fill(r);
        }
    }

    /** Filter greys (step 4 tweak): region fill on dark / light themes, sub-region hatching on a region. */
    static final int GREY_REGION_DARK = 0x9AA0A8, GREY_REGION_LIGHT = 0x5A6068, GREY_SUBREGION = 0xF2F4F6;
    /** The grey fill is a bit softer than the region opacity, so the filtered entry stays the strongest. */
    static final float GREY_STRENGTH = 0.85f;

    private static int brightness(int rgb) {
        return (((rgb >> 16) & 0xFF) * 299 + ((rgb >> 8) & 0xFF) * 587 + (rgb & 0xFF) * 114) / 1000;
    }

    /** A weight-0 chunk in creature mode: a small "0" (or a dot when zoomed out) in a dark grey. */
    private void paintBlocked(Graphics2D g, Rectangle2D r, double chunkPx) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(30, 30, 34, 200));
        if (chunkPx >= 12) {
            java.awt.Font f = Theme.fontSmall.deriveFont(java.awt.Font.BOLD, (float) Math.min(14, chunkPx * 0.6));
            g.setFont(f);
            java.awt.FontMetrics fm = g.getFontMetrics();
            g.drawString("0", (float) (r.getCenterX() - fm.stringWidth("0") / 2.0), (float) (r.getCenterY() + (fm.getAscent() - fm.getDescent()) / 2.0));
        } else if (chunkPx >= 3) {
            double d = Math.max(2, chunkPx / 3);
            g.fill(new java.awt.geom.Ellipse2D.Double(r.getCenterX() - d / 2, r.getCenterY() - d / 2, d, d));
        }
    }

    /** Creature mode legend (bottom left): name, the heat ramp with the real weights, chunk count, the "0" sample. */
    private void paintLegend(Graphics2D g) {
        Map<Long, Integer> w = creatureWeights(dim);
        int n = 0;
        for (int v : w.values()) if (v > 0) n++;
        com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog.Creature c = model.creatures.byId(creature);
        String name = c != null ? c.name(Texts.language()) : creature;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int pad = 10, bw = 180, x = 12;
        java.awt.FontMetrics fb = g.getFontMetrics(Theme.fontBold), fs = g.getFontMetrics(Theme.fontSmall);
        int h = pad + fb.getHeight() + 6 + 12 + 4 + (fs.getHeight() + 4) * 3 - 4 + pad;
        int y = getHeight() - h - 12;
        g.setColor(Theme.withAlpha(Theme.PANEL.getRGB(), 235));
        g.fillRoundRect(x, y, bw + pad * 2, h, 10, 10);
        g.setColor(Theme.BORDER);
        g.drawRoundRect(x, y, bw + pad * 2, h, 10, 10);
        int ty = y + pad;
        g.setFont(Theme.fontBold);
        g.setColor(Theme.TEXT);
        g.drawString(name, x + pad, ty + fb.getAscent());
        ty += fb.getHeight() + 6;
        for (int i = 0; i < bw; i++) {
            g.setColor(Theme.rgb(heat(0.15 + 0.85 * i / (double) (bw - 1))));
            g.fillRect(x + pad + i, ty, 1, 12);
        }
        ty += 12 + 4;
        g.setFont(Theme.fontSmall);
        g.setColor(Theme.TEXT_DIM);
        String lo = String.valueOf(heatMin), hi = String.valueOf(heatMax);
        if (heatMax > 0) {
            g.drawString(lo, x + pad, ty + fs.getAscent());
            g.drawString(hi, x + pad + bw - fs.stringWidth(hi), ty + fs.getAscent());
            String mid = Texts.t("legend.weight");
            g.drawString(mid, x + pad + (bw - fs.stringWidth(mid)) / 2, ty + fs.getAscent());
        } else {
            g.drawString(Texts.t("legend.nowhere"), x + pad, ty + fs.getAscent());
        }
        ty += fs.getHeight() + 4;
        g.setColor(Theme.TEXT);
        g.drawString(Texts.t("legend.count", n), x + pad, ty + fs.getAscent());
        ty += fs.getHeight() + 4;
        g.setColor(Theme.TEXT_DIM);
        g.drawString(Texts.t("legend.zero"), x + pad, ty + fs.getAscent());
    }

    /** The tooltip box next to the cursor (kept inside the map). */
    private void paintTip(Graphics2D g) {
        java.util.List<TipLine> lines = tipSource.apply(tipKey);
        if (lines.isEmpty()) return;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int pad = 8, gap = 3, sw = 11;
        int w = 0, h = pad * 2 - gap;
        java.awt.Font[] fonts = new java.awt.Font[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            TipLine l = lines.get(i);
            fonts[i] = l.style() == 0 ? Theme.fontBold : l.style() == 2 ? Theme.fontSmall : Theme.font;
            java.awt.FontMetrics fm = g.getFontMetrics(fonts[i]);
            w = Math.max(w, fm.stringWidth(l.text()) + (l.swatch() >= 0 ? sw + 7 : 0));
            h += fm.getHeight() + gap;
        }
        w += pad * 2;
        int x = mouseX + 16, y = mouseY + 20;
        if (x + w > getWidth() - 4) x = Math.max(4, mouseX - 12 - w);
        if (y + h > getHeight() - 4) y = Math.max(4, mouseY - 8 - h);
        g.setColor(new Color(0, 0, 0, 70));
        g.fillRoundRect(x + 2, y + 3, w, h, 8, 8);
        g.setColor(Theme.PANEL);
        g.fillRoundRect(x, y, w, h, 8, 8);
        g.setColor(Theme.BORDER);
        g.setStroke(new BasicStroke(1f));
        g.drawRoundRect(x, y, w, h, 8, 8);
        int ty = y + pad;
        for (int i = 0; i < lines.size(); i++) {
            TipLine l = lines.get(i);
            g.setFont(fonts[i]);
            java.awt.FontMetrics fm = g.getFontMetrics();
            int tx = x + pad;
            if (l.swatch() >= 0) {
                Icons.swatch(g, tx, ty + (fm.getHeight() - sw) / 2, sw, l.swatch(), l.subregion(), Math.max(0, l.pattern()), false);
                tx += sw + 7;
            }
            g.setColor(l.style() == 0 ? Theme.TEXT : l.style() == 2 ? Theme.TEXT_DIM : Theme.TEXT);
            g.drawString(l.text(), tx, ty + fm.getAscent());
            ty += fm.getHeight() + gap;
        }
    }

    /** A sub-region's own pattern (step 4 part 2); unknown ids fall back to their place in the chunk. */
    static int patternOf(RegionCatalog.Entry e, int index) {
        return e != null && e.pattern >= 0 ? e.pattern % RegionCatalog.PATTERNS : index % RegionCatalog.PATTERNS;
    }

    /**
     * Hatching for a sub-region (step 4 part 2 patterns): 0 = diagonal "/", 1 = cross "x", 2 = dots, 3 = vertical "|".
     * Anchored to the world so it doesn't slide when panning.
     */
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
                case 1 -> {
                    g.setStroke(new BasicStroke(1.3f));
                    g.drawLine(0, n, n, 0); g.drawLine(-n, n, n, -n); g.drawLine(0, 2 * n, 2 * n, 0);
                    g.drawLine(0, 0, n, n); g.drawLine(-n, 0, n, 2 * n); g.drawLine(0, -n, 2 * n, n);
                }
                case 2 -> { g.fill(new java.awt.geom.Ellipse2D.Double(0.6, 0.6, 2.8, 2.8)); g.fill(new java.awt.geom.Ellipse2D.Double(4.6, 4.6, 2.8, 2.8)); }
                default -> g.drawLine(n / 2, 0, n / 2, n);
            }
            g.dispose();
            return new TexturePaint(img, new Rectangle(0, 0, n, n));
        });
        double ox = blockToScreenX(0) % 8, oz = blockToScreenZ(0) % 8;
        return new TexturePaint(base.getImage(), new Rectangle2D.Double(ox, oz, 8, 8));
    }
}
