package com.sixeyes.module.modules.render

import com.sixeyes.client.extensions.RENDER
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.other.color.Color4b
import com.sixeyes.client.util.render.Box3DUtil
import com.sixeyes.client.util.render.ProjectedBox
import com.sixeyes.client.util.render.ProjectionUtil
import com.sixeyes.client.util.render.engine.controls.ClientRenderPipeline
import com.sixeyes.client.util.render.engine.controls.MatrixControl
import com.sixeyes.client.util.render.font.Fonts
import com.sixeyes.client.util.sound.ClientSounds
import com.sixeyes.event.events.OverlayRenderEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.entity.*
import sweetie.evaware.flora.api.Commando
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.sqrt

object AdvancedStashFinderModule : Module(
    name = "AdvancedStashFinder",
    category = RENDER,
    description = "Scans chunks for storage clusters, bases and spawners with 3D pillars, alerts, history and webhook",
    subCategory = SubCategory.ESP
) {
    val minStorage by number(
        name = "Min Storage",
        value = 6.0,
        min = 1.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "",
        description = "Minimum storage containers in a chunk to trigger detection"
    )

    val minDistance by number(
        name = "Min Distance",
        value = 1000.0,
        min = 0.0,
        max = 20000.0,
        step = 100.0,
        precision = 0,
        unit = "m",
        description = "Minimum distance from (0, 0) world origin to avoid server spawn"
    )

    val criticalSpawner by boolean(
        name = "Critical Spawner",
        value = true,
        description = "Always alert when a Spawner is found even below storage threshold"
    )

    val chests by boolean("Chests", true, "Count Chests and Trapped Chests")
    val shulkers by boolean("Shulkers", true, "Count Shulker Boxes")
    val barrels by boolean("Barrels", true, "Count Barrels")
    val enderChests by boolean("Ender Chests", true, "Count Ender Chests")
    val hoppers by boolean("Hoppers", true, "Count Hoppers")
    val dispensers by boolean("Dispensers", true, "Count Dispensers and Droppers")
    val furnaces by boolean("Furnaces", true, "Count Furnaces, Smokers and Blast Furnaces")
    val crafters by boolean("Crafters", true, "Count 1.21 Crafters")
    val spawners by boolean("Spawners", true, "Count Monster Spawners")

    val chatAlert by boolean("Chat Alert", true, "Send in-game chat notification with coordinates")
    val soundAlert by boolean("Sound Alert", true, "Play audio notification when a stash is found")
    val renderPillars by boolean("Render Pillars", true, "Draw 3D chunk boundary pillar")
    val renderTags by boolean("Render Tags", true, "Draw 2D screen label showing storage counts and distance")

    val pillarColor by color(
        name = "Pillar Color",
        value = Color4b.fromHex("#FF9100"),
        description = "Color for stash chunk pillars"
    )

    val spawnerColor by color(
        name = "Spawner Color",
        value = Color4b.fromHex("#E040FB"),
        description = "Color for spawner chunk pillars"
    )

    val fillAlpha by number("Fill Alpha", 0.15, 0.0, 1.0, 0.05, 2, "", "Pillar fill opacity")
    val saveRecords by boolean("Save Records", true, "Save found stashes to local JSON ledger")
    val enableWebhook by boolean("Enable Webhook", false, "Send detection summary to Discord webhook")
    val selfPing by boolean("Self Ping", false, "Ping your Discord user ID on find")

    var webhookUrl: String = ""
    var discordId: String = ""

    data class StashRecord(
        val chunkX: Int,
        val chunkZ: Int,
        val totalStorage: Int,
        val spawnerCount: Int,
        val details: Map<String, Int>,
        val timestamp: Long = System.currentTimeMillis()
    )

    private val foundStashes = ConcurrentHashMap<Long, StashRecord>()
    private val processedChunks = HashSet<Long>()
    private var scanTickCounter = 0
    private val cachedBox = ProjectedBox()

    private val webhookExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "sixeyes-stash-webhook").apply { isDaemon = true }
    }
    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build()

    override fun onEnable() {
        super.onEnable()
        foundStashes.clear()
        processedChunks.clear()
        scanTickCounter = 0
        loadWebhookConfig()
    }

    override fun onDisable() {
        super.onDisable()
        foundStashes.clear()
        processedChunks.clear()
    }

    override fun reset() {
        foundStashes.clear()
        processedChunks.clear()
    }

    private fun loadWebhookConfig() {
        try {
            val configDir = FabricLoader.getInstance().configDir.resolve("sixeyes").toFile()
            val file = File(configDir, "stash_webhook.txt")
            if (file.exists()) {
                val lines = file.readLines()
                if (lines.isNotEmpty()) webhookUrl = lines[0].trim()
                if (lines.size > 1) discordId = lines[1].trim()
            }
        } catch (_: Exception) {}
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        safeRun {
            if (++scanTickCounter < 15) return@safeRun
            scanTickCounter = 0

            val level = mc.level ?: return@safeRun
            val player = mc.player ?: return@safeRun
            val playerChunkX = player.blockPosition().x shr 4
            val playerChunkZ = player.blockPosition().z shr 4
            val viewDistance = mc.options.renderDistance().get().coerceAtMost(16)

            for (cx in (playerChunkX - viewDistance)..(playerChunkX + viewDistance)) {
                for (cz in (playerChunkZ - viewDistance)..(playerChunkZ + viewDistance)) {
                    if (!level.hasChunk(cx, cz)) continue
                    val chunkKey = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)
                    if (processedChunks.contains(chunkKey)) continue

                    val centerX = (cx shl 4) + 8
                    val centerZ = (cz shl 4) + 8
                    if (hypot(centerX.toDouble(), centerZ.toDouble()) < minDistance) {
                        processedChunks.add(chunkKey)
                        continue
                    }

                    val chunk = level.getChunk(cx, cz)
                    var chestCount = 0
                    var shulkerCount = 0
                    var barrelCount = 0
                    var enderChestCount = 0
                    var hopperCount = 0
                    var dispenserCount = 0
                    var furnaceCount = 0
                    var crafterCount = 0
                    var spawnerCount = 0

                    for (be in chunk.blockEntities.values) {
                        when (be) {
                            is ChestBlockEntity -> chestCount++
                            is ShulkerBoxBlockEntity -> shulkerCount++
                            is BarrelBlockEntity -> barrelCount++
                            is EnderChestBlockEntity -> enderChestCount++
                            is HopperBlockEntity -> hopperCount++
                            is DispenserBlockEntity -> dispenserCount++
                            is AbstractFurnaceBlockEntity -> furnaceCount++
                            is CrafterBlockEntity -> crafterCount++
                            is SpawnerBlockEntity -> spawnerCount++
                        }
                    }

                    var storageTotal = 0
                    val details = mutableMapOf<String, Int>()
                    if (chests && chestCount > 0) { storageTotal += chestCount; details["Chests"] = chestCount }
                    if (shulkers && shulkerCount > 0) { storageTotal += shulkerCount; details["Shulkers"] = shulkerCount }
                    if (barrels && barrelCount > 0) { storageTotal += barrelCount; details["Barrels"] = barrelCount }
                    if (enderChests && enderChestCount > 0) { storageTotal += enderChestCount; details["EnderChests"] = enderChestCount }
                    if (hoppers && hopperCount > 0) { storageTotal += hopperCount; details["Hoppers"] = hopperCount }
                    if (dispensers && dispenserCount > 0) { storageTotal += dispenserCount; details["Dispensers"] = dispenserCount }
                    if (furnaces && furnaceCount > 0) { storageTotal += furnaceCount; details["Furnaces"] = furnaceCount }
                    if (crafters && crafterCount > 0) { storageTotal += crafterCount; details["Crafters"] = crafterCount }
                    if (spawners && spawnerCount > 0) { details["Spawners"] = spawnerCount }

                    val isCritical = criticalSpawner && spawnerCount > 0
                    if (storageTotal >= minStorage.toInt() || isCritical) {
                        val record = StashRecord(cx, cz, storageTotal, spawnerCount, details)
                        foundStashes[chunkKey] = record
                        notifyStashFound(record, isCritical)
                    }
                    processedChunks.add(chunkKey)
                }
            }
        }
    }

    private fun notifyStashFound(record: StashRecord, isCritical: Boolean) {
        val centerX = (record.chunkX shl 4) + 8
        val centerZ = (record.chunkZ shl 4) + 8
        val player = mc.player

        if (chatAlert && player != null) {
            val type = if (isCritical && record.totalStorage < minStorage.toInt()) "Spawner Base" else "Stash"
            val breakdown = record.details.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            val msg = "§6[StashFinder] §aFound $type §fat §e$centerX, $centerZ §7($breakdown)"
            player.sendSystemMessage(Component.literal(msg))
        }

        if (soundAlert) {
            ClientSounds.playToggle(true)
        }

        if (saveRecords) {
            saveStashToFile(record, centerX, centerZ)
        }

        if (enableWebhook && webhookUrl.isNotBlank()) {
            sendWebhookAsync(record, centerX, centerZ, isCritical)
        }
    }

    private fun saveStashToFile(record: StashRecord, x: Int, z: Int) {
        try {
            val configDir = FabricLoader.getInstance().configDir.resolve("sixeyes").toFile()
            if (!configDir.exists()) configDir.mkdirs()
            val file = File(configDir, "stashes.json")
            val detailsJson = record.details.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
            val entryJson = "{\"x\":$x,\"z\":$z,\"storage\":${record.totalStorage},\"spawners\":${record.spawnerCount},\"details\":{$detailsJson},\"time\":${record.timestamp}}\n"
            file.appendText(entryJson)
        } catch (_: Exception) {}
    }

    private fun sendWebhookAsync(record: StashRecord, x: Int, z: Int, isCritical: Boolean) {
        val url = webhookUrl.trim()
        if (url.isBlank()) return

        webhookExecutor.submit {
            try {
                val title = if (isCritical && record.totalStorage < minStorage.toInt()) "Spawner Base Detected" else "Stash Detected"
                val mention = if (selfPing && discordId.isNotBlank()) "<@${discordId.trim()}> " else ""
                val breakdown = record.details.entries.joinToString("\\n") { "• ${it.key}: ${it.value}" }
                val colorDec = if (isCritical) 14704891 else 16748800

                val payload = """
                    {
                      "content": "${mention}**$title** at X: $x, Z: $z!",
                      "embeds": [{
                        "title": "$title",
                        "color": $colorDec,
                        "fields": [
                          {"name": "Coordinates", "value": "X: $x, Z: $z", "inline": true},
                          {"name": "Total Storage", "value": "${record.totalStorage}", "inline": true},
                          {"name": "Spawners", "value": "${record.spawnerCount}", "inline": true},
                          {"name": "Breakdown", "value": "$breakdown", "inline": false}
                        ]
                      }]
                    }
                """.trimIndent()

                val request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build()
                httpClient.send(request, HttpResponse.BodyHandlers.discarding())
            } catch (_: Exception) {}
        }
    }

    @Commando
    fun onRenderOverlay(event: OverlayRenderEvent) {
        safeRun {
            if (foundStashes.isEmpty()) return@safeRun
            val camera = mc.gameRenderer.mainCamera()
            if (!camera.isInitialized) return@safeRun
            val camPos = camera.position()
            val matrix = MatrixControl.matrix4fStack

            for (stash in foundStashes.values) {
                val minX = (stash.chunkX shl 4).toDouble()
                val maxX = minX + 16.0
                val minZ = (stash.chunkZ shl 4).toDouble()
                val maxZ = minZ + 16.0
                val minY = -64.0
                val maxY = 320.0

                val centerX = minX + 8.0
                val centerZ = minZ + 8.0
                val dx = centerX - camPos.x
                val dz = centerZ - camPos.z
                val dist = sqrt(dx * dx + dz * dz)

                val color = if (stash.spawnerCount > 0 && stash.totalStorage < minStorage.toInt()) spawnerColor else pillarColor

                if (renderPillars) {
                    if (Box3DUtil.project(cachedBox, minX, minY, minZ, maxX, maxY, maxZ)) {
                        Box3DUtil.drawBox(
                            matrix = matrix,
                            box = cachedBox,
                            minX = minX, minY = minY, minZ = minZ,
                            maxX = maxX, maxY = maxY, maxZ = maxZ,
                            camX = camPos.x, camY = camPos.y, camZ = camPos.z,
                            color = color,
                            fill = true,
                            fillAlpha = (fillAlpha * 255).toInt().coerceIn(0, 255),
                            shading = true,
                            outline = true,
                            glow = false,
                            thickness = 1.5f,
                            pipeline = ClientRenderPipeline.HUD_RECT
                        )
                    }
                }

                if (renderTags) {
                    val tagY = camPos.y.coerceIn(-50.0, 200.0)
                    val screen = ProjectionUtil.worldToScreen(centerX, tagY, centerZ)
                    if (screen != null) {
                        val label = if (stash.spawnerCount > 0 && stash.totalStorage == 0) {
                            "Spawner [${stash.spawnerCount}] (${dist.toInt()}m)"
                        } else {
                            "Stash [${stash.totalStorage}] (${dist.toInt()}m)"
                        }
                        Fonts.google_sans_medium.drawCenteredString(
                            matrix = matrix,
                            text = label,
                            centerX = screen.x,
                            y = screen.y - 6f,
                            size = 8.0f,
                            color = color,
                            shadow = true,
                            pipeline = ClientRenderPipeline.HUD_TEXT
                        )
                    }
                }
            }
        }
    }
}
