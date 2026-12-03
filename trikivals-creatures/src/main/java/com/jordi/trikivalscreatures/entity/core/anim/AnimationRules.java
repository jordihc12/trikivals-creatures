package com.jordi.trikivalscreatures.entity.core.anim;

import net.minecraft.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Decides which animation an entity plays: an ordered list of rules, the first one that matches
 * wins, and a fallback when none does. Replaces one AnimatorManager subclass per creature:
 * <pre>{@code
 * AnimationRules.<MyEntity, MyAnimation>builder()
 *     .when(e -> !e.isTouchingWater(), MyAnimation.FLOP)
 *     .when(Motion.moving(), MyAnimation.SWIM)
 *     .otherwise(MyAnimation.IDLE);
 * }</pre>
 */
public final class AnimationRules<U extends Entity, T extends Enum<T> & IAnimation> {
    private record Rule<U, T>(Predicate<? super U> condition, T animation) {}

    private final List<Rule<U, T>> rules;
    private final T fallback;

    private AnimationRules(List<Rule<U, T>> rules, T fallback) {
        this.rules = List.copyOf(rules);
        this.fallback = fallback;
    }

    public static <U extends Entity, T extends Enum<T> & IAnimation> Builder<U, T> builder() {
        return new Builder<>();
    }

    public T select(U entity) {
        for (Rule<U, T> rule : this.rules) {
            if (rule.condition().test(entity)) {
                return rule.animation();
            }
        }
        return this.fallback;
    }

    public T fallback() {
        return this.fallback;
    }

    public static final class Builder<U extends Entity, T extends Enum<T> & IAnimation> {
        private final List<Rule<U, T>> rules = new ArrayList<>();

        private Builder() {}

        public Builder<U, T> when(Predicate<? super U> condition, T animation) {
            this.rules.add(new Rule<>(condition, animation));
            return this;
        }

        /** The animation when no rule matches. Finishes the rule list. */
        public AnimationRules<U, T> otherwise(T fallback) {
            return new AnimationRules<>(this.rules, fallback);
        }
    }
}
