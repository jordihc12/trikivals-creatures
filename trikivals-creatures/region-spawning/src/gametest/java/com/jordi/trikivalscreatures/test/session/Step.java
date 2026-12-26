package com.jordi.trikivalscreatures.test.session;

/** One part of a preset (a GameTest batch or a scene), driven tick by tick on the client thread. */
public interface Step {
    String name();

    /** The longest it may take; after that the runner calls {@link #onTimeout} and moves on. */
    int timeoutSeconds();

    void start(SessionContext c);

    /** Called every client tick after start. True when finished. */
    boolean tick(SessionContext c);

    /** Record what didn't finish, stop what's running. */
    default void onTimeout(SessionContext c) {}
}
