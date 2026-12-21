package org.vivecraft.client.gui.settings;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * QuestCraft: number pad for the profiler pie chart, which normally needs the number keys
 */
public class GuiPieChartPad extends Screen {

    private static final int BUTTON = 26;
    private static final int GAP = 4;

    public GuiPieChartPad() {
        super(Component.translatable("vivecraft.options.screen.piechart"));
    }

    @Override
    protected void init() {
        // on the left, the chart is drawn on the right
        int left = 20;
        int top = this.height / 2 - (4 * (BUTTON + GAP)) / 2;
        int[][] layout = new int[][]{{7, 8, 9}, {4, 5, 6}, {1, 2, 3}};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int digit = layout[row][col];
                this.addRenderableWidget(Button.builder(Component.literal(String.valueOf(digit)), b -> press(digit))
                    .bounds(left + col * (BUTTON + GAP), top + row * (BUTTON + GAP), BUTTON, BUTTON).build());
            }
        }
        int bottom = top + 3 * (BUTTON + GAP);
        // 0 goes back up one level in the chart
        this.addRenderableWidget(Button.builder(Component.translatable("vivecraft.options.piechart.back"),
                b -> press(0))
            .bounds(left, bottom, 2 * BUTTON + GAP, BUTTON).build());
        this.addRenderableWidget(Button.builder(Component.literal("X").withStyle(ChatFormatting.RED), b -> {
                if (this.minecraft.getDebugOverlay().showProfilerChart()) {
                    this.minecraft.getDebugOverlay().toggleProfilerChart();
                }
                this.onClose();
            })
            .bounds(left + 2 * (BUTTON + GAP), bottom, BUTTON, BUTTON).build());
        this.addRenderableWidget(Button.builder(Component.translatable("vivecraft.options.piechart.hide"),
                b -> this.onClose())
            .bounds(left, bottom + BUTTON + GAP, 3 * BUTTON + 2 * GAP, 20).build());
    }

    private void press(int digit) {
        if (!this.minecraft.getDebugOverlay().showProfilerChart()) {
            this.minecraft.getDebugOverlay().toggleProfilerChart();
        }
        this.minecraft.getDebugOverlay().getProfilerPieChart().profilerPieChartKeyPress(digit);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // no background, so the chart stays visible
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.text(this.font, this.title, 20, this.height / 2 - (4 * (BUTTON + GAP)) / 2 - 12, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
