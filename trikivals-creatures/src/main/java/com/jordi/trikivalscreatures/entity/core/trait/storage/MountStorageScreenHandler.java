package com.jordi.trikivalscreatures.entity.core.trait.storage;

import com.jordi.trikivalscreatures.screen.ModScreenHandlers;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ArrayPropertyDelegate;
import net.minecraft.screen.PropertyDelegate;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import org.jetbrains.annotations.Nullable;

/**
 * Paged mount storage (StorageMountTrait): one page of slots + the player's inventory, like a chest.
 * <p>
 * Server: the slots show a {@link PageView} of the creature's storage; the page changes with the ◀ ▶ buttons
 * ({@link #onButtonClick}), and vanilla sends the changed slots to the client. The page number and page count reach
 * the client through two synced properties. Client: a plain inventory filled by those slot updates.
 */
public class MountStorageScreenHandler extends ScreenHandler {
    public static final int MAX_ROWS = 6;
    public static final int BUTTON_PREVIOUS = 0;
    public static final int BUTTON_NEXT = 1;

    private final int rows;
    private final Inventory page;
    private final PropertyDelegate properties;  // 0 = current page, 1 = page count
    private final @Nullable StorageMountTrait<?> trait;
    private final @Nullable MobEntity entity;

    private MountStorageScreenHandler(int rows, int syncId, PlayerInventory playerInventory, Inventory page,
                                      PropertyDelegate properties, @Nullable StorageMountTrait<?> trait,
                                      @Nullable MobEntity entity) {
        super(ModScreenHandlers.mountStorage(rows), syncId);
        checkSize(page, rows * 9);
        this.rows = rows;
        this.page = page;
        this.properties = properties;
        this.trait = trait;
        this.entity = entity;
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < 9; column++) {
                this.addSlot(new Slot(page, column + row * 9, 8 + column * 18, 18 + row * 18));
            }
        }
        this.addPlayerSlots(playerInventory, 8, 18 + rows * 18 + 13);
        this.addProperties(properties);
    }

    /** Client side (built by the screen type). */
    public static MountStorageScreenHandler forClient(int rows, int syncId, PlayerInventory playerInventory) {
        return new MountStorageScreenHandler(rows, syncId, playerInventory, new SimpleInventory(rows * 9),
                new ArrayPropertyDelegate(2), null, null);
    }

    /** Server side: shows the creature's storage. */
    public static MountStorageScreenHandler forServer(int rows, int syncId, PlayerInventory playerInventory,
                                                      StorageMountTrait<?> trait, MobEntity entity) {
        PageView view = new PageView(trait, rows * 9);
        PropertyDelegate properties = new PropertyDelegate() {
            @Override
            public int get(int index) {
                return index == 0 ? view.page : trait.getPages();
            }

            @Override
            public void set(int index, int value) {
            }

            @Override
            public int size() {
                return 2;
            }
        };
        return new MountStorageScreenHandler(rows, syncId, playerInventory, view, properties, trait, entity);
    }

    public int getRows() {
        return this.rows;
    }

    /** Current page, from 0. */
    public int getPage() {
        return this.properties.get(0);
    }

    public int getPageCount() {
        return Math.max(1, this.properties.get(1));
    }

    // ◀ ▶ (server; the client sends the click with ClientPlayerInteractionManager.clickButton)
    @Override
    public boolean onButtonClick(PlayerEntity player, int id) {
        if (!(this.page instanceof PageView view) || this.trait == null) return false;
        int pages = this.trait.getPages();
        if (id == BUTTON_PREVIOUS && view.page > 0) {
            view.page--;
        } else if (id == BUTTON_NEXT && view.page < pages - 1) {
            view.page++;
        } else {
            return false;
        }
        this.sendContentUpdates();
        return true;
    }

    // Shift click: storage page <-> player inventory (into the page being shown)
    @Override
    public ItemStack quickMove(PlayerEntity player, int slotIndex) {
        ItemStack moved = ItemStack.EMPTY;
        Slot slot = this.slots.get(slotIndex);
        if (slot.hasStack()) {
            ItemStack stack = slot.getStack();
            moved = stack.copy();
            int storageSlots = this.rows * 9;
            if (slotIndex < storageSlots) {
                if (!this.insertItem(stack, storageSlots, this.slots.size(), true)) return ItemStack.EMPTY;
            } else if (!this.insertItem(stack, 0, storageSlots, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setStack(ItemStack.EMPTY);
            } else {
                slot.markDirty();
            }
        }
        return moved;
    }

    // Closes when the storage is removed, the creature dies or the player walks away
    @Override
    public boolean canUse(PlayerEntity player) {
        if (this.trait == null || this.entity == null) return true; // client: the server decides
        return this.entity.isAlive() && this.trait.isAttached(this.entity) && player.canInteractWithEntity(this.entity, 4.0);
    }

    /** One page of the creature's storage (server). Reads the trait's storage live, so upgrades show at once. */
    static final class PageView implements Inventory {
        private final StorageMountTrait<?> trait;
        private final int size;
        int page;

        PageView(StorageMountTrait<?> trait, int size) {
            this.trait = trait;
            this.size = size;
        }

        private int index(int slot) {
            int index = this.page * this.size + slot;
            return index < this.trait.storage().size() ? index : -1;
        }

        @Override
        public int size() {
            return this.size;
        }

        @Override
        public boolean isEmpty() {
            for (int i = 0; i < this.size; i++) {
                if (!this.getStack(i).isEmpty()) return false;
            }
            return true;
        }

        @Override
        public ItemStack getStack(int slot) {
            int index = this.index(slot);
            return index < 0 ? ItemStack.EMPTY : this.trait.storage().getStack(index);
        }

        @Override
        public ItemStack removeStack(int slot, int amount) {
            int index = this.index(slot);
            return index < 0 ? ItemStack.EMPTY : this.trait.storage().removeStack(index, amount);
        }

        @Override
        public ItemStack removeStack(int slot) {
            int index = this.index(slot);
            return index < 0 ? ItemStack.EMPTY : this.trait.storage().removeStack(index);
        }

        @Override
        public void setStack(int slot, ItemStack stack) {
            int index = this.index(slot);
            if (index >= 0) this.trait.storage().setStack(index, stack);
        }

        @Override
        public void markDirty() {
        }

        @Override
        public boolean canPlayerUse(PlayerEntity player) {
            return true;
        }

        @Override
        public void clear() {
            for (int i = 0; i < this.size; i++) this.setStack(i, ItemStack.EMPTY);
        }
    }
}
