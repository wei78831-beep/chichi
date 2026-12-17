package com.qiqipet.overlay

import android.content.Context
import org.json.JSONArray

object PetPrefs {
    private const val PREF_NAME = "qiqi_pet_prefs"
    private const val KEY_SIZE_DP = "pet_size_dp"
    private const val KEY_GRAVITY = "gravity_enabled"
    private const val KEY_CLIMB = "climb_enabled"
    private const val KEY_BUBBLE = "bubble_enabled"
    private const val KEY_BUBBLE_TEXT_SP = "bubble_text_size_sp"
    private const val KEY_AUTO_CHAT = "auto_chat_enabled"
    private const val KEY_QUOTES = "quotes_json"

    const val DEFAULT_SIZE_DP = 120
    const val MIN_SIZE_DP = 72
    const val MAX_SIZE_DP = 252

    const val DEFAULT_BUBBLE_TEXT_SP = 18
    const val MIN_BUBBLE_TEXT_SP = 12
    const val MAX_BUBBLE_TEXT_SP = 36

    val DEFAULT_QUOTES = listOf(
        "喵～本喵奇奇駕到！",
        "罐罐勒？別光顧著滑手機！",
        "摸摸下巴…準你摸三秒喔。",
        "看我黃色大鈴鐺亮不亮？",
        "好睏喔…找個角落翻肚睡一下。",
        "別一直點我啦，會害羞捏！",
        "呼嚕呼嚕…今天也有乖乖嗎？",
        "抓我幹嘛！本喵也是有尊嚴的！",
        "螢幕上面風景還不錯嘛～",
        "喂～該起來喝水休息了吧！",
        "再不開罐罐我就把螢幕踩花喔！",
        "最喜歡黏著你了喵 ♥"
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getPetSizeDp(context: Context): Int =
        prefs(context).getInt(KEY_SIZE_DP, DEFAULT_SIZE_DP).coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

    fun setPetSizeDp(context: Context, sizeDp: Int) {
        prefs(context).edit().putInt(KEY_SIZE_DP, sizeDp.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)).apply()
    }

    fun isGravityEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_GRAVITY, true)

    fun setGravityEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_GRAVITY, enabled).apply()
    }

    fun isClimbEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLIMB, true)

    fun setClimbEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLIMB, enabled).apply()
    }

    fun isBubbleEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BUBBLE, true)

    fun setBubbleEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BUBBLE, enabled).apply()
    }

    fun getBubbleTextSizeSp(context: Context): Int =
        prefs(context).getInt(KEY_BUBBLE_TEXT_SP, DEFAULT_BUBBLE_TEXT_SP)
            .coerceIn(MIN_BUBBLE_TEXT_SP, MAX_BUBBLE_TEXT_SP)

    fun setBubbleTextSizeSp(context: Context, sizeSp: Int) {
        prefs(context).edit()
            .putInt(KEY_BUBBLE_TEXT_SP, sizeSp.coerceIn(MIN_BUBBLE_TEXT_SP, MAX_BUBBLE_TEXT_SP))
            .apply()
    }

    fun isAutoChatEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHAT, true)

    fun setAutoChatEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHAT, enabled).apply()
    }

    fun getQuotes(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_QUOTES, null) ?: return DEFAULT_QUOTES
        return try {
            val arr = JSONArray(raw)
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
            if (list.isEmpty()) DEFAULT_QUOTES else list
        } catch (_: Exception) {
            DEFAULT_QUOTES
        }
    }

    fun setQuotes(context: Context, quotes: List<String>) {
        val arr = JSONArray()
        quotes.map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
        prefs(context).edit().putString(KEY_QUOTES, arr.toString()).apply()
    }

    fun resetQuotes(context: Context): List<String> {
        setQuotes(context, DEFAULT_QUOTES)
        return DEFAULT_QUOTES
    }

    fun pickRandomQuote(context: Context, state: PetState? = null): String {
        val list = getQuotes(context)
        if (state == PetState.DRAG && list.any { it.contains("抓") }) {
            val dragQuotes = list.filter { it.contains("抓") }
            if (dragQuotes.isNotEmpty() && Math.random() < 0.7) {
                return dragQuotes.random()
            }
        }
        if ((state == PetState.CLIMB_LEFT || state == PetState.CLIMB_RIGHT) && Math.random() < 0.4) {
            return "奇奇是壁虎貓，爬高高！"
        }
        return list.random()
    }
}
