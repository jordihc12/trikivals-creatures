package com.jordi.trikivalscreatures.entity.palgaster;

/**
 * What the Palgaster renderer needs from a creature, so any creature (horse base or a normal base with
 * MountTrait) can be drawn as a Palgaster.
 */
public interface PalgasterLook {
    PalgasterCoat getCoat();

    /** Draw the saddle. */
    boolean showsSaddle();

    /** Ticked by the creature on the client. */
    PalgasterAnimator getPalgasterAnimator();
}
