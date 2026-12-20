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
 * Stored per interaction profile in vivecraft-vr-bindings.txt, one action per line: <br>
 * {@code profile<TAB>actionName<TAB>path1,path2} (no paths means the action is unbound)
 */
public class XRBindingOverrides {

    private static final Map<String, Map<String, List<String>>> OVERRIDES = new LinkedHashMap<>();
    private static boolean loaded = false;

    private static File getFile() {
        return new File(Minecraft.getInstance().gameDirectory, "vivecraft-vr-bindings.txt");
    }

    public static synchronized void load() {
        OVERRIDES.clear();
        loaded = true;
        File file = getFile();
        if (!file.exists()) {
            return;
        }
        try {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 2) continue;
                List<String> paths = new ArrayList<>();
                if (parts.length > 2 && !parts[2].isBlank()) {
                    paths.addAll(Arrays.asList(parts[2].trim().split(",")));
                }
                OVERRIDES.computeIfAbsent(parts[0].trim(), p -> new LinkedHashMap<>()).put(parts[1].trim(), paths);
            }
            VRSettings.LOGGER.info("Vivecraft: loaded {} custom VR binding profiles", OVERRIDES.size());
        } catch (IOException | RuntimeException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to read {}", file, e);
            OVERRIDES.clear();
        }
    }

    public static synchronized void save() {
        StringBuilder sb = new StringBuilder("# Vivecraft VR controller bindings, changed in VR Settings > Controls\n");
        for (var profile : OVERRIDES.entrySet()) {
            for (var action : profile.getValue().entrySet()) {
                sb.append(profile.getKey()).append('\t').append(action.getKey()).append('\t')
                    .append(String.join(",", action.getValue())).append('\n');
            }
        }
        try {
            Files.writeString(getFile().toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to save VR bindings", e);
        }
    }

    /**
     * @return the changed actions of the given profile, action name to physical input paths
     */
    public static synchronized Map<String, List<String>> get(String profile) {
        if (!loaded) load();
        return new LinkedHashMap<>(OVERRIDES.getOrDefault(profile, Map.of()));
    }

    public static synchronized void set(String profile, String actionName, List<String> paths) {
        if (!loaded) load();
        OVERRIDES.computeIfAbsent(profile, p -> new LinkedHashMap<>()).put(actionName, new ArrayList<>(paths));
    }

    public static synchronized void remove(String profile, String actionName) {
        if (!loaded) load();
        Map<String, List<String>> map = OVERRIDES.get(profile);
        if (map != null) {
            map.remove(actionName);
        }
    }

    public static synchronized void clear(String profile) {
        if (!loaded) load();
        OVERRIDES.remove(profile);
    }
}
