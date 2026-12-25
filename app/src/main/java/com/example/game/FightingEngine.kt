package com.example.game

import com.example.data.CombatStats
import com.example.data.NetworkFighterSnapshot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

data class InputState(
    val left: Boolean = false,
    val right: Boolean = false,
    val up: Boolean = false,
    val down: Boolean = false,
    val run: Boolean = false,
    val attack1: Boolean = false,
    val attack2: Boolean = false,
    val special: Boolean = false,
)

enum class ActiveAttackType(val row: AnimRow, val duration: Float, val hitTime: Float, val reach: Float, val knockback: Float, val lunge: Float, val damageMult: Float) {
    NONE(AnimRow.IDLE, 0f, 0f, 0f, 0f, 0f, 0f),
    ATTACK_1(AnimRow.ATTACK_1, 0.32f, 0.14f, 0.165f, 0.045f, 0.025f, 1.0f),
    ATTACK_2(AnimRow.ATTACK_2, 0.42f, 0.20f, 0.185f, 0.075f, 0.036f, 1.25f),
    CROUCH_ATTACK(AnimRow.CROUCH_ATTACK, 0.38f, 0.17f, 0.175f, 0.055f, 0.022f, 1.0f),
    SPECIAL(AnimRow.SPECIAL_ATTACK, 0.62f, 0.26f, 0.245f, 0.14f, 0.065f, 3.0f),
}

data class HitSpark(
    val id: Long,
    val xNorm: Float,
    val yNorm: Float,
    val vx: Float,
    val vy: Float,
    val life: Float,
    val maxLife: Float,
    val isBlock: Boolean,
    val isSpecial: Boolean,
)

data class FloatingNumber(
    val id: Long,
    val xNorm: Float,
    val yNorm: Float,
    val text: String,
    val life: Float,
    val maxLife: Float,
    val isBlock: Boolean,
    val isSpecial: Boolean,
)

data class FighterState(
    val charId: String,
    val name: String,
    val stats: CombatStats,
    val xNorm: Float,
    val yNorm: Float = 0f, // 0 = ground, >0 = airborne height in normalized canvas height
    val vy: Float = 0f,
    val facing: Int, // 1 = right, -1 = left
    val hp: Float,
    val trailingHp: Float,
    val energy: Float = 0f, // 0..100, +20 per landed hit (5 hits = 100%)
    val animRow: AnimRow = AnimRow.IDLE,
    val animTime: Float = 0f,
    val blocking: Boolean = false,
    val crouching: Boolean = false,
    val activeAttack: ActiveAttackType = ActiveAttackType.NONE,
    val attackTimer: Float = 0f,
    val attackHitApplied: Boolean = false,
    val attackSeq: Int = 0,
    val hitstunTimer: Float = 0f,
    val hitstunMaxDuration: Float = 0.24f,
    val blockFlashTimer: Float = 0f,
    val hitFlashTimer: Float = 0f,
    val lastHitSeqReceived: Int = 0,
) {
    /**
     * Plays every single sprite drawing evenly in order:
     * - Attacks: linear progress 0 -> (frameCount - 1) over exact attack duration
     * - Hitstun: linear progress 0 -> 2 over hitstun duration
     * - Jump: velocity-driven arc across 4 drawings (takeoff, rise, apex/fall, land)
     * - Loops/Poses: steady FPS cycling or clamp on final frame
     */
    val frameIndex: Int
        get() = when {
            activeAttack != ActiveAttackType.NONE && activeAttack.duration > 0f -> {
                val progress = (attackTimer / activeAttack.duration).coerceIn(0f, 0.9999f)
                (progress * animRow.frameCount).toInt().coerceIn(0, animRow.frameCount - 1)
            }
            animRow == AnimRow.HITSTUN && hitstunMaxDuration > 0f -> {
                val progress = (1f - (hitstunTimer / hitstunMaxDuration)).coerceIn(0f, 0.9999f)
                (progress * animRow.frameCount).toInt().coerceIn(0, animRow.frameCount - 1)
            }
            animRow == AnimRow.JUMP -> when {
                vy > 0.45f -> 0
                vy > 0.0f -> 1
                vy > -0.45f -> 2
                else -> 3
            }
            else -> {
                val raw = (animTime * animRow.fps).toInt().coerceAtLeast(0)
                if (animRow.loop) raw % animRow.frameCount else raw.coerceAtMost(animRow.frameCount - 1)
            }
        }

    fun toSnapshot(): NetworkFighterSnapshot = NetworkFighterSnapshot(
        xNorm = xNorm,
        yNorm = yNorm,
        facing = facing,
        animRow = animRow.name,
        frameIndex = frameIndex,
        hp = hp,
        maxHp = stats.maxHp.toFloat(),
        energy = energy,
        blocking = blocking,
        crouching = crouching,
        attackSeq = attackSeq,
        attackType = activeAttack.name,
        lastHitSeq = lastHitSeqReceived,
    )
}

enum class RoundPhase {
    INTRO,
    FIGHTING,
    ROUND_OVER,
    MATCH_OVER,
}

data class BattleState(
    val mode: FightMode,
    val stageId: String,
    val p1: FighterState,
    val p2: FighterState,
    val roundNumber: Int = 1,
    val roundTimer: Float = 60f,
    val p1RoundsWon: Int = 0,
    val p2RoundsWon: Int = 0,
    val phase: RoundPhase = RoundPhase.INTRO,
    val phaseTimer: Float = 1.6f,
    val bannerText: String = "ROUND 1",
    val matchWinnerSide: Int = 0, // 0 none, 1 p1, 2 p2
    val hitstopTimer: Float = 0f,
    val screenShake: Float = 0f,
    val sparks: List<HitSpark> = emptyList(),
    val floatingNumbers: List<FloatingNumber> = emptyList(),
    val isExtraRound: Boolean = false,
    val isOnline: Boolean = false,
    val localSide: Int = 1, // 1 = host/P1, 2 = guest/P2
    val survivalStage: Int = 1,
    val forfeitReason: String? = null,
)

class FightingEngine {
    private var nextFxId = 1L
    private var aiDecisionTimer = 0f
    private var aiInput = InputState()
    private var lastTapLeftMs = 0L
    private var lastTapRightMs = 0L
    private var prevLeftHeld = false
    private var prevRightHeld = false
    private var runHeld = false

    fun createInitialBattle(
        mode: FightMode,
        stageId: String,
        p1CharId: String,
        p2CharId: String,
        p1Name: String,
        p2Name: String,
        p1Stats: CombatStats,
        p2Stats: CombatStats,
        isOnline: Boolean = false,
        localSide: Int = 1,
        survivalStage: Int = 1,
    ): BattleState {
        val p1 = FighterState(
            charId = p1CharId,
            name = p1Name,
            stats = p1Stats,
            xNorm = 0.27f,
            facing = 1,
            hp = p1Stats.maxHp.toFloat(),
            trailingHp = p1Stats.maxHp.toFloat(),
        )
        val p2 = FighterState(
            charId = p2CharId,
            name = p2Name,
            stats = p2Stats,
            xNorm = 0.73f,
            facing = -1,
            hp = p2Stats.maxHp.toFloat(),
            trailingHp = p2Stats.maxHp.toFloat(),
        )
        return BattleState(
            mode = mode,
            stageId = stageId,
            p1 = p1,
            p2 = p2,
            roundNumber = 1,
            roundTimer = 60f,
            phase = RoundPhase.INTRO,
            phaseTimer = 1.5f,
            bannerText = if (mode == FightMode.SURVIVAL) "COMBATE $survivalStage" else "ROUND 1",
            isOnline = isOnline,
            localSide = localSide,
            survivalStage = survivalStage,
        )
    }

    fun resetForNextRound(state: BattleState, extraRound: Boolean): BattleState {
        val nextRoundNum = state.roundNumber + 1
        return state.copy(
            p1 = state.p1.copy(
                xNorm = 0.27f,
                yNorm = 0f,
                vy = 0f,
                facing = 1,
                hp = state.p1.stats.maxHp.toFloat(),
                trailingHp = state.p1.stats.maxHp.toFloat(),
                animRow = AnimRow.IDLE,
                animTime = 0f,
                blocking = false,
                crouching = false,
                activeAttack = ActiveAttackType.NONE,
                attackTimer = 0f,
                hitstunTimer = 0f,
                blockFlashTimer = 0f,
                hitFlashTimer = 0f,
            ),
            p2 = state.p2.copy(
                xNorm = 0.73f,
                yNorm = 0f,
                vy = 0f,
                facing = -1,
                hp = state.p2.stats.maxHp.toFloat(),
                trailingHp = state.p2.stats.maxHp.toFloat(),
                animRow = AnimRow.IDLE,
                animTime = 0f,
                blocking = false,
                crouching = false,
                activeAttack = ActiveAttackType.NONE,
                attackTimer = 0f,
                hitstunTimer = 0f,
                blockFlashTimer = 0f,
                hitFlashTimer = 0f,
            ),
            roundNumber = nextRoundNum,
            roundTimer = 60f,
            phase = RoundPhase.INTRO,
            phaseTimer = 1.5f,
            bannerText = if (extraRound) "ROUND EXTRA" else "ROUND $nextRoundNum",
            isExtraRound = extraRound,
            hitstopTimer = 0f,
            screenShake = 0f,
            sparks = emptyList(),
            floatingNumbers = emptyList(),
        )
    }

    fun stepLocal(
        state: BattleState,
        rawInput: InputState,
        dt: Float,
        nowMs: Long,
        aiDifficulty: Int = 1,
    ): BattleState {
        val safeDt = dt.coerceIn(0f, 0.05f)

        // Update double-tap run detection for local player
        val enhancedInput = applyDoubleTapRun(rawInput, nowMs)

        // Update FX timers even during hitstop
        val updatedSparks = state.sparks.mapNotNull { s ->
            val life = s.life - safeDt
            if (life <= 0f) null else s.copy(
                xNorm = s.xNorm + s.vx * safeDt,
                yNorm = s.yNorm + s.vy * safeDt,
                vy = s.vy + 0.55f * safeDt,
                life = life,
            )
        }
        val updatedNumbers = state.floatingNumbers.mapNotNull { n ->
            val life = n.life - safeDt
            if (life <= 0f) null else n.copy(
                yNorm = n.yNorm - 0.14f * safeDt,
                life = life,
            )
        }
        val nextShake = (state.screenShake - safeDt * 18f).coerceAtLeast(0f)

        // Brief hitstop freeze for crunchy fighting feel
        if (state.hitstopTimer > 0f) {
            return state.copy(
                hitstopTimer = (state.hitstopTimer - safeDt).coerceAtLeast(0f),
                screenShake = nextShake,
                sparks = updatedSparks,
                floatingNumbers = updatedNumbers,
            )
        }

        // Phase state machine
        when (state.phase) {
            RoundPhase.INTRO -> {
                val t = state.phaseTimer - safeDt
                val p1 = tickIdleOnly(state.p1, safeDt)
                val p2 = tickIdleOnly(state.p2, safeDt)
                return if (t <= 0f) {
                    state.copy(
                        p1 = p1, p2 = p2,
                        phase = RoundPhase.FIGHTING,
                        phaseTimer = 0f,
                        bannerText = "",
                        sparks = updatedSparks,
                        floatingNumbers = updatedNumbers,
                        screenShake = nextShake,
                    )
                } else {
                    state.copy(
                        p1 = p1, p2 = p2,
                        phaseTimer = t,
                        bannerText = if (t < 0.55f) "¡PELEEN!" else state.bannerText,
                        sparks = updatedSparks,
                        floatingNumbers = updatedNumbers,
                        screenShake = nextShake,
                    )
                }
            }

            RoundPhase.ROUND_OVER -> {
                val t = state.phaseTimer - safeDt
                val p1 = tickEndPose(state.p1, safeDt)
                val p2 = tickEndPose(state.p2, safeDt)
                return if (t <= 0f) {
                    val winsNeeded = if (state.mode == FightMode.SURVIVAL) 1 else 2
                    if (state.p1RoundsWon >= winsNeeded) {
                        state.copy(
                            p1 = p1, p2 = p2,
                            phase = RoundPhase.MATCH_OVER,
                            matchWinnerSide = 1,
                            bannerText = "¡VICTORIA!",
                            sparks = updatedSparks,
                            floatingNumbers = updatedNumbers,
                            screenShake = nextShake,
                        )
                    } else if (state.p2RoundsWon >= winsNeeded) {
                        state.copy(
                            p1 = p1, p2 = p2,
                            phase = RoundPhase.MATCH_OVER,
                            matchWinnerSide = 2,
                            bannerText = "DERROTA",
                            sparks = updatedSparks,
                            floatingNumbers = updatedNumbers,
                            screenShake = nextShake,
                        )
                    } else {
                        resetForNextRound(state, extraRound = state.isExtraRound)
                    }
                } else {
                    state.copy(
                        p1 = p1, p2 = p2,
                        phaseTimer = t,
                        sparks = updatedSparks,
                        floatingNumbers = updatedNumbers,
                        screenShake = nextShake,
                    )
                }
            }

            RoundPhase.MATCH_OVER -> {
                return state.copy(
                    p1 = tickEndPose(state.p1, safeDt),
                    p2 = tickEndPose(state.p2, safeDt),
                    sparks = updatedSparks,
                    floatingNumbers = updatedNumbers,
                    screenShake = nextShake,
                )
            }

            RoundPhase.FIGHTING -> {
                // Continue into active combat tick
            }
        }

        // Determine inputs for P1 and P2
        val p1In = if (!state.isOnline || state.localSide == 1) enhancedInput else InputState()
        val p2In = if (!state.isOnline) {
            updateAiInput(state.p2, state.p1, safeDt, aiDifficulty)
        } else {
            InputState()
        }

        // Auto-face opponent when on ground and not attacking
        var p1 = state.p1
        var p2 = state.p2
        if (p1.activeAttack == ActiveAttackType.NONE && p1.hitstunTimer <= 0f) {
            p1 = p1.copy(facing = if (p2.xNorm >= p1.xNorm) 1 else -1)
        }
        if (!state.isOnline && p2.activeAttack == ActiveAttackType.NONE && p2.hitstunTimer <= 0f) {
            p2 = p2.copy(facing = if (p1.xNorm >= p2.xNorm) 1 else -1)
        }

        val fxSparks = updatedSparks.toMutableList()
        val fxNumbers = updatedNumbers.toMutableList()
        var hitstop = 0f
        var shake = nextShake

        // Tick physics & animations
        p1 = updateFighter(p1, p2, p1In, safeDt)
        if (!state.isOnline) {
            p2 = updateFighter(p2, p1, p2In, safeDt)
        } else {
            p2 = p2.copy(
                animTime = p2.animTime + safeDt,
                attackTimer = if (p2.activeAttack != ActiveAttackType.NONE) {
                    (p2.attackTimer + safeDt).coerceAtMost(p2.activeAttack.duration)
                } else 0f,
                trailingHp = smoothTrail(p2.trailingHp, p2.hp, safeDt),
                blockFlashTimer = (p2.blockFlashTimer - safeDt).coerceAtLeast(0f),
                hitFlashTimer = (p2.hitFlashTimer - safeDt).coerceAtLeast(0f),
            )
        }

        // Push apart slightly so fighters don't overlap identically
        val minDist = 0.085f
        val dx = p2.xNorm - p1.xNorm
        if (abs(dx) < minDist && abs(p1.yNorm - p2.yNorm) < 0.14f) {
            val push = (minDist - abs(dx)) * 0.5f
            val dir = if (dx >= 0f) 1f else -1f
            p1 = p1.copy(xNorm = (p1.xNorm - dir * push).coerceIn(0.06f, 0.94f))
            if (!state.isOnline) {
                p2 = p2.copy(xNorm = (p2.xNorm + dir * push).coerceIn(0.06f, 0.94f))
            }
        }

        // Resolve hit detection: P1 attacking P2
        val p1HitRes = resolveAttackHit(p1, p2, fxSparks, fxNumbers)
        p1 = p1HitRes.attacker
        if (!state.isOnline) {
            p2 = p1HitRes.defender
        } else if (p1HitRes.didConnect) {
            p2 = p2.copy(
                hp = p1HitRes.defender.hp,
                blockFlashTimer = p1HitRes.defender.blockFlashTimer,
                hitFlashTimer = p1HitRes.defender.hitFlashTimer,
            )
        }
        if (p1HitRes.didConnect) {
            hitstop = max(hitstop, p1HitRes.hitstop)
            shake = max(shake, p1HitRes.shake)
        }

        // Resolve hit detection: P2 attacking P1
        if (!state.isOnline) {
            val p2HitRes = resolveAttackHit(p2, p1, fxSparks, fxNumbers)
            p2 = p2HitRes.attacker
            p1 = p2HitRes.defender
            if (p2HitRes.didConnect) {
                hitstop = max(hitstop, p2HitRes.hitstop)
                shake = max(shake, p2HitRes.shake)
            }
        }

        // Round timer & K.O. / Time Over detection
        val nextTimer = (state.roundTimer - safeDt).coerceAtLeast(0f)
        val p1Dead = p1.hp <= 0f
        val p2Dead = p2.hp <= 0f

        if (p1Dead || p2Dead || nextTimer <= 0f) {
            return finishRound(
                state = state.copy(
                    p1 = p1,
                    p2 = p2,
                    roundTimer = nextTimer,
                    hitstopTimer = hitstop,
                    screenShake = shake,
                    sparks = fxSparks,
                    floatingNumbers = fxNumbers,
                ),
                p1Dead = p1Dead,
                p2Dead = p2Dead,
            )
        }

        return state.copy(
            p1 = p1,
            p2 = p2,
            roundTimer = nextTimer,
            hitstopTimer = hitstop,
            screenShake = shake,
            sparks = fxSparks,
            floatingNumbers = fxNumbers,
        )
    }

    /**
     * Online helper: merge remote opponent snapshot while preserving smooth health trailing & FX.
     */
    fun applyRemoteOpponent(
        state: BattleState,
        remote: NetworkFighterSnapshot,
    ): BattleState {
        val currentRemote = state.p2
        val remoteAtk = ActiveAttackType.entries.firstOrNull { it.name == remote.attackType }
            ?: ActiveAttackType.NONE
        val nextAnimRow = AnimRow.fromNameSafe(remote.animRow)
        val rowChanged = nextAnimRow != currentRemote.animRow
        val updatedRemote = currentRemote.copy(
            xNorm = (1f - remote.xNorm).coerceIn(0.06f, 0.94f), // mirror so local player always sees self left
            yNorm = remote.yNorm,
            facing = -remote.facing,
            hp = remote.hp.coerceIn(0f, currentRemote.stats.maxHp.toFloat()),
            energy = remote.energy.coerceIn(0f, 100f),
            animRow = nextAnimRow,
            animTime = if (rowChanged) 0f else currentRemote.animTime,
            blocking = remote.blocking,
            crouching = remote.crouching,
            activeAttack = remoteAtk,
            attackSeq = remote.attackSeq,
            attackTimer = if (rowChanged) 0f else currentRemote.attackTimer,
        )

        var local = state.p1
        val sparks = state.sparks.toMutableList()
        val nums = state.floatingNumbers.toMutableList()
        var hitstop = state.hitstopTimer
        var shake = state.screenShake

        // Detect incoming remote attack landing on local player
        if (remoteAtk != ActiveAttackType.NONE && remote.attackSeq > local.lastHitSeqReceived) {
            val dist = abs(updatedRemote.xNorm - local.xNorm)
            val reach = remoteAtk.reach * FightRegistries.getCharacterById(updatedRemote.charId).reachMultiplier
            if (dist <= reach && local.yNorm < 0.14f) {
                val dmgRes = computeDamage(updatedRemote, local, remoteAtk)
                local = local.copy(
                    hp = (local.hp - dmgRes.finalDamage).coerceAtLeast(0f),
                    lastHitSeqReceived = remote.attackSeq,
                    hitstunTimer = if (dmgRes.blocked) 0f else 0.24f,
                    blockFlashTimer = if (dmgRes.blocked) 0.22f else 0f,
                    hitFlashTimer = if (dmgRes.blocked) 0f else 0.16f,
                    xNorm = (local.xNorm + updatedRemote.facing * remoteAtk.knockback * if (dmgRes.blocked) 0.4f else 1f)
                        .coerceIn(0.06f, 0.94f),
                )
                spawnHitFx(local.xNorm, local.yNorm, dmgRes.finalDamage.toInt(), dmgRes.blocked, remoteAtk == ActiveAttackType.SPECIAL, sparks, nums)
                hitstop = if (remoteAtk == ActiveAttackType.SPECIAL) 0.09f else 0.055f
                shake = if (remoteAtk == ActiveAttackType.SPECIAL) 9f else 4f
            }
        }

        return state.copy(
            p1 = local,
            p2 = updatedRemote,
            hitstopTimer = hitstop,
            screenShake = shake,
            sparks = sparks,
            floatingNumbers = nums,
        )
    }

    private fun finishRound(state: BattleState, p1Dead: Boolean, p2Dead: Boolean): BattleState {
        val (p1Wins, p2Wins, banner, isExtra) = when {
            p1Dead && p2Dead -> Triple4(state.p1RoundsWon, state.p2RoundsWon, "DOBLE K.O. • EXTRA", true)
            p2Dead -> Triple4(state.p1RoundsWon + 1, state.p2RoundsWon, "¡K.O.! ${state.p1.name}", false)
            p1Dead -> Triple4(state.p1RoundsWon, state.p2RoundsWon + 1, "K.O. ${state.p2.name}", false)
            state.p1.hp > state.p2.hp -> Triple4(state.p1RoundsWon + 1, state.p2RoundsWon, "TIEMPO • ${state.p1.name}", false)
            state.p2.hp > state.p1.hp -> Triple4(state.p1RoundsWon, state.p2RoundsWon + 1, "TIEMPO • ${state.p2.name}", false)
            else -> Triple4(state.p1RoundsWon, state.p2RoundsWon, "EMPATE • ROUND EXTRA", true)
        }

        val p1Pose = when {
            p1Dead && !p2Dead -> AnimRow.DEFEAT
            p2Dead && !p1Dead -> AnimRow.VICTORY
            state.p1.hp >= state.p2.hp -> AnimRow.VICTORY
            else -> AnimRow.DEFEAT
        }
        val p2Pose = if (p1Pose == AnimRow.VICTORY) AnimRow.DEFEAT else AnimRow.VICTORY

        return state.copy(
            p1 = state.p1.copy(animRow = p1Pose, animTime = 0f, activeAttack = ActiveAttackType.NONE),
            p2 = state.p2.copy(animRow = p2Pose, animTime = 0f, activeAttack = ActiveAttackType.NONE),
            p1RoundsWon = p1Wins,
            p2RoundsWon = p2Wins,
            phase = RoundPhase.ROUND_OVER,
            phaseTimer = 1.9f,
            bannerText = banner,
            isExtraRound = isExtra,
        )
    }

    private data class Triple4(val a: Int, val b: Int, val c: String, val d: Boolean)

    private data class HitResult(
        val attacker: FighterState,
        val defender: FighterState,
        val didConnect: Boolean,
        val hitstop: Float = 0f,
        val shake: Float = 0f,
    )

    private data class DamageResult(
        val finalDamage: Float,
        val blocked: Boolean,
    )

    private fun computeDamage(
        attacker: FighterState,
        defender: FighterState,
        atk: ActiveAttackType,
    ): DamageResult {
        val baseDmg = if (atk == ActiveAttackType.SPECIAL) {
            attacker.stats.specialDamage.toFloat()
        } else {
            attacker.stats.basicDamage.toFloat() * atk.damageMult
        }
        val afterPassive = baseDmg * (1f - defender.stats.resistancePct.coerceIn(0f, 0.16f))
        val isBlocked = defender.blocking && defender.yNorm <= 0.01f
        val finalDmg = if (isBlocked) {
            afterPassive * (1f - defender.stats.blockReductionPct.coerceIn(0f, 0.40f))
        } else {
            afterPassive
        }
        return DamageResult(finalDmg.coerceAtLeast(1f), isBlocked)
    }

    private fun resolveAttackHit(
        attacker: FighterState,
        defender: FighterState,
        sparks: MutableList<HitSpark>,
        nums: MutableList<FloatingNumber>,
    ): HitResult {
        val atk = attacker.activeAttack
        if (atk == ActiveAttackType.NONE || attacker.attackHitApplied) {
            return HitResult(attacker, defender, false)
        }
        if (attacker.attackTimer < atk.hitTime) {
            return HitResult(attacker, defender, false)
        }

        val reach = atk.reach * FightRegistries.getCharacterById(attacker.charId).reachMultiplier
        val dist = abs(defender.xNorm - attacker.xNorm)
        val facingTarget = (defender.xNorm - attacker.xNorm) * attacker.facing >= -0.02f
        val verticalOk = abs(defender.yNorm - attacker.yNorm) < if (atk == ActiveAttackType.CROUCH_ATTACK) 0.11f else 0.22f

        if (!facingTarget || dist > reach || !verticalOk) {
            return HitResult(attacker, defender, false)
        }

        val dmgRes = computeDamage(attacker, defender, atk)
        val isSpecial = atk == ActiveAttackType.SPECIAL

        // Energy rule: +20% per landed hit (EXACTLY 5 hits = 100%). Special consumes to 0%.
        val nextEnergy = if (isSpecial) 0f else (attacker.energy + 20f).coerceAtMost(100f)

        val pushDir = attacker.facing.toFloat()
        val pushAmt = atk.knockback * if (dmgRes.blocked) 0.42f else 1.0f

        val nextAttacker = attacker.copy(
            attackHitApplied = true,
            energy = nextEnergy,
        )
        val stunDur = if (dmgRes.blocked) 0f else if (isSpecial) 0.36f else 0.24f
        val nextDefender = defender.copy(
            hp = (defender.hp - dmgRes.finalDamage).coerceAtLeast(0f),
            xNorm = (defender.xNorm + pushDir * pushAmt).coerceIn(0.06f, 0.94f),
            hitstunTimer = stunDur,
            hitstunMaxDuration = if (stunDur > 0f) stunDur else defender.hitstunMaxDuration,
            activeAttack = if (dmgRes.blocked) defender.activeAttack else ActiveAttackType.NONE,
            animRow = if (dmgRes.blocked) {
                if (defender.crouching) AnimRow.CROUCH_BLOCK else AnimRow.BLOCK
            } else {
                AnimRow.HITSTUN
            },
            animTime = if (dmgRes.blocked) defender.animTime else 0f,
            blockFlashTimer = if (dmgRes.blocked) 0.25f else 0f,
            hitFlashTimer = if (dmgRes.blocked) 0f else 0.16f,
        )

        spawnHitFx(defender.xNorm, defender.yNorm, dmgRes.finalDamage.toInt(), dmgRes.blocked, isSpecial, sparks, nums)

        return HitResult(
            attacker = nextAttacker,
            defender = nextDefender,
            didConnect = true,
            hitstop = if (isSpecial) 0.095f else 0.055f,
            shake = if (isSpecial) 10f else if (dmgRes.blocked) 2f else 4.5f,
        )
    }

    private fun spawnHitFx(
        xNorm: Float,
        yNorm: Float,
        dmg: Int,
        blocked: Boolean,
        isSpecial: Boolean,
        sparks: MutableList<HitSpark>,
        nums: MutableList<FloatingNumber>,
    ) {
        val count = if (isSpecial) 14 else if (blocked) 6 else 8
        repeat(count) {
            val angle = Random.nextFloat() * Math.PI.toFloat() * 2f
            val speed = (if (isSpecial) 0.45f else 0.28f) * (0.5f + Random.nextFloat())
            sparks += HitSpark(
                id = nextFxId++,
                xNorm = xNorm + (Random.nextFloat() - 0.5f) * 0.03f,
                yNorm = yNorm + 0.16f + (Random.nextFloat() - 0.5f) * 0.04f,
                vx = kotlin.math.cos(angle) * speed,
                vy = kotlin.math.sin(angle) * speed - 0.15f,
                life = if (isSpecial) 0.42f else 0.26f,
                maxLife = if (isSpecial) 0.42f else 0.26f,
                isBlock = blocked,
                isSpecial = isSpecial,
            )
        }
        nums += FloatingNumber(
            id = nextFxId++,
            xNorm = xNorm,
            yNorm = yNorm + 0.28f,
            text = if (blocked) "BLOQ -$dmg" else if (isSpecial) "¡-$dmg!" else "-$dmg",
            life = 0.65f,
            maxLife = 0.65f,
            isBlock = blocked,
            isSpecial = isSpecial,
        )
    }

    private fun updateFighter(
        me: FighterState,
        opp: FighterState,
        input: InputState,
        dt: Float,
    ): FighterState {
        var f = me.copy(
            trailingHp = smoothTrail(me.trailingHp, me.hp, dt),
            blockFlashTimer = (me.blockFlashTimer - dt).coerceAtLeast(0f),
            hitFlashTimer = (me.hitFlashTimer - dt).coerceAtLeast(0f),
        )

        // Vertical jump physics
        if (f.yNorm > 0f || f.vy > 0f) {
            val nextY = f.yNorm + f.vy * dt
            val nextVy = f.vy - 2.35f * dt
            f = if (nextY <= 0f) {
                f.copy(yNorm = 0f, vy = 0f)
            } else {
                f.copy(yNorm = nextY, vy = nextVy)
            }
        }

        // Hitstun overrides actions
        if (f.hitstunTimer > 0f) {
            val nextStun = (f.hitstunTimer - dt).coerceAtLeast(0f)
            return f.copy(
                hitstunTimer = nextStun,
                blocking = false,
                animRow = AnimRow.HITSTUN,
                animTime = f.animTime + dt,
            )
        }

        // Active attack state
        if (f.activeAttack != ActiveAttackType.NONE) {
            val nextTimer = f.attackTimer + dt
            val atk = f.activeAttack
            val lungeMove = if (nextTimer < atk.hitTime) {
                atk.lunge * dt / max(0.08f, atk.hitTime) * f.facing
            } else 0f
            return if (nextTimer >= atk.duration) {
                f.copy(
                    xNorm = (f.xNorm + lungeMove).coerceIn(0.06f, 0.94f),
                    activeAttack = ActiveAttackType.NONE,
                    attackTimer = 0f,
                    attackHitApplied = false,
                    animRow = AnimRow.IDLE,
                    animTime = 0f,
                )
            } else {
                f.copy(
                    xNorm = (f.xNorm + lungeMove).coerceIn(0.06f, 0.94f),
                    attackTimer = nextTimer,
                    animRow = atk.row,
                    animTime = f.animTime + dt,
                )
            }
        }

        // Check attack inputs
        val wantSpecial = input.special && f.energy >= 100f
        if (wantSpecial) {
            return f.copy(
                activeAttack = ActiveAttackType.SPECIAL,
                attackTimer = 0f,
                attackHitApplied = false,
                attackSeq = f.attackSeq + 1,
                energy = 0f, // resets immediately on cast
                blocking = false,
                animRow = AnimRow.SPECIAL_ATTACK,
                animTime = 0f,
            )
        }
        if (input.attack1) {
            val atk = if (input.down && f.yNorm <= 0.01f) ActiveAttackType.CROUCH_ATTACK else ActiveAttackType.ATTACK_1
            return f.copy(
                activeAttack = atk,
                attackTimer = 0f,
                attackHitApplied = false,
                attackSeq = f.attackSeq + 1,
                blocking = false,
                animRow = atk.row,
                animTime = 0f,
            )
        }
        if (input.attack2) {
            val atk = if (input.down && f.yNorm <= 0.01f) ActiveAttackType.CROUCH_ATTACK else ActiveAttackType.ATTACK_2
            return f.copy(
                activeAttack = atk,
                attackTimer = 0f,
                attackHitApplied = false,
                attackSeq = f.attackSeq + 1,
                blocking = false,
                animRow = atk.row,
                animTime = 0f,
            )
        }

        // Jump
        if (input.up && f.yNorm <= 0.01f) {
            return f.copy(
                vy = 0.88f,
                yNorm = 0.01f,
                blocking = false,
                crouching = false,
                animRow = AnimRow.JUMP,
                animTime = 0f,
            )
        }

        // Movement & Auto-Block when retreating or crouching while opponent attacks close
        val moveDir = (if (input.right) 1 else 0) - (if (input.left) 1 else 0)
        val movingForward = moveDir != 0 && moveDir == f.facing
        val movingBack = moveDir != 0 && moveDir == -f.facing
        val oppAttackingClose = opp.activeAttack != ActiveAttackType.NONE && abs(opp.xNorm - f.xNorm) < 0.28f

        val isBlocking = f.yNorm <= 0.01f && oppAttackingClose && (movingBack || input.down)
        val isCrouching = f.yNorm <= 0.01f && input.down

        val speedMult = FightRegistries.getCharacterById(f.charId).speedMultiplier
        val moveSpeed = when {
            isBlocking || isCrouching -> 0f
            movingForward && input.run -> 0.56f * speedMult
            movingForward -> 0.34f * speedMult
            movingBack -> 0.25f * speedMult
            else -> 0f
        }

        val nextX = (f.xNorm + moveDir * moveSpeed * dt).coerceIn(0.06f, 0.94f)
        val nextRow = when {
            f.yNorm > 0.01f -> AnimRow.JUMP
            isBlocking && isCrouching -> AnimRow.CROUCH_BLOCK
            isBlocking -> AnimRow.BLOCK
            isCrouching -> AnimRow.CROUCH_BLOCK
            movingForward && input.run -> AnimRow.RUN
            movingForward -> AnimRow.WALK
            movingBack -> AnimRow.WALK_BACK
            else -> AnimRow.IDLE
        }

        return f.copy(
            xNorm = nextX,
            blocking = isBlocking,
            crouching = isCrouching,
            animRow = nextRow,
            animTime = if (nextRow == f.animRow) f.animTime + dt else 0f,
        )
    }

    private fun tickIdleOnly(f: FighterState, dt: Float): FighterState =
        f.copy(animRow = AnimRow.IDLE, animTime = f.animTime + dt)

    private fun tickEndPose(f: FighterState, dt: Float): FighterState =
        f.copy(animTime = f.animTime + dt, trailingHp = smoothTrail(f.trailingHp, f.hp, dt))

    private fun smoothTrail(current: Float, target: Float, dt: Float): Float =
        if (current > target) (current - dt * 55f).coerceAtLeast(target) else target

    private fun applyDoubleTapRun(raw: InputState, nowMs: Long): InputState {
        var run = raw.run
        if (raw.right && !prevRightHeld) {
            runHeld = (nowMs - lastTapRightMs) in 40L..280L
            lastTapRightMs = nowMs
        } else if (raw.left && !prevLeftHeld) {
            runHeld = (nowMs - lastTapLeftMs) in 40L..280L
            lastTapLeftMs = nowMs
        } else if (!raw.left && !raw.right) {
            runHeld = false
        }
        prevLeftHeld = raw.left
        prevRightHeld = raw.right
        if (runHeld) run = true
        return raw.copy(run = run)
    }

    private fun updateAiInput(
        ai: FighterState,
        player: FighterState,
        dt: Float,
        difficulty: Int,
    ): InputState {
        aiDecisionTimer -= dt
        if (aiDecisionTimer > 0f) return aiInput

        val aggression = (0.35f + difficulty * 0.08f).coerceAtMost(0.85f)
        aiDecisionTimer = (0.28f - difficulty * 0.02f).coerceAtLeast(0.11f)

        val dx = player.xNorm - ai.xNorm
        val dist = abs(dx)
        val dirRight = dx > 0f

        // Block if player attacks close
        if (player.activeAttack != ActiveAttackType.NONE && dist < 0.24f && Random.nextFloat() < aggression * 0.7f) {
            aiInput = InputState(left = dirRight, right = !dirRight, down = Random.nextFloat() < 0.35f)
            return aiInput
        }

        // Launch special when ready and in range
        if (ai.energy >= 100f && dist < 0.26f && Random.nextFloat() < aggression) {
            aiInput = InputState(special = true)
            return aiInput
        }

        // Attack in range
        if (dist < 0.17f) {
            val roll = Random.nextFloat()
            aiInput = when {
                roll < aggression * 0.48f -> InputState(attack1 = true)
                roll < aggression * 0.80f -> InputState(attack2 = true)
                roll < aggression * 0.96f -> InputState(down = true, attack1 = true)
                else -> InputState(left = dirRight, right = !dirRight)
            }
            return aiInput
        }

        // Approach (occasionally run if far)
        val shouldRun = dist > 0.38f && Random.nextFloat() < 0.55f
        aiInput = InputState(
            left = !dirRight,
            right = dirRight,
            run = shouldRun,
        )
        return aiInput
    }
}
