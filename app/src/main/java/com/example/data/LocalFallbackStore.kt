package com.example.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Local fallback persistence (SharedPreferences equivalent of localStorage) so Pruebas / CPU,
 * Supervivencia, upgrades, unlocks, and profile progress work immediately even offline or
 * before signing in with Google.
 */
class LocalFallbackStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadProfile(): UserProfile {
        val currentQuarter = RankTier.currentQuarterKey()
        val storedQuarter = prefs.getString("quarterKey", currentQuarter) ?: currentQuarter
        var currentRank = prefs.getString("currentRank", RankTier.NOVATO.displayName)
            ?: RankTier.NOVATO.displayName
        var rankPoints = prefs.getLong("rankPoints", 0L)
        val maxRank = prefs.getString("maxRank", currentRank) ?: currentRank

        // Automatic quarterly reset: reset current rank to Novato, keep maxRank & unlocks
        if (storedQuarter != currentQuarter) {
            currentRank = RankTier.NOVATO.displayName
            rankPoints = 0L
            prefs.edit()
                .putString("quarterKey", currentQuarter)
                .putString("currentRank", currentRank)
                .putLong("rankPoints", 0L)
                .apply()
        }

        val unlockedRaw = prefs.getString("unlockedCharacters", "kelv,tusu") ?: "kelv,tusu"
        val unlocked = unlockedRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .ifEmpty { listOf("kelv", "tusu") }

        val fighterId = prefs.getString("fighterId", null) ?: generateFighterId().also {
            prefs.edit().putString("fighterId", it).apply()
        }

        return UserProfile(
            uid = "local_guest",
            fighterId = fighterId,
            username = prefs.getString("username", "Guerrero") ?: "Guerrero",
            currentRank = currentRank,
            rankPoints = rankPoints,
            maxRank = maxRank,
            battlePoints = prefs.getLong("battlePoints", 0L),
            fightCoins = prefs.getLong("fightCoins", 50L),
            diamonds = prefs.getLong("diamonds", 10L),
            quarterKey = currentQuarter,
            unlockedCharacters = unlocked,
            hpLevel = prefs.getLong("hpLevel", 0L),
            dmgLevel = prefs.getLong("dmgLevel", 0L),
            resLevel = prefs.getLong("resLevel", 0L),
            blockLevel = prefs.getLong("blockLevel", 0L),
        )
    }

    fun saveProfile(profile: UserProfile) {
        prefs.edit()
            .putString("fighterId", profile.fighterId)
            .putString("username", profile.username)
            .putString("currentRank", profile.currentRank)
            .putLong("rankPoints", profile.rankPoints)
            .putString("maxRank", profile.maxRank)
            .putLong("battlePoints", profile.battlePoints)
            .putLong("fightCoins", profile.fightCoins)
            .putLong("diamonds", profile.diamonds)
            .putString("quarterKey", profile.quarterKey)
            .putString("unlockedCharacters", profile.unlockedCharacters.distinct().joinToString(","))
            .putLong("hpLevel", profile.hpLevel)
            .putLong("dmgLevel", profile.dmgLevel)
            .putLong("resLevel", profile.resLevel)
            .putLong("blockLevel", profile.blockLevel)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "lucha_dojo_local_store"

        fun generateFighterId(): String {
            val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
            val suffix = (1..4).map { chars.random() }.joinToString("")
            return "LCH-$suffix"
        }
    }
}
