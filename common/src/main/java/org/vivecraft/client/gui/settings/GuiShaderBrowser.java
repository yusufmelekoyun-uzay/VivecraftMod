package org.vivecraft.client.gui.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.vivecraft.client.gui.framework.screens.GuiListScreen;
import org.vivecraft.client.gui.framework.widgets.SettingsList;
import org.vivecraft.client_vr.settings.VRSettings;
import org.vivecraft.mod_compat_vr.iris.IrisHelper;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * QuestCraft: searches shader packs on Modrinth and downloads them into the shaderpacks folder, for Iris
 */
public class GuiShaderBrowser extends GuiListScreen {

    private static final String USER_AGENT = "yusufmelekoyun-uzay/QuestCraft-26.2 (VR launcher for Quest)";
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(15))
        .build();

    private record Hit(String id, String slug, String title, String description, long downloads) {}

    private String query = "";
    private final List<Hit> hits = new ArrayList<>();
    private final Set<String> downloading = new HashSet<>();
    private Component status;
    private boolean searching;

    public GuiShaderBrowser(Screen lastScreen) {
        super(Component.translatable("vivecraft.options.screen.shaders"), lastScreen);
        this.searchable = true;
        this.search();
    }

    private static File shaderDir() {
        File dir = new File(Minecraft.getInstance().gameDirectory, "shaderpacks");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * downloaded packs, slug to file name, so they can be shown as installed and deleted again
     */
    private static File indexFile() {
        return new File(shaderDir(), ".questcraft-shaders.txt");
    }

    private static Map<String, String> readIndex() {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            if (indexFile().exists()) {
                for (String line : Files.readAllLines(indexFile().toPath(), StandardCharsets.UTF_8)) {
                    String[] parts = line.split("\t");
                    if (parts.length == 2 && new File(shaderDir(), parts[1]).exists()) {
                        map.put(parts[0], parts[1]);
                    }
                }
            }
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to read the shader index", e);
        }
        return map;
    }

    private static void writeIndex(Map<String, String> map) {
        StringBuilder sb = new StringBuilder();
        map.forEach((slug, file) -> sb.append(slug).append('\t').append(file).append('\n'));
        try {
            Files.writeString(indexFile().toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to write the shader index", e);
        }
    }

    private static HttpRequest request(String url) {
        return HttpRequest.newBuilder(URI.create(url))
            .header("User-Agent", USER_AGENT)
            .timeout(Duration.ofSeconds(30))
            .build();
    }

    private void search() {
        if (this.searching) return;
        this.searching = true;
        this.status = Component.translatable("vivecraft.options.shaders.searching").withStyle(ChatFormatting.GRAY);
        String facets = "[[\"project_type:shader\"],[\"categories:iris\"]]";
        String url = "https://api.modrinth.com/v2/search?limit=30&index=" +
            (this.query.isBlank() ? "downloads" : "relevance") +
            "&query=" + URLEncoder.encode(this.query.trim(), StandardCharsets.UTF_8) +
            "&facets=" + URLEncoder.encode(facets, StandardCharsets.UTF_8);
        HTTP.sendAsync(request(url), HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            List<Hit> found = new ArrayList<>();
            Component message = null;
            if (error != null || response.statusCode() != 200) {
                VRSettings.LOGGER.error("Vivecraft: shader search failed: {}",
                    error != null ? error.toString() : response.statusCode());
                message = Component.translatable("vivecraft.options.shaders.error").withStyle(ChatFormatting.RED);
            } else {
                try {
                    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                    for (JsonElement element : json.getAsJsonArray("hits")) {
                        JsonObject hit = element.getAsJsonObject();
                        found.add(new Hit(hit.get("project_id").getAsString(), hit.get("slug").getAsString(),
                            hit.get("title").getAsString(),
                            hit.has("description") ? hit.get("description").getAsString() : "",
                            hit.has("downloads") ? hit.get("downloads").getAsLong() : 0L));
                    }
                    if (found.isEmpty()) {
                        message = Component.translatable("vivecraft.options.shaders.nothing")
                            .withStyle(ChatFormatting.YELLOW);
                    }
                } catch (RuntimeException e) {
                    VRSettings.LOGGER.error("Vivecraft: bad shader search answer", e);
                    message = Component.translatable("vivecraft.options.shaders.error")
                        .withStyle(ChatFormatting.RED);
                }
            }
            Component finalMessage = message;
            Minecraft.getInstance().execute(() -> {
                this.searching = false;
                this.hits.clear();
                this.hits.addAll(found);
                this.status = finalMessage;
                this.reinit = true;
            });
        });
    }

    private void download(Hit hit) {
        if (!this.downloading.add(hit.slug())) return;
        this.reinit = true;
        String url = "https://api.modrinth.com/v2/project/" + hit.id() + "/version?loaders=" +
            URLEncoder.encode("[\"iris\"]", StandardCharsets.UTF_8);
        HTTP.sendAsync(request(url), HttpResponse.BodyHandlers.ofString()).thenCompose(response -> {
            if (response.statusCode() != 200) {
                throw new IllegalStateException("versions: " + response.statusCode());
            }
            JsonArray versions = JsonParser.parseString(response.body()).getAsJsonArray();
            if (versions.isEmpty()) {
                throw new IllegalStateException("no iris version");
            }
            // newest first; the primary file, or the first one
            JsonArray files = versions.get(0).getAsJsonObject().getAsJsonArray("files");
            JsonObject file = files.get(0).getAsJsonObject();
            for (JsonElement element : files) {
                if (element.getAsJsonObject().has("primary") &&
                    element.getAsJsonObject().get("primary").getAsBoolean())
                {
                    file = element.getAsJsonObject();
                }
            }
            String fileName = new File(file.get("filename").getAsString()).getName();
            Path target = new File(shaderDir(), fileName).toPath();
            Path temp = new File(shaderDir(), fileName + ".part").toPath();
            return HTTP.sendAsync(request(file.get("url").getAsString()), HttpResponse.BodyHandlers.ofFile(temp))
                .thenApply(fileResponse -> {
                    try {
                        if (fileResponse.statusCode() != 200) {
                            Files.deleteIfExists(temp);
                            throw new IllegalStateException("download: " + fileResponse.statusCode());
                        }
                        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                    return fileName;
                });
        }).whenComplete((fileName, error) -> Minecraft.getInstance().execute(() -> {
            this.downloading.remove(hit.slug());
            if (error != null) {
                VRSettings.LOGGER.error("Vivecraft: shader download failed", error);
                this.status = Component.translatable("vivecraft.options.shaders.downloadfailed", hit.title())
                    .withStyle(ChatFormatting.RED);
            } else {
                Map<String, String> index = readIndex();
                index.put(hit.slug(), fileName);
                writeIndex(index);
                this.status = Component.translatable("vivecraft.options.shaders.downloaded", hit.title())
                    .withStyle(ChatFormatting.GREEN);
            }
            this.reinit = true;
        }));
    }

    private void delete(Hit hit, String fileName) {
        try {
            Files.deleteIfExists(new File(shaderDir(), fileName).toPath());
        } catch (IOException e) {
            VRSettings.LOGGER.error("Vivecraft: failed to delete {}", fileName, e);
        }
        Map<String, String> index = readIndex();
        index.remove(hit.slug());
        writeIndex(index);
        this.status = Component.translatable("vivecraft.options.shaders.deleted", hit.title())
            .withStyle(ChatFormatting.GREEN);
        this.reinit = true;
    }

    @Override
    protected void init() {
        super.init();
        if (this.searchBox != null) {
            // searches on Modrinth instead of filtering the list
            this.searchBox.setResponder(text -> this.query = text);
            this.searchBox.setValue(this.query);
            this.searchBox.setHint(Component.translatable("vivecraft.options.shaders.searchhint")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    @Override
    protected List<SettingsList.BaseEntry> getEntries() {
        List<SettingsList.BaseEntry> list = new LinkedList<>();
        if (IrisHelper.isLoaded()) {
            list.add(new SettingsList.CategoryEntry(
                Component.translatable("vivecraft.options.shaders.iris").withStyle(ChatFormatting.GREEN)));
        } else {
            list.add(new SettingsList.CategoryEntry(
                Component.translatable("vivecraft.options.shaders.noiris").withStyle(ChatFormatting.RED)));
            list.add(new SettingsList.CategoryEntry(
                Component.translatable("vivecraft.options.shaders.noiris2").withStyle(ChatFormatting.RED)));
        }
        list.add(new SettingsList.CategoryEntry(
            Component.translatable("vivecraft.options.shaders.warning").withStyle(ChatFormatting.GOLD)));
        if (this.status != null) {
            list.add(new SettingsList.CategoryEntry(this.status));
        }

        Map<String, String> index = readIndex();
        for (Hit hit : this.hits) {
            String installed = index.get(hit.slug());
            Button button;
            if (this.downloading.contains(hit.slug())) {
                button = Button.builder(Component.translatable("vivecraft.options.shaders.downloading")
                    .withStyle(ChatFormatting.YELLOW), b -> {}).size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20)
                    .build();
                button.active = false;
            } else if (installed != null) {
                button = Button.builder(Component.translatable("vivecraft.options.shaders.installed")
                        .withStyle(ChatFormatting.GREEN), b -> this.delete(hit, installed))
                    .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20).build();
            } else {
                button = Button.builder(Component.translatable("vivecraft.options.shaders.download"),
                        b -> this.download(hit))
                    .size(SettingsList.WidgetEntry.VALUE_BUTTON_WIDTH, 20).build();
            }
            String tooltip = hit.description() + "\n" + Component.translatable("vivecraft.options.shaders.downloads",
                String.format("%,d", hit.downloads())).getString() +
                (installed != null ? "\n" + Component.translatable("vivecraft.options.shaders.clicktodelete")
                    .getString() : "");
            list.add(new SettingsList.WidgetEntry(Component.literal(hit.title()), button, () -> tooltip));
        }
        return list;
    }

    @Override
    protected void addLowerButtons(int top) {
        this.addRenderableWidget(Button.builder(Component.translatable("vivecraft.options.shaders.search"),
            b -> this.search()).bounds(this.width / 2 - 155, top, 100, 20).build());
        Button irisButton = Button.builder(Component.translatable("vivecraft.options.shaders.irismenu"), b -> {
            try {
                Screen screen = (Screen) Class.forName("net.irisshaders.iris.gui.screen.ShaderPackScreen")
                    .getConstructor(Screen.class).newInstance(this);
                this.minecraft.gui.setScreen(screen);
            } catch (ReflectiveOperationException | RuntimeException e) {
                VRSettings.LOGGER.error("Vivecraft: could not open the Iris shader screen", e);
                this.status = Component.translatable("vivecraft.options.shaders.noiris")
                    .withStyle(ChatFormatting.RED);
                this.reinit = true;
            }
        }).bounds(this.width / 2 - 50, top, 100, 20).build();
        irisButton.active = IrisHelper.isLoaded();
        this.addRenderableWidget(irisButton);
        this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose())
            .bounds(this.width / 2 + 55, top, 100, 20).build());
    }
}
