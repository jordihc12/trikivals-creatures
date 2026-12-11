package com.jordi.trikivalscreatures.entity.core.client;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import net.minecraft.util.Identifier;

import java.util.EnumMap;
import java.util.Map;

/**
 * Texture per variant by naming convention: the {@code %s} in the pattern is replaced by the
 * variant name, inside the mod's namespace.
 * <pre>{@code
 * VariantTextures.of(PejelagartoVariant.class, "textures/entity/pejelagarto_%s.png")
 *     // PINK -> trikivals-creatures:textures/entity/pejelagarto_pink.png
 * }</pre>
 * Adding a variant then only needs its texture file with the right name.
 */
public final class VariantTextures<V extends Enum<V> & CreatureVariant> {
    private final Map<V, Identifier> textures;

    private VariantTextures(Map<V, Identifier> textures) {
        this.textures = textures;
    }

    /** @param pattern path inside the mod's assets, with {@code %s} where the variant name goes */
    public static <V extends Enum<V> & CreatureVariant> VariantTextures<V> of(Class<V> type, String pattern) {
        if (!pattern.contains("%s")) {
            throw new IllegalArgumentException("Texture pattern needs a %s for the variant name: " + pattern);
        }
        Map<V, Identifier> textures = new EnumMap<>(type);
        for (V variant : type.getEnumConstants()) {
            textures.put(variant, Identifier.of(TrikiValsCreatures.MOD_ID, pattern.formatted(variant.asString())));
        }
        return new VariantTextures<>(textures);
    }

    public Identifier get(V variant) {
        return this.textures.get(variant);
    }
}
