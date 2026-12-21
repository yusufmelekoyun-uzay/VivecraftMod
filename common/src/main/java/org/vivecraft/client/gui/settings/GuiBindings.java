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
import org.vivecraft.client_vr.provider.control.VRInputActionSet;
import org.vivecraft.client_vr.provider.openxr.MCOpenXR;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingOverrides;
import org.vivecraft.client_vr.provider.openxr.control.XRBindingProfiles;
import org.vivecraft.client_vr.provider.openxr.control.XRInputAction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * QuestCraft: VR controller bindings. Point at an action and press the controller button it should use,
 * hold the modifier button at the same time for the second layer. An action can have up to 2 buttons per layer.
 */
public class GuiBindings extends GuiListScreen {

    /**
     * these always keep at least one button, without them the menus can't be used anymore
     */
    private static final Set<String> PROTECTED = Set.of("vivecraft.key.ingameMenuButton",
        "vivecraft.key.guiLeftClick");

    private static final int MAX_BUTTONS = 2;

    private final Map<String, Button> buttons = new HashMap<>();
    private final Map<SettingsList.BaseEntry, XRInputAction> entryActions = new HashMap<>();
    private SettingsList.BaseEntry modifierEntry;
    private Button modifierButton;

    // a button pressed while pointing at a row, assigned once it is released
    private XRInputAction pending;
    private boolean pendingModifier;
    private String pendingPath;
    private int pendingLayer;
    private boolean wasDown = true;
    private String lastPressed;
    private Component status;

    public GuiBindings(Screen lastScreen) {
        super(Component.translatable("vivecraft.options.screen.bindings"), lastScreen);
        this.searchable = false;
    }

    private static MCOpenXR xr() {
        return XRBindingProfiles.xr();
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

        // binding profiles
        list.add(new SettingsList.CategoryEntry(Component.translatable("vivecraft.options.bindings.profiles")));
        list.add(new SettingsList.WidgetEntry(Component.translatable("vivecraft.options.bindings.profile"),
            Button.builder(Component.literal(XRBindingOverrides.getActiveProfile()).withStyle(ChatFormatting.AQUA),
                    b -> {
                        String next = XRBindingProfiles.next();
                        if (!next.equals(XRBindingOverrides.getActiveProfile())) {
                            XRBindingProfiles.switchTo(next);
                            this.status = Component.translatable("vivecraft.messages.bindingprofile", next)
                                .withStyle(ChatFormatting.GREEN);
                            this.reinit = true;
                        } else {
                            this.status = Component.translatable("vivecraft.messages.bindingprofile.only", next)
                                .withStyle(ChatFormatting.YELLOW);
                        }
                    })
                .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20).build(),
            () -> Component.translatable("vivecraft.options.bindings.profile.tooltip").getString()));
        list.add(new SettingsList.WidgetEntry(Component.translatable("vivecraft.options.bindings.profile.new"),
            Button.builder(Component.translatable("vivecraft.options.bindings.profile.create"),
                    b -> this.minecraft.gui.setScreen(new GuiBindingProfileName(this)))
                .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20).build(),
            () -> Component.translatable("vivecraft.options.bindings.profile.new.tooltip").getString()));
        Button delete = Button.builder(Component.translatable("vivecraft.options.bindings.profile.delete")
                    .withStyle(ChatFormatting.RED),
                b -> {
                    String now = XRBindingProfiles.deleteActive();
                    if (now != null) {
                        this.status = Component.translatable("vivecraft.messages.bindingprofile", now)
                            .withStyle(ChatFormatting.GREEN);
                        this.reinit = true;
                    }
                })
            .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20).build();
        delete.active = XRBindingOverrides.getProfiles().size() > 1;
        list.add(new SettingsList.WidgetEntry(
            Component.translatable("vivecraft.options.bindings.profile.deletename",
                XRBindingOverrides.getActiveProfile()), delete,
            () -> Component.translatable("vivecraft.options.bindings.profile.delete.tooltip").getString()));

        // modifier
        list.add(new SettingsList.CategoryEntry(Component.translatable("vivecraft.options.bindings.layer2")));
        this.modifierButton = Button.builder(Component.empty(), b -> {})
            .size(SettingsList.ResettableEntry.VALUE_BUTTON_WIDTH, 20).build();
        this.modifierEntry = new SettingsList.ResettableEntry(
            Component.translatable("vivecraft.options.bindings.modifier"), this.modifierButton,
            () -> Component.translatable("vivecraft.options.bindings.modifier.tooltip").getString(),
            () -> xr.getModifierPath() != null,
            () -> {
                XRBindingOverrides.remove(profile, XRBindingOverrides.MODIFIER);
                XRBindingOverrides.save();
                xr.invalidateLayers();
                this.status = Component.translatable("vivecraft.options.bindings.modifier.removed")
                    .withStyle(ChatFormatting.GREEN);
                this.updateLabels();
            });
        list.add(this.modifierEntry);

        // actions
        Map<VRInputActionSet, List<XRInputAction>> groups = new LinkedHashMap<>();
        for (XRInputAction action : XRBindingProfiles.getActions()) {
            groups.computeIfAbsent(action.actionSet, s -> new ArrayList<>()).add(action);
        }
        for (var group : groups.entrySet()) {
            list.add(new SettingsList.CategoryEntry(Component.translatable(group.getKey().localizedName)));
            for (XRInputAction action : group.getValue()) {
                // the button only shows the binding, assigning is done by pointing at the row and pressing
                Button button = Button.builder(Component.empty(), b -> {})
                    .size(SettingsList.ResettableEntry.VALUE_BUTTON_WIDTH, 20)
                    .build();
                this.buttons.put(action.name, button);
                SettingsList.ResettableEntry entry = new SettingsList.ResettableEntry(
                    Component.translatable(action.keyBinding.getName()), button,
                    () -> Component.translatable("vivecraft.options.bindings.tooltip").getString(),
                    () -> !isDefault(xr, profile, action),
                    () -> this.resetAction(xr, profile, action));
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
        if (this.modifierButton != null) {
            if (this.pendingModifier) {
                this.modifierButton.setMessage(Component.literal("> ").append(pathName(this.pendingPath))
                    .append(" <").withStyle(ChatFormatting.YELLOW));
            } else {
                String modifier = xr.getModifierPath();
                this.modifierButton.setMessage(modifier == null ?
                    Component.translatable("vivecraft.options.bindings.none").withStyle(ChatFormatting.GRAY) :
                    pathName(modifier).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
        for (XRInputAction action : XRBindingProfiles.getActions()) {
            Button button = this.buttons.get(action.name);
            if (button == null) continue;
            if (action == this.pending) {
                MutableComponent message = Component.literal("> ");
                if (this.pendingLayer == 1) {
                    message.append(Component.literal("⇧").withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                button.setMessage(message.append(pathName(this.pendingPath)).append(" <")
                    .withStyle(ChatFormatting.YELLOW));
            } else {
                MutableComponent message = pathsName(action.getPaths(profile, 0)).copy();
                List<String> shifted = action.getPaths(profile, 1);
                if (!shifted.isEmpty()) {
                    message.append(Component.literal(" | ⇧").withStyle(ChatFormatting.LIGHT_PURPLE))
                        .append(pathsName(shifted).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                button.setMessage(message);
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
     * @return the row the pointer is on, null when it is on a reset button
     */
    private SettingsList.BaseEntry hoveredEntry() {
        SettingsList.BaseEntry hovered = this.list == null ? null : this.list.getHovered();
        if (hovered instanceof SettingsList.ResettableEntry resettable && resettable.isResetHovered()) {
            return null;
        }
        return hovered;
    }

    private static boolean isDefault(MCOpenXR xr, String profile, XRInputAction action) {
        List<String> defaults = xr.getDefaultPaths(profile, action.name);
        List<String> paths = action.getPaths(profile, 0);
        return action.getPaths(profile, 1).isEmpty() && defaults.size() == paths.size() &&
            defaults.containsAll(paths);
    }

    /**
     * puts the default buttons back on the action, and removes its 2nd layer buttons
     */
    private void resetAction(MCOpenXR xr, String profile, XRInputAction action) {
        if (this.pending != null || this.pendingModifier) return;
        List<String> defaults = xr.getDefaultPaths(profile, action.name);
        String modifier = xr.getModifierPath();
        // every button does one thing, so the default buttons are taken from other actions
        for (XRInputAction other : XRBindingProfiles.getActions()) {
            if (other == action) continue;
            List<String> otherPaths = new ArrayList<>(other.getPaths(profile, 0));
            if (!otherPaths.removeAll(defaults)) continue;
            if (otherPaths.isEmpty() && PROTECTED.contains(other.keyBinding.getName())) continue;
            setBinding(xr, profile, other, 0, otherPaths);
        }
        if (modifier != null && defaults.contains(modifier)) {
            // the default button was the modifier
            XRBindingOverrides.remove(profile, XRBindingOverrides.MODIFIER);
            xr.invalidateLayers();
        }
        setBinding(xr, profile, action, 1, List.of());
        setBinding(xr, profile, action, 0, defaults);
        XRBindingOverrides.save();
        this.status = Component.translatable("vivecraft.options.bindings.actionreset",
            Component.translatable(action.keyBinding.getName()), pathsName(defaults)).withStyle(ChatFormatting.GREEN);
        this.updateLabels();
    }

    /**
     * @return if the pointer is on a row where buttons get assigned
     */
    private boolean onAssignRow() {
        SettingsList.BaseEntry hovered = this.hoveredEntry();
        return hovered != null && (hovered == this.modifierEntry || this.entryActions.containsKey(hovered));
    }

    @Override
    public void tick() {
        super.tick();
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) return;
        String modifier = xr.getModifierPath();
        SettingsList.BaseEntry hovered = this.hoveredEntry();
        boolean onModifierRow = hovered != null && hovered == this.modifierEntry;
        // on action rows the modifier selects the layer, so it doesn't count as a press there
        String exclude = onModifierRow ? null : modifier;
        // pressed fully, or touched at all, so a half pressed trigger is neither released nor a new press
        String pressed = xr.getPressedButton(0.75F, exclude);
        boolean anyDown = pressed != null || xr.getPressedButton(0.2F, exclude) != null;
        if (pressed != null) {
            this.lastPressed = pressed;
        }

        if (this.pending != null || this.pendingModifier) {
            // apply once released, so the new button doesn't trigger anything right away
            if (!anyDown) {
                if (this.pendingModifier) {
                    this.assignModifier(xr, profile, this.pendingPath);
                } else {
                    this.assign(xr, profile, this.pending, this.pendingPath, this.pendingLayer);
                }
                this.pending = null;
                this.pendingModifier = false;
                this.updateLabels();
            }
        } else if (pressed != null && !this.wasDown) {
            // a new press while pointing at a row assigns that button to it
            if (onModifierRow) {
                this.pendingModifier = true;
                this.pendingPath = pressed;
                this.updateLabels();
            } else {
                XRInputAction action = hovered == null ? null : this.entryActions.get(hovered);
                if (action != null) {
                    this.pending = action;
                    this.pendingPath = pressed;
                    this.pendingLayer = modifier != null && xr.isPathDown(modifier, 0.5F) ? 1 : 0;
                    this.updateLabels();
                }
            }
        }
        this.wasDown = anyDown;
    }

    private static String key(XRInputAction action, int layer) {
        return layer == 1 ? XRBindingOverrides.LAYER2 + action.name : action.name;
    }

    private void assign(MCOpenXR xr, String profile, XRInputAction action, String path, int layer) {
        List<String> paths = new ArrayList<>(action.getPaths(profile, layer));
        Component name = Component.translatable(action.keyBinding.getName());
        Component button = layer == 1 ?
            Component.literal("⇧").append(pathName(path)) : pathName(path);
        MutableComponent message;
        if (paths.remove(path)) {
            // pressed again: removes it
            if (layer == 0 && paths.isEmpty() && PROTECTED.contains(action.keyBinding.getName())) {
                this.status = Component.translatable("vivecraft.options.bindings.protected", name)
                    .withStyle(ChatFormatting.RED);
                return;
            }
            message = Component.translatable("vivecraft.options.bindings.removed", button, name);
        } else {
            if (paths.size() >= MAX_BUTTONS) {
                // keeps the newer one
                paths.removeFirst();
            }
            paths.add(path);
            message = Component.translatable("vivecraft.options.bindings.assigned", name, pathsName(paths));
            // every button does one thing per layer, so it is taken from all other actions
            for (XRInputAction other : XRBindingProfiles.getActions()) {
                if (other == action) continue;
                List<String> otherPaths = new ArrayList<>(other.getPaths(profile, layer));
                if (!otherPaths.remove(path)) continue;
                if (layer == 0 && otherPaths.isEmpty() && PROTECTED.contains(other.keyBinding.getName())) continue;
                setBinding(xr, profile, other, layer, otherPaths);
            }
        }
        setBinding(xr, profile, action, layer, paths);
        XRBindingOverrides.save();
        if (!xr.canRebindLive(profile)) {
            message.append(" ").append(Component.translatable("vivecraft.options.bindings.restart"));
        }
        this.status = message.withStyle(ChatFormatting.GREEN);
    }

    private void assignModifier(MCOpenXR xr, String profile, String path) {
        if (path.equals(xr.getModifierPath())) {
            XRBindingOverrides.remove(profile, XRBindingOverrides.MODIFIER);
            this.status = Component.translatable("vivecraft.options.bindings.modifier.removed")
                .withStyle(ChatFormatting.GREEN);
        } else {
            // the modifier does nothing else
            for (XRInputAction other : XRBindingProfiles.getActions()) {
                List<String> otherPaths = new ArrayList<>(other.getPaths(profile, 0));
                if (otherPaths.remove(path)) {
                    if (otherPaths.isEmpty() && PROTECTED.contains(other.keyBinding.getName())) {
                        this.status = Component.translatable("vivecraft.options.bindings.protected",
                            Component.translatable(other.keyBinding.getName())).withStyle(ChatFormatting.RED);
                        return;
                    }
                }
            }
            for (XRInputAction other : XRBindingProfiles.getActions()) {
                for (int layer = 0; layer < 2; layer++) {
                    List<String> otherPaths = new ArrayList<>(other.getPaths(profile, layer));
                    if (otherPaths.remove(path)) {
                        setBinding(xr, profile, other, layer, otherPaths);
                    }
                }
            }
            XRBindingOverrides.set(profile, XRBindingOverrides.MODIFIER, List.of(path));
            this.status = Component.translatable("vivecraft.options.bindings.modifier.set", pathName(path))
                .withStyle(ChatFormatting.GREEN);
        }
        XRBindingOverrides.save();
        xr.invalidateLayers();
    }

    private static void setBinding(MCOpenXR xr, String profile, XRInputAction action, int layer,
        List<String> paths)
    {
        List<String> normal = layer == 0 ? paths : action.getPaths(profile, 0);
        List<String> shifted = layer == 1 ? paths : action.getPaths(profile, 1);
        xr.rebind(profile, action.name, normal, shifted);
        if (layer == 1) {
            if (paths.isEmpty()) {
                XRBindingOverrides.remove(profile, key(action, 1));
            } else {
                XRBindingOverrides.set(profile, key(action, 1), paths);
            }
        } else {
            List<String> defaults = xr.getDefaultPaths(profile, action.name);
            if (defaults.size() == paths.size() && defaults.containsAll(paths)) {
                XRBindingOverrides.remove(profile, action.name);
            } else {
                XRBindingOverrides.set(profile, action.name, paths);
            }
        }
    }

    private void resetAll() {
        if (this.pending != null || this.pendingModifier) return;
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        if (profile == null) return;
        XRBindingOverrides.clear(profile);
        XRBindingOverrides.save();
        for (XRInputAction action : XRBindingProfiles.getActions()) {
            xr.rebind(profile, action.name, xr.getDefaultPaths(profile, action.name), List.of());
        }
        MutableComponent message = Component.translatable("vivecraft.options.bindings.resetdone",
            XRBindingOverrides.getActiveProfile());
        if (!xr.canRebindLive(profile)) {
            message.append(" ").append(Component.translatable("vivecraft.options.bindings.restart"));
        }
        this.status = message.withStyle(ChatFormatting.GREEN);
        this.updateLabels();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent mouseEvent, boolean doubleClick) {
        // on an assign row every button assigns, so it must not click anything
        if (this.onAssignRow() || this.pending != null || this.pendingModifier) return true;
        return super.mouseClicked(mouseEvent, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent mouseEvent) {
        if (this.onAssignRow() || this.pending != null || this.pendingModifier) return true;
        return super.mouseReleased(mouseEvent);
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        // the menu button sends ESC, on an assign row it gets assigned instead of closing the screen
        if (this.onAssignRow() || this.pending != null || this.pendingModifier) return true;
        return super.keyPressed(keyEvent);
    }

    @Override
    public void onClose() {
        if (this.pending != null || this.pendingModifier) return;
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
