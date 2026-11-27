package com.sixeyes.client.friend

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.interfaces.ILoadable
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object FriendManager : ILoadable {
    private val friends = LinkedHashSet<String>()
    private val configFile = File(mc.gameDirectory, "config/sixeyes/friends.json")
    private val gson = GsonBuilder().setPrettyPrinting().create()

    override fun load() {
        if (!configFile.exists()) return
        try {
            val json = Files.readString(configFile.toPath())
            val list: List<String>? = gson.fromJson(json, object : TypeToken<List<String>>() {}.type)
            if (list != null) {
                friends.clear()
                friends.addAll(list)
            }
        } catch (e: Exception) {
            // Ignored
        }
    }

    fun save() {
        try {
            configFile.parentFile?.mkdirs()
            val tempFile = File(configFile.parentFile, "friends.json.tmp")
            Files.writeString(tempFile.toPath(), gson.toJson(friends.toList()))
            try {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                Files.move(tempFile.toPath(), configFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (e: Exception) {
            try {
                Files.writeString(configFile.toPath(), gson.toJson(friends.toList()))
            } catch (ignored: Exception) {}
        }
    }

    fun addFriend(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        if (isFriend(trimmed)) return false
        val added = friends.add(trimmed)
        if (added) save()
        return added
    }

    fun removeFriend(name: String): Boolean {
        val trimmed = name.trim()
        val found = friends.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: return false
        val removed = friends.remove(found)
        if (removed) save()
        return removed
    }

    fun isFriend(name: String?): Boolean {
        if (name == null || name.isBlank()) return false
        return friends.any { it.equals(name.trim(), ignoreCase = true) }
    }

    fun isFriend(entity: Entity?): Boolean {
        if (entity == null || entity !is Player) return false
        val profileName = entity.gameProfile.name
        if (!profileName.isNullOrBlank() && isFriend(profileName)) return true
        val displayName = entity.name.string
        return isFriend(displayName)
    }

    fun getFriends(): Set<String> = java.util.Collections.unmodifiableSet(friends)

    fun clear(): Int {
        val count = friends.size
        friends.clear()
        save()
        return count
    }
}
