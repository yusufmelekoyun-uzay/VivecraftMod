package org.vivecraft.client.gui.settings;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.vivecraft.client.gui.framework.screens.GuiListScreen;
import org.vivecraft.client.gui.framework.widgets.SettingsList;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.provider.control.VRInputActionSet;
import org.vivecraft.client_vr.provider.openxr.MCOpenXR;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingOverrides;
import org.vivecraft.client_vr.provider.openxr.control.XRInputAction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * QuestCraft: VR controller bindings. Click an action, then press the controller button it should use.
 */
public class GuiBindings extends GuiListScreen {

    /**
     * key mappings that can be changed here, in the order they are shown
     */
    private static final String[] KEYS = new String[]{
        "key.attack", "key.use", "key.jump", "key.sneak", "key.sprint",
        "vivecraft.key.teleport", "vivecraft.key.radialMenu", "vivecraft.key.hotbarPrev", "vivecraft.key.hotbarNext",
        "key.drop", "key.swapOffhand", "key.pickItem", "vivecraft.key.quickTorch", "vivecraft.key.toggleMovement",
        "vivecraft.key.ingameMenuButton", "key.inventory", "key.chat", "vivecraft.key.toggleKeyboard",
        "vivecraft.key.togglePlayerList",
        "vivecraft.key.guiLeftClick", "vivecraft.key.guiRightClick", "vivecraft.key.guiShift",
        "vivecraft.key.guiMiddleClick"
    };

    /**
     * these always keep at least one button, without them the menus can't be used anymore
     */
    private static final Set<String> PROTECTED = Set.of("vivecraft.key.ingameMenuButton",
        "vivecraft.key.guiLeftClick");

    private static final long CAPTURE_TIMEOUT = 8000L;

    private final Map<String, Button> buttons = new HashMap<>();

    // capture state
    private XRInputAction capturing;
    private int phase;
    private int releasedTicks;
    private long phaseStart;
    private String captured;
    private Component status;

    public GuiBindings(Screen lastScreen) {
        super(Component.translatable("vivecraft.options.screen.bindings"), lastScreen);
        this.searchable = false;
    }

    private static MCOpenXR xr() {
        return ClientDataHolderVR.getInstance().vr instanceof MCOpenXR openXR ? openXR : null;
    }

    private static List<XRInputAction> getActions() {
        List<XRInputAction> list = new ArrayList<>();
        MCOpenXR xr = xr();
        if (xr == null) return list;
        for (String key : KEYS) {
            XRInputAction action = xr.getInputAction(key);
            if (action != null) list.add(action);
        }
        return list;
    }

    @Override
    protected List<SettingsList.BaseEntry> getEntries() {
        List<SettingsList.BaseEntry> list = new LinkedList<>();
        this.buttons.clear();
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) {
            list.add(new SettingsList.CategoryEntry(
                Component.translatable("vivecraft.options.bindings.unavailable").withStyle(ChatFormatting.RED)));
            return list;
        }

        Map<VRInputActionSet, List<XRInputAction>> groups = new LinkedHashMap<>();
        for (XRInputAction action : getActions()) {
            groups.computeIfAbsent(action.actionSet, s -> new ArrayList<>()).add(action);
        }
        for (var group : groups.entrySet()) {
            list.add(new SettingsList.CategoryEntry(Component.translatable(group.getKey().localizedName)));
            for (XRInputAction action : group.getValue()) {
                Button button = Button.builder(Component.empty(), b -> this.startCapture(action))
                    .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20)
                    .build();
                this.buttons.put(action.name, button);
                list.add(new SettingsList.WidgetEntry(Component.translatable(action.keyBinding.getName()), button,
                    () -> Component.translatable("vivecraft.options.bindings.tooltip").getString()));
            }
        }
        this.updateLabels();
        return list;
    }

    @Override
    protected void addLowerButtons(int top) {
        this.addRenderableWidget(
            Button.builder(Component.translatable("vivecraft.options.bindings.reset"), b -> this.resetAll())
                .bounds(this.width / 2 - 155, top, 150, 20).build());
        this.addRenderableWidget(
            Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
                .bounds(this.width / 2 + 5, top, 150, 20).build());
    }

    private void updateLabels() {
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) return;
        for (XRInputAction action : getActions()) {
            Button button = this.buttons.get(action.name);
            if (button == null) continue;
            if (action == this.capturing) {
                button.setMessage(Component.literal("> ").append(
                        Component.translatable("vivecraft.options.bindings.press")).append(" <")
                    .withStyle(ChatFormatting.YELLOW));
            } else {
                button.setMessage(pathsName(action.getPaths(profile)));
            }
        }
    }

    public static Component pathsName(List<String> paths) {
        if (paths.isEmpty()) {
            return Component.translatable("vivecraft.options.bindings.none").withStyle(ChatFormatting.GRAY);
        }
        MutableComponent component = Component.empty();
        for (int i = 0; i < paths.size(); i++) {
            if (i > 0) component.append(" + ");
            component.append(pathName(paths.get(i)));
        }
        return component;
    }

    /**
     * @return readable name of a physical input path, like 'Left Trigger'
     */
    public static Component pathName(String path) {
        String rest = path.replace("/user/hand/", "").replace("/input/", ".");
        String key = "vivecraft.xrinput." + rest.replace("/", ".");
        return Component.translatableWithFallback(key, rest);
    }

    private void startCapture(XRInputAction action) {
        MCOpenXR xr = xr();
        if (xr == null || xr.getActiveProfile() == null) return;
        this.capturing = action;
        this.phase = 0;
        this.releasedTicks = 0;
        this.phaseStart = System.currentTimeMillis();
        this.captured = null;
        this.status = Component.translatable("vivecraft.options.bindings.waiting",
            Component.translatable(action.keyBinding.getName())).withStyle(ChatFormatting.YELLOW);
        this.updateLabels();
    }

    private void stopCapture(Component status) {
        this.capturing = null;
        this.status = status;
        this.updateLabels();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.capturing == null) return;
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) {
            this.stopCapture(null);
            return;
        }
        // pressed fully, or touched at all, so a half pressed trigger is neither released nor a new press
        String pressed = xr.getPressedButton(0.75F);
        boolean anyDown = xr.getPressedButton(0.2F) != null;
        long now = System.currentTimeMillis();
        switch (this.phase) {
            case 0 -> {
                // wait until everything is released for a bit, the trigger that clicked the button included
                if (anyDown) {
                    this.releasedTicks = 0;
                } else if (++this.releasedTicks >= 6) {
                    this.phase = 1;
                    this.phaseStart = now;
                }
                if (this.phase == 0 && now - this.phaseStart > CAPTURE_TIMEOUT) {
                    this.stopCapture(Component.translatable("vivecraft.options.bindings.cancelled"));
                }
            }
            case 1 -> {
                if (pressed != null) {
                    this.captured = pressed;
                    this.phase = 2;
                } else if (now - this.phaseStart > CAPTURE_TIMEOUT) {
                    this.stopCapture(Component.translatable("vivecraft.options.bindings.cancelled"));
                }
            }
            case 2 -> {
                // apply once released, so the new button doesn't trigger the action right away
                if (!anyDown) {
                    XRInputAction action = this.capturing;
                    this.assign(xr, profile, action, this.captured);
                    MutableComponent message = Component.translatable("vivecraft.options.bindings.assigned",
                        Component.translatable(action.keyBinding.getName()), pathName(this.captured));
                    if (!xr.canRebindLive(profile)) {
                        message.append(" ").append(Component.translatable("vivecraft.options.bindings.restart"));
                    }
                    this.stopCapture(message.withStyle(ChatFormatting.GREEN));
                }
            }
        }
    }


    private void assign(MCOpenXR xr, String profile, XRInputAction action, String path) {
        setBinding(xr, profile, action, List.of(path));
        // take the button away from other actions that would fire together with this one
        for (XRInputAction other : getActions()) {
            // every button does one thing, so it is taken from all other actions
            if (other == action) continue;
            List<String> paths = new ArrayList<>(other.getPaths(profile));
            if (!paths.remove(path)) continue;
            if (paths.isEmpty() && PROTECTED.contains(other.keyBinding.getName())) continue;
            setBinding(xr, profile, other, paths);
        }
        XRBindingOverrides.save();
    }

    private static void setBinding(MCOpenXR xr, String profile, XRInputAction action, List<String> paths) {
        xr.rebind(profile, action.name, paths);
        List<String> defaults = xr.getDefaultPaths(profile, action.name);
        if (defaults.size() == paths.size() && defaults.containsAll(paths)) {
            XRBindingOverrides.remove(profile, action.name);
        } else {
            XRBindingOverrides.set(profile, action.name, paths);
        }
    }

    private void resetAll() {
        if (this.capturing != null) return;
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) return;
        for (XRInputAction action : getActions()) {
            xr.rebind(profile, action.name, xr.getDefaultPaths(profile, action.name));
        }
        XRBindingOverrides.clear(profile);
        XRBindingOverrides.save();
        MutableComponent message = Component.translatable("vivecraft.options.bindings.resetdone");
        if (!xr.canRebindLive(profile)) {
            message.append(" ").append(Component.translatable("vivecraft.options.bindings.restart"));
        }
        this.status = message.withStyle(ChatFormatting.GREEN);
        this.updateLabels();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent mouseEvent, boolean doubleClick) {
        // while waiting for a button, clicks must not press other buttons
        if (this.capturing != null) return true;
        return super.mouseClicked(mouseEvent, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent mouseEvent) {
        if (this.capturing != null) return true;
        return super.mouseReleased(mouseEvent);
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        // the menu button sends ESC, it can be the button that gets assigned
        if (this.capturing != null) return true;
        return super.keyPressed(keyEvent);
    }

    @Override
    public void onClose() {
        if (this.capturing != null) return;
        super.onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Component line = this.status != null ? this.status :
            Component.translatable("vivecraft.options.bindings.help").withStyle(ChatFormatting.GRAY);
        graphics.centeredText(this.font, line, this.width / 2, 20, 0xFFFFFFFF);
    }
}
