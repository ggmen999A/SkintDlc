package com.sixeyes.module.modules.other.autobuy.safety

import com.sixeyes.module.modules.other.AuctionHelperModule
import java.util.Locale

object CaptchaGuard {

    @Volatile
    var isAlarmTriggered: Boolean = false
        private set

    private val CAPTCHA_SCREEN_KEYWORDS = listOf(
        "капч",
        "проверк",
        "выберите",
        "нажмите на",
        "captcha",
        "security",
        "bot check",
        "антибот"
    )

    private val CAPTCHA_CHAT_KEYWORDS = listOf(
        "введите капч",
        "введите код",
        "решите пример",
        "проверка на бота",
        "type the captcha"
    )

    fun checkScreen(rawTitle: String): Boolean {
        val clean = AuctionHelperModule.stripFormatting(rawTitle).lowercase(Locale.ROOT).trim()
        val detected = CAPTCHA_SCREEN_KEYWORDS.any { clean.contains(it) }
        if (detected) {
            isAlarmTriggered = true
        }
        return detected
    }

    fun checkChatMessage(rawMessage: String): Boolean {
        val clean = AuctionHelperModule.stripFormatting(rawMessage).lowercase(Locale.ROOT).trim()
        val detected = CAPTCHA_CHAT_KEYWORDS.any { clean.contains(it) }
        if (detected) {
            isAlarmTriggered = true
        }
        return detected
    }

    fun reset() {
        isAlarmTriggered = false
    }
}
