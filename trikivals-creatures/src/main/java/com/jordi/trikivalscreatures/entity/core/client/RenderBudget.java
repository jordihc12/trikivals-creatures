package com.jordi.trikivalscreatures.entity.core.client;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.ModelPart;

/**
 * How many faces (quads) one entity may send per frame, all its layers together. Rendering a creature
 * costs the CPU about 0.05-0.09 us per face sent per frame (client benchmark 2026-12-04: Pejelagarto 132
 * faces = 8 us, old DracoPez 1206 faces = 107 us, Palgaster 17,532 = 900 us), so the face count is the
 * number to watch. See the project doc "claude/rendering-rules.md".
 * <p>
 * Renderers call {@link #check} once when they are created; going over the budget only logs a warning.
 */
@Environment(EnvType.CLIENT)
public final class RenderBudget {
    private RenderBudget() {}

    /** Mobs seen in groups: fish, herds, small animals (300 of them on screen ~ 5 ms per frame). */
    public static final int GROUP_MOB_FACES = 300;
    /** Mobs seen alone or a few at a time: mounts, rare or big creatures (~ 60-90 us each). */
    public static final int SINGLE_MOB_FACES = 1000;

    /** Logs a warning if {@code faces} (all layers of one entity, per frame) is over {@code budget}. */
    public static void check(String creature, int faces, int budget) {
        if (faces > budget) {
            TrikiValsCreatures.LOGGER.warn("{} sends {} faces per frame, over its render budget of {} "
                    + "(see claude/rendering-rules.md)", creature, faces, budget);
        } else {
            TrikiValsCreatures.LOGGER.info("{} sends {} faces per frame (render budget {})", creature, faces, budget);
        }
    }

    /** Faces a model sends when drawn once (visible parts only). */
    public static int faces(ModelPart part) {
        if (!part.visible) {
            return 0;
        }
        int faces = 0;
        if (!part.hidden) {
            for (ModelPart.Cuboid cuboid : part.cuboids) {
                faces += cuboid.sides.length;
            }
        }
        for (ModelPart child : part.children.values()) {
            faces += faces(child);
        }
        return faces;
    }
}
