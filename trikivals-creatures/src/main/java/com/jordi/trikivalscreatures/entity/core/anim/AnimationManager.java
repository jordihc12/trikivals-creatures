package com.jordi.trikivalscreatures.entity.core.anim;

import net.minecraft.entity.AnimationState;
import net.minecraft.entity.Entity;

import java.util.EnumMap;

/**
 * Plays the animations of one entity (client side). The animation to play each tick comes from
 * {@link AnimationRules}, so no subclass per creature is needed.
 * <p>
 * Looping animations restart every {@link IAnimation#getTickLength()} ticks; non-looping ones
 * play once each time they become active. Switching animation stops the old one and starts the
 * new one from its beginning.
 */
public class AnimationManager<U extends Entity, T extends Enum<T> & IAnimation> {

    private static class AnimationData {
        int cooldown = 0;
        final AnimationState animationState = new AnimationState();
        boolean animationFinished = false;
    }

    private final U entity;
    private final AnimationRules<U, T> rules;
    private final EnumMap<T, AnimationData> animations;
    private T activeAnim;

    public AnimationManager(U entity, Class<T> animClass, AnimationRules<U, T> rules) {
        this.entity = entity;
        this.rules = rules;
        this.animations = new EnumMap<>(animClass);
        for (T anim : animClass.getEnumConstants()) {
            this.animations.put(anim, new AnimationData());
        }
        this.activeAnim = rules.fallback();
    }

    /** Picks the animation from the rules and advances it. Call every client tick. */
    public void tick() {
        this.setActiveAnim(this.rules.select(this.entity));
        this.updateAnimations(this.entity.age);
    }

    public final T getActiveAnim() {
        return this.activeAnim;
    }

    public final AnimationState getAnimationStateFor(T anim) {
        return this.animations.get(anim).animationState;
    }

    public final AnimationState getActiveAnimationState() {
        return this.getAnimationStateFor(this.activeAnim);
    }

    public void stopAnimation(T anim) {
        this.animations.get(anim).animationState.stop();
    }

    /** Makes the animation start again from the beginning on the next update. */
    public void resetAnimationCooldownFor(T anim) {
        AnimationData data = this.animations.get(anim);
        data.cooldown = 0;
        data.animationFinished = false;
    }

    public void setActiveAnim(T nextAnim) {
        if (nextAnim != this.activeAnim) {
            this.stopAnimation(this.activeAnim);
            this.resetAnimationCooldownFor(nextAnim);
            this.activeAnim = nextAnim;
        }
    }

    public void updateAnimations(int tick) {
        AnimationData data = this.animations.get(this.activeAnim);

        if (data.cooldown <= 0) {
            if (this.activeAnim.getLoop() || !data.animationFinished) {
                data.animationFinished = true;
                data.cooldown = this.activeAnim.getTickLength();
                data.animationState.start(tick);
            }
        } else {
            --data.cooldown;
        }
    }
}
