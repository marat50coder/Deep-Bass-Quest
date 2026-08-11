package com.deepbassquest.deepbassquestgame

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

class GameViewModel : ViewModel() {
    var player by mutableStateOf(PlayerState())
        private set
    var screen by mutableStateOf(GameScreen.HOME)
        private set
    var selectedZone by mutableIntStateOf(0)
        private set
    var lastCatch by mutableStateOf<CatchResult?>(null)
        private set
    var loadingProgress by mutableFloatStateOf(0f)
        private set
    var initialized by mutableStateOf(false)
        private set
    var claimedQuests by mutableStateOf(setOf<String>())
        private set

    var phase by mutableStateOf(FishingPhase.IDLE)
        private set
    var hookProgress by mutableFloatStateOf(0f)
        private set
    var biteProgress by mutableFloatStateOf(0f)
        private set
    var catchProgress by mutableFloatStateOf(0f)
        private set
    var tension by mutableFloatStateOf(0f)
        private set
    var fishPosition by mutableFloatStateOf(.5f)
        private set
    var barPosition by mutableFloatStateOf(.4f)
        private set
    var hookedFish by mutableStateOf<Fish?>(null)
        private set
    var hookedTreasure by mutableStateOf<Triple<String, Int, Int>?>(null)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set
    var reeling by mutableStateOf(false)
        private set

    val isFishing: Boolean get() = phase != FishingPhase.IDLE

    private var appContext: Context? = null
    private var loop: Job? = null
    private var phaseTime = 0f
    private var waitTime = 1f
    private var biteWindow = 1.4f
    private var fishTarget = .5f
    private var barVelocity = 0f

    private val treasures = listOf(
        Triple("Captain's Chest", R.drawable.treasure_chest_1, 260),
        Triple("Ancient Chest", R.drawable.treasure_chest_2, 440),
        Triple("Royal Chest", R.drawable.treasure_chest_3, 750),
        Triple("Ancient Amulet", R.drawable.ancient_ocean_amulet_asset, 900),
        Triple("Golden Compass", R.drawable.explorer_compass_asset, 620),
        Triple("Pearl", R.drawable.pearl_asset, 300)
    )

    fun initialize(context: Context) {
        if (initialized || appContext != null) return
        appContext = context.applicationContext
        viewModelScope.launch {
            loadPlayer(context)
            val preload = listOf(
                R.drawable.game_name,
                R.drawable.shallow_ocean_background_asset,
                R.drawable.deep_ocean_background_asset,
                R.drawable.sunken_ruins_background_asset,
                R.drawable.underwater_cave_background_asset,
                R.drawable.fishing_boat_asset,
                R.drawable.main_fisherman_asset,
                R.drawable.fishing_rod_asset,
                R.drawable.common_fish_1,
                R.drawable.rare_fish_1,
                R.drawable.treasure_chest_1
            )
            withContext(Dispatchers.IO) {
                preload.forEachIndexed { index, res ->
                    BitmapFactory.decodeResource(context.resources, res)?.recycle()
                    loadingProgress = (index + 1f) / preload.size
                    delay(55)
                }
            }
            initialized = true
        }
    }

    private fun loadPlayer(context: Context) {
        val p = context.getSharedPreferences("deep_bass_save", Context.MODE_PRIVATE)
        player = PlayerState(
            gold = p.getInt("gold", 1250),
            pearls = p.getInt("pearls", 15),
            rodLevel = p.getInt("rod", 1),
            boatLevel = p.getInt("boat", 1),
            luckLevel = p.getInt("luck", 1),
            bait = p.getInt("bait", 12),
            catches = decodeMap(p.getString("catches", "") ?: ""),
            treasures = decodeMap(p.getString("treasures", "") ?: ""),
            totalCatches = p.getInt("total", 0),
            bestDepth = p.getInt("depth", 30),
            sound = p.getBoolean("sound", true),
            music = p.getBoolean("music", true),
            vibration = p.getBoolean("vibration", true)
        )
        claimedQuests = p.getStringSet("claimed", emptySet())?.toSet() ?: emptySet()
    }

    private fun save() {
        val context = appContext ?: return
        context.getSharedPreferences("deep_bass_save", Context.MODE_PRIVATE).edit()
            .putInt("gold", player.gold)
            .putInt("pearls", player.pearls)
            .putInt("rod", player.rodLevel)
            .putInt("boat", player.boatLevel)
            .putInt("luck", player.luckLevel)
            .putInt("bait", player.bait)
            .putString("catches", encodeMap(player.catches))
            .putString("treasures", encodeMap(player.treasures))
            .putInt("total", player.totalCatches)
            .putInt("depth", player.bestDepth)
            .putBoolean("sound", player.sound)
            .putBoolean("music", player.music)
            .putBoolean("vibration", player.vibration)
            .putStringSet("claimed", claimedQuests)
            .apply()
    }

    fun navigate(destination: GameScreen) {
        if (!isFishing) screen = destination
    }

    fun back() {
        if (screen == GameScreen.FISHING) resetLine()
        screen = when (screen) {
            GameScreen.FISHING -> GameScreen.ZONES
            GameScreen.RESULT -> GameScreen.FISHING
            else -> GameScreen.HOME
        }
    }

    fun chooseZone(index: Int): Boolean {
        val zone = GameContent.zones[index]
        if (player.rodLevel < zone.requiredRod) return false
        selectedZone = index
        screen = GameScreen.FISHING
        return true
    }

    /** Starts a cast: the rod swings, then the hook sinks until the player stops it. */
    fun cast() {
        if (phase != FishingPhase.IDLE || player.bait <= 0) return
        player = player.copy(bait = player.bait - 1)
        save()
        hookProgress = 0f
        catchProgress = 0f
        tension = 0f
        hookedFish = null
        hookedTreasure = null
        statusMessage = null
        phaseTime = 0f
        phase = FishingPhase.CASTING
        startLoop()
    }

    /** One finger drives the whole expedition: stop the hook, strike, then reel. */
    fun onPress() {
        when (phase) {
            FishingPhase.SINKING -> {
                phase = FishingPhase.WAITING
                phaseTime = 0f
                waitTime = Random.nextDouble(0.7, 2.2).toFloat()
            }
            FishingPhase.BITE -> strike()
            FishingPhase.FIGHT -> reeling = true
            else -> Unit
        }
    }

    fun onRelease() {
        reeling = false
    }

    private fun startLoop() {
        loop?.cancel()
        loop = viewModelScope.launch {
            var previous = System.nanoTime()
            while (isActive && phase != FishingPhase.IDLE) {
                delay(16)
                val now = System.nanoTime()
                val delta = ((now - previous) / 1_000_000_000f).coerceAtMost(.05f)
                previous = now
                step(delta)
            }
        }
    }

    private fun step(delta: Float) {
        phaseTime += delta
        when (phase) {
            FishingPhase.CASTING -> if (phaseTime > .55f) {
                phase = FishingPhase.SINKING
                phaseTime = 0f
            }
            FishingPhase.SINKING -> {
                hookProgress += delta * .42f
                if (hookProgress >= 1f) {
                    hookProgress = 1f
                    phase = FishingPhase.WAITING
                    phaseTime = 0f
                    waitTime = Random.nextDouble(0.7, 2.2).toFloat()
                }
            }
            FishingPhase.WAITING -> if (phaseTime >= waitTime) {
                rollTarget()
                phase = FishingPhase.BITE
                phaseTime = 0f
                biteWindow = if (hookedTreasure != null) 2.2f else 2.1f - rarityIndex() * .1f
            }
            FishingPhase.BITE -> {
                biteProgress = 1f - (phaseTime / biteWindow).coerceIn(0f, 1f)
                if (phaseTime >= biteWindow) escape("Too slow — it spat the bait")
            }
            FishingPhase.FIGHT -> fight(delta)
            else -> Unit
        }
    }

    /** Picks what is on the hook. Deeper water and better gear favour rarer finds. */
    private fun rollTarget() {
        val zone = GameContent.zones[selectedZone]
        if (Random.nextDouble() < 0.09 + player.luckLevel * 0.012 + hookProgress * 0.05) {
            hookedTreasure = treasures.random()
            return
        }
        val depth = currentDepth()
        val pool = zone.fishIds
            .mapNotNull { id -> GameContent.fish.find { it.id == id } }
            .filter { it.minDepth <= depth }
            .ifEmpty { listOf(GameContent.fish.first()) }
        val luck = player.luckLevel + player.rodLevel
        val deepBonus = 0.4f + hookProgress
        hookedFish = pool.flatMap { fish ->
            val weight = when (fish.rarity) {
                Rarity.COMMON -> 12f
                Rarity.UNCOMMON -> 9f
                Rarity.RARE -> 5f * deepBonus
                Rarity.EPIC -> (1.6f + luck / 4f) * deepBonus
                Rarity.LEGENDARY -> (0.7f + luck / 6f) * deepBonus
            }
            List(maxOf(1, weight.roundToInt())) { fish }
        }.random()
    }

    private fun strike() {
        if (hookedTreasure != null) {
            finishCatch()
            return
        }
        phase = FishingPhase.FIGHT
        phaseTime = 0f
        catchProgress = .25f
        tension = 0f
        fishPosition = .5f
        fishTarget = .5f
        barPosition = .5f - zoneSize() / 2f
        barVelocity = 0f
    }

    /** Keep the moving fish inside the reel window to land it before the line snaps. */
    private fun fight(delta: Float) {
        val rarity = rarityIndex()
        if (phaseTime > .5f + (4 - rarity) * .12f) {
            phaseTime = 0f
            fishTarget = Random.nextFloat()
        }
        val fishSpeed = .28f + rarity * .09f
        fishPosition = (fishPosition + (fishTarget - fishPosition)
            .coerceIn(-fishSpeed * delta, fishSpeed * delta)).coerceIn(0f, 1f)

        // Velocities are per second, so reeling feels the same on any frame rate.
        barVelocity += (if (reeling) 1.5f else -1.1f) * delta
        barVelocity = (barVelocity * (1f - 2.2f * delta)).coerceIn(-.7f, .7f)
        val limit = 1f - zoneSize()
        barPosition += barVelocity * delta
        if (barPosition <= 0f) {
            barPosition = 0f
            barVelocity = 0f
        } else if (barPosition >= limit) {
            barPosition = limit
            barVelocity = 0f
        }

        if (fishInZone()) {
            catchProgress += delta * .46f
            tension -= delta * .55f
        } else {
            catchProgress -= delta * .09f
            tension += delta * (.20f + rarity * .04f)
        }
        catchProgress = catchProgress.coerceIn(0f, 1f)
        tension = tension.coerceIn(0f, 1f)

        if (catchProgress >= 1f) finishCatch()
        else if (tension >= 1f) escape("The line snapped!")
    }

    fun zoneSize(): Float = (.38f + player.rodLevel * .015f - rarityIndex() * .025f).coerceIn(.24f, .52f)

    fun fishInZone(): Boolean = fishPosition in barPosition..(barPosition + zoneSize())

    fun currentDepth(): Int {
        val zone = GameContent.zones[selectedZone]
        return (zone.depth.first + (zone.depth.last - zone.depth.first) * hookProgress).roundToInt()
    }

    private fun rarityIndex(): Int = hookedFish?.rarity?.ordinal ?: 0

    private fun escape(message: String) {
        statusMessage = message
        hookedFish = null
        hookedTreasure = null
        phase = FishingPhase.ESCAPED
        reeling = false
        viewModelScope.launch {
            delay(1500)
            if (phase == FishingPhase.ESCAPED) resetLine()
        }
    }

    fun resetLine() {
        loop?.cancel()
        loop = null
        phase = FishingPhase.IDLE
        reeling = false
        hookProgress = 0f
        catchProgress = 0f
        tension = 0f
        statusMessage = null
    }

    private fun finishCatch() {
        val zone = GameContent.zones[selectedZone]
        val treasure = hookedTreasure
        if (treasure != null) {
            val owned = player.treasures[treasure.first] ?: 0
            val pearls = if (treasure.first == "Pearl") Random.nextInt(2, 6) else 0
            player = player.copy(
                treasures = player.treasures + (treasure.first to owned + 1),
                pearls = player.pearls + pearls,
                bestDepth = maxOf(player.bestDepth, currentDepth())
            )
            lastCatch = CatchResult(
                treasureName = treasure.first, treasureImage = treasure.second,
                gold = treasure.third, pearls = pearls, isNew = owned == 0
            )
        } else {
            val fish = hookedFish ?: return
            val caught = player.catches[fish.id] ?: 0
            val depth = currentDepth().coerceAtLeast(zone.depth.first)
            val weight = 0.4 + depth / 38.0 + Random.nextDouble(0.2, 2.8)
            player = player.copy(
                catches = player.catches + (fish.id to caught + 1),
                totalCatches = player.totalCatches + 1,
                bestDepth = maxOf(player.bestDepth, depth)
            )
            lastCatch = CatchResult(fish = fish, weight = weight, isNew = caught == 0)
        }
        save()
        resetLine()
        screen = GameScreen.RESULT
    }

    fun collectResult(sell: Boolean) {
        val result = lastCatch ?: return
        val reward = when {
            result.fish != null && sell -> (result.fish.value * (1 + result.weight / 20)).roundToInt()
            result.treasureName != null -> result.gold
            else -> 0
        }
        player = player.copy(gold = player.gold + reward)
        save()
        lastCatch = null
        screen = GameScreen.FISHING
    }

    fun buyBait() {
        if (player.gold < 100) return
        player = player.copy(gold = player.gold - 100, bait = player.bait + 5)
        save()
    }

    fun upgrade(type: String) {
        val level = when (type) {
            "rod" -> player.rodLevel
            "boat" -> player.boatLevel
            else -> player.luckLevel
        }
        val cost = upgradeCost(level)
        if (player.gold < cost || level >= 8) return
        player = when (type) {
            "rod" -> player.copy(gold = player.gold - cost, rodLevel = level + 1)
            "boat" -> player.copy(gold = player.gold - cost, boatLevel = level + 1)
            else -> player.copy(gold = player.gold - cost, luckLevel = level + 1)
        }
        save()
    }

    fun upgradeCost(level: Int) = 350 * level * level

    fun claimQuest(id: String, gold: Int, pearls: Int) {
        if (id in claimedQuests) return
        claimedQuests = claimedQuests + id
        player = player.copy(gold = player.gold + gold, pearls = player.pearls + pearls)
        save()
    }

    fun setOption(option: String, value: Boolean) {
        player = when (option) {
            "sound" -> player.copy(sound = value)
            "music" -> player.copy(music = value)
            else -> player.copy(vibration = value)
        }
        save()
    }

    private fun encodeMap(map: Map<String, Int>) = map.entries.joinToString(";") { "${it.key}:${it.value}" }
    private fun decodeMap(value: String) = value.split(";").mapNotNull {
        val pair = it.split(":")
        if (pair.size == 2) pair[1].toIntOrNull()?.let { count -> pair[0] to count } else null
    }.toMap()
}
