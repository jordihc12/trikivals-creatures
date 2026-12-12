package com.jordi.trikivalscreatures.entity.core.trait.variants;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import com.jordi.trikivalscreatures.world.region.RegionSpawns;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.DefaultAttributeRegistry;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.Util;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.biome.Biome;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Each entity is one variant of an enum: picked when it spawns (on a natural spawn from the variants listed in its
 * region spawn entry, otherwise by biome), inherited from a parent
 * when born (with an optional rare mutation), synced to the client and saved.
 * The attribute multipliers of the variant's {@link VariantData} are applied automatically, as a saved
 * attribute modifier that always matches the current variant (also for {@code /summon ... {Variant:N}}
 * and old saves); use {@code onAssigned} for anything else that depends on the variant.
 */
public final class VariantTrait<E extends MobEntity, V extends Enum<V> & CreatureVariant> implements CreatureTrait<E> {
    private final E entity;
    private final Config<E, V> config;

    private VariantTrait(E entity, Config<E, V> config) {
        this.entity = entity;
        this.config = config;
    }

    /**
     * @param key      synced key declared by the entity class (INTEGER)
     * @param variants the enum's lookup helper, e.g. {@code MyVariant.VARIANTS}
     */
    public static <E extends MobEntity, V extends Enum<V> & CreatureVariant> Config<E, V> builder(
            TrackedData<Integer> key, Variants<V> variants) {
        return new Config<>(key, variants);
    }

    public static final class Config<E extends MobEntity, V extends Enum<V> & CreatureVariant> {
        private final TrackedData<Integer> key;
        private final Variants<V> variants;
        private String nbtKey = "Variant";
        private BiConsumer<E, V> onAssigned = (entity, variant) -> {};
        private @Nullable V mutation;
        private int mutationOneIn = 0;

        private Config(TrackedData<Integer> key, Variants<V> variants) {
            this.key = key;
            this.variants = variants;
        }

        public Config<E, V> nbtKey(String nbtKey) { this.nbtKey = nbtKey; return this; }

        /** Called when a variant is given to a new entity (spawn or birth), after its attributes are applied. */
        public Config<E, V> onAssigned(BiConsumer<E, V> onAssigned) { this.onAssigned = onAssigned; return this; }

        /** Babies have a 1-in-{@code oneIn} chance of being born as {@code variant} (e.g. albino 1/200). */
        public Config<E, V> mutation(V variant, int oneIn) {
            this.mutation = variant;
            this.mutationOneIn = oneIn;
            return this;
        }

        public TraitSpec<E> spec() {
            return new Spec<>(this);
        }
    }

    /** The spec of a VariantTrait; also tells which variant names a creature has (checked by region spawn files). */
    public static final class Spec<E extends MobEntity, V extends Enum<V> & CreatureVariant> implements TraitSpec<E> {
        private final Config<E, V> config;

        private Spec(Config<E, V> config) {
            this.config = config;
        }

        @Override
        public CreatureTrait<E> create(E entity) {
            return new VariantTrait<>(entity, this.config);
        }

        @Override
        public void initDataTracker(DataTracker.Builder builder) {
            builder.add(this.config.key, 0);
        }

        /** Lowercase names of all the variants (as written in region spawn files). */
        public List<String> variantNames() {
            List<String> names = new ArrayList<>();
            for (V variant : this.config.variants.values()) {
                names.add(variant.asString());
            }
            return names;
        }
    }

    /** Variant names of a creature, or null if its definition has no VariantTrait. */
    public static @Nullable List<String> variantNamesOf(CreatureDefinition<?> definition) {
        for (TraitSpec<?> spec : definition.traitSpecs()) {
            if (spec instanceof Spec<?, ?> variantSpec) {
                return variantSpec.variantNames();
            }
        }
        return null;
    }

    //region VARIANT
    public V getVariant() {
        return this.config.variants.byId(this.entity.getDataTracker().get(this.config.key) & 255);
    }

    /** Only changes the synced variant (no onAssigned callback). */
    public void setVariant(V variant) {
        this.entity.getDataTracker().set(this.config.key, variant.getId() & 255);
    }

    /** Gives a new entity this variant: applies its attribute multipliers (full health) and runs onAssigned. */
    public void assign(V variant) {
        this.setVariant(variant);
        this.applyAttributes(variant, true);
        this.config.onAssigned.accept(this.entity, variant);
    }

    private static final Identifier MODIFIER_ID = Identifier.of(TrikiValsCreatures.MOD_ID, "variant");

    /**
     * Makes the variant's multipliers apply: one modifier per attribute, replaced on every call, so it
     * always matches the variant. Base values go back to the type's defaults (older versions multiplied
     * the base value itself). {@code fillHealth}: a new creature starts at full health; otherwise a
     * creature that was at full health stays full when its max health goes up.
     */
    @SuppressWarnings("unchecked")
    private void applyAttributes(V variant, boolean fillHealth) {
        Set<RegistryEntry<EntityAttribute>> touched = new HashSet<>();
        for (V v : this.config.variants.values()) {
            touched.addAll(v.data().attributeMultipliers().keySet());
        }
        if (touched.isEmpty()) {
            return;
        }

        float maxHealthBefore = this.entity.getMaxHealth();
        boolean wasFull = this.entity.getHealth() >= maxHealthBefore;
        DefaultAttributeContainer defaults =
                DefaultAttributeRegistry.get((EntityType<? extends LivingEntity>) this.entity.getType());
        for (RegistryEntry<EntityAttribute> attribute : touched) {
            EntityAttributeInstance instance = this.entity.getAttributeInstance(attribute);
            if (instance == null) continue;
            instance.removeModifier(MODIFIER_ID);
            if (defaults != null && defaults.has(attribute)) {
                instance.setBaseValue(defaults.getBaseValue(attribute));
            }
            Double multiplier = variant.data().attributeMultipliers().get(attribute);
            if (multiplier != null && multiplier != 1.0) {
                instance.overwritePersistentModifier(new EntityAttributeModifier(MODIFIER_ID, multiplier - 1.0,
                        EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
        }

        if (touched.contains(EntityAttributes.MAX_HEALTH) && (fillHealth || wasFull)) {
            this.entity.setHealth(this.entity.getMaxHealth());
        } else if (this.entity.getHealth() > this.entity.getMaxHealth()) {
            this.entity.setHealth(this.entity.getMaxHealth());
        }
    }

    /** Like assign, but with the chance of the rare mutation (for babies). */
    public void assignWithMutation(V variant) {
        V mutation = this.config.mutation;
        if (mutation != null && this.config.mutationOneIn > 0
                && this.entity.getRandom().nextInt(this.config.mutationOneIn) == 0) {
            variant = mutation;
        }
        this.assign(variant);
    }

    private V pickForBiome(ServerWorldAccess world) {
        RegistryKey<Biome> biome = world.getBiome(this.entity.getBlockPos()).getKey().orElse(null);
        if (biome == null) {
            TrikiValsCreatures.LogStringWarning(this.entity, "No biome detected. Spawning random variant");
            return this.config.variants.random(this.entity.getRandom());
        }

        List<V> possible = new ArrayList<>();
        for (V variant : this.config.variants.values()) {
            if (variant.data().canSpawnIn(biome)) {
                possible.add(variant);
            }
        }
        return possible.isEmpty()
                ? this.config.variants.random(this.entity.getRandom())
                : Util.getRandom(possible, this.entity.getRandom());
    }

    /**
     * Natural spawn: the variants listed in the region spawn entry that counts for this chunk (equal chance each).
     * Null when the entry lists none (or it isn't a natural spawn): then the biome rule is used.
     */
    private @Nullable V pickForRegion(ServerWorldAccess world, SpawnReason reason) {
        if (reason != SpawnReason.NATURAL && reason != SpawnReason.CHUNK_GENERATION) {
            return null;
        }
        RegionSpawns.Resolved resolved = RegionSpawns.resolve(this.entity.getType(), world, this.entity.getBlockPos());
        if (resolved == null || resolved.variants().isEmpty()) {
            return null;
        }
        List<V> possible = new ArrayList<>();
        for (String name : resolved.variants()) {
            V variant = this.config.variants.byName(name);
            if (variant != null) possible.add(variant);
        }
        return possible.isEmpty() ? null : Util.getRandom(possible, this.entity.getRandom());
    }
    //endregion

    //region HOOKS
    @Override
    public void onInitialize(E entity, ServerWorldAccess world, SpawnReason reason) {
        V fromRegion = this.pickForRegion(world, reason);
        this.assign(fromRegion != null ? fromRegion : this.pickForBiome(world));
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putInt(this.config.nbtKey, entity.getDataTracker().get(this.config.key));
    }

    @Override
    public void read(E entity, ReadView view) {
        entity.getDataTracker().set(this.config.key, view.getInt(this.config.nbtKey, 0));
        this.applyAttributes(this.getVariant(), false);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void onChildCreated(E parent, @Nullable E mate, E child) {
        VariantTrait<E, V> childTrait = CreatureHost.traitOf(child, VariantTrait.class);
        if (childTrait == null) return;

        V variant = this.getVariant();
        VariantTrait<E, V> mateTrait = CreatureHost.traitOf(mate, VariantTrait.class);
        if (mateTrait != null && parent.getRandom().nextBoolean()) {
            variant = mateTrait.getVariant();
        }
        childTrait.assignWithMutation(variant);
    }
    //endregion
}
