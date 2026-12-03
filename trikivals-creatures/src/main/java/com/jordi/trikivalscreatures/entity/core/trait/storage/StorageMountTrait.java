package com.jordi.trikivalscreatures.entity.core.trait.storage;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.items.StorageUpgradeItem;
import net.minecraft.entity.Entity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.event.GameEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Storage on a mount, like a chested donkey, but in <b>pages</b>. For the normal bases ({@code ModAnimalCreature},
 * {@code ModTameableCreature}).
 * <ul>
 *     <li><b>Attach</b>: right click with an accepted storage item ({@code storageItems(...)}, e.g. chest, barrel;
 *     adults only). Any storage item gives <b>1 page</b> of {@code rowsPerPage} x 9 slots.</li>
 *     <li><b>Upgrade</b>: right click with a {@link StorageUpgradeItem} adds its pages. Refused (never partly
 *     applied, item kept) if it would go over {@code maxPages}; a message above the hotbar says why.</li>
 *     <li><b>Open</b>: inventory key (E) while riding it, or sneak + right click from the ground. Anyone can open
 *     it, also while someone else rides it. ◀ ▶ buttons change page.</li>
 *     <li><b>Remove</b>: sneak + left click. Only when every page is empty: the storage item and every upgrade drop,
 *     no damage. With items inside: no damage, nothing removed, a message. Without storage it's a normal hit.</li>
 *     <li><b>Death</b>: the storage item, the upgrades and every item drop.</li>
 * </ul>
 * Add it <b>before</b> the MountTrait, so right clicks with storage items / upgrades aren't taken as getting on.
 * The synced key (ITEM_STACK, the attached storage item, empty = none) is declared by the entity class: renderers
 * can use {@link #getStorageItem} to draw it.
 * Saved in {@code MountStorage}: the storage item, the upgrades and the items.
 */
public final class StorageMountTrait<E extends MobEntity> implements CreatureTrait<E> {
    private static final String SAVE_KEY = "MountStorage";

    private final Config config;
    private ItemStack storageItem = ItemStack.EMPTY;           // server copy (the synced key mirrors it)
    private final List<ItemStack> upgrades = new ArrayList<>();
    private SimpleInventory storage = new SimpleInventory(0);

    private StorageMountTrait(Config config) {
        this.config = config;
    }

    //region BUILDER
    /** @param key synced key declared by the entity class (ITEM_STACK, {@code TrackedDataHandlerRegistry.ITEM_STACK}) */
    public static <E extends MobEntity> Builder<E> builder(TrackedData<ItemStack> key) {
        return new Builder<>(key);
    }

    private record Config(TrackedData<ItemStack> key, int rowsPerPage, List<Item> storageItems, int maxPages) {
        int slotsPerPage() {
            return this.rowsPerPage * 9;
        }
    }

    public static final class Builder<E extends MobEntity> {
        private final TrackedData<ItemStack> key;
        private int rowsPerPage = 3;
        private final List<ItemConvertible> storageItems = new ArrayList<>();
        private int maxPages = 1;

        private Builder(TrackedData<ItemStack> key) {
            this.key = key;
        }

        /** Rows of 9 slots per page, 1 to 6 (3 = a chest, 27 slots). Default 3. */
        public Builder<E> rowsPerPage(int rows) {
            this.rowsPerPage = MathHelper.clamp(rows, 1, MountStorageScreenHandler.MAX_ROWS);
            return this;
        }

        /** Items that can be attached as storage (each gives 1 page), e.g. {@code Items.CHEST, Items.BARREL}. */
        public Builder<E> storageItems(ItemConvertible... items) {
            this.storageItems.addAll(List.of(items));
            return this;
        }

        /** Page limit, the base page included (upgrades can't go over it). Default 1 (no upgrades). */
        public Builder<E> maxPages(int pages) {
            this.maxPages = Math.max(1, pages);
            return this;
        }

        public TraitSpec<E> spec() {
            if (this.storageItems.isEmpty()) {
                throw new IllegalStateException("StorageMountTrait: add at least one storage item (storageItems(...))");
            }
            List<Item> items = this.storageItems.stream().map(ItemConvertible::asItem).toList();
            Config config = new Config(this.key, this.rowsPerPage, items, this.maxPages);
            return new TraitSpec<>() {
                @Override
                public CreatureTrait<E> create(E entity) {
                    return new StorageMountTrait<>(config);
                }

                @Override
                public void initDataTracker(DataTracker.Builder builder) {
                    builder.add(config.key, ItemStack.EMPTY);
                }
            };
        }
    }
    //endregion

    //region STATE
    /** The attached storage item (synced, both sides), empty if none. */
    public ItemStack getStorageItem(E entity) {
        return entity.getDataTracker().get(this.config.key);
    }

    /** True if storage is attached (both sides). */
    public boolean isAttached(MobEntity entity) {
        return !entity.getDataTracker().get(this.config.key).isEmpty();
    }

    /** Pages available now: 1 + the upgrades' pages, 0 without storage (server). */
    public int getPages() {
        if (this.storageItem.isEmpty()) return 0;
        int pages = 1;
        for (ItemStack upgrade : this.upgrades) {
            pages += pagesOf(upgrade);
        }
        return pages;
    }

    public int getMaxPages() {
        return this.config.maxPages;
    }

    /** The storage itself (server): pages x rows x 9 slots, page after page. */
    public SimpleInventory storage() {
        return this.storage;
    }

    private static int pagesOf(ItemStack upgrade) {
        return upgrade.getItem() instanceof StorageUpgradeItem item ? item.pages() * upgrade.getCount() : 0;
    }

    private boolean isStorageItem(ItemStack stack) {
        for (Item item : this.config.storageItems) {
            if (stack.isOf(item)) return true;
        }
        return false;
    }

    // Grows (or creates) the storage to the current page count, keeping every item in place
    private void resizeStorage() {
        int size = this.getPages() * this.config.slotsPerPage();
        if (size == this.storage.size()) return;
        SimpleInventory resized = new SimpleInventory(size);
        for (int i = 0; i < Math.min(size, this.storage.size()); i++) {
            resized.setStack(i, this.storage.getStack(i));
        }
        this.storage = resized;
    }

    private void sync(E entity) {
        entity.getDataTracker().set(this.config.key, this.storageItem.copy());
    }

    private static void message(PlayerEntity player, String key, Object... args) {
        player.sendMessage(Text.translatable("message.trikivals-creatures.storage." + key, args), true);
    }
    //endregion

    //region HOOKS
    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        boolean client = entity.getEntityWorld().isClient();
        boolean attached = this.isAttached(entity);

        // Sneak + right click: open (anyone, also while someone rides it)
        if (player.shouldCancelInteraction()) {
            if (!attached) return Optional.empty();
            if (!client) this.open(entity, player);
            return Optional.of(ActionResult.SUCCESS);
        }

        ItemStack stack = player.getStackInHand(hand);

        // Storage item: attach
        if (this.isStorageItem(stack) && !attached && !entity.isBaby() && entity.isAlive()) {
            if (!client) {
                this.storageItem = stack.copyWithCount(1);
                stack.decrementUnlessCreative(1, player);
                this.upgrades.clear();
                this.storage = new SimpleInventory(0);
                this.resizeStorage();
                this.sync(entity);
                entity.playSound(SoundEvents.ENTITY_DONKEY_CHEST, 1.0F, 1.0F);
                entity.emitGameEvent(GameEvent.EQUIP, player);
            }
            return Optional.of(ActionResult.SUCCESS);
        }

        // Upgrade: add its pages if they fit
        if (stack.getItem() instanceof StorageUpgradeItem upgrade) {
            if (client) return Optional.of(ActionResult.SUCCESS);
            if (!attached) {
                message(player, "needs_storage");
            } else if (this.getPages() + upgrade.pages() > this.config.maxPages) {
                message(player, "upgrade_too_big", this.getPages(), this.config.maxPages);
            } else {
                this.upgrades.add(stack.copyWithCount(1));
                stack.decrementUnlessCreative(1, player);
                this.resizeStorage();
                entity.playSound(SoundEvents.ENTITY_DONKEY_CHEST, 1.0F, 1.2F);
                message(player, "upgraded", this.getPages(), this.config.maxPages);
            }
            return Optional.of(ActionResult.SUCCESS);
        }
        return Optional.empty();
    }

    private void open(E entity, PlayerEntity player) {
        int rows = this.config.rowsPerPage;
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, playerInventory, opener) -> MountStorageScreenHandler.forServer(rows, syncId, playerInventory, this, entity),
                entity.getDisplayName()));
    }

    // Inventory key (E) while riding
    @Override
    public boolean hasRidingInventory(E entity) {
        return this.isAttached(entity);
    }

    @Override
    public boolean openRidingInventory(E entity, PlayerEntity player) {
        if (!this.isAttached(entity)) return false;
        this.open(entity, player);
        return true;
    }

    // Sneak + left click: remove the storage (only when empty) instead of hitting
    @Override
    public boolean handleAttack(E entity, Entity attacker) {
        if (!(attacker instanceof PlayerEntity player) || !player.isSneaking() || !this.isAttached(entity)) {
            return false;
        }
        if (entity.getEntityWorld() instanceof ServerWorld world) {
            if (!this.storage.isEmpty()) {
                message(player, "not_empty");
            } else {
                this.dropStorage(entity, world, false);
                entity.playSound(SoundEvents.ENTITY_ITEM_FRAME_REMOVE_ITEM, 1.0F, 1.0F);
                entity.emitGameEvent(GameEvent.UNEQUIP, player);
            }
        }
        return true; // never a hit
    }

    @Override
    public void dropInventory(E entity, ServerWorld world) {
        this.dropStorage(entity, world, true);
    }

    private void dropStorage(E entity, ServerWorld world, boolean withItems) {
        if (this.storageItem.isEmpty()) return;
        if (withItems) {
            for (int i = 0; i < this.storage.size(); i++) {
                ItemStack stack = this.storage.removeStack(i);
                if (!stack.isEmpty()) entity.dropStack(world, stack);
            }
        }
        entity.dropStack(world, this.storageItem);
        for (ItemStack upgrade : this.upgrades) {
            entity.dropStack(world, upgrade);
        }
        this.storageItem = ItemStack.EMPTY;
        this.upgrades.clear();
        this.storage = new SimpleInventory(0);
        this.sync(entity);
    }

    @Override
    public void write(E entity, WriteView view) {
        if (this.storageItem.isEmpty()) return;
        WriteView data = view.get(SAVE_KEY);
        data.put("StorageItem", ItemStack.CODEC, this.storageItem);
        data.put("Upgrades", ItemStack.CODEC.listOf(), List.copyOf(this.upgrades));
        DefaultedList<ItemStack> items = DefaultedList.ofSize(this.storage.size(), ItemStack.EMPTY);
        for (int i = 0; i < items.size(); i++) items.set(i, this.storage.getStack(i));
        Inventories.writeData(data, items);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.storageItem = ItemStack.EMPTY;
        this.upgrades.clear();
        this.storage = new SimpleInventory(0);
        view.getOptionalReadView(SAVE_KEY).ifPresent(data -> {
            this.storageItem = data.read("StorageItem", ItemStack.CODEC).orElse(ItemStack.EMPTY);
            data.read("Upgrades", ItemStack.CODEC.listOf()).ifPresent(this.upgrades::addAll);
            this.resizeStorage();
            DefaultedList<ItemStack> items = DefaultedList.ofSize(this.storage.size(), ItemStack.EMPTY);
            Inventories.readData(data, items);
            for (int i = 0; i < items.size(); i++) this.storage.setStack(i, items.get(i));
        });
        this.sync(entity);
    }
    //endregion
}
