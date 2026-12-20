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
 * QuestCraft: VR controller bindings. Point at an action and press the controller button it should use.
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

    private final Map<String, Button> buttons = new HashMap<>();
    private final Map<SettingsList.BaseEntry, XRInputAction> entryActions = new HashMap<>();

    // a button pressed while pointing at an action, assigned once it is released
    private XRInputAction pending;
    private String pendingPath;
    private boolean wasDown = true;
    private String lastPressed;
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
        this.entryActions.clear();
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
                // the button only shows the binding, assigning is done by pointing at the row and pressing
                Button button = Button.builder(Component.empty(), b -> {})
                    .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20)
                    .build();
                this.buttons.put(action.name, button);
                SettingsList.WidgetEntry entry = new SettingsList.WidgetEntry(
                    Component.translatable(action.keyBinding.getName()), button,
                    () -> Component.translatable("vivecraft.options.bindings.tooltip").getString());
                this.entryActions.put(entry, action);
                list.add(entry);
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
            if (action == this.pending) {
                button.setMessage(Component.literal("> ").append(pathName(this.pendingPath)).append(" <")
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

    /**
     * @return the action of the row the pointer is on, or null
     */
    private XRInputAction hoveredAction() {
        if (this.list == null) return null;
        SettingsList.BaseEntry hovered = this.list.getHovered();
        return hovered == null ? null : this.entryActions.get(hovered);
    }

    @Override
    public void tick() {
        super.tick();
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) return;
        // pressed fully, or touched at all, so a half pressed trigger is neither released nor a new press
        String pressed = xr.getPressedButton(0.75F);
        boolean anyDown = pressed != null || xr.getPressedButton(0.2F) != null;
        if (pressed != null) {
            this.lastPressed = pressed;
        }

        if (this.pending != null) {
            // apply once released, so the new button doesn't trigger anything right away
            if (!anyDown) {
                XRInputAction action = this.pending;
                String path = this.pendingPath;
                this.pending = null;
                this.assign(xr, profile, action, path);
                MutableComponent message = Component.translatable("vivecraft.options.bindings.assigned",
                    Component.translatable(action.keyBinding.getName()), pathName(path));
                if (!xr.canRebindLive(profile)) {
                    message.append(" ").append(Component.translatable("vivecraft.options.bindings.restart"));
                }
                this.status = message.withStyle(ChatFormatting.GREEN);
                this.updateLabels();
            }
        } else if (pressed != null && !this.wasDown) {
            // a new press while pointing at an action assigns that button to it
            XRInputAction action = this.hoveredAction();
            if (action != null) {
                this.pending = action;
                this.pendingPath = pressed;
                this.updateLabels();
            }
        }
        this.wasDown = anyDown;
    }

    private void assign(MCOpenXR xr, String profile, XRInputAction action, String path) {
        setBinding(xr, profile, action, List.of(path));
        // every button does one thing, so it is taken from all other actions
        for (XRInputAction other : getActions()) {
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
        if (this.pending != null) return;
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
        // on an action row every button assigns, so it must not click anything
        if (this.hoveredAction() != null || this.pending != null) return true;
        return super.mouseClicked(mouseEvent, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent mouseEvent) {
        if (this.hoveredAction() != null || this.pending != null) return true;
        return super.mouseReleased(mouseEvent);
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        // the menu button sends ESC, on an action row it gets assigned instead of closing the screen
        if (this.hoveredAction() != null || this.pending != null) return true;
        return super.keyPressed(keyEvent);
    }

    @Override
    public void onClose() {
        if (this.pending != null) return;
        super.onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Component line = this.status != null ? this.status :
            Component.translatable("vivecraft.options.bindings.help").withStyle(ChatFormatting.GRAY);
        graphics.centeredText(this.font, line, this.width / 2, 20, 0xFFFFFFFF);
        // shows the last detected button, to check that every button is seen
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile != null) {
            Component info = Component.translatable("vivecraft.options.bindings.lastpressed",
                    this.lastPressed == null ? Component.literal("-") : pathName(this.lastPressed),
                    Component.translatable(xr.canRebindLive(profile) ? "vivecraft.options.yes" :
                        "vivecraft.options.no"))
                .withStyle(ChatFormatting.GRAY);
            graphics.centeredText(this.font, info, this.width / 2, this.height - 38, 0xFFFFFFFF);
        }
    }
}
