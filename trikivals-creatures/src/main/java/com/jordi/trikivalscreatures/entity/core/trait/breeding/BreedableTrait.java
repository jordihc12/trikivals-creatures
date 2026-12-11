package com.jordi.trikivalscreatures.entity.core.trait.breeding;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.advancement.criterion.Criteria;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.LazyEntityReference;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.stat.Stats;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.rule.GameRules;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Breeding, independent from the vanilla breeding code.
 * <ul>
 *     <li>Right click with the breeding item: an adult goes into love mode (if every condition passes),
 *     a baby grows up a bit.</li>
 *     <li>Two creatures in love find each other ({@code Behaviours.breed(speed)}, required) and breed.</li>
 *     <li>What breeding produces is the {@link BreedingOutcome} (default: a baby spawns).</li>
 *     <li>XP, the "animals bred" stat, the advancement, cooldowns and hearts are handled here for every outcome.</li>
 * </ul>
 * Babies inherit through the {@code onChildCreated} hook of the other traits (variant, size, ...).
 * <pre>{@code
 * .trait(BreedableTrait.<MyCreature>builder(Items.WHEAT)
 *         .condition(BreedingCondition.tamed())     // optional
 *         .outcome(BreedingOutcome.layEggs())       // optional, default spawnBaby()
 *         .spec())
 * .behaviour(Behaviours.breed(1.0))
 * }</pre>
 * Vanilla values are the defaults: 30 s in love, 5 min cooldown, 20 min to grow up.
 */
public final class BreedableTrait<E extends AnimalEntity> implements CreatureTrait<E> {
    private static final String LOVE_KEY = "BreedingLove";
    private static final String COOLDOWN_KEY = "BreedingCooldown";
    private static final String LOVE_CAUSE_KEY = "BreedingLoveCause";

    private final Config<E> config;
    private int loveTicks;
    private int cooldown;
    private @Nullable LazyEntityReference<ServerPlayerEntity> lovingPlayer;
    private boolean hasMateGoal;

    private BreedableTrait(Config<E> config) {
        this.config = config;
    }

    //region BUILDER
    public static <E extends AnimalEntity> Builder<E> builder(Predicate<ItemStack> breedingItem) {
        return new Builder<>(breedingItem);
    }

    public static <E extends AnimalEntity> Builder<E> builder(TagKey<Item> breedingItems) {
        return new Builder<>(stack -> stack.isIn(breedingItems));
    }

    public static <E extends AnimalEntity> Builder<E> builder(ItemConvertible... breedingItems) {
        Set<Item> items = new HashSet<>();
        for (ItemConvertible item : breedingItems) items.add(item.asItem());
        return new Builder<>(stack -> items.contains(stack.getItem()));
    }

    private record Config<E extends AnimalEntity>(Predicate<ItemStack> breedingItem, BreedingOutcome<E> outcome,
                                                  List<BreedingCondition<E>> conditions, Set<EntityType<?>> partners,
                                                  int loveTicks, int breedCooldown, int babyGrowthTicks,
                                                  boolean feedingAgesUpBabies, float healOnFeed, SoundEvent eatSound) {}

    public static final class Builder<E extends AnimalEntity> {
        private final Predicate<ItemStack> breedingItem;
        private BreedingOutcome<E> outcome = BreedingOutcome.spawnBaby();
        private final List<BreedingCondition<E>> conditions = new ArrayList<>();
        private final Set<EntityType<?>> partners = new HashSet<>();
        private int loveTicks = 600;
        private int breedCooldown = 6000;
        private int babyGrowthTicks = 24000;
        private boolean feedingAgesUpBabies = true;
        private float healOnFeed = 0.0F;
        private SoundEvent eatSound = SoundEvents.ENTITY_GENERIC_EAT.value();

        private Builder(Predicate<ItemStack> breedingItem) {
            this.breedingItem = breedingItem;
        }

        /** What breeding produces. Default: {@link BreedingOutcome#spawnBaby()}. */
        public Builder<E> outcome(BreedingOutcome<E> outcome) {
            this.outcome = outcome;
            return this;
        }

        /** Extra rule (all of them must pass). See {@link BreedingCondition} for ready-made ones. */
        public Builder<E> condition(BreedingCondition<E> condition) {
            this.conditions.add(condition);
            return this;
        }

        /**
         * Other creature types it can mate with (its own type is always allowed). The other type needs a
         * BreedableTrait that lists this type too: both sides must agree. Pair it with an outcome that
         * picks the baby type, e.g. {@code BreedingOutcome.spawnBaby((a, b) -> ...)}.
         */
        public Builder<E> partners(EntityType<?>... types) {
            this.partners.addAll(List.of(types));
            return this;
        }

        /** How long it stays in love mode after being fed (vanilla: 600 = 30 s). */
        public Builder<E> loveTicks(int ticks) {
            this.loveTicks = ticks;
            return this;
        }

        /** Wait before it can breed again (vanilla: 6000 = 5 min). */
        public Builder<E> breedCooldown(int ticks) {
            this.breedCooldown = ticks;
            return this;
        }

        /** How long a baby takes to grow up (vanilla: 24000 = 20 min). */
        public Builder<E> babyGrowthTicks(int ticks) {
            this.babyGrowthTicks = ticks;
            return this;
        }

        /** Feeding the breeding item to a baby makes it grow up faster (default: true, like vanilla). */
        public Builder<E> feedingAgesUpBabies(boolean value) {
            this.feedingAgesUpBabies = value;
            return this;
        }

        /** Feeding the breeding item to a hurt adult heals it by this amount (default 0 = off). */
        public Builder<E> healOnFeed(float health) {
            this.healOnFeed = health;
            return this;
        }

        public Builder<E> eatSound(SoundEvent sound) {
            this.eatSound = sound;
            return this;
        }

        public TraitSpec<E> spec() {
            Config<E> config = new Config<>(this.breedingItem, this.outcome, List.copyOf(this.conditions),
                    Set.copyOf(this.partners), this.loveTicks, this.breedCooldown, this.babyGrowthTicks,
                    this.feedingAgesUpBabies, this.healOnFeed, this.eatSound);
            return entity -> new BreedableTrait<>(config);
        }
    }
    //endregion

    //region STATE
    public boolean isBreedingItem(ItemStack stack) {
        return this.config.breedingItem.test(stack);
    }

    public boolean isInLove() {
        return this.loveTicks > 0;
    }

    public void resetLove() {
        this.loveTicks = 0;
        this.lovingPlayer = null;
    }

    /** Ticks left before it can go into love mode again (0 = ready). */
    public int getBreedCooldown() {
        return this.cooldown;
    }

    public void setBreedCooldown(int ticks) {
        this.cooldown = Math.max(0, ticks);
    }

    public @Nullable ServerPlayerEntity getLovingPlayer(ServerWorld world) {
        return LazyEntityReference.resolve(this.lovingPlayer, world, ServerPlayerEntity.class);
    }

    /** Called by the mate goal, so {@link #validate} knows the creature can actually find a partner. */
    public void markHasMateGoal() {
        this.hasMateGoal = true;
    }
    //endregion

    //region HOOKS
    @Override
    public void validate(E entity) {
        String name = EntityType.getId(entity.getType()).toString();
        if (!this.hasMateGoal) {
            throw new IllegalStateException(name + " has a BreedableTrait but no Behaviours.breed(...) behaviour,"
                    + " so it could never find a partner. Add it to the creature definition.");
        }
        Class<?> required = this.config.outcome.requiredTrait();
        if (required != null && CreatureHost.traitOf(entity, required) == null) {
            throw new IllegalStateException(name + "'s breeding outcome needs a " + required.getSimpleName()
                    + ". Add it to the creature definition.");
        }
    }

    @Override
    public void tick(E entity) {
        if (entity.getEntityWorld().isClient()) return;

        if (this.cooldown > 0) {
            this.cooldown--;
        }
        if (this.loveTicks > 0) {
            if (entity.isBaby()) {
                this.resetLove();
            } else if (--this.loveTicks == 0) {
                this.lovingPlayer = null;
            }
        }
    }

    @Override
    public void onDamaged(E entity, ServerWorld world, DamageSource source, float amount) {
        this.resetLove(); // like vanilla: getting hurt ends love mode
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        if (!this.isBreedingItem(stack)) {
            return Optional.empty();
        }

        if (entity.isBaby()) {
            if (!this.config.feedingAgesUpBabies) {
                return Optional.empty();
            }
            if (!entity.getEntityWorld().isClient()) {
                this.eat(entity, player, stack);
                entity.growUp(PassiveEntity.toGrowUpAge(-entity.getBreedingAge()), true);
            }
            return Optional.of(ActionResult.SUCCESS);
        }

        // The client doesn't know the love/cooldown state: let the server decide
        if (entity.getEntityWorld().isClient()) {
            return Optional.of(ActionResult.CONSUME);
        }

        boolean canLove = this.canEnterLove(entity, player, stack);
        boolean canHeal = this.config.healOnFeed > 0.0F && entity.getHealth() < entity.getMaxHealth();
        if (!canLove && !canHeal) {
            return Optional.empty();
        }

        this.eat(entity, player, stack);
        if (canHeal) {
            entity.heal(this.config.healOnFeed);
        }
        if (canLove) {
            this.loveTicks = this.config.loveTicks;
            if (player instanceof ServerPlayerEntity serverPlayer) {
                this.lovingPlayer = LazyEntityReference.of(serverPlayer);
            }
            entity.getEntityWorld().sendEntityStatus(entity, EntityStatuses.ADD_BREEDING_PARTICLES);
        }
        return Optional.of(ActionResult.SUCCESS_SERVER);
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putInt(LOVE_KEY, this.loveTicks);
        view.putInt(COOLDOWN_KEY, this.cooldown);
        LazyEntityReference.writeData(this.lovingPlayer, view, LOVE_CAUSE_KEY);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.loveTicks = view.getInt(LOVE_KEY, 0);
        this.cooldown = view.getInt(COOLDOWN_KEY, 0);
        this.lovingPlayer = LazyEntityReference.fromData(view, LOVE_CAUSE_KEY);
    }
    //endregion

    //region LOVE & MATING
    private boolean canEnterLove(E entity, PlayerEntity player, ItemStack stack) {
        if (this.isInLove() || this.cooldown > 0 || isCarryingEggs(entity)) {
            return false;
        }
        for (BreedingCondition<E> condition : this.config.conditions) {
            if (!condition.canEnterLove(entity, player, stack)) return false;
        }
        return true;
    }

    private void eat(E entity, PlayerEntity player, ItemStack stack) {
        stack.decrementUnlessCreative(1, player);
        entity.playSound(this.config.eatSound, 1.0F, 1.0F + (entity.getRandom().nextFloat() - entity.getRandom().nextFloat()) * 0.2F);
    }

    /** True if both are adults in love and both accept each other (type + conditions). */
    public boolean canMateWith(E entity, AnimalEntity partner) {
        if (partner == entity || !partner.isAlive() || partner.isBaby() || entity.isBaby() || !this.isInLove()) {
            return false;
        }
        BreedableTrait<?> other = CreatureHost.traitOf(partner, BreedableTrait.class);
        return other != null && other.isInLove() && this.accepts(entity, partner) && other.acceptsUnchecked(partner, entity);
    }

    private boolean accepts(E entity, AnimalEntity partner) {
        if (partner.getType() != entity.getType() && !this.config.partners.contains(partner.getType())) {
            return false;
        }
        for (BreedingCondition<E> condition : this.config.conditions) {
            if (!condition.canMateWith(entity, partner)) return false;
        }
        return true;
    }

    // The trait belongs to "entity", so the cast to E is always right
    @SuppressWarnings("unchecked")
    private boolean acceptsUnchecked(AnimalEntity entity, AnimalEntity partner) {
        return this.accepts((E) entity, partner);
    }

    /** Breeds now. Called by the mate goal of {@code entity} when it reached its partner. */
    public void breed(ServerWorld world, E entity, AnimalEntity partner) {
        BreedableTrait<?> other = CreatureHost.traitOf(partner, BreedableTrait.class);
        if (other == null || !this.isInLove() || !other.isInLove()) {
            return; // the partner already bred this tick (both mate goals run)
        }

        ServerPlayerEntity player = this.getLovingPlayer(world);
        if (player == null) {
            player = other.getLovingPlayer(world);
        }

        PassiveEntity baby = this.config.outcome.breed(world, entity, partner);

        if (player != null) {
            player.incrementStat(Stats.ANIMALS_BRED);
            Criteria.BRED_ANIMALS.trigger(player, entity, partner, baby);
        }
        this.finishBreeding();
        other.finishBreeding();
        world.sendEntityStatus(entity, EntityStatuses.ADD_BREEDING_PARTICLES);
        if (world.getGameRules().getValue(GameRules.DO_MOB_LOOT)) {
            world.spawnEntity(new ExperienceOrbEntity(world, entity.getX(), entity.getY(), entity.getZ(),
                    entity.getRandom().nextInt(7) + 1));
        }
    }

    private void finishBreeding() {
        this.resetLove();
        this.cooldown = this.config.breedCooldown;
    }
    //endregion

    //region HELPERS
    /**
     * Makes a baby of the given type next to the parent, without spawning it. Same type as the parent:
     * the parent's createChild is used, so the onChildCreated hooks run (inheritance). Returns null if
     * the type can't be a baby.
     */
    public static @Nullable PassiveEntity createBaby(ServerWorld world, AnimalEntity parent, AnimalEntity partner,
                                                     EntityType<?> type) {
        PassiveEntity baby;
        if (type == parent.getType()) {
            baby = parent.createChild(world, partner);
        } else {
            Entity created = type.create(world, SpawnReason.BREEDING);
            baby = created instanceof PassiveEntity passive ? passive : null;
        }
        if (baby == null) {
            return null;
        }

        baby.setBaby(true);
        BreedableTrait<?> babyTrait = CreatureHost.traitOf(baby, BreedableTrait.class);
        if (babyTrait != null) {
            baby.setBreedingAge(-babyTrait.config.babyGrowthTicks);
        }
        baby.refreshPositionAndAngles(parent.getX(), parent.getY(), parent.getZ(), 0.0F, 0.0F);
        return baby;
    }

    private static boolean isCarryingEggs(AnimalEntity entity) {
        EggLayingTrait<?> eggs = CreatureHost.traitOf(entity, EggLayingTrait.class);
        return eggs != null && eggs.isCarryingEggs();
    }
    //endregion
}
