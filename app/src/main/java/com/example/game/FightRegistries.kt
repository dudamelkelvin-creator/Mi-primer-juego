package com.example.game

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.R

/**
 * Exact 14-row sprite sheet specification (256x256 fixed grid per frame).
 */
enum class AnimRow(val rowIndex: Int, val frameCount: Int, val loop: Boolean, val fps: Float) {
    IDLE(0, 6, true, 8f),
    WALK(1, 6, true, 10f),
    WALK_BACK(2, 6, true, 10f),
    RUN(3, 6, true, 14f),
    BLOCK(4, 3, false, 12f),
    CROUCH_BLOCK(5, 3, false, 12f),
    JUMP(6, 4, false, 10f),
    ATTACK_1(7, 6, false, 18f),
    ATTACK_2(8, 6, false, 16f),
    CROUCH_ATTACK(9, 6, false, 16f),
    SPECIAL_ATTACK(10, 6, false, 14f),
    HITSTUN(11, 3, false, 12f),
    VICTORY(12, 5, false, 8f),
    DEFEAT(13, 5, false, 8f);

    companion object {
        fun fromNameSafe(raw: String?): AnimRow =
            entries.firstOrNull { it.name == raw } ?: IDLE
    }
}

enum class FightMode(val wireName: String, val labelEs: String) {
    PRACTICE("practice", "Pruebas / CPU"),
    RANK("rank", "Rank Online"),
    FRIENDLY("friendly", "Amistoso"),
    SURVIVAL("survival", "Supervivencia");

    companion object {
        fun fromWire(raw: String?): FightMode =
            entries.firstOrNull { it.wireName == raw } ?: PRACTICE
    }
}

/**
 * A) CHARACTERS_REGISTRY — Add future fighters here without modifying the game engine.
 */
data class FighterDefinition(
    val id: String,
    val name: String,
    val fightingStyle: String,
    val tier: String, // "standard" | "special"
    val diamondCost: Int,
    val spriteSheetUrl: String,
    val frameWidth: Int = 256,
    val frameHeight: Int = 256,
    val fallbackColor: Color,
    val accentColor: Color,
    val reachMultiplier: Float = 1.0f,
    val speedMultiplier: Float = 1.0f,
)

/**
 * B) STAGES_REGISTRY — Add future stages here; random selection picks automatically.
 */
data class StageDefinition(
    val id: String,
    val name: String,
    val imageUrl: String,
    val groundY: Float = 0.84f,
    val musicUrl: String = "",
    val fallbackGradient: List<Color>,
    @DrawableRes val fallbackDrawableRes: Int? = null,
)

/**
 * C) LOADING_SCREENS_REGISTRY — Add or switch loading screen backgrounds safely here.
 */
data class LoadingScreenDefinition(
    val id: String,
    val name: String,
    val imageUrl: String,
    val fallbackGradient: List<Color>,
    @DrawableRes val fallbackDrawableRes: Int? = null,
)

object FightRegistries {

    /**
     * Set to a specific loading screen ID, or leave null/blank to pick automatically.
     */
    const val ACTIVE_LOADING_SCREEN_ID: String = "dojo_1_loading"

    val CHARACTERS_REGISTRY: List<FighterDefinition> = listOf(
        FighterDefinition(
            id = "kelv",
            name = "Kelv",
            fightingStyle = "Boxeo",
            tier = "standard",
            diamondCost = 0,
            spriteSheetUrl = "https://res.cloudinary.com/qq88nkhe/image/upload/v1797902209/Kelv.png",
            frameWidth = 256,
            frameHeight = 256,
            fallbackColor = Color(0xFFE53935),
            accentColor = Color(0xFFFFCA28),
            reachMultiplier = 1.0f,
            speedMultiplier = 1.05f,
        ),
        FighterDefinition(
            id = "tusu",
            name = "Tusu",
            fightingStyle = "Muay Thai",
            tier = "standard",
            diamondCost = 0,
            spriteSheetUrl = "https://res.cloudinary.com/qq88nkhe/image/upload/v1797902222/Tusu.png",
            frameWidth = 256,
            frameHeight = 256,
            fallbackColor = Color(0xFF00ACC1),
            accentColor = Color(0xFFFF5252),
            reachMultiplier = 1.08f,
            speedMultiplier = 0.98f,
        ),
        FighterDefinition(
            id = "valkor",
            name = "Valkor",
            fightingStyle = "Kung Fu Sombra",
            tier = "special",
            diamondCost = 100,
            spriteSheetUrl = "",
            frameWidth = 256,
            frameHeight = 256,
            fallbackColor = Color(0xFFFFB300),
            accentColor = Color(0xFFAA00FF),
            reachMultiplier = 1.06f,
            speedMultiplier = 1.08f,
        ),
    )

    val STAGES_REGISTRY: List<StageDefinition> = listOf(
        StageDefinition(
            id = "dojo_1",
            name = "Dojo 1",
            imageUrl = "https://res.cloudinary.com/qq88nkhe/image/upload/v1797902923/Dojo_1.jpg",
            groundY = 0.84f,
            musicUrl = "",
            fallbackGradient = listOf(Color(0xFF1A0E1E), Color(0xFF3A1626), Color(0xFF120B16)),
            fallbackDrawableRes = R.drawable.img_dojo_stage,
        ),
    )

    val LOADING_SCREENS_REGISTRY: List<LoadingScreenDefinition> = listOf(
        LoadingScreenDefinition(
            id = "dojo_1_loading",
            name = "Dojo 1",
            imageUrl = "https://res.cloudinary.com/qq88nkhe/image/upload/v1797902923/Dojo_1.jpg",
            fallbackGradient = listOf(Color(0xFF0D0A14), Color(0xFF281220), Color(0xFF07050A)),
            fallbackDrawableRes = R.drawable.img_dojo_stage,
        ),
    )

    fun getCharacterById(id: String?): FighterDefinition =
        CHARACTERS_REGISTRY.firstOrNull { it.id == id } ?: CHARACTERS_REGISTRY.first()

    fun getStageById(id: String?): StageDefinition =
        STAGES_REGISTRY.firstOrNull { it.id == id } ?: STAGES_REGISTRY.first()

    fun pickRandomStage(): StageDefinition =
        STAGES_REGISTRY.random()

    fun getActiveLoadingScreen(): LoadingScreenDefinition {
        if (LOADING_SCREENS_REGISTRY.size == 1) return LOADING_SCREENS_REGISTRY.first()
        return LOADING_SCREENS_REGISTRY.firstOrNull { it.id == ACTIVE_LOADING_SCREEN_ID }
            ?: LOADING_SCREENS_REGISTRY.random()
    }
}
