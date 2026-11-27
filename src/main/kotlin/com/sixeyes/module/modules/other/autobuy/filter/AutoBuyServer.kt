package com.sixeyes.module.modules.other.autobuy.filter

import java.util.Locale

enum class AutoBuyServer(val displayName: String) {
    AUTO("Auto"),
    FUNTIME("FunTime"),
    HOLYWORLD("HolyWorld"),
    FILLCUBE("FillCube"),
    REALLYWORLD("ReallyWorld"),
    SPOOKYTIME("SpookyTime");

    override fun toString(): String = displayName

    companion object {
        fun fromString(name: String): AutoBuyServer {
            val clean = name.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.name.lowercase(Locale.ROOT) == clean || it.displayName.lowercase(Locale.ROOT) == clean }
                ?: AUTO
        }
    }
}
