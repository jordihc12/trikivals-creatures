package com.jordi.trikivalscreatures.client.screen;

import com.jordi.trikivalscreatures.entity.core.trait.storage.MountStorageScreenHandler;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.Colors;
import net.minecraft.util.Identifier;

/**
 * Paged mount storage: the vanilla chest background with one page of slots, ◀ ▶ buttons and "Page x/y" in the
 * title row. Page changes are sent to the server as screen button clicks.
 */
@Environment(EnvType.CLIENT)
public class MountStorageScreen extends HandledScreen<MountStorageScreenHandler> {
    private static final Identifier TEXTURE = Identifier.ofVanilla("textures/gui/container/generic_54.png");
    private static final int BUTTON_SIZE = 12;

    private final int rows;
    private ButtonWidget previous;
    private ButtonWidget next;

    public MountStorageScreen(MountStorageScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.rows = handler.getRows();
        this.backgroundHeight = 114 + this.rows * 18;
        this.playerInventoryTitleY = this.backgroundHeight - 94;
    }

    @Override
    protected void init() {
        super.init();
        int right = this.x + this.backgroundWidth - 7;
        int top = this.y + 4;
        this.previous = this.addDrawableChild(ButtonWidget.builder(Text.literal("<"), button -> this.clickPage(MountStorageScreenHandler.BUTTON_PREVIOUS))
                .dimensions(right - BUTTON_SIZE * 2 - 2, top, BUTTON_SIZE, BUTTON_SIZE).build());
        this.next = this.addDrawableChild(ButtonWidget.builder(Text.literal(">"), button -> this.clickPage(MountStorageScreenHandler.BUTTON_NEXT))
                .dimensions(right - BUTTON_SIZE, top, BUTTON_SIZE, BUTTON_SIZE).build());
    }

    private void clickPage(int button) {
        if (this.client != null && this.client.interactionManager != null) {
            this.client.interactionManager.clickButton(this.handler.syncId, button);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        int page = this.handler.getPage();
        int pages = this.handler.getPageCount();
        this.previous.active = page > 0;
        this.next.active = page < pages - 1;
        super.render(context, mouseX, mouseY, deltaTicks);
        this.drawMouseoverTooltip(context, mouseX, mouseY);
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        super.drawForeground(context, mouseX, mouseY);
        Text pageText = Text.translatable("container.trikivals-creatures.storage.page",
                this.handler.getPage() + 1, this.handler.getPageCount());
        int textX = this.backgroundWidth - 7 - BUTTON_SIZE * 2 - 6 - this.textRenderer.getWidth(pageText);
        context.drawText(this.textRenderer, pageText, textX, this.titleY, Colors.DARK_GRAY, false);
    }

    @Override
    protected void drawBackground(DrawContext context, float deltaTicks, int mouseX, int mouseY) {
        int left = (this.width - this.backgroundWidth) / 2;
        int top = (this.height - this.backgroundHeight) / 2;
        context.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE, left, top, 0.0F, 0.0F, this.backgroundWidth, this.rows * 18 + 17, 256, 256);
        context.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE, left, top + this.rows * 18 + 17, 0.0F, 126.0F, this.backgroundWidth, 96, 256, 256);
    }
}
