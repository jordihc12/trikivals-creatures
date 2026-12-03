package com.jordi.trikivalscreatures.entity.core;

import org.jetbrains.annotations.Nullable;

/**
 * Implemented by every creature built on the framework (through the base classes).
 * Gives goals, renderers and other traits access to the pieces of a creature.
 */
public interface CreatureHost {
    CreatureDefinition<?> getDefinition();

    TraitContainer<?> traits();

    /** The trait of that class. Throws if the creature doesn't have it. */
    default <T> T trait(Class<T> type) {
        return this.traits().get(type);
    }

    /** The trait of that class on any entity, or null if it isn't a creature with that trait. */
    @Nullable
    static <T> T traitOf(@Nullable Object entity, Class<T> type) {
        if (entity instanceof CreatureHost host) {
            return host.traits().find(type).orElse(null);
        }
        return null;
    }
}
