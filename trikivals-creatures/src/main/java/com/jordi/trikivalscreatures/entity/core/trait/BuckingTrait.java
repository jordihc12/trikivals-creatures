package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.trait.mount.MountTrait;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Taming by riding, like vanilla horses. For tameable creatures ({@code ModTameableCreature}) with a
 * {@link MountTrait} that lets you get on without a saddle.
 * <ul>
 *     <li><b>Untamed and ridden</b>: the rider can't steer (no jump bar either); the creature wanders around with
 *     them on (MountTrait). Every ~{@code rollEvery} ticks it rolls: success = tamed by the rider (hearts, vanilla
 *     "tame an animal" advancement); failure = it throws the rider off (plain dismount, angry sound, smoke) and its
 *     temper goes up by {@code temperPerBuck}.</li>
 *     <li><b>How it decides</b> ({@code taming(...)}): {@link Taming#chance()} (vanilla: chance = temper / max),
 *     {@link Taming#steep()} (harder at first, rises quickly near the max), {@link Taming#afterBucks(int)} (always
 *     tamed on the n-th try), {@link Taming#afterRiding(int)} (tamed the moment the riders have spent that many
 *     seconds on its back in total, never reset; until then each roll throws the rider off with a chance of
 *     {@code ridingBuckChance} × (1 - (temper / max)²), so low temper bucks often and high temper rarely).</li>
 *     <li><b>No saddle until tamed</b> (right click, dispensers, vanilla saddle code).</li>
 *     <li><b>Favourite food</b> ({@code favouriteFood(item, temper, heal)}): untamed, it raises temper and heals;
 *     tamed, it only heals (refused at full health). Add this trait <b>before</b> the MountTrait so feeding
 *     works instead of getting on.</li>
 *     <li><b>Angry after buck</b> ({@code angryAfterBuck(true)}, off by default): the thrown rider counts as its
 *     attacker, as if they had hit it. Only creatures with revenge + an attack behaviour act on it.</li>
 *     <li>Once tamed, the taming part switches off (no rolls, no bucking, no temper).</li>
 * </ul>
 * The synced key (BOOLEAN, "is bucking right now", for a rear-up animation) is declared by the entity class.
 * Saved: {@code Temper}, {@code TamingTime} (ticks ridden), {@code TamingBucks}.
 */
public final class BuckingTrait<E extends TameableEntity> implements CreatureTrait<E> {
    private static final String TEMPER_KEY = "Temper";
    private static final String TIME_KEY = "TamingTime";
    private static final String BUCKS_KEY = "TamingBucks";
    private static final int BUCKING_TICKS = 15;          // how long the "bucking" flag stays on (animation)
    private static final int PROGRESS_EVERY = 5;           // ticks between progress readouts (showProgress)

    private final Config<E> config;
    private int temper;
    private int ridingTicks;
    private int bucks;
    private int buckingTicks;

    private BuckingTrait(Config<E> config) {
        this.config = config;
    }

    //region TAMING OPTIONS
    /** How a roll decides between taming and bucking. */
    public static final class Taming {
        private enum Kind { CHANCE, STEEP, AFTER_BUCKS, AFTER_RIDING }

        private final Kind kind;
        private final int amount;

        private Taming(Kind kind, int amount) {
            this.kind = kind;
            this.amount = amount;
        }

        /** Vanilla horse: chance per roll = temper / max temper. */
        public static Taming chance() {
            return new Taming(Kind.CHANCE, 0);
        }

        /** Chance per roll = (temper / max temper)²: harder at first, rises quickly near the max. */
        public static Taming steep() {
            return new Taming(Kind.STEEP, 0);
        }

        /** Always tamed on the {@code tries}-th roll (the ones before always buck). */
        public static Taming afterBucks(int tries) {
            return new Taming(Kind.AFTER_BUCKS, Math.max(1, tries));
        }

        /**
         * Tamed the moment the rider(s) have spent that many seconds on its back in total (never reset, not
         * waiting for a roll). Before that, each roll throws the rider off with a chance of
         * {@code ridingBuckChance} × (1 - (temper / max)²) (the curve of {@link #steep()}): often at low temper,
         * rarely near the max. See {@link Builder#ridingBuckChance(float)}.
         */
        public static Taming afterRiding(int seconds) {
            return new Taming(Kind.AFTER_RIDING, Math.max(1, seconds));
        }
    }
    //endregion

    //region BUILDER
    /** @param key synced key declared by the entity class (BOOLEAN, "bucking right now", for animations) */
    public static <E extends TameableEntity> Builder<E> builder(TrackedData<Boolean> key) {
        return new Builder<>(key);
    }

    /** A favourite food: {@code temper} added while untamed, {@code heal} health points restored. */
    public record Food(ItemConvertible item, int temper, float heal) {}

    private record Config<E extends TameableEntity>(TrackedData<Boolean> key, Taming taming, int maxTemper,
                                                     int temperPerBuck, int rollEvery, List<Food> foods,
                                                     boolean angryAfterBuck, @Nullable SoundEvent buckSound,
                                                     @Nullable SoundEvent eatSound, boolean showProgress,
                                                     float ridingBuckChance) {}

    public static final class Builder<E extends TameableEntity> {
        private final TrackedData<Boolean> key;
        private Taming taming = Taming.chance();
        private int maxTemper = 100;
        private int temperPerBuck = 5;
        private int rollEvery = 50;
        private final List<Food> foods = new ArrayList<>();
        private boolean angryAfterBuck = false;
        private @Nullable SoundEvent buckSound = SoundEvents.ENTITY_HORSE_ANGRY;
        private @Nullable SoundEvent eatSound = SoundEvents.ENTITY_HORSE_EAT;
        private boolean showProgress = false;
        private float ridingBuckChance = 0.6F;

        private Builder(TrackedData<Boolean> key) {
            this.key = key;
        }

        /** How it gets tamed. Default {@link Taming#chance()} (vanilla). */
        public Builder<E> taming(Taming taming) {
            this.taming = taming;
            return this;
        }

        /** Temper needed for a sure success (chance / steep). Default 100 (vanilla horse). */
        public Builder<E> maxTemper(int max) {
            this.maxTemper = Math.max(1, max);
            return this;
        }

        /** Temper gained every time it throws a rider off. Default 5 (vanilla). */
        public Builder<E> temperPerBuck(int temper) {
            this.temperPerBuck = temper;
            return this;
        }

        /** Average ticks between taming rolls while ridden. Default 50 (vanilla, ~2.5 s). */
        public Builder<E> rollEvery(int ticks) {
            this.rollEvery = Math.max(1, ticks);
            return this;
        }

        /** Adds a favourite food (vanilla horse: golden carrot 5 temper / 4 heal, apple 3 / 3...). */
        public Builder<E> favouriteFood(ItemConvertible item, int temper, float heal) {
            this.foods.add(new Food(item, temper, heal));
            return this;
        }

        /** True: the thrown rider counts as its attacker (needs revenge + an attack behaviour to matter). */
        public Builder<E> angryAfterBuck(boolean angry) {
            this.angryAfterBuck = angry;
            return this;
        }

        /** Sound when it throws a rider (default: angry horse). Null for none. */
        public Builder<E> buckSound(@Nullable SoundEvent sound) {
            this.buckSound = sound;
            return this;
        }

        /** Sound when it eats a favourite food (default: horse eating). Null for none. */
        public Builder<E> eatSound(@Nullable SoundEvent sound) {
            this.eatSound = sound;
            return this;
        }

        /**
         * Testing aid: shows the rider the taming progress above the hotbar (ridden time, bucks, temper,
         * chance per roll) and posts the totals in chat when it is tamed. Default off.
         */
        public Builder<E> showProgress(boolean show) {
            this.showProgress = show;
            return this;
        }

        /**
         * {@link Taming#afterRiding} only: throw-off chance per roll at temper 0 (0 to 1), falling to 0 at the max
         * temper. Higher = harder to tame. With afterRiding(30) and no food, about: 0.5 → 6, 0.6 → 7 (default),
         * 0.75 → 8, 1.0 → 11 throw-offs before it is tamed.
         */
        public Builder<E> ridingBuckChance(float chance) {
            this.ridingBuckChance = MathHelper.clamp(chance, 0.0F, 1.0F);
            return this;
        }

        public TraitSpec<E> spec() {
            Config<E> config = new Config<>(this.key, this.taming, this.maxTemper, this.temperPerBuck,
                    this.rollEvery, List.copyOf(this.foods), this.angryAfterBuck, this.buckSound, this.eatSound,
                    this.showProgress, this.ridingBuckChance);
            return new TraitSpec<>() {
                @Override
                public CreatureTrait<E> create(E entity) {
                    return new BuckingTrait<>(config);
                }

                @Override
                public void initDataTracker(DataTracker.Builder builder) {
                    builder.add(config.key, false);
                }
            };
        }
    }
    //endregion

    //region STATE
    public int getTemper() {
        return this.temper;
    }

    /** Adds temper (clamped to 0..max). Server. */
    public void addTemper(int amount) {
        this.temper = MathHelper.clamp(this.temper + amount, 0, this.config.maxTemper);
    }

    /** True for a moment after throwing a rider off (synced, for a rear-up animation). */
    public boolean isBucking(E entity) {
        return entity.getDataTracker().get(this.config.key);
    }

    /** Seconds ridden so far while untamed, over all tries (saved as TamingTime). */
    public float getRiddenSeconds() {
        return this.ridingTicks / 20.0F;
    }

    private static @Nullable PlayerEntity untamedRider(TameableEntity entity) {
        for (Entity passenger : entity.getPassengerList()) {
            if (passenger instanceof PlayerEntity player) return player;
        }
        return null;
    }
    //endregion

    //region HOOKS
    @Override
    public void validate(E entity) {
        MountTrait<?> mount = CreatureHost.traitOf(entity, MountTrait.class);
        if (mount == null) {
            throw new IllegalStateException(entity.getClass().getSimpleName()
                    + ": BuckingTrait needs a MountTrait (taming by riding needs riding)");
        }
        if (mount.needsSaddleToMount()) {
            throw new IllegalStateException(entity.getClass().getSimpleName() + ": BuckingTrait needs "
                    + "MountTrait.rideWithoutSaddle(true): it can't be saddled until tamed, so nobody could get on");
        }
    }

    // Untamed: nobody steers and no saddle
    @Override
    public boolean allowsRiderControl(E entity, PlayerEntity rider) {
        return entity.isTamed();
    }

    @Override
    public boolean allowsSaddling(E entity) {
        return entity.isTamed();
    }

    @Override
    public void tick(E entity) {
        if (entity.getEntityWorld().isClient()) return;
        if (this.buckingTicks > 0 && --this.buckingTicks == 0) {
            entity.getDataTracker().set(this.config.key, false);
        }
        if (entity.isTamed()) return;

        PlayerEntity rider = untamedRider(entity);
        if (rider == null) return;
        this.ridingTicks++;
        if (this.config.showProgress && this.ridingTicks % PROGRESS_EVERY == 0) {
            rider.sendMessage(this.progressText(), true);
        }
        boolean afterRiding = this.config.taming.kind == Taming.Kind.AFTER_RIDING;
        if (afterRiding && this.ridingTicks >= this.config.taming.amount * 20) {
            this.tame(entity, rider); // exactly on time, not at the next roll
            return;
        }
        if (entity.getRandom().nextInt(this.config.rollEvery) != 0) return;

        if (afterRiding) {
            if (entity.getRandom().nextFloat() < this.ridingBuckChance()) {
                this.buck(entity, rider);
            }
        } else if (this.rollTamed(entity)) {
            this.tame(entity, rider);
        } else {
            this.buck(entity, rider);
        }
    }

    // afterRiding: chance that a roll throws the rider off. Steep curve: ridingBuckChance at temper 0, 0 at the max
    private float ridingBuckChance() {
        float progress = (float) this.temper / this.config.maxTemper;
        return this.config.ridingBuckChance * (1.0F - progress * progress);
    }

    private boolean rollTamed(E entity) {
        float progress = (float) this.temper / this.config.maxTemper;
        return switch (this.config.taming.kind) {
            case CHANCE -> entity.getRandom().nextInt(this.config.maxTemper) < this.temper;
            case STEEP -> entity.getRandom().nextFloat() < progress * progress;
            case AFTER_BUCKS -> this.bucks + 1 >= this.config.taming.amount;
            case AFTER_RIDING -> false; // decided by time in tick(), not by rolls
        };
    }

    // showProgress readout: total ridden time, bucks, temper and what the next roll needs
    private Text progressText() {
        float progress = (float) this.temper / this.config.maxTemper;
        String next = switch (this.config.taming.kind) {
            case CHANCE -> String.format("%.0f%% per roll", progress * 100.0F);
            case STEEP -> String.format("%.0f%% per roll", progress * progress * 100.0F);
            case AFTER_BUCKS -> "tames on try " + this.config.taming.amount;
            case AFTER_RIDING -> String.format("tames at %d s · %.0f%% buck per roll",
                    this.config.taming.amount, this.ridingBuckChance() * 100.0F);
        };
        return Text.literal(String.format("Taming: %.1f s · %d bucks · temper %d/%d · %s",
                this.getRiddenSeconds(), this.bucks, this.temper, this.config.maxTemper, next));
    }

    private void tame(E entity, PlayerEntity rider) {
        if (this.config.showProgress) {
            rider.sendMessage(Text.literal(String.format("Tamed after %.1f s ridden, %d bucks, temper %d/%d",
                    this.getRiddenSeconds(), this.bucks, this.temper, this.config.maxTemper)).formatted(Formatting.GREEN), false);
        }
        entity.setTamedBy(rider); // owner, tamed, advancement
        entity.getNavigation().stop();
        entity.setTarget(null);
        entity.getEntityWorld().sendEntityStatus(entity, EntityStatuses.ADD_POSITIVE_PLAYER_REACTION_PARTICLES);
    }

    private void buck(E entity, PlayerEntity rider) {
        this.bucks++;
        this.addTemper(this.config.temperPerBuck);
        if (this.config.showProgress) {
            rider.sendMessage(Text.literal("Thrown off! ").formatted(Formatting.RED).append(this.progressText()), true);
        }
        entity.removeAllPassengers();
        if (this.config.buckSound != null) {
            entity.playSound(this.config.buckSound, 1.0F, 1.0F);
        }
        entity.getEntityWorld().sendEntityStatus(entity, EntityStatuses.ADD_NEGATIVE_PLAYER_REACTION_PARTICLES);
        this.buckingTicks = BUCKING_TICKS;
        entity.getDataTracker().set(this.config.key, true);
        if (this.config.angryAfterBuck && !rider.isCreative()) {
            entity.setAttacker(rider);
        }
    }

    // Favourite food: temper + heal while untamed, heal only once tamed
    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        Food food = null;
        for (Food candidate : this.config.foods) {
            if (stack.isOf(candidate.item().asItem())) {
                food = candidate;
                break;
            }
        }
        if (food == null || entity.isBaby()) return Optional.empty();

        boolean hurt = entity.getHealth() < entity.getMaxHealth();
        boolean tamed = entity.isTamed();
        boolean client = entity.getEntityWorld().isClient();
        // Temper isn't synced: the client accepts while untamed and lets the server decide
        boolean wantsTemper = !tamed && food.temper() > 0 && (client || this.temper < this.config.maxTemper);
        if (!hurt && !wantsTemper) return Optional.empty();

        if (!client) {
            if (hurt && food.heal() > 0) entity.heal(food.heal());
            if (!tamed) this.addTemper(food.temper());
            stack.decrementUnlessCreative(1, player);
            if (this.config.eatSound != null) entity.playSound(this.config.eatSound, 1.0F, 1.0F);
            entity.emitGameEvent(GameEvent.EAT, player);
        }
        return Optional.of(ActionResult.SUCCESS);
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putInt(TEMPER_KEY, this.temper);
        view.putInt(TIME_KEY, this.ridingTicks);
        view.putInt(BUCKS_KEY, this.bucks);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.temper = MathHelper.clamp(view.getInt(TEMPER_KEY, 0), 0, this.config.maxTemper);
        this.ridingTicks = Math.max(0, view.getInt(TIME_KEY, 0));
        this.bucks = Math.max(0, view.getInt(BUCKS_KEY, 0));
    }
    //endregion
}
