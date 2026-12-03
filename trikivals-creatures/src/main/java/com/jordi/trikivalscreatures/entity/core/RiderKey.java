package com.jordi.trikivalscreatures.entity.core;

/**
 * Mount keys of the mod (rebindable in Controls). The rider's client sends them to the server, and both
 * sides pass them to the mount's traits through {@link CreatureTrait#onRiderKey}. Add a value here for each
 * new mount action (e.g. flying), plus its key binding in {@code ModKeyBindings}.
 */
public enum RiderKey {
    /** Grab / let go of the wall in front (ClimberTrait). Default key: R. */
    CLIMB,
    /** Sent automatically (no key binding): the rider's client started flying (FlyingTrait, Space). */
    FLY_START,
    /** Sent automatically (no key binding): the rider's client stopped flying (Space, landing, water...). */
    FLY_STOP
}
