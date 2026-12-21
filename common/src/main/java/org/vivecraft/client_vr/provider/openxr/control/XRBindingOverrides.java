package org.vivecraft.client_vr.provider.openxr.control;

import net.minecraft.client.Minecraft;
import org.vivecraft.client_vr.settings.VRSettings;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * QuestCraft: controller bindings the user changed in the bindings screen. <br>
 * The active binding profile is stored in vivecraft-vr-bindings.txt, one action per line: <br>
 * {@code interactionProfile<TAB>key<TAB>path1,path2} (no paths means the action is unbound) <br>
 * keys are action names, {@link #LAYER2} + action name for the bindings while the modifier is held,
 * and {@link #MODIFIER} for the modifier button. <br>
 * Named binding profiles (like "Normal" or "PvP") are kept in vivecraft-vr-bindings/NAME.txt,
 * the name of the active one in vivecraft-vr-bindings-active.txt
 */
public class XRBindingOverrides {

    public static final String LAYER2 = "L2|";
    public static final String MODIFIER = "#modifier";
    public static final String DEFAULT_PROFILE = "Normal";

    private static final Map<String, Map<String, List<String>>> OVERRIDES = new LinkedHashMap<>();
    private static boolean loaded = false;
    private static String activeProfile = DEFAULT_PROFILE;

    private static File getFile() {
        return new File(Minecraft.getInstance().gameDirectory, "vivecraft-vr-bindings.txt");
    }

    private static File getProfileDir() {
        return new File(Minecraft.getInstance().gameDirectory, "vivecraft-vr-bindings");
    }

    private static File getActiveFile() {
        return new File(Minecraft.getInstance().gameDirectory, "vivecraft-vr-bindings-active.txt");
    }

    private static File getProfileFile(String name) {
        return new File(getProfileDir(), name + ".txt");
    }

    public static synchronized void load() {
        loaded = true;
        try {
            File active = getActiveFile();
            if (active.exists()) {
                String name = Files.readString(active.toPath(), StandardCharsets.UTF_8).trim();
                if (!name.isEmpty()) {
                    activeProfile = name;
                }
            }
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to read the active binding profile", e);
        }
        readInto(getFile(), OVERRIDES);
    }

    private static void readInto(File file, Map<String, Map<String, List<String>>> target) {
        target.clear();
        if (!file.exists()) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("# ")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 2) continue;
                List<String> paths = new ArrayList<>();
                if (parts.length > 2 && !parts[2].isBlank()) {
                    paths.addAll(Arrays.asList(parts[2].trim().split(",")));
                }
                target.computeIfAbsent(parts[0].trim(), p -> new LinkedHashMap<>()).put(parts[1].trim(), paths);
            }
        } catch (IOException | RuntimeException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to read {}", file, e);
            target.clear();
        }
    }

    private static void writeTo(File file, Map<String, Map<String, List<String>>> source) {
        StringBuilder sb = new StringBuilder("# Vivecraft VR controller bindings, changed in VR Settings > Controls\n");
        for (var profile : source.entrySet()) {
            for (var action : profile.getValue().entrySet()) {
                sb.append(profile.getKey()).append('\t').append(action.getKey()).append('\t')
                    .append(String.join(",", action.getValue())).append('\n');
            }
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            Files.writeString(file.toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to save VR bindings to {}", file, e);
        }
    }

    public static synchronized void save() {
        if (!loaded) load();
        writeTo(getFile(), OVERRIDES);
        // keep the named copy up to date too
        writeTo(getProfileFile(activeProfile), OVERRIDES);
        try {
            Files.writeString(getActiveFile().toPath(), activeProfile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to save the active binding profile", e);
        }
    }

    /**
     * @return the changed actions of the given interaction profile, key to physical input paths
     */
    public static synchronized Map<String, List<String>> get(String profile) {
        if (!loaded) load();
        return new LinkedHashMap<>(OVERRIDES.getOrDefault(profile, Map.of()));
    }

    public static synchronized List<String> getPaths(String profile, String key) {
        if (!loaded) load();
        Map<String, List<String>> map = OVERRIDES.get(profile);
        return map == null ? null : map.get(key);
    }

    public static synchronized void set(String profile, String key, List<String> paths) {
        if (!loaded) load();
        OVERRIDES.computeIfAbsent(profile, p -> new LinkedHashMap<>()).put(key, new ArrayList<>(paths));
    }

    public static synchronized void remove(String profile, String key) {
        if (!loaded) load();
        Map<String, List<String>> map = OVERRIDES.get(profile);
        if (map != null) {
            map.remove(key);
        }
    }

    public static synchronized void clear(String profile) {
        if (!loaded) load();
        OVERRIDES.remove(profile);
    }

    // binding profiles

    public static synchronized String getActiveProfile() {
        if (!loaded) load();
        return activeProfile;
    }

    /**
     * @return names of all binding profiles, the active one included
     */
    public static synchronized List<String> getProfiles() {
        if (!loaded) load();
        List<String> list = new ArrayList<>();
        File[] files = getProfileDir().listFiles((dir, name) -> name.endsWith(".txt"));
        if (files != null) {
            for (File file : files) {
                list.add(file.getName().substring(0, file.getName().length() - 4));
            }
        }
        if (!list.contains(activeProfile)) {
            list.add(activeProfile);
        }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    /**
     * makes the named profile the active one. Its bindings still need to be applied to the actions
     */
    public static synchronized void switchTo(String name) {
        if (!loaded) load();
        // keep the current one
        writeTo(getProfileFile(activeProfile), OVERRIDES);
        activeProfile = name;
        readInto(getProfileFile(name), OVERRIDES);
        save();
    }

    /**
     * creates a new profile as a copy of the current bindings and makes it the active one
     */
    public static synchronized void create(String name) {
        if (!loaded) load();
        writeTo(getProfileFile(activeProfile), OVERRIDES);
        activeProfile = name;
        save();
    }

    /**
     * deletes the active profile and switches to another one
     *
     * @return the profile that is active now, or null if it is the only one and wasn't deleted
     */
    public static synchronized String deleteActive() {
        if (!loaded) load();
        List<String> profiles = getProfiles();
        if (profiles.size() <= 1) {
            return null;
        }
        String deleted = activeProfile;
        File file = getProfileFile(deleted);
        if (file.exists() && !file.delete()) {
            VRSettings.LOGGER.warn("Vivecraft: could not delete {}", file);
        }
        profiles.remove(deleted);
        activeProfile = profiles.getFirst();
        readInto(getProfileFile(activeProfile), OVERRIDES);
        save();
        return activeProfile;
    }

    /**
     * @return a valid file name for a profile, or null if nothing is left
     */
    public static String cleanName(String name) {
        String clean = name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
        if (clean.length() > 24) {
            clean = clean.substring(0, 24).trim();
        }
        return clean.isEmpty() ? null : clean;
    }
}
