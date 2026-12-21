package org.vivecraft.client_vr.provider.openxr.control;

import net.minecraft.client.KeyMapping;
import org.vivecraft.client_vr.ClientDataHolderVR;
import org.vivecraft.client_vr.provider.openxr.MCOpenXR;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * QuestCraft: which actions can be rebound in game, and switching between named binding profiles
 */
public class XRBindingProfiles {

    /**
     * key mappings that can be changed in the bindings screen, in the order they are shown
     */
    public static final String[] KEYS = new String[]{
        "key.attack", "key.use", "key.jump", "key.sneak", "key.sprint",
        "vivecraft.key.teleport", "vivecraft.key.radialMenu", "vivecraft.key.hotbarPrev", "vivecraft.key.hotbarNext",
        "key.drop", "key.swapOffhand", "key.pickItem", "vivecraft.key.quickTorch", "vivecraft.key.toggleMovement",
        "vivecraft.key.debugOverlay", "vivecraft.key.hitboxes", "vivecraft.key.pieChart",
        "vivecraft.key.heightFix", "vivecraft.key.bindingProfile",
        "vivecraft.key.ingameMenuButton", "key.inventory", "key.chat", "vivecraft.key.toggleKeyboard",
        "vivecraft.key.togglePlayerList",
        "vivecraft.key.guiLeftClick", "vivecraft.key.guiRightClick", "vivecraft.key.guiShift",
        "vivecraft.key.guiMiddleClick"
    };

    public static MCOpenXR xr() {
        return ClientDataHolderVR.getInstance().vr instanceof MCOpenXR openXR ? openXR : null;
    }

    private static boolean isEssential(KeyMapping keyMapping) {
        String name = keyMapping.getName().toLowerCase(Locale.ROOT);
        String category = keyMapping.getCategory().id().toString().toLowerCase(Locale.ROOT);
        return name.contains("essential") || category.contains("essential");
    }

    /**
     * @return the actions that can be rebound, the Essential mod's keys included when it is installed
     */
    public static List<XRInputAction> getActions() {
        List<XRInputAction> list = new ArrayList<>();
        MCOpenXR xr = xr();
        if (xr == null) return list;
        for (String key : KEYS) {
            XRInputAction action = xr.getInputAction(key);
            if (action != null) list.add(action);
        }
        for (XRInputAction action : xr.getInputActions()) {
            if (!list.contains(action) && isEssential(action.keyBinding)) {
                list.add(action);
            }
        }
        return list;
    }

    /**
     * switches to the named binding profile and applies its bindings
     */
    public static void switchTo(String name) {
        MCOpenXR xr = xr();
        if (xr == null) return;
        String profile = xr.getActiveProfile();
        Set<String> names = new LinkedHashSet<>();
        for (XRInputAction action : getActions()) {
            names.add(action.name);
        }
        if (profile != null) {
            addNames(names, XRBindingOverrides.get(profile).keySet());
        }
        XRBindingOverrides.switchTo(name);
        if (profile != null) {
            addNames(names, XRBindingOverrides.get(profile).keySet());
            xr.applyOverrides(profile, names);
        }
    }

    private static void addNames(Set<String> names, Set<String> keys) {
        for (String key : keys) {
            if (key.equals(XRBindingOverrides.MODIFIER)) continue;
            names.add(key.startsWith(XRBindingOverrides.LAYER2) ?
                key.substring(XRBindingOverrides.LAYER2.length()) : key);
        }
    }

    /**
     * @return the name of the profile after the active one
     */
    public static String next() {
        List<String> profiles = XRBindingOverrides.getProfiles();
        int index = profiles.indexOf(XRBindingOverrides.getActiveProfile());
        return profiles.get((index + 1) % profiles.size());
    }

    /**
     * deletes the active profile and applies the one that is active after it
     */
    public static String deleteActive() {
        MCOpenXR xr = xr();
        String profile = xr == null ? null : xr.getActiveProfile();
        Set<String> names = new LinkedHashSet<>();
        for (XRInputAction action : getActions()) {
            names.add(action.name);
        }
        if (profile != null) {
            addNames(names, XRBindingOverrides.get(profile).keySet());
        }
        String now = XRBindingOverrides.deleteActive();
        if (now != null && profile != null) {
            addNames(names, XRBindingOverrides.get(profile).keySet());
            xr.applyOverrides(profile, names);
        }
        return now;
    }
}
