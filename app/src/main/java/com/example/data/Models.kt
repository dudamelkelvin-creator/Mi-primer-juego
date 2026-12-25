package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Calendar
import kotlin.math.pow

enum class RankTier(val displayName: String, val order: Int, val winCoins: Int) {
    NOVATO("Novato", 0, 20),
    MAESTRO("Maestro", 1, 20),
    GRAN_MAESTRO("Gran Maestro", 2, 25),
    GLORIOSO("Glorioso", 3, 25);

    companion object {
        const val POINTS_PER_RANK = 25

        fun fromNameSafe(raw: String?): RankTier =
            entries.firstOrNull { it.displayName.equals(raw, ignoreCase = true) } ?: NOVATO

        fun nextTier(tier: RankTier): RankTier =
            entries.getOrNull(tier.order + 1) ?: GLORIOSO

        fun prevTier(tier: RankTier): RankTier =
            entries.getOrNull(tier.order - 1) ?: NOVATO

        fun highest(a: String, b: String): String {
            val ta = fromNameSafe(a)
            val tb = fromNameSafe(b)
            return if (tb.order > ta.order) tb.displayName else ta.displayName
        }

        fun currentQuarterKey(): String {
            val cal = Calendar.getInstance()
            val year = cal.get(Calendar.YEAR)
            val quarter = (cal.get(Calendar.MONTH) / 3) + 1
            return "$year-Q$quarter"
        }

        /**
         * Rank up at 25 pts (Glorioso has no cap).
         * Rank down when losing below 0 pts (Novato floors at 0).
         */
        fun applyRankDelta(currentRankStr: String, currentPts: Int, delta: Int): Pair<String, Int> {
            var tier = fromNameSafe(currentRankStr)
            var pts = currentPts + delta
            if (delta > 0) {
                while (tier != GLORIOSO && pts >= POINTS_PER_RANK) {
                    pts -= POINTS_PER_RANK
                    tier = nextTier(tier)
                }
            } else if (delta < 0) {
                while (pts < 0) {
                    if (tier == NOVATO) {
                        pts = 0
                        break
                    } else {
                        tier = prevTier(tier)
                        pts += POINTS_PER_RANK
                    }
                }
            }
            return tier.displayName to pts.coerceAtLeast(0)
        }
    }
}

enum class UpgradeStat(val labelEs: String, val maxLevel: Int = 8) {
    HP("Vida"),
    DAMAGE("Daño"),
    RESISTANCE("Resistencia"),
    BLOCK("Reducción al Bloquear");

    companion object {
        const val BASE_COST = 25
        const val MAX_LEVEL = 8

        fun costForNextLevel(currentLevel: Int): Int? {
            if (currentLevel >= MAX_LEVEL) return null
            return BASE_COST * (2.0.pow(currentLevel.toDouble())).toInt()
        }
    }
}

data class CombatStats(
    val maxHp: Int = 150,
    val basicDamage: Int = 8,
    val specialDamage: Int = 24,
    val resistancePct: Float = 0f,
    val blockReductionPct: Float = 0f,
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "maxHp" to maxHp.toLong(),
        "basicDamage" to basicDamage.toLong(),
        "specialDamage" to specialDamage.toLong(),
        "resistancePct" to resistancePct.toDouble(),
        "blockReductionPct" to blockReductionPct.toDouble(),
    )

    companion object {
        fun fromLevels(hpLevel: Int, dmgLevel: Int, resLevel: Int, blockLevel: Int): CombatStats {
            val h = hpLevel.coerceIn(0, UpgradeStat.MAX_LEVEL)
            val d = dmgLevel.coerceIn(0, UpgradeStat.MAX_LEVEL)
            val r = resLevel.coerceIn(0, UpgradeStat.MAX_LEVEL)
            val b = blockLevel.coerceIn(0, UpgradeStat.MAX_LEVEL)
            val basic = 8 + d * 3
            return CombatStats(
                maxHp = 150 + h * 15,
                basicDamage = basic,
                specialDamage = basic * 3,
                resistancePct = r * 0.02f,
                blockReductionPct = b * 0.05f,
            )
        }

        fun fromRawMap(map: Map<String, Any?>?): CombatStats {
            if (map == null) return CombatStats()
            return CombatStats(
                maxHp = ((map["maxHp"] as? Number)?.toInt() ?: 150).coerceIn(100, 350),
                basicDamage = ((map["basicDamage"] as? Number)?.toInt() ?: 8).coerceIn(4, 60),
                specialDamage = ((map["specialDamage"] as? Number)?.toInt() ?: 24).coerceIn(12, 180),
                resistancePct = ((map["resistancePct"] as? Number)?.toFloat() ?: 0f).coerceIn(0f, 0.25f),
                blockReductionPct = ((map["blockReductionPct"] as? Number)?.toFloat() ?: 0f).coerceIn(0f, 0.5f),
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val uid: String = "",
    val fighterId: String = "LCH-0001",
    val username: String = "Luchador",
    val currentRank: String = RankTier.NOVATO.displayName,
    val rankPoints: Long = 0L,
    val maxRank: String = RankTier.NOVATO.displayName,
    val battlePoints: Long = 0L,
    val fightCoins: Long = 50L,
    val diamonds: Long = 0L,
    val quarterKey: String = RankTier.currentQuarterKey(),
    val unlockedCharacters: List<String> = listOf("kelv", "tusu"),
    val hpLevel: Long = 0L,
    val dmgLevel: Long = 0L,
    val resLevel: Long = 0L,
    val blockLevel: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun combatStats(): CombatStats = CombatStats.fromLevels(
        hpLevel.toInt(),
        dmgLevel.toInt(),
        resLevel.toInt(),
        blockLevel.toInt(),
    )

    fun hasUnlocked(charId: String): Boolean =
        charId in unlockedCharacters || charId == "kelv" || charId == "tusu"
}

@Keep
@IgnoreExtraProperties
data class FighterIdEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val fighterId: String = "",
    val username: String = "",
    val currentRank: String = RankTier.NOVATO.displayName,
    val maxRank: String = RankTier.NOVATO.displayName,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val uid: String = "",
    val fighterId: String = "",
    val username: String = "",
    val currentRank: String = RankTier.NOVATO.displayName,
    val rankPoints: Long = 0L,
    val maxRank: String = RankTier.NOVATO.displayName,
    val battlePoints: Long = 0L,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendEntry(
    @DocumentId val id: String = "",
    val friendUid: String = "",
    val fighterId: String = "",
    val username: String = "",
    val currentRank: String = RankTier.NOVATO.displayName,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class HistoryEntry(
    @DocumentId val id: String = "",
    val rivalUid: String = "",
    val rivalFighterId: String = "",
    val rivalName: String = "",
    val rivalRank: String = RankTier.NOVATO.displayName,
    val mode: String = "rank",
    val result: String = "win",
    val stageId: String = "dojo_1",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FriendRequest(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val fromFighterId: String = "",
    val fromName: String = "",
    val fromRank: String = RankTier.NOVATO.displayName,
    val toUid: String = "",
    val toFighterId: String = "",
    val toName: String = "",
    val memberUids: List<String> = emptyList(),
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DiamondTransfer(
    @DocumentId val id: String = "",
    val fromUid: String = "",
    val fromFighterId: String = "",
    val fromName: String = "",
    val toUid: String = "",
    val amount: Long = 0L,
    val status: String = "pending",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MatchmakingTicket(
    @DocumentId val id: String = "",
    val uid: String = "",
    val fighterId: String = "",
    val username: String = "",
    val currentRank: String = RankTier.NOVATO.displayName,
    val rankPoints: Long = 0L,
    val status: String = "waiting",
    val roomId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MatchRoom(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val guestUid: String = "",
    val memberUids: List<String> = emptyList(),
    val mode: String = "rank",
    val status: String = "inviting",
    val stageId: String = "dojo_1",
    val hostName: String = "",
    val guestName: String = "",
    val hostFighterId: String = "",
    val guestFighterId: String = "",
    val hostRank: String = RankTier.NOVATO.displayName,
    val guestRank: String = RankTier.NOVATO.displayName,
    val hostCharId: String = "kelv",
    val guestCharId: String = "tusu",
    val hostReady: Boolean = false,
    val guestReady: Boolean = false,
    val hostStats: Map<String, Any?>? = null,
    val guestStats: Map<String, Any?>? = null,
    val hostState: Map<String, Any?>? = null,
    val guestState: Map<String, Any?>? = null,
    val hostHeartbeatMs: Long = 0L,
    val guestHeartbeatMs: Long = 0L,
    val roundNumber: Long = 1L,
    val roundTimer: Double = 60.0,
    val hostRoundsWon: Long = 0L,
    val guestRoundsWon: Long = 0L,
    val winnerUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class NetworkFighterSnapshot(
    val xNorm: Float = 0.25f,
    val yNorm: Float = 0f,
    val facing: Int = 1,
    val animRow: String = "IDLE",
    val frameIndex: Int = 0,
    val hp: Float = 150f,
    val maxHp: Float = 150f,
    val energy: Float = 0f,
    val blocking: Boolean = false,
    val crouching: Boolean = false,
    val attackSeq: Int = 0,
    val attackType: String = "NONE",
    val lastHitSeq: Int = 0,
) {
    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "xNorm" to xNorm.toDouble(),
        "yNorm" to yNorm.toDouble(),
        "facing" to facing.toLong(),
        "animRow" to animRow,
        "frameIndex" to frameIndex.toLong(),
        "hp" to hp.toDouble(),
        "maxHp" to maxHp.toDouble(),
        "energy" to energy.toDouble(),
        "blocking" to blocking,
        "crouching" to crouching,
        "attackSeq" to attackSeq.toLong(),
        "attackType" to attackType,
        "lastHitSeq" to lastHitSeq.toLong(),
    )

    companion object {
        fun fromRawMap(map: Map<String, Any?>?): NetworkFighterSnapshot? {
            if (map == null) return null
            return NetworkFighterSnapshot(
                xNorm = (map["xNorm"] as? Number)?.toFloat() ?: 0.5f,
                yNorm = (map["yNorm"] as? Number)?.toFloat() ?: 0f,
                facing = (map["facing"] as? Number)?.toInt() ?: 1,
                animRow = (map["animRow"] as? String) ?: "IDLE",
                frameIndex = (map["frameIndex"] as? Number)?.toInt() ?: 0,
                hp = (map["hp"] as? Number)?.toFloat() ?: 150f,
                maxHp = (map["maxHp"] as? Number)?.toFloat() ?: 150f,
                energy = (map["energy"] as? Number)?.toFloat() ?: 0f,
                blocking = (map["blocking"] as? Boolean) ?: false,
                crouching = (map["crouching"] as? Boolean) ?: false,
                attackSeq = (map["attackSeq"] as? Number)?.toInt() ?: 0,
                attackType = (map["attackType"] as? String) ?: "NONE",
                lastHitSeq = (map["lastHitSeq"] as? Number)?.toInt() ?: 0,
            )
        }
    }
}
