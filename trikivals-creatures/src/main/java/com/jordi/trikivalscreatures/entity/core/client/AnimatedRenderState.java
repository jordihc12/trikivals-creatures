package com.jordi.trikivalscreatures.entity.core.client;

import com.jordi.trikivalscreatures.entity.core.anim.AnimationManager;
import com.jordi.trikivalscreatures.entity.core.anim.IAnimation;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.entity.AnimationState;
import org.jetbrains.annotations.Nullable;

/**
 * Render state of a creature that uses an {@link AnimationManager}: holds the active animation and
 * its state. Extend it for each creature and call {@link #copyAnimation} from the renderer's
 * updateRenderState. The model then switches on {@code state.activeAnimation}.
 */
public class AnimatedRenderState<A extends Enum<A> & IAnimation> extends LivingEntityRenderState {
    public AnimationState activeAnimationState = new AnimationState();
    public @Nullable A activeAnimation;

    public void copyAnimation(AnimationManager<?, A> manager) {
        this.activeAnimation = manager.getActiveAnim();
        this.activeAnimationState.copyFrom(manager.getAnimationStateFor(this.activeAnimation));
    }
}
