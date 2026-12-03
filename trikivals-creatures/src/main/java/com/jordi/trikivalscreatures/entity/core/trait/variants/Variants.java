package com.jordi.trikivalscreatures.entity.core.trait.variants;

import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import com.mojang.serialization.Codec;
import net.minecraft.util.StringIdentifiable;
import net.minecraft.util.math.random.Random;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/**
 * Lookup helpers for one variant enum, built once as a static field of the enum:
 * {@code public static final Variants<MyVariant> VARIANTS = Variants.of(MyVariant.class);}
 * Checks at startup that no two variants share an id or a name.
 */
public final class Variants<V extends Enum<V> & CreatureVariant> {
    private final V[] values;
    private final V[] byId;

    private Variants(Class<V> type) {
        this.values = type.getEnumConstants();
        this.byId = Arrays.stream(this.values)
                .sorted(Comparator.comparingInt(CreatureVariant::getId))
                .toArray(size -> Arrays.copyOf(this.values, size));

        Set<Integer> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (V variant : this.values) {
            if (!ids.add(variant.getId())) {
                throw new IllegalStateException(type.getSimpleName() + ": two variants use id " + variant.getId());
            }
            if (!names.add(variant.asString())) {
                throw new IllegalStateException(type.getSimpleName() + ": two variants use name " + variant.asString());
            }
        }
    }

    public static <V extends Enum<V> & CreatureVariant> Variants<V> of(Class<V> type) {
        return new Variants<>(type);
    }

    /** All variants, in declaration order. */
    public V[] values() {
        return this.values.clone();
    }

    /** The variant with that saved id (ids out of range wrap around, like before). */
    public V byId(int id) {
        return this.byId[Math.floorMod(id, this.byId.length)];
    }

    public @Nullable V byName(String name) {
        for (V variant : this.values) {
            if (variant.asString().equals(name)) return variant;
        }
        return null;
    }

    public V random(Random random) {
        return this.values[random.nextInt(this.values.length)];
    }

    /** Codec by name, for item models, block states and data components. */
    public Codec<V> codec() {
        return StringIdentifiable.createCodec(() -> this.values);
    }
}
