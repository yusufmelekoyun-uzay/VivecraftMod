package org.vivecraft.client.gui.settings;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingOverrides;

/**
 * QuestCraft: asks for the name of a new binding profile
 */
public class GuiBindingProfileName extends Screen {

    private final Screen lastScreen;
    private EditBox name;
    private Component error;

    public GuiBindingProfileName(Screen lastScreen) {
        super(Component.translatable("vivecraft.options.bindings.profile.new"));
        this.lastScreen = lastScreen;
    }

    @Override
    protected void init() {
        this.name = new EditBox(this.font, this.width / 2 - 100, this.height / 2 - 20, 200, 20,
            Component.translatable("vivecraft.options.bindings.profile.name"));
        this.name.setMaxLength(24);
        this.name.setValue("PvP");
        this.addRenderableWidget(this.name);
        this.addRenderableWidget(Button.builder(Component.translatable("vivecraft.options.bindings.profile.create"),
                b -> this.create())
            .bounds(this.width / 2 - 100, this.height / 2 + 10, 98, 20).build());
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> this.onClose())
            .bounds(this.width / 2 + 2, this.height / 2 + 10, 98, 20).build());
    }

    private void create() {
        String clean = XRBindingOverrides.cleanName(this.name.getValue());
        if (clean == null) {
            this.error = Component.translatable("vivecraft.options.bindings.profile.badname")
                .withStyle(ChatFormatting.RED);
            return;
        }
        if (XRBindingOverrides.getProfiles().stream().anyMatch(p -> p.equalsIgnoreCase(clean))) {
            this.error = Component.translatable("vivecraft.options.bindings.profile.exists", clean)
                .withStyle(ChatFormatting.RED);
            return;
        }
        // starts as a copy of the current bindings
        XRBindingOverrides.create(clean);
        this.onClose();
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.lastScreen);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 40, 0xFFFFFFFF);
        if (this.error != null) {
            graphics.centeredText(this.font, this.error, this.width / 2, this.height / 2 + 40, 0xFFFFFFFF);
        }
    }
}
