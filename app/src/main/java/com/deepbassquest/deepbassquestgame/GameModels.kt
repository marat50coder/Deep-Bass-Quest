package com.deepbassquest.deepbassquestgame

import androidx.annotation.DrawableRes

enum class Rarity(val label: String, val color: Long) {
    COMMON("Common", 0xFF79C7E3),
    UNCOMMON("Uncommon", 0xFF68D391),
    RARE("Rare", 0xFF4DA3FF),
    EPIC("Epic", 0xFFB76BFF),
    LEGENDARY("Legendary", 0xFFFFC83D)
}

data class Fish(
    val id: String,
    val name: String,
    val rarity: Rarity,
    val value: Int,
    val minDepth: Int,
    @DrawableRes val image: Int,
    val description: String,
    /** Colour morphs share a sprite with the base species and are tinted on screen. */
    val tint: Long? = null
)

data class OceanZone(
    val id: Int,
    val name: String,
    val subtitle: String,
    val depth: IntRange,
    val requiredRod: Int,
    @DrawableRes val background: Int,
    val fishIds: List<String>
)

data class CatchResult(
    val fish: Fish? = null,
    val treasureName: String? = null,
    @DrawableRes val treasureImage: Int? = null,
    val gold: Int = 0,
    val pearls: Int = 0,
    val weight: Double = 0.0,
    val isNew: Boolean = false
)

enum class FishingPhase { IDLE, CASTING, SINKING, WAITING, BITE, FIGHT, ESCAPED }

enum class GameScreen {
    HOME, ZONES, FISHING, RESULT, COLLECTION, TREASURES, UPGRADES, QUESTS,
    SETTINGS, PRIVACY, SUPPORT
}

data class PlayerState(
    val gold: Int = 1250,
    val pearls: Int = 15,
    val rodLevel: Int = 1,
    val boatLevel: Int = 1,
    val luckLevel: Int = 1,
    val bait: Int = 12,
    val catches: Map<String, Int> = emptyMap(),
    val treasures: Map<String, Int> = emptyMap(),
    val totalCatches: Int = 0,
    val bestDepth: Int = 30,
    val sound: Boolean = true,
    val music: Boolean = true,
    val vibration: Boolean = true
)

object GameContent {
    val fish = listOf(
        Fish("clown", "Clown Fish", Rarity.COMMON, 45, 5, R.drawable.common_fish_1, "A cheerful reef dweller."),
        Fish("bluefin", "Bluefin Snapper", Rarity.UNCOMMON, 85, 10, R.drawable.common_fish_2, "Fast, bright and surprisingly strong."),
        Fish("parrot", "Parrotfish", Rarity.COMMON, 55, 8, R.drawable.common_fish_3, "Keeps the coral reef healthy."),
        Fish("butterfly", "Coral Butterfly", Rarity.UNCOMMON, 95, 15, R.drawable.common_fish_4, "A living flash of tropical color."),
        Fish("lion", "Lionfish", Rarity.RARE, 180, 35, R.drawable.rare_fish_2, "Beautiful fins hide venomous spines."),
        Fish("ruby", "Ruby Grouper", Rarity.RARE, 220, 55, R.drawable.rare_fish_3, "A prized hunter of the canyon."),
        Fish("sword", "Royal Sawfish", Rarity.EPIC, 420, 90, R.drawable.rare_fish_1, "Cuts through currents with ease."),
        Fish("sun", "Sunset Marlin", Rarity.EPIC, 560, 130, R.drawable.rare_fish_4, "Glows like the last light of day."),
        Fish("angler", "Abyss Angler", Rarity.RARE, 720, 210, R.drawable.deep_sea_fish_1, "Its lure is the only light below."),
        Fish("void", "Void Sturgeon", Rarity.EPIC, 980, 300, R.drawable.deep_sea_fish_4, "An ancient survivor of the deep."),
        Fish("phantom", "Phantom Eel", Rarity.EPIC, 1250, 420, R.drawable.deep_sea_fish_2, "Almost invisible in dark water."),
        Fish("leviathan", "Azure Leviathan", Rarity.LEGENDARY, 5000, 520, R.drawable.legendary_giant_fish_asset, "The legendary ruler of the trench."),
        Fish("squid", "Abyss Squid", Rarity.RARE, 640, 260, R.drawable.deep_sea_fish_3, "Drifts through the dark on glowing arms."),

        // Colour morphs: rarer repaints of species the player already knows.
        Fish("clown_ember", "Ember Clown", Rarity.UNCOMMON, 130, 8, R.drawable.common_fish_1, "A reef clown burned orange by the sun.", 0xFFFFB07A),
        Fish("parrot_emerald", "Emerald Parrot", Rarity.UNCOMMON, 150, 12, R.drawable.common_fish_3, "Its scales shine like polished jade.", 0xFF8CFFC0),
        Fish("tang_royal", "Royal Tang", Rarity.RARE, 320, 22, R.drawable.common_fish_2, "Deep violet royalty of the shallows.", 0xFFB68CFF),
        Fish("butterfly_ghost", "Ghost Butterfly", Rarity.RARE, 360, 26, R.drawable.common_fish_4, "Pale as sea foam, almost translucent.", 0xFFDCF4FF),
        Fish("grouper_jade", "Jade Grouper", Rarity.RARE, 430, 60, R.drawable.rare_fish_3, "A patient hunter wrapped in jade.", 0xFF7BF0D8),
        Fish("lion_volcano", "Volcano Lionfish", Rarity.EPIC, 780, 70, R.drawable.rare_fish_2, "Its spines glow like fresh lava.", 0xFFFF9A7A),
        Fish("sawfish_amethyst", "Amethyst Sawfish", Rarity.EPIC, 1100, 110, R.drawable.rare_fish_1, "A living blade cut from crystal.", 0xFFD59CFF),
        Fish("marlin_storm", "Storm Marlin", Rarity.EPIC, 1350, 150, R.drawable.rare_fish_4, "It races ahead of the coming storm.", 0xFF9CC4FF),
        Fish("angler_crimson", "Crimson Angler", Rarity.EPIC, 1500, 240, R.drawable.deep_sea_fish_1, "Its lure burns red in the black water.", 0xFFFF8A8A),
        Fish("squid_spectral", "Spectral Squid", Rarity.LEGENDARY, 3200, 320, R.drawable.deep_sea_fish_3, "A ghost that only the deepest lines find.", 0xFF9CFFF4),
        Fish("leviathan_gold", "Golden Leviathan", Rarity.LEGENDARY, 8000, 560, R.drawable.legendary_giant_fish_asset, "A myth even among deep sea captains.", 0xFFFFD98A)
    )

    val zones = listOf(
        OceanZone(0, "Tropical Reef", "Bright coral shallows", 5..30, 1, R.drawable.shallow_ocean_background_asset,
            listOf("clown", "bluefin", "parrot", "butterfly", "clown_ember", "parrot_emerald", "tang_royal", "butterfly_ghost")),
        OceanZone(1, "Blue Canyon", "Rocky mid-ocean depths", 30..100, 2, R.drawable.deep_ocean_background_asset,
            listOf("bluefin", "lion", "ruby", "sword", "grouper_jade", "lion_volcano", "tang_royal")),
        OceanZone(2, "Sunken Ruins", "Secrets of a lost city", 100..250, 3, R.drawable.sunken_ruins_background_asset,
            listOf("lion", "ruby", "sword", "sun", "angler", "sawfish_amethyst", "marlin_storm", "grouper_jade")),
        OceanZone(3, "Abyssal Trench", "The darkest frontier", 250..600, 5, R.drawable.deep_ocean_background_asset,
            listOf("angler", "void", "phantom", "leviathan", "squid", "angler_crimson", "squid_spectral", "leviathan_gold")),
        OceanZone(4, "Secret Cave", "Crystal waters and relics", 180..450, 6, R.drawable.underwater_cave_background_asset,
            listOf("sun", "angler", "void", "phantom", "leviathan", "squid", "squid_spectral", "marlin_storm", "leviathan_gold"))
    )
}
