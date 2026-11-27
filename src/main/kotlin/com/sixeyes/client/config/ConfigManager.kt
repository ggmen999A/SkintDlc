package com.sixeyes.client.config

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sixeyes.client.command.CommandManager
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.gui.material.M3Theme
import com.sixeyes.client.gui.material.toHex
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.module.ModuleManager
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

object ConfigManager {
    private const val BINDS_FILE = "server-binds"
    private const val DEFAULT_PROFILE = "default"

    /** Debounce window for the automatic save, in milliseconds. */
    private const val AUTOSAVE_DELAY_MS = 1000L

    private val gson = GsonBuilder().setPrettyPrinting().create()

    /** Profile currently in use - every automatic save goes into this file. */
    var activeProfile: String = DEFAULT_PROFILE
        private set

    /** Server address (lowercased) or "singleplayer" -> profile name. */
    private val serverBinds = LinkedHashMap<String, String>()

    /** True while a config is being applied - suppresses dirty marking and notifications. */
    var isLoading: Boolean = false
        private set

    // Debounced autosave state (only touched from the client thread)
    private var dirty = false
    private var lastChangeMs = 0L

    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        val thread = Thread(runnable, "Skint-ConfigIO")
        thread.isDaemon = true
        thread
    }

    val configDirectory: File
        get() {
            val dir = File(mc.gameDirectory, "sixeyes/configs")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }

    /**
     * Loads server bindings and the base profile, then registers the
     * autosave and server-switch hooks. Call once from the mod initializer.
     */
    fun init() {
        loadBinds()

        ClientTickEvents.END_CLIENT_TICK.register(
            ClientTickEvents.EndTick { saveIfDue() }
        )

        ClientPlayConnectionEvents.JOIN.register(
            ClientPlayConnectionEvents.Join { _, _, _ ->
                ModuleManager.onWorldChange()
                onServerJoin()
            }
        )

        ClientPlayConnectionEvents.DISCONNECT.register(
            ClientPlayConnectionEvents.Disconnect { _, _ ->
                ModuleManager.onWorldChange()
                onServerLeave()
            }
        )

        loadConfig(DEFAULT_PROFILE)
    }

    /**
     * Marks the current state as changed. It is written to the active
     * profile automatically (debounced) on the next client ticks, so
     * toggles and setting changes survive crashes.
     */
    fun markDirty() {
        if (isLoading) return
        dirty = true
        lastChangeMs = System.currentTimeMillis()
    }

    private fun saveIfDue() {
        if (!dirty) return
        if (System.currentTimeMillis() - lastChangeMs < AUTOSAVE_DELAY_MS) return
        dirty = false
        saveConfigAsync(activeProfile)
    }

    /** Flushes the current state into the active profile. Used on shutdown. */
    fun shutdownSave() {
        dirty = false
        saveConfigSync(activeProfile)
    }

    // ------------------------------------------------------------------
    // Server-bound profiles
    // ------------------------------------------------------------------

    /**
     * Identifier of the server/world the client is currently on
     * ("singleplayer" or the server address), or null when not connected.
     */
    fun currentServerKey(): String? {
        return try {
            if (mc.hasSingleplayerServer()) "singleplayer"
            else mc.getCurrentServer()?.ip?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    val serverBindings: Map<String, String>
        get() = serverBinds

    /** Binds the server/world the client is currently on to [profile].
     *  The profile file must already exist. */
    fun bindCurrentServer(profile: String): Boolean {
        val key = currentServerKey() ?: return false
        val safe = sanitizeName(profile)
        if (!File(configDirectory, "$safe.json").exists()) return false
        serverBinds[key] = safe
        saveBinds()
        return true
    }

    /** Removes the binding of the current server/world.
     *  Returns the profile that was bound, or null if there was none. */
    fun unbindCurrentServer(): String? {
        val key = currentServerKey() ?: return null
        val removed = serverBinds.remove(key) ?: return null
        saveBinds()
        return removed
    }

    private fun onServerJoin() {
        val key = currentServerKey() ?: return
        val bound = serverBinds[key] ?: return // no binding - keep current state
        if (bound == activeProfile) return

        // Flush the previous profile before switching.
        dirty = false
        saveConfig(activeProfile)
        if (loadConfig(bound, activate = true)) {
            ChatUtil.info("Server profile '§d$bound§b' loaded for §7$key")
        }
    }

    private fun onServerLeave() {
        // Flush the server profile, then fall back to the default one.
        dirty = false
        saveConfig(activeProfile)
        if (activeProfile != DEFAULT_PROFILE) {
            if (!loadConfig(DEFAULT_PROFILE, activate = true)) {
                activeProfile = DEFAULT_PROFILE
            }
        }
    }

    private fun bindsFile(): File = File(configDirectory, "$BINDS_FILE.json")

    private fun loadBinds() {
        serverBinds.clear()
        val file = bindsFile()
        if (!file.exists()) return
        try {
            val root = JsonParser.parseString(file.readText()).asJsonObject
            for ((key, value) in root.entrySet()) {
                if (value.isJsonPrimitive) {
                    serverBinds[key.lowercase()] = value.asString
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun atomicWrite(file: File, content: String) {
        file.parentFile?.mkdirs()
        val tempFile = File(file.parentFile, "${file.name}.tmp")
        Files.writeString(tempFile.toPath(), content)
        try {
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun saveBinds() {
        try {
            val root = JsonObject()
            root.addProperty("version", 1)
            for ((key, value) in serverBinds) {
                root.addProperty(key, value)
            }
            atomicWrite(bindsFile(), gson.toJson(root))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // ------------------------------------------------------------------
    // Preset files
    // ------------------------------------------------------------------

    fun serializeCurrentState(): JsonObject {
        val root = JsonObject()
        root.addProperty("version", 1)
        root.addProperty("prefix", CommandManager.prefix)
        root.addProperty("theme", M3Theme.activePresetName ?: "Custom")
        root.addProperty("themePrimary", M3Theme.currentPrimary.toHex())
        root.addProperty("themeSecondary", M3Theme.currentSecondary.toHex())
        root.addProperty("themeStyle", M3Theme.backgroundStyle.name)
        root.addProperty("themeRainbow", M3Theme.isRainbow)

        val modulesObj = JsonObject()
        for (module in ModuleManager.modules) {
            val modObj = JsonObject()
            modObj.addProperty("enabled", module.isEnabled())
            modObj.addProperty("key", module.key)
            modObj.addProperty("expanded", module.isExpanded)

            val settingsObj = JsonObject()
            for (setting in module.settings) {
                settingsObj.add(setting.name, setting.serialize())
            }
            modObj.add("settings", settingsObj)

            modulesObj.add(module.name, modObj)
        }

        root.add("modules", modulesObj)
        return root
    }

    fun saveConfig(name: String = DEFAULT_PROFILE, activate: Boolean = false): Boolean =
        saveConfigSync(name, activate)

    fun saveConfigSync(name: String = DEFAULT_PROFILE, activate: Boolean = false): Boolean {
        return try {
            val safe = sanitizeName(name)
            val file = File(configDirectory, "$safe.json")
            val root = serializeCurrentState()
            atomicWrite(file, gson.toJson(root))
            if (activate) {
                activeProfile = safe
                dirty = false
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun saveConfigAsync(name: String = DEFAULT_PROFILE, activate: Boolean = false) {
        try {
            val safe = sanitizeName(name)
            val file = File(configDirectory, "$safe.json")
            // Snapshot on caller thread to prevent concurrent modification
            val root = serializeCurrentState()
            val json = gson.toJson(root)
            if (activate) {
                activeProfile = safe
                dirty = false
            }
            ioExecutor.execute {
                try {
                    atomicWrite(file, json)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun loadConfig(name: String = DEFAULT_PROFILE, activate: Boolean = false): Boolean {
        val safe = sanitizeName(name)
        return try {
            val file = File(configDirectory, "$safe.json")
            if (!file.exists()) return false

            val root = JsonParser.parseString(file.readText()).asJsonObject

            isLoading = true
            try {
                if (root.has("prefix")) {
                    CommandManager.prefix = root.get("prefix").asString
                }
                if (root.has("theme")) {
                    val themeName = root.get("theme").asString
                    val styleStr = if (root.has("themeStyle")) root.get("themeStyle").asString else "DARK"
                    val style = runCatching { M3Theme.BackgroundStyle.valueOf(styleStr) }.getOrDefault(M3Theme.BackgroundStyle.DARK)
                    M3Theme.backgroundStyle = style
                    if (root.has("themeRainbow")) {
                        M3Theme.isRainbow = root.get("themeRainbow").asBoolean
                    }
                    if (root.has("themePrimary")) {
                        val primHex = root.get("themePrimary").asString
                        val secHex = if (root.has("themeSecondary")) root.get("themeSecondary").asString else null
                        val prim = runCatching { Color4b.fromHex(primHex) }.getOrNull()
                        val sec = secHex?.let { runCatching { Color4b.fromHex(it) }.getOrNull() }
                        if (prim != null) {
                            if (themeName.equals("Custom", ignoreCase = true) || M3Theme.getByName(themeName).name != themeName) {
                                M3Theme.setCustomColors(prim, sec, style)
                            } else {
                                M3Theme.setPreset(themeName)
                                M3Theme.backgroundStyle = style
                            }
                        } else {
                            M3Theme.setTheme(themeName)
                        }
                    } else {
                        M3Theme.setTheme(themeName)
                    }
                }

                val modulesObj = root.getAsJsonObject("modules") ?: return false

                for (module in ModuleManager.modules) {
                    val modObj = modulesObj.getAsJsonObject(module.name) ?: continue

                    if (modObj.has("enabled")) {
                        module.setEnabled(modObj.get("enabled").asBoolean)
                    }
                    if (modObj.has("key")) {
                        module.key = modObj.get("key").asInt
                    }
                    if (modObj.has("expanded")) {
                        module.isExpanded = modObj.get("expanded").asBoolean
                    }

                    val settingsObj = modObj.getAsJsonObject("settings") ?: continue
                    for (setting in module.settings) {
                        val settingElement = settingsObj.get(setting.name) ?: continue
                        setting.deserialize(settingElement)
                    }
                }
            } finally {
                isLoading = false
            }

            if (activate) {
                activeProfile = safe
            }
            dirty = false
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun deleteConfig(name: String): Boolean {
        val file = File(configDirectory, "${sanitizeName(name)}.json")
        return if (file.exists()) {
            file.delete()
        } else false
    }

    /** Deletes every preset file **and** the server bindings. */
    fun clearConfigs(): Int {
        val files = configDirectory.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return 0
        var count = 0
        for (file in files) {
            if (file.delete()) count++
        }
        serverBinds.clear()
        return count
    }

    fun listConfigs(): List<String> {
        val files = configDirectory.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return emptyList()
        return files
            .filter { it.nameWithoutExtension != BINDS_FILE }
            .map { it.nameWithoutExtension }
    }

    fun openDirectory(): Boolean {
        return try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.OPEN)) {
                java.awt.Desktop.getDesktop().open(configDirectory)
                true
            } else {
                openDirectoryFallback()
            }
        } catch (_: Exception) {
            openDirectoryFallback()
        }
    }

    private fun openDirectoryFallback(): Boolean {
        return try {
            val os = System.getProperty("os.name", "").lowercase()
            val path = configDirectory.absolutePath
            when {
                os.contains("win") -> ProcessBuilder("explorer.exe", path).start()
                os.contains("mac") -> ProcessBuilder("open", path).start()
                else -> ProcessBuilder("xdg-open", path).start()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Keeps profile names file-system safe (no path traversal / weird chars). */
    private fun sanitizeName(name: String): String {
        val cleaned = name.trim().replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        return cleaned.ifEmpty { DEFAULT_PROFILE }
    }
}
