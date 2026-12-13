package com.jordi.trikivalscreatures.regiontool.world;

import java.nio.file.Path;

/**
 * One dimension of a save: its id and the folder holding its region files.
 *
 * @param id         e.g. "minecraft:overworld"
 * @param regionDir  the folder with r.X.Z.mca files
 * @param hasCeiling true for the Nether: the map shows the floor under the bedrock roof
 */
public record Dimension(String id, Path regionDir, boolean hasCeiling) {

    public static final String OVERWORLD = "minecraft:overworld";
    public static final String NETHER = "minecraft:the_nether";
    public static final String END = "minecraft:the_end";

    /** Text key for the vanilla dimensions, or null for custom ones (shown by id). */
    public String textKey() {
        return switch (id) {
            case OVERWORLD -> "dimension.overworld";
            case NETHER -> "dimension.nether";
            case END -> "dimension.end";
            default -> null;
        };
    }
}
