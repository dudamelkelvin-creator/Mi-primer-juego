package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.game.FightRegistries
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * NETWORK_ADAPTER backed by Firebase Auth + Cloud Firestore Enterprise Edition.
 * Handles profiles, quarterly resets, ID lookups, Rank matchmaking queue, real-time rooms
 * with heartbeat disconnect detection (5s forfeit), friends (max 10), private messages,
 * battle history (last 5 rivals), atomic diamond transfers, and Top 100 leaderboard.
 */
class NetworkAdapter(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        private const val TAG = "NetworkAdapter"
        const val MAX_FRIENDS = 10
        const val MAX_HISTORY = 5
        const val LEADERBOARD_MIN_BP = 5000L
        const val DISCONNECT_TIMEOUT_MS = 5000L

        fun conversationId(uidA: String, uidB: String): String =
            if (uidA <= uidB) "${uidA}_$uidB" else "${uidB}_$uidA"
    }

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Debes iniciar sesión con Google para jugar online.")

    // ---------------------------------------------------------
    // PROFILE & QUARTERLY RESET
    // ---------------------------------------------------------

    suspend fun getProfile(uid: String): Result<UserProfile?> = try {
        val snap = db.collection("users").document(uid).get().await()
        if (!snap.exists()) return Result.success(null)
        val profile = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        if (profile != null) {
            val currentQuarter = RankTier.currentQuarterKey()
            if (profile.quarterKey != currentQuarter) {
                // Automatic quarterly reset: reset rank to Novato, keep maxRank & unlocks
                val resetMap = mapOf(
                    "currentRank" to RankTier.NOVATO.displayName,
                    "rankPoints" to 0L,
                    "quarterKey" to currentQuarter,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                db.collection("users").document(uid).update(resetMap).await()
                val updated = profile.copy(
                    currentRank = RankTier.NOVATO.displayName,
                    rankPoints = 0L,
                    quarterKey = currentQuarter,
                )
                syncPublicProjections(updated)
                return Result.success(updated)
            }
        }
        Result.success(profile)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "users/$uid")
        Result.failure(e)
    }

    fun observeProfile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsErr ?: error, OperationType.GET, "users/$uid")
                }
                throw error
            }

    suspend fun createProfile(username: String): Result<UserProfile> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanName = username.trim().take(24).ifBlank { "Luchador" }
        require(cleanName.length >= 2) { "El nombre debe tener al menos 2 caracteres." }

        return try {
            val fighterId = findAvailableFighterId()
            val quarterKey = RankTier.currentQuarterKey()
            val payload = mapOf(
                "uid" to uid,
                "fighterId" to fighterId,
                "username" to cleanName,
                "currentRank" to RankTier.NOVATO.displayName,
                "rankPoints" to 0L,
                "maxRank" to RankTier.NOVATO.displayName,
                "battlePoints" to 0L,
                "fightCoins" to 50L,
                "diamonds" to 0L,
                "quarterKey" to quarterKey,
                "unlockedCharacters" to listOf("kelv", "tusu"),
                "hpLevel" to 0L,
                "dmgLevel" to 0L,
                "resLevel" to 0L,
                "blockLevel" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val batch = db.batch()
            batch.set(db.collection("users").document(uid), payload)
            batch.set(
                db.collection("fighter_ids").document(fighterId),
                mapOf(
                    "uid" to uid,
                    "fighterId" to fighterId,
                    "username" to cleanName,
                    "currentRank" to RankTier.NOVATO.displayName,
                    "maxRank" to RankTier.NOVATO.displayName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("leaderboard").document(uid),
                mapOf(
                    "uid" to uid,
                    "fighterId" to fighterId,
                    "username" to cleanName,
                    "currentRank" to RankTier.NOVATO.displayName,
                    "rankPoints" to 0L,
                    "maxRank" to RankTier.NOVATO.displayName,
                    "battlePoints" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()

            Result.success(
                UserProfile(
                    uid = uid,
                    fighterId = fighterId,
                    username = cleanName,
                    quarterKey = quarterKey,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun findAvailableFighterId(): String {
        repeat(8) {
            val candidate = LocalFallbackStore.generateFighterId()
            val exists = db.collection("fighter_ids").document(candidate).get().await().exists()
            if (!exists) return candidate
        }
        return "LCH-${UUID.randomUUID().toString().replace("-", "").take(6).uppercase()}"
    }

    suspend fun updateProfileStats(profile: UserProfile): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != profile.uid) return Result.failure(IllegalStateException("Usuario inválido."))
        return try {
            val maxRank = RankTier.highest(profile.maxRank, profile.currentRank)
            val updates = mapOf(
                "username" to profile.username.trim().take(24).ifBlank { "Luchador" },
                "currentRank" to profile.currentRank,
                "rankPoints" to profile.rankPoints.coerceAtLeast(0L),
                "maxRank" to maxRank,
                "battlePoints" to profile.battlePoints.coerceAtLeast(0L),
                "fightCoins" to profile.fightCoins.coerceAtLeast(0L),
                "diamonds" to profile.diamonds.coerceAtLeast(0L),
                "quarterKey" to profile.quarterKey,
                "unlockedCharacters" to profile.unlockedCharacters.distinct().take(50),
                "hpLevel" to profile.hpLevel.coerceIn(0L, 8L),
                "dmgLevel" to profile.dmgLevel.coerceIn(0L, 8L),
                "resLevel" to profile.resLevel.coerceIn(0L, 8L),
                "blockLevel" to profile.blockLevel.coerceIn(0L, 8L),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("users").document(uid).update(updates).await()
            syncPublicProjections(profile.copy(maxRank = maxRank))
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun syncPublicProjections(profile: UserProfile) {
        try {
            val batch = db.batch()
            batch.set(
                db.collection("fighter_ids").document(profile.fighterId),
                mapOf(
                    "uid" to profile.uid,
                    "fighterId" to profile.fighterId,
                    "username" to profile.username,
                    "currentRank" to profile.currentRank,
                    "maxRank" to profile.maxRank,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("leaderboard").document(profile.uid),
                mapOf(
                    "uid" to profile.uid,
                    "fighterId" to profile.fighterId,
                    "username" to profile.username,
                    "currentRank" to profile.currentRank,
                    "rankPoints" to profile.rankPoints,
                    "maxRank" to profile.maxRank,
                    "battlePoints" to profile.battlePoints,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Public projection sync warning: ${e.message}")
        }
    }

    // ---------------------------------------------------------
    // PUBLIC DIRECTORY & TOP 100 LEADERBOARD
    // ---------------------------------------------------------

    suspend fun lookupFighterById(rawId: String): Result<FighterIdEntry?> {
        val cleanId = rawId.trim().uppercase()
        if (!cleanId.matches(Regex("^LCH-[A-Z0-9]{2,20}$"))) {
            return Result.failure(IllegalArgumentException("Formato inválido. Usa ej: LCH-0001"))
        }
        return try {
            val snap = db.collection("fighter_ids").document(cleanId).get().await()
            Result.success(snap.toObject(FighterIdEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "fighter_ids/$cleanId")
            Result.failure(e)
        }
    }

    fun observeTop100Leaderboard(): Flow<List<LeaderboardEntry>> =
        db.collection("leaderboard")
            .orderBy("battlePoints", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.toObjects(LeaderboardEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.battlePoints >= LEADERBOARD_MIN_BP }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                handleFirestoreError(fsErr ?: error, OperationType.LIST, "leaderboard")
                throw error
            }

    // ---------------------------------------------------------
    // ATOMIC DIAMOND TRANSFERS (Zero-Trust Inbox Pattern)
    // ---------------------------------------------------------

    suspend fun transferDiamondsById(
        sender: UserProfile,
        targetFighterId: String,
        amount: Long,
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (amount <= 0L || amount > 100_000L) {
            return Result.failure(IllegalArgumentException("Ingresa una cantidad válida de diamantes."))
        }
        if (sender.diamonds < amount) {
            return Result.failure(IllegalArgumentException("Saldo insuficiente de diamantes."))
        }
        val target = lookupFighterById(targetFighterId).getOrNull()
            ?: return Result.failure(IllegalArgumentException("No se encontró un jugador con ese ID."))
        if (target.uid == uid) {
            return Result.failure(IllegalArgumentException("No puedes transferirte diamantes a ti mismo."))
        }

        val transferId = "tx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        return try {
            db.runTransaction { tx ->
                val senderRef = db.collection("users").document(uid)
                val senderSnap = tx.get(senderRef)
                val currentBalance = (senderSnap.getLong("diamonds") ?: 0L)
                if (currentBalance < amount) {
                    throw IllegalStateException("Saldo insuficiente de diamantes.")
                }
                tx.update(
                    senderRef,
                    mapOf(
                        "diamonds" to (currentBalance - amount),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                val inboxRef = db.collection("users").document(target.uid)
                    .collection("incoming_transfers").document(transferId)
                tx.set(
                    inboxRef,
                    mapOf(
                        "fromUid" to uid,
                        "fromFighterId" to sender.fighterId,
                        "fromName" to sender.username,
                        "toUid" to target.uid,
                        "amount" to amount,
                        "status" to "pending",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success("Transferidos $amount diamantes a ${target.username} (${target.fighterId}).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/${target.uid}/incoming_transfers/$transferId")
            Result.failure(e)
        }
    }

    fun observeIncomingTransfers(uid: String): Flow<List<DiamondTransfer>> =
        db.collection("users").document(uid).collection("incoming_transfers")
            .snapshots()
            .map { snap ->
                snap.toObjects(DiamondTransfer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status == "pending" }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, "users/$uid/incoming_transfers")
                }
                throw error
            }

    suspend fun claimIncomingTransfer(transfer: DiamondTransfer): Result<Long> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (transfer.id.isBlank() || transfer.amount <= 0L) return Result.success(0L)
        return try {
            db.runTransaction { tx ->
                val txRef = db.collection("users").document(uid)
                    .collection("incoming_transfers").document(transfer.id)
                val txSnap = tx.get(txRef)
                if (!txSnap.exists() || txSnap.getString("status") != "pending") return@runTransaction 0L

                val userRef = db.collection("users").document(uid)
                val userSnap = tx.get(userRef)
                val curDiamonds = userSnap.getLong("diamonds") ?: 0L
                val amount = txSnap.getLong("amount") ?: 0L

                tx.update(
                    txRef,
                    mapOf("status" to "claimed", "updatedAt" to FieldValue.serverTimestamp())
                )
                tx.update(
                    userRef,
                    mapOf("diamonds" to (curDiamonds + amount), "updatedAt" to FieldValue.serverTimestamp())
                )
                amount
            }.await().let { Result.success(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/incoming_transfers/${transfer.id}")
            Result.failure(e)
        }
    }

    // ---------------------------------------------------------
    // FRIENDS (MAX 10), REQUESTS & PRIVATE MESSAGES
    // ---------------------------------------------------------

    fun observeFriends(uid: String): Flow<List<FriendEntry>> =
        db.collection("users").document(uid).collection("friends")
            .snapshots()
            .map { it.toObjects(FriendEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    fun observeFriendRequests(uid: String): Flow<List<FriendRequest>> =
        db.collection("friend_requests")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(FriendRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.status == "pending" && it.toUid == uid }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    suspend fun sendFriendRequestById(sender: UserProfile, targetFighterId: String): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val target = lookupFighterById(targetFighterId).getOrNull()
            ?: return Result.failure(IllegalArgumentException("ID de jugador no encontrado."))
        if (target.uid == uid) {
            return Result.failure(IllegalArgumentException("No puedes agregarte a ti mismo."))
        }
        return try {
            val myFriends = db.collection("users").document(uid).collection("friends").get().await()
            if (myFriends.size() >= MAX_FRIENDS) {
                return Result.failure(IllegalStateException("Ya alcanzaste el límite de $MAX_FRIENDS amigos."))
            }
            val reqId = "fr_${conversationId(uid, target.uid)}"
            db.collection("friend_requests").document(reqId).set(
                mapOf(
                    "fromUid" to uid,
                    "fromFighterId" to sender.fighterId,
                    "fromName" to sender.username,
                    "fromRank" to sender.currentRank,
                    "toUid" to target.uid,
                    "toFighterId" to target.fighterId,
                    "toName" to target.username,
                    "memberUids" to listOf(uid, target.uid),
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success("Solicitud enviada a ${target.username}.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "friend_requests")
            Result.failure(e)
        }
    }

    suspend fun respondFriendRequest(request: FriendRequest, me: UserProfile, accept: Boolean): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        return try {
            if (accept) {
                val myFriends = db.collection("users").document(uid).collection("friends").get().await()
                if (myFriends.size() >= MAX_FRIENDS) {
                    return Result.failure(IllegalStateException("Límite máximo de $MAX_FRIENDS amigos alcanzado."))
                }
            }
            val batch = db.batch()
            batch.update(
                db.collection("friend_requests").document(request.id),
                mapOf(
                    "status" to if (accept) "accepted" else "rejected",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            if (accept) {
                batch.set(
                    db.collection("users").document(uid).collection("friends").document(request.fromUid),
                    mapOf(
                        "friendUid" to request.fromUid,
                        "fighterId" to request.fromFighterId,
                        "username" to request.fromName,
                        "currentRank" to request.fromRank,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.set(
                    db.collection("users").document(request.fromUid).collection("friends").document(uid),
                    mapOf(
                        "friendUid" to uid,
                        "fighterId" to me.fighterId,
                        "username" to me.username,
                        "currentRank" to me.currentRank,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "friend_requests/${request.id}")
            Result.failure(e)
        }
    }

    fun observeMessages(myUid: String, otherUid: String): Flow<List<ChatMessage>> {
        val convId = conversationId(myUid, otherUid)
        return db.collection("conversations").document(convId).collection("messages")
            .whereArrayContains("memberUids", myUid)
            .snapshots()
            .map { snap ->
                snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }
    }

    suspend fun sendMessage(sender: UserProfile, toUid: String, text: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val clean = text.trim().take(500)
        if (clean.isEmpty()) return Result.success(Unit)
        val convId = conversationId(uid, toUid)
        val msgId = "m_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        return try {
            db.collection("conversations").document(convId).collection("messages").document(msgId).set(
                mapOf(
                    "senderUid" to uid,
                    "senderName" to sender.username,
                    "memberUids" to listOf(uid, toUid),
                    "text" to clean,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations/$convId/messages/$msgId")
            Result.failure(e)
        }
    }

    // ---------------------------------------------------------
    // BATTLE HISTORY (LAST 5 RIVALS)
    // ---------------------------------------------------------

    fun observeHistory(uid: String): Flow<List<HistoryEntry>> =
        db.collection("users").document(uid).collection("history")
            .snapshots()
            .map { snap ->
                snap.toObjects(HistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                    .take(MAX_HISTORY)
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    suspend fun recordHistoryEntry(
        rivalUid: String,
        rivalFighterId: String,
        rivalName: String,
        rivalRank: String,
        mode: String,
        result: String,
        stageId: String,
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val matchId = "h_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        return try {
            val col = db.collection("users").document(uid).collection("history")
            col.document(matchId).set(
                mapOf(
                    "rivalUid" to rivalUid,
                    "rivalFighterId" to rivalFighterId,
                    "rivalName" to rivalName.take(24),
                    "rivalRank" to RankTier.fromNameSafe(rivalRank).displayName,
                    "mode" to if (mode == "friendly") "friendly" else "rank",
                    "result" to result,
                    "stageId" to stageId,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            // Keep strictly last 5 entries
            val all = col.get().await().documents.sortedByDescending {
                it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
            }
            if (all.size > MAX_HISTORY) {
                val batch = db.batch()
                all.drop(MAX_HISTORY).forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/history/$matchId")
            Result.failure(e)
        }
    }

    // ---------------------------------------------------------
    // RANK MATCHMAKING QUEUE & FRIENDLY ROOMS
    // ---------------------------------------------------------

    suspend fun enterRankQueue(profile: UserProfile): Result<MatchRoom?> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        return try {
            // 1. Check if someone else is already waiting in matchmaking_queue
            val waitingDocs = db.collection("matchmaking_queue")
                .whereEqualTo("status", "waiting")
                .get().await()
                .documents
                .filter { it.id != uid }

            if (waitingDocs.isNotEmpty()) {
                val opponentDoc = waitingDocs.first()
                val opponentUid = opponentDoc.getString("uid") ?: opponentDoc.id
                val opponentName = opponentDoc.getString("username") ?: "Rival"
                val opponentFighterId = opponentDoc.getString("fighterId") ?: "LCH-0000"
                val opponentRank = opponentDoc.getString("currentRank") ?: RankTier.NOVATO.displayName

                val roomId = "rank_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
                val randomStage = FightRegistries.pickRandomStage()
                val nowMs = System.currentTimeMillis()

                val roomPayload = mapOf(
                    "hostUid" to opponentUid,
                    "guestUid" to uid,
                    "memberUids" to listOf(opponentUid, uid),
                    "mode" to "rank",
                    "status" to "selecting",
                    "stageId" to randomStage.id,
                    "hostName" to opponentName,
                    "guestName" to profile.username,
                    "hostFighterId" to opponentFighterId,
                    "guestFighterId" to profile.fighterId,
                    "hostRank" to opponentRank,
                    "guestRank" to profile.currentRank,
                    "hostCharId" to "kelv",
                    "guestCharId" to "tusu",
                    "hostReady" to false,
                    "guestReady" to false,
                    "hostStats" to CombatStats().toFirestoreMap(),
                    "guestStats" to profile.combatStats().toFirestoreMap(),
                    "hostState" to NetworkFighterSnapshot(xNorm = 0.25f, facing = 1).toFirestoreMap(),
                    "guestState" to NetworkFighterSnapshot(xNorm = 0.75f, facing = -1).toFirestoreMap(),
                    "hostHeartbeatMs" to nowMs,
                    "guestHeartbeatMs" to nowMs,
                    "roundNumber" to 1L,
                    "roundTimer" to 60.0,
                    "hostRoundsWon" to 0L,
                    "guestRoundsWon" to 0L,
                    "winnerUid" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )

                // Wait — rules enforce incoming().hostUid == request.auth.uid on room create,
                // so the creator (me) becomes hostUid!
                val myHostedPayload = roomPayload.toMutableMap().apply {
                    put("hostUid", uid)
                    put("guestUid", opponentUid)
                    put("memberUids", listOf(uid, opponentUid))
                    put("hostName", profile.username)
                    put("guestName", opponentName)
                    put("hostFighterId", profile.fighterId)
                    put("guestFighterId", opponentFighterId)
                    put("hostRank", profile.currentRank)
                    put("guestRank", opponentRank)
                    put("hostStats", profile.combatStats().toFirestoreMap())
                    put("guestStats", CombatStats().toFirestoreMap())
                }

                val batch = db.batch()
                batch.set(db.collection("rooms").document(roomId), myHostedPayload)
                batch.update(
                    db.collection("matchmaking_queue").document(opponentUid),
                    mapOf(
                        "status" to "matched",
                        "roomId" to roomId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                batch.delete(db.collection("matchmaking_queue").document(uid))
                batch.commit().await()

                val created = db.collection("rooms").document(roomId).get().await()
                    .toObject(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                return Result.success(created)
            }

            // 2. Otherwise enqueue self and wait
            db.collection("matchmaking_queue").document(uid).set(
                mapOf(
                    "uid" to uid,
                    "fighterId" to profile.fighterId,
                    "username" to profile.username,
                    "currentRank" to profile.currentRank,
                    "rankPoints" to profile.rankPoints,
                    "status" to "waiting",
                    "roomId" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "matchmaking_queue/$uid")
            Result.failure(e)
        }
    }

    fun observeMyQueueTicket(uid: String): Flow<MatchmakingTicket?> =
        db.collection("matchmaking_queue").document(uid)
            .snapshots()
            .map { it.toObject(MatchmakingTicket::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    suspend fun leaveRankQueue(): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.success(Unit) }
        return try {
            db.collection("matchmaking_queue").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "matchmaking_queue/$uid")
            Result.failure(e)
        }
    }

    suspend fun createFriendlyRoom(host: UserProfile, friend: FriendEntry): Result<MatchRoom> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val roomId = "frd_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val randomStage = FightRegistries.pickRandomStage()
        val nowMs = System.currentTimeMillis()
        return try {
            val payload = mapOf(
                "hostUid" to uid,
                "guestUid" to friend.friendUid,
                "memberUids" to listOf(uid, friend.friendUid),
                "mode" to "friendly",
                "status" to "inviting",
                "stageId" to randomStage.id,
                "hostName" to host.username,
                "guestName" to friend.username,
                "hostFighterId" to host.fighterId,
                "guestFighterId" to friend.fighterId,
                "hostRank" to host.currentRank,
                "guestRank" to friend.currentRank,
                "hostCharId" to "kelv",
                "guestCharId" to "tusu",
                "hostReady" to false,
                "guestReady" to false,
                "hostStats" to host.combatStats().toFirestoreMap(),
                "guestStats" to CombatStats().toFirestoreMap(),
                "hostState" to NetworkFighterSnapshot(xNorm = 0.25f, facing = 1).toFirestoreMap(),
                "guestState" to NetworkFighterSnapshot(xNorm = 0.75f, facing = -1).toFirestoreMap(),
                "hostHeartbeatMs" to nowMs,
                "guestHeartbeatMs" to nowMs,
                "roundNumber" to 1L,
                "roundTimer" to 60.0,
                "hostRoundsWon" to 0L,
                "guestRoundsWon" to 0L,
                "winnerUid" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("rooms").document(roomId).set(payload).await()
            val room = db.collection("rooms").document(roomId).get().await()
                .toObject(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: throw IllegalStateException("No se pudo crear la sala.")
            Result.success(room)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "rooms/$roomId")
            Result.failure(e)
        }
    }

    fun observeIncomingInvites(uid: String): Flow<List<MatchRoom>> =
        db.collection("rooms")
            .whereArrayContains("memberUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.mode == "friendly" && it.status == "inviting" && it.guestUid == uid }
            }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    fun observeRoom(roomId: String): Flow<MatchRoom?> =
        db.collection("rooms").document(roomId)
            .snapshots()
            .map { it.toObject(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                throw error
            }

    suspend fun getRoom(roomId: String): Result<MatchRoom?> = try {
        val snap = db.collection("rooms").document(roomId).get().await()
        Result.success(snap.toObject(MatchRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.GET, "rooms/$roomId")
        Result.failure(e)
    }

    suspend fun updateRoomFields(roomId: String, updates: Map<String, Any>): Result<Unit> = try {
        val full = updates.toMutableMap().apply {
            put("updatedAt", FieldValue.serverTimestamp())
        }
        db.collection("rooms").document(roomId).update(full).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.UPDATE, "rooms/$roomId")
        Result.failure(e)
    }

    suspend fun cancelRoom(roomId: String): Result<Unit> =
        updateRoomFields(roomId, mapOf("status" to "cancelled"))
}
