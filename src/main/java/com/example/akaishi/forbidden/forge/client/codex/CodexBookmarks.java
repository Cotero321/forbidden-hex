package com.example.akaishi.forbidden.forge.client.codex;

import com.example.akaishi.forbidden.forge.client.codex.CodexReadingCatalog.Target;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Personal reading positions, keyed by save or server. Knowledge is always checked by the reading catalog. */
final class CodexBookmarks {
    enum Change { ADDED, REMOVED, FAILED }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static WeakReference<LocalPlayer> reader = new WeakReference<>(null);
    private static Path file;
    private static List<Target> marks = List.of();
    private static boolean loadFailed;

    private CodexBookmarks() {}

    static List<Target> list() {
        selectReader();
        return marks;
    }

    static boolean contains(Target target) {
        return target != null && list().contains(target);
    }

    static boolean failedToLoad() {
        selectReader();
        return loadFailed;
    }

    static Change toggle(Target target) {
        selectReader();
        if (file == null || target == null || CodexReadingCatalog.resolve(target) == null) return Change.FAILED;
        try {
            // Re-read on edit: preserve the old file if it became unreadable, and allow a repaired file to recover.
            var updated = new ArrayList<>(read(file));
            loadFailed = false;
            boolean remove = updated.remove(target);
            if (!remove) updated.add(0, target);
            write(file, updated);
            marks = List.copyOf(updated);
            return remove ? Change.REMOVED : Change.ADDED;
        } catch (IOException | JsonParseException exception) {
            LOGGER.warn("Could not update codex bookmarks at {}", file, exception);
            return Change.FAILED;
        }
    }

    private static void selectReader() {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (player != null && player == reader.get() && file != null) return;
        reader = new WeakReference<>(player);
        file = player == null ? null : fileFor(client, player);
        marks = List.of();
        loadFailed = false;
        if (file == null) return;
        try {
            marks = read(file);
        } catch (IOException | JsonParseException exception) {
            loadFailed = true;
            LOGGER.warn("Could not read codex bookmarks at {}", file, exception);
        }
    }

    private static Path fileFor(Minecraft client, LocalPlayer player) {
        String filename = player.getUUID() + ".json";
        var integratedServer = client.getSingleplayerServer();
        if (integratedServer != null) {
            return integratedServer.getWorldPath(LevelResource.ROOT).resolve("data/forbidden_hex/bookmarks").resolve(filename);
        }
        ServerData server = client.getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank()) return null;
        ServerAddress address = ServerAddress.parseString(server.ip);
        // Brackets disambiguate IPv6 and an explicit port normalizes addresses using the default port.
        String endpoint = "[" + address.getHost().toLowerCase(Locale.ROOT) + "]:" + address.getPort();
        UUID serverKey = UUID.nameUUIDFromBytes(endpoint.getBytes(StandardCharsets.UTF_8));
        return client.gameDirectory.toPath().resolve("forbidden_hex/bookmarks").resolve(serverKey.toString()).resolve(filename);
    }

    private static List<Target> read(Path path) throws IOException {
        try (Reader input = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonArray saved = GSON.fromJson(input, JsonArray.class);
            if (saved == null) throw new IOException("Missing bookmark list");
            var entries = new LinkedHashSet<Target>();
            for (JsonElement element : saved) {
                JsonObject entry = GsonHelper.convertToJsonObject(element, "bookmark");
                ResourceLocation id = ResourceLocation.tryParse(GsonHelper.getAsString(entry, "chapter"));
                String anchor = GsonHelper.getAsString(entry, "anchor");
                int spread = GsonHelper.getAsInt(entry, "spread");
                if (id == null || anchor.isEmpty() || spread < 0) throw new IOException("Invalid bookmark");
                entries.add(new Target(id, anchor, spread));
            }
            return List.copyOf(entries);
        } catch (NoSuchFileException absent) {
            return List.of();
        }
    }

    private static void write(Path path, List<Target> updated) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "bookmarks-", ".tmp");
        try {
            try (Writer output = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                JsonArray saved = new JsonArray();
                for (Target target : updated) {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("chapter", target.chapter().toString());
                    entry.addProperty("anchor", target.anchor());
                    entry.addProperty("spread", target.spread());
                    saved.add(entry);
                }
                GSON.toJson(saved, output);
            }
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
