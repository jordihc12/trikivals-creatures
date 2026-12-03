package com.jordi.trikivalscreatures.entity.core.trait.mount;

import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

/**
 * One seat of a mount ({@link SeatLayout}).
 * <p>
 * The position is in blocks for a creature at size 1, relative to its feet, as seen from behind it:
 * {@code x} = sideways (positive = left, like vanilla), {@code y} = height (like vanilla's passenger
 * attachment), {@code z} = forwards (positive = towards the head). It scales with the creature's size and
 * turns with it. A null position uses the vanilla passenger attachment of the entity type.
 * <p>
 * Only the first driver seat of a layout steers. Players can sit in any seat; mobs only where allowed.
 */
public final class Seat {
    private final @Nullable Vec3d position;
    private final boolean driver;
    private final boolean allowMobs;

    private Seat(@Nullable Vec3d position, boolean driver, boolean allowMobs) {
        this.position = position;
        this.driver = driver;
        this.allowMobs = allowMobs;
    }

    /** The seat that steers, at the vanilla position (the entity type's passenger attachment). */
    public static Seat driver() {
        return new Seat(null, true, false);
    }

    /** The seat that steers. Mobs can't sit in it by default. */
    public static Seat driver(Vec3d position) {
        return new Seat(position, true, false);
    }

    /** A passenger seat (doesn't steer). Mobs may sit in it by default. */
    public static Seat passenger(Vec3d position) {
        return new Seat(position, false, true);
    }

    /** Same seat, choosing whether mobs may sit in it. */
    public Seat allowMobs(boolean allow) {
        return new Seat(this.position, this.driver, allow);
    }

    /** Position at size 1 (see the class doc), or null for the vanilla position. */
    public @Nullable Vec3d position() {
        return this.position;
    }

    /** The player in this seat steers. */
    public boolean isDriver() {
        return this.driver;
    }

    /** Mobs may sit here. */
    public boolean allowsMobs() {
        return this.allowMobs;
    }

    /** Sideways position: positive = left side. 0 when it uses the vanilla position. */
    public double side() {
        return this.position == null ? 0.0 : this.position.x;
    }
}
