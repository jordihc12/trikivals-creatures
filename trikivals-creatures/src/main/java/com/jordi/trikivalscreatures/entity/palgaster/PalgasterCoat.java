package com.jordi.trikivalscreatures.entity.palgaster;

import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantData;
import com.jordi.trikivalscreatures.entity.core.trait.variants.Variants;

/**
 * Coat colours of the Palgaster (texture: textures/entity/palgaster/palgaster_<name>.png).
 * Every coat can appear anywhere. Never change a name or id once released.
 */
public enum PalgasterCoat implements CreatureVariant {
    BLANCO(VariantData.of("blanco", 0)),
    TORDO(VariantData.of("tordo", 1)),
    ALAZAN(VariantData.of("alazan", 2)),
    CASTANO(VariantData.of("castano", 3)),
    NEGRO(VariantData.of("negro", 4)),
    PALOMINO(VariantData.of("palomino", 5));

    public static final Variants<PalgasterCoat> VARIANTS = Variants.of(PalgasterCoat.class);

    private final VariantData data;

    PalgasterCoat(VariantData.Builder data) {
        this.data = data.build();
    }

    @Override
    public VariantData data() {
        return this.data;
    }
}
