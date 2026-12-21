package me.mss1r.siegeworks.client.maintenance;

import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.client.gui.GuiPalette;
import me.mss1r.siegeworks.gameplay.upgrade.EngineFinishController;
import me.mss1r.siegeworks.network.MaintenanceActionC2SPayload;
import me.mss1r.siegeworks.network.OpenMaintenanceS2CPayload;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import me.mss1r.siegeworks.network.SiegeworksNetworking;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

public class SiegeMaintenanceScreen extends Screen {
    private static final int PANEL_WIDTH = 280;
    private static final int PANEL_HEIGHT = 190;
    private static final int TEXT_COLOR = 0x404040;
    private static final int HEADING_COLOR = 0x303030;
    private static final int PROGRESS_COLOR = 0x9A4D00;
    private static final ResourceLocation PANEL_TEXTURE = MinecraftVersionCompat.id(
            Siegeworks.MOD_ID,
            "textures/gui/maintenance.png"
    );

    private static final ResourceLocation TEXT_COLORS = MinecraftVersionCompat.id(
            Siegeworks.MOD_ID, "gui/maintenance.properties");
    private int textColor = TEXT_COLOR;
    private int headingColor = HEADING_COLOR;
    private int progressColor = PROGRESS_COLOR;

    private final OpenMaintenanceS2CPayload payload;

    public SiegeMaintenanceScreen(OpenMaintenanceS2CPayload payload) {
        super(Component.translatable("gui.siegeworks.maintenance.title", payload.title()));
        this.payload = payload;
    }

    @Override
    protected void init() {
        loadTextColors();
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        int buttonY = top + PANEL_HEIGHT - 48;

        addRenderableWidget(Button.builder(Component.translatable("gui.siegeworks.maintenance.repair"), button ->
                        sendAction(MaintenanceActionC2SPayload.ACTION_REPAIR))
                .bounds(left + 12, buttonY, 78, 20)
                .build()).active = payload.hasRecipe() && !payload.dismantling() && payload.health() < payload.maxHealth();

        Component dismantleLabel = payload.dismantling()
                ? Component.translatable("gui.siegeworks.maintenance.cancel_dismantle")
                : Component.translatable("gui.siegeworks.maintenance.start_dismantle");
        int dismantleAction = payload.dismantling()
                ? MaintenanceActionC2SPayload.ACTION_CANCEL_DISMANTLE
                : MaintenanceActionC2SPayload.ACTION_START_DISMANTLE;

        addRenderableWidget(Button.builder(dismantleLabel, button -> sendAction(dismantleAction))
                .bounds(left + 98, buttonY, 116, 20)
                .build()).active = payload.hasRecipe() || payload.dismantling();

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                .bounds(left + 222, buttonY, 46, 20)
                .build());
    }

    private void loadTextColors() {
        GuiPalette palette = GuiPalette.load(minecraft.getResourceManager(), TEXT_COLORS);
        textColor = palette.color("text", TEXT_COLOR);
        headingColor = palette.color("heading", HEADING_COLOR);
        progressColor = palette.color("progress", PROGRESS_COLOR);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        guiGraphics.fill(0, 0, width, height, 0x66000000);

        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        guiGraphics.blit(
                PANEL_TEXTURE,
                left,
                top,
                0,
                0,
                PANEL_WIDTH,
                PANEL_HEIGHT,
                PANEL_WIDTH,
                PANEL_HEIGHT
        );

        int titleX = (width - font.width(title)) / 2;
        guiGraphics.drawString(font, title, titleX, top + 10, headingColor, false);

        int healthPercent = payload.maxHealth() <= 0 ? 0 : Math.round(payload.health() * 100.0F / payload.maxHealth());
        Component healthLine = Component.translatable(
                "gui.siegeworks.maintenance.health",
                payload.health(),
                payload.maxHealth(),
                healthPercent
        );
        guiGraphics.drawString(font, healthLine, left + 14, top + 30, textColor, false);

        int right = left + PANEL_WIDTH - 14;
        Component finish = finishLine();
        guiGraphics.drawString(font, finish, right - font.width(finish), top + 30, textColor, false);
        Component finishDetail = finishDetailLine();
        if (finishDetail != null) {
            guiGraphics.drawString(font, finishDetail, right - font.width(finishDetail), top + 44, progressColor, false);
        }

        if (payload.dismantling()) {
            Component progress = Component.translatable(
                    "gui.siegeworks.maintenance.dismantle_progress",
                    payload.dismantleProgress(),
                    payload.dismantleRequired()
            );
            guiGraphics.drawString(font, progress, left + 14, top + 44, progressColor, false);
        }

        List<Component> repair = repairLines();
        List<Component> refund = refundLines();
        boolean showRepair = drawSection(guiGraphics, left + 14, top + 62,
                Component.translatable("gui.siegeworks.maintenance.repair_cost"),
                repair, mouseX, mouseY);
        boolean showRefund = drawSection(guiGraphics, left + 152, top + 62,
                Component.translatable("gui.siegeworks.maintenance.dismantle_refund"),
                refund, mouseX, mouseY);

        for (var child : children()) {
            if (child instanceof Renderable renderable) renderable.render(guiGraphics, mouseX, mouseY, partialTick);
        }
        if (showRepair || showRefund) {
            var tooltip = showRepair ? repair : refund;
            guiGraphics.renderTooltip(font, tooltip.stream().map(Component::getVisualOrderText).toList(), mouseX, mouseY);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void sendAction(int action) {
        SiegeworksNetworking.sendToServer(new MaintenanceActionC2SPayload(payload.entityId(), action));
    }

    private List<Component> repairLines() {
        if (!payload.hasRecipe()) {
            return List.of(Component.translatable("gui.siegeworks.maintenance.no_recipe"));
        }
        if (payload.health() >= payload.maxHealth()) {
            return List.of(Component.translatable("gui.siegeworks.maintenance.no_repair_needed"));
        }
        return payload.repairCost();
    }

    private List<Component> refundLines() {
        if (!payload.hasRecipe()) {
            return List.of(Component.translatable("gui.siegeworks.maintenance.no_recipe"));
        }
        return payload.dismantleRefund().isEmpty()
                ? List.of(Component.translatable("gui.siegeworks.maintenance.none"))
                : payload.dismantleRefund();
    }

    private Component finishLine() {
        byte finish = payload.finish();
        String state = (finish & EngineFinishController.WAXED) != 0 ? "waxed"
                : (finish & EngineFinishController.WEATHERED) != 0 ? "weathered" : "fresh";
        Component line = Component.translatable("gui.siegeworks.maintenance.finish." + state);
        return (finish & EngineFinishController.BRONZE) != 0
                ? Component.translatable("gui.siegeworks.maintenance.finish.bronze", line)
                : line;
    }

    private @Nullable Component finishDetailLine() {
        byte finish = payload.finish();
        if ((finish & EngineFinishController.WEATHERED) != 0) {
            return Component.translatable("gui.siegeworks.maintenance.finish.repair_restores",
                    payload.weatheringLossPercent());
        }
        List<Component> parts = new ArrayList<>();
        if ((finish & EngineFinishController.WAXED) == 0 && payload.waxApplied() > 0) {
            parts.add(Component.translatable("gui.siegeworks.maintenance.finish.wax",
                    payload.waxApplied(), payload.waxRequired()));
        }
        if ((finish & EngineFinishController.BRONZE) == 0 && payload.copperApplied() > 0) {
            parts.add(Component.translatable("gui.siegeworks.maintenance.finish.copper",
                    payload.copperApplied(), payload.copperRequired()));
        }
        if (parts.isEmpty()) {
            return null;
        }
        MutableComponent joined = parts.get(0).copy();
        for (int i = 1; i < parts.size(); i++) {
            joined.append(", ").append(parts.get(i));
        }
        return joined;
    }

    private boolean drawSection(GuiGraphics graphics, int x, int y, Component heading, List<Component> lines,
                                int mouseX, int mouseY) {
        graphics.drawString(font, heading, x, y, headingColor, false);
        boolean clipped = lines.size() > 6;
        for (int i = 0; i < Math.min(6, lines.size()); i++) {
            Component line = lines.size() > 6 && i == 5 ? Component.literal("...") : lines.get(i);
            String label = line.getString();
            if (font.width(label) > 114) {
                label = font.plainSubstrByWidth(label, 105) + "...";
                clipped = true;
            }
            graphics.drawString(font, label, x, y + 14 + i * 10, textColor, false);
        }
        return clipped && mouseX >= x && mouseX < x + 114 && mouseY >= y && mouseY < y + 74;
    }
}
