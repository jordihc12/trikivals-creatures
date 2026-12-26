package com.jordi.trikivalscreatures.entity.core;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.IntelligenceManager;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocation;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.Identifier;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Immutable description of a creature: everything that is the same for every entity of the type.
 * Built once (usually as a static field of the entity class) with {@link #builder} and turned
 * into an EntityType by {@link CreatureRegistry#register}.
 */
public final class CreatureDefinition<E extends MobEntity> {

    /**
     * Natural spawning rules: where in a block a creature can appear, its default group size, and the biomes and
     * weight used by vanilla biome spawning. The TrikiVals Region Spawning mod, when installed, removes the biome
     * spawns and places the creature by region instead (it keeps the block rules and the default group size).
     */
    public record SpawnRules<E extends MobEntity>(SpawnLocation location, Heightmap.Type heightmap,
                                                  SpawnRestriction.SpawnPredicate<E> predicate,
                                                  int weight, int minGroup, int maxGroup,
                                                  List<RegistryKey<Biome>> biomes) {}

    private record TrackedDefault<T>(TrackedData<T> key, T value) {
        void addTo(DataTracker.Builder builder) {
            builder.add(this.key, this.value);
        }
    }

    private final Identifier id;
    private final EntityType.EntityFactory<E> factory;
    private final SpawnGroup spawnGroup;
    private final float width;
    private final float height;
    private final Consumer<EntityType.Builder<E>> typeConfig;
    private final @Nullable Supplier<DefaultAttributeContainer.Builder> attributes;
    private final @Nullable BiFunction<MobEntity, World, EntityNavigation> navigation;
    private final List<TraitSpec<E>> traitSpecs;
    private final List<Behaviour<E>> behaviours;
    private final List<TrackedDefault<?>> trackedDefaults;
    private final @Nullable SoundSet<E> sounds;
    private final @Nullable SpawnRules<E> spawnRules;

    private CreatureDefinition(Builder<E> b) {
        this.id = b.id;
        this.factory = b.factory;
        this.spawnGroup = b.spawnGroup;
        this.width = b.width;
        this.height = b.height;
        this.typeConfig = b.typeConfig;
        this.attributes = b.attributes;
        this.navigation = b.navigation;
        this.traitSpecs = List.copyOf(b.traitSpecs);
        this.behaviours = List.copyOf(b.behaviours);
        this.trackedDefaults = List.copyOf(b.trackedDefaults);
        this.sounds = b.sounds;
        this.spawnRules = b.spawnRules;
    }

    /**
     * @param path    entity id inside the mod namespace, e.g. "dracopez"
     * @param factory usually the entity constructor, e.g. {@code DracoPezEntity::new}
     */
    public static <E extends MobEntity> Builder<E> builder(String path, EntityType.EntityFactory<E> factory, SpawnGroup spawnGroup) {
        return new Builder<>(Identifier.of(TrikiValsCreatures.MOD_ID, path), factory, spawnGroup);
    }

    //region GETTERS
    public Identifier id() { return this.id; }
    public EntityType.EntityFactory<E> factory() { return this.factory; }
    public SpawnGroup spawnGroup() { return this.spawnGroup; }
    public float width() { return this.width; }
    public float height() { return this.height; }
    public Consumer<EntityType.Builder<E>> typeConfig() { return this.typeConfig; }
    public @Nullable Supplier<DefaultAttributeContainer.Builder> attributes() { return this.attributes; }
    public List<TraitSpec<E>> traitSpecs() { return this.traitSpecs; }
    public @Nullable SoundSet<E> sounds() { return this.sounds; }
    public @Nullable SpawnRules<E> spawnRules() { return this.spawnRules; }
    //endregion

    //region USED BY THE BASE CLASSES
    public void initDataTracker(DataTracker.Builder builder) {
        for (TrackedDefault<?> tracked : this.trackedDefaults) {
            tracked.addTo(builder);
        }
        for (TraitSpec<E> spec : this.traitSpecs) {
            spec.initDataTracker(builder);
        }
    }

    public @Nullable EntityNavigation createNavigation(MobEntity entity, World world) {
        return this.navigation == null ? null : this.navigation.apply(entity, world);
    }

    /** Adds the AI goals, then lets every trait check the creature is set up correctly. */
    @SuppressWarnings("unchecked")
    public void applyBehaviours(MobEntity entity) {
        IntelligenceManager.setup((E) entity, this.behaviours);
        if (entity instanceof CreatureHost host) {
            host.traits().validate();
        }
    }
    //endregion

    public static final class Builder<E extends MobEntity> {
        private final Identifier id;
        private final EntityType.EntityFactory<E> factory;
        private final SpawnGroup spawnGroup;
        private float width = 0.6f;
        private float height = 0.6f;
        private Consumer<EntityType.Builder<E>> typeConfig = b -> {};
        private @Nullable Supplier<DefaultAttributeContainer.Builder> attributes;
        private @Nullable BiFunction<MobEntity, World, EntityNavigation> navigation;
        private final List<TraitSpec<E>> traitSpecs = new ArrayList<>();
        private final List<Behaviour<E>> behaviours = new ArrayList<>();
        private final List<TrackedDefault<?>> trackedDefaults = new ArrayList<>();
        private @Nullable SoundSet<E> sounds;
        private @Nullable SpawnRules<E> spawnRules;

        private Builder(Identifier id, EntityType.EntityFactory<E> factory, SpawnGroup spawnGroup) {
            this.id = id;
            this.factory = factory;
            this.spawnGroup = spawnGroup;
        }

        /** Hitbox at scale 1. */
        public Builder<E> dimensions(float width, float height) {
            this.width = width;
            this.height = height;
            return this;
        }

        /** Extra EntityType settings (passenger attachments, tracking range, ...). */
        public Builder<E> configureType(Consumer<EntityType.Builder<E>> config) {
            this.typeConfig = config;
            return this;
        }

        /** Default attributes, e.g. {@code () -> AnimalEntity.createMobAttributes().add(...)}. */
        public Builder<E> attributes(Supplier<DefaultAttributeContainer.Builder> attributes) {
            this.attributes = attributes;
            return this;
        }

        /** e.g. {@code SwimNavigation::new} or {@code AmphibiousSwimNavigation::new}. Default: vanilla. */
        public Builder<E> navigation(BiFunction<MobEntity, World, EntityNavigation> navigation) {
            this.navigation = navigation;
            return this;
        }

        /** A synced value that no trait owns (e.g. an "attacking" flag read by the animations). */
        public <T> Builder<E> tracked(TrackedData<T> key, T defaultValue) {
            this.trackedDefaults.add(new TrackedDefault<>(key, defaultValue));
            return this;
        }

        /** Adds a piece. Traits run in the order they are added (matters for right-click). */
        public Builder<E> trait(TraitSpec<E> spec) {
            this.traitSpecs.add(spec);
            return this;
        }

        /**
         * Adds several pieces at once, in the given order (same as calling {@link #trait} for each).
         * Can be called more than once: later calls add after the earlier ones.
         */
        @SafeVarargs
        public final Builder<E> traits(TraitSpec<E>... specs) {
            return this.traits(Arrays.asList(specs));
        }

        /**
         * Same as above with a ready-made list, e.g. {@code .traits(loadTraits())} with a {@code loadTraits()}
         * method in the creature class. That method runs while {@code DEFINITION} is built, so it can only use
         * static fields declared <b>above</b> {@code DEFINITION} (the synced-data keys are).
         */
        public Builder<E> traits(List<TraitSpec<E>> specs) {
            this.traitSpecs.addAll(specs);
            return this;
        }

        /** Adds AI goals. Each behaviour gets the next priority, in the order they are added. */
        public Builder<E> behaviour(Behaviour<E> behaviour) {
            this.behaviours.add(behaviour);
            return this;
        }

        /**
         * Adds several behaviours at once, highest priority first (same as calling {@link #behaviour} for each).
         * Can be called more than once: later calls get lower priorities.
         */
        @SafeVarargs
        public final Builder<E> behaviours(Behaviour<E>... behaviours) {
            return this.behaviours(Arrays.asList(behaviours));
        }

        /** Same as above with a ready-made list, e.g. {@code .behaviours(loadBehaviours())} (same rule as traits). */
        public Builder<E> behaviours(List<Behaviour<E>> behaviours) {
            this.behaviours.addAll(behaviours);
            return this;
        }

        public Builder<E> sounds(SoundSet<E> sounds) {
            this.sounds = sounds;
            return this;
        }

        /**
         * Lets the creature spawn naturally (with the definition's spawn group) in the given biomes.
         * {@code location} (on ground / in water) and {@code canSpawn} (blocks, light, water depth) are the
         * block-level rules; they and the group size still apply when region spawning replaces the biomes.
         */
        @SafeVarargs
        public final Builder<E> spawnRules(SpawnLocation location, SpawnRestriction.SpawnPredicate<E> canSpawn,
                                           int weight, int minGroup, int maxGroup, RegistryKey<Biome>... biomes) {
            if (minGroup < 1 || maxGroup < minGroup) {
                throw new IllegalArgumentException(this.id + ": bad default group size " + minGroup + "-" + maxGroup);
            }
            this.spawnRules = new SpawnRules<>(location, Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, canSpawn,
                    weight, minGroup, maxGroup, List.of(biomes));
            return this;
        }

        public CreatureDefinition<E> build() {
            return new CreatureDefinition<>(this);
        }
    }
}
