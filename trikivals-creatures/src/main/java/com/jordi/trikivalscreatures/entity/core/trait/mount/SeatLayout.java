package com.jordi.trikivalscreatures.entity.core.trait.mount;

import net.minecraft.entity.data.TrackedData;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The seats of a mount ({@link MountTrait}). Two ways to fill them:
 * <ul>
 *     <li><b>Ordered</b> (camel style): riders take the seats in the order they get on; the first seat is the
 *     driver's. When someone gets off, the others move up a seat. No extra synced value.</li>
 *     <li><b>Fixed</b>: every seat keeps its place and role. Only the player in the driver seat steers (empty
 *     driver seat = nobody steers). You get the free seat closest to where you clicked the creature, else the
 *     next free one. Needs a synced STRING value declared by the entity class ("who sits where").</li>
 * </ul>
 * The number of seats is the number of riders it carries.
 */
public final class SeatLayout {
    private final List<Seat> seats;
    private final @Nullable TrackedData<String> fixedKey;

    private SeatLayout(List<Seat> seats, @Nullable TrackedData<String> fixedKey) {
        if (seats.isEmpty()) {
            throw new IllegalArgumentException("A SeatLayout needs at least one seat");
        }
        this.seats = List.copyOf(seats);
        this.fixedKey = fixedKey;
    }

    /** One driver seat at the vanilla position (the default of MountTrait). */
    public static SeatLayout single() {
        return ordered(Seat.driver());
    }

    /** Camel style: seats are filled in order, the first one steers when it is a driver seat. */
    public static SeatLayout ordered(Seat... seats) {
        return new SeatLayout(List.of(seats), null);
    }

    /**
     * Designed seats: each one keeps its place and role.
     *
     * @param key synced key declared by the entity class (STRING, {@code TrackedDataHandlerRegistry.STRING})
     */
    public static SeatLayout fixed(TrackedData<String> key, Seat... seats) {
        return new SeatLayout(List.of(seats), key);
    }

    public List<Seat> seats() {
        return this.seats;
    }

    public int size() {
        return this.seats.size();
    }

    public Seat get(int index) {
        return this.seats.get(index);
    }

    public boolean isFixed() {
        return this.fixedKey != null;
    }

    /** The synced key of a fixed layout, null for an ordered one. */
    public @Nullable TrackedData<String> fixedKey() {
        return this.fixedKey;
    }

    /** Index of the first driver seat, or -1. */
    public int driverSeat() {
        for (int i = 0; i < this.seats.size(); i++) {
            if (this.seats.get(i).isDriver()) return i;
        }
        return -1;
    }
}
