package com.deepbassquest.deepbassquestgame

import android.graphics.Color as AndroidColor
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Navy = Color(0xE8092B43)
private val DeepNavy = Color(0xF2021B2D)
private val Gold = Color(0xFFFFC43D)
private val Ocean = Color(0xFF1E8FC4)
private val Aqua = Color(0xFF38D6E4)
private val Green = Color(0xFF4FC85A)

@Composable
fun DeepBassQuestApp(game: GameViewModel) {
    if (!game.initialized) {
        LoadingScreen(game.loadingProgress)
        return
    }
    when (game.screen) {
        GameScreen.HOME -> HomeScreen(game)
        GameScreen.ZONES -> ZoneScreen(game)
        GameScreen.FISHING -> FishingScreen(game)
        GameScreen.RESULT -> ResultScreen(game)
        GameScreen.COLLECTION -> CollectionScreen(game)
        GameScreen.TREASURES -> TreasureScreen(game)
        GameScreen.UPGRADES -> UpgradesScreen(game)
        GameScreen.QUESTS -> QuestsScreen(game)
        GameScreen.SETTINGS -> SettingsScreen(game)
        GameScreen.PRIVACY -> WebPageScreen(game, "Privacy Policy", "https://deepbassquest.com/privacy-policy.html")
        GameScreen.SUPPORT -> WebPageScreen(game, "Support", "https://deepbassquest.com/support.html")
    }
}

@Composable
private fun LoadingScreen(progress: Float) {
    val portrait = LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_PORTRAIT
    var dots by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(420)
            dots = dots % 3 + 1
        }
    }
    Box(Modifier.fillMaxSize()) {
        Image(
            painterResource(if (portrait) R.drawable.vertical_loading_screen else R.drawable.horizontal_loading_screen),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xC8001020)))
            )
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 34.dp, vertical = 42.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Loading${".".repeat(dots)}",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(8.dp))
                    .border(2.dp, Color.White.copy(alpha = .85f), RoundedCornerShape(8.dp)),
                color = Gold,
                trackColor = Color(0xFF09263D)
            )
            Text("${(progress * 100).roundToInt()}%", color = Color.White, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HomeScreen(game: GameViewModel) {
    val phase = rememberWavePhase()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val waterTop = screenHeight * .56f
        val bob = bobOffset(phase, 6f).dp
        val boatWidth = screenWidth * .8f
        val boatHeight = boatWidth * .548f

        Image(
            painterResource(R.drawable.shallow_ocean_background_asset), null,
            Modifier.fillMaxWidth().height(screenHeight - waterTop).align(Alignment.BottomCenter),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxWidth().height(screenHeight - waterTop).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color(0x2200A6D8), Color(0xAA001B33))))
        )
        Canvas(Modifier.fillMaxSize()) { drawSky(waterTop.toPx(), phase) }

        Box(
            Modifier.align(Alignment.TopStart)
                .offset(x = screenWidth * .04f, y = waterTop - boatHeight * .74f + bob)
                .graphicsLayer { rotationZ = rollAngle(phase, 1.4f) }
        ) {
            Image(
                painterResource(R.drawable.fishing_boat_asset), null,
                Modifier.width(boatWidth).height(boatHeight), contentScale = ContentScale.Fit
            )
            Image(
                painterResource(R.drawable.main_fisherman_asset), null,
                Modifier.height(boatHeight * .62f).align(Alignment.BottomStart)
                    .offset(x = boatWidth * .22f, y = -boatHeight * .26f),
                contentScale = ContentScale.Fit
            )
        }
        Canvas(Modifier.fillMaxSize()) { drawWaves(waterTop.toPx(), phase) }

        Box(Modifier.fillMaxSize()) {
            TopStats(game, Modifier.align(Alignment.TopCenter))
            Image(
                painterResource(R.drawable.game_name), "Deep Bass Quest",
                Modifier.align(Alignment.TopCenter).padding(top = 52.dp).size(190.dp)
            )
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GameButton("START EXPEDITION", onClick = { game.navigate(GameScreen.ZONES) }, modifier = Modifier.width(268.dp))
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallMenuButton("COLLECTION") { game.navigate(GameScreen.COLLECTION) }
                    SmallMenuButton("TREASURES") { game.navigate(GameScreen.TREASURES) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmallMenuButton("UPGRADES") { game.navigate(GameScreen.UPGRADES) }
                    SmallMenuButton("QUESTS") { game.navigate(GameScreen.QUESTS) }
                }
                Spacer(Modifier.height(10.dp))
                SmallMenuButton("SETTINGS") { game.navigate(GameScreen.SETTINGS) }
            }
        }
    }
}

@Composable
private fun ZoneScreen(game: GameViewModel) {
    ScreenFrame(game, "SELECT OCEAN ZONE", R.drawable.deep_ocean_background_asset) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp, 10.dp, 14.dp, 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(GameContent.zones) { zone ->
                val unlocked = game.player.rodLevel >= zone.requiredRod
                Box(
                    Modifier.fillMaxWidth().height(158.dp).clip(RoundedCornerShape(18.dp))
                        .border(2.dp, if (unlocked) Aqua else Color.Gray, RoundedCornerShape(18.dp))
                        .clickable(enabled = unlocked) { game.chooseZone(zone.id) }
                ) {
                    Image(painterResource(zone.background), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xD9001528), Color.Transparent))))
                    Column(Modifier.align(Alignment.CenterStart).padding(18.dp)) {
                        Text(zone.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                        Text(zone.subtitle, color = Color(0xFFC7F5FF), fontSize = 13.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("DEPTH  ${zone.depth.first}–${zone.depth.last} m", color = Gold, fontWeight = FontWeight.Bold)
                        Text(
                            if (unlocked) "TAP TO EXPLORE" else "LOCKED • ROD LEVEL ${zone.requiredRod}",
                            color = if (unlocked) Green else Color(0xFFFF8B78), fontWeight = FontWeight.Bold
                        )
                    }
                    if (!unlocked) {
                        Box(Modifier.fillMaxSize().background(Color(0x77000000)))
                        Text("LOCKED", Modifier.align(Alignment.Center), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

@Composable
private fun FishingScreen(game: GameViewModel) {
    val zone = GameContent.zones[game.selectedZone]
    val phase = rememberWavePhase()
    val sound = LocalGameSound.current
    val swim by rememberInfiniteTransition(label = "fish").animateFloat(
        initialValue = -14f, targetValue = 18f,
        animationSpec = infiniteRepeatable(tween(3400), RepeatMode.Reverse), label = "swim"
    )
    LaunchedEffect(game.phase) {
        if (game.phase == FishingPhase.BITE) sound?.play("bite")
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenWidth = maxWidth
        val screenHeight = maxHeight
        val waterTop = screenHeight * .32f
        val bob = bobOffset(phase, 5f).dp
        val boatWidth = screenWidth * .66f
        val boatHeight = boatWidth * .548f
        val hookX = screenWidth * .78f
        val hookTravel = screenHeight - waterTop - 90.dp
        val hookY = waterTop + 26.dp + hookTravel * game.hookProgress
        val fighting = game.phase == FishingPhase.FIGHT
        val bend = when {
            fighting -> if (game.reeling) 1f else .55f
            game.phase == FishingPhase.BITE -> .35f
            else -> 0f
        }

        Image(
            painterResource(zone.background), null,
            Modifier.fillMaxWidth().height(screenHeight - waterTop).align(Alignment.BottomCenter),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxWidth().height(screenHeight - waterTop).align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color(0x1A0090C8), Color(0xC2001328))))
        )
        Image(
            painterResource(R.drawable.seaweed_2), null,
            Modifier.align(Alignment.BottomStart).height(screenHeight * .16f).offset(x = 6.dp, y = 8.dp),
            contentScale = ContentScale.Fit
        )
        Image(
            painterResource(R.drawable.coral_1), null,
            Modifier.align(Alignment.BottomEnd).height(screenHeight * .13f).offset(x = (-10).dp, y = 10.dp),
            contentScale = ContentScale.Fit
        )
        if (!fighting) {
            Image(
                painterResource(zoneAmbientFish(game.selectedZone)), null,
                Modifier.align(Alignment.CenterStart).offset(x = swim.dp, y = screenHeight * .09f).size(96.dp),
                contentScale = ContentScale.Fit
            )
        }
        Image(
            painterResource(R.drawable.bubble_cluster_2), null,
            Modifier.align(Alignment.BottomCenter).offset(x = (-40).dp, y = -screenHeight * .18f - swim.dp)
                .height(70.dp).alpha(.55f),
            contentScale = ContentScale.Fit
        )

        // Sky, boat and rod: everything above the surface.
        Canvas(Modifier.fillMaxSize()) {
            drawSky(waterTop.toPx(), phase)
        }
        Image(
            painterResource(R.drawable.fishing_boat_asset), null,
            Modifier.width(boatWidth).height(boatHeight)
                .align(Alignment.TopStart)
                .offset(x = screenWidth * .02f, y = waterTop - boatHeight * .74f + bob)
                .graphicsLayer {
                    rotationZ = rollAngle(phase, 1.6f)
                    scaleX = -1f
                },
            contentScale = ContentScale.Fit
        )
        Canvas(Modifier.fillMaxSize()) {
            val waterY = waterTop.toPx()
            drawWaves(waterY, phase)

            val pivot = Offset(size.width * .47f, waterY - 40.dp.toPx() + bob.toPx())
            val tip = Offset(hookX.toPx(), waterY - screenHeight.toPx() * .13f + bob.toPx() + bend * 26.dp.toPx())
            drawRod(pivot, tip, bend)
            val hook = Offset(hookX.toPx(), hookY.toPx())
            drawFishingLine(tip, hook, if (fighting) 0f else .35f)
            drawHook(hook)
        }

        if (fighting || game.phase == FishingPhase.BITE) {
            val hooked = game.hookedFish
            if (hooked != null) {
                FishImage(
                    hooked,
                    Modifier.align(Alignment.TopStart)
                        .offset(x = hookX - 60.dp, y = hookY - 30.dp)
                        .size(96.dp)
                        .graphicsLayer { rotationZ = swim * (if (fighting) .9f else .3f) }
                )
            }
        }

        // One finger runs the whole cast: stop the hook, strike, then hold to reel.
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    game.onPress()
                    waitForUpOrCancellation()
                    game.onRelease()
                }
            }
        )

        TopStats(game, Modifier.align(Alignment.TopCenter))
        Column(Modifier.align(Alignment.TopStart).padding(top = 52.dp, start = 12.dp)) {
            RoundBack { game.back() }
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xB303253C))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(zone.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text("${game.currentDepth()} m", color = Aqua, fontSize = 15.sp, fontWeight = FontWeight.Black)
            }
        }

        if (fighting) {
            ReelGauge(
                game,
                Modifier.align(Alignment.CenterStart)
                    .offset(y = screenHeight * .09f)
                    .padding(start = 14.dp)
            )
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 38.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (game.phase) {
                FishingPhase.IDLE -> {
                    Text("Bait: ${game.player.bait}", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(7.dp))
                    GameButton(
                        if (game.player.bait > 0) "CAST LINE" else "NO BAIT",
                        enabled = game.player.bait > 0,
                        onClick = game::cast,
                        modifier = Modifier.width(230.dp),
                        soundName = "cast"
                    )
                    if (game.player.bait == 0) {
                        Text("Buy 5 bait • 100 gold", Modifier.clickable { game.buyBait() }.padding(8.dp), color = Gold)
                    }
                }
                FishingPhase.CASTING -> Prompt("Casting...", Aqua)
                FishingPhase.SINKING -> Prompt("TAP TO STOP AT DEPTH", Gold)
                FishingPhase.WAITING -> Prompt("Waiting for a bite...", Color.White)
                FishingPhase.BITE -> {
                    Prompt("TAP TO HOOK IT!", Gold)
                    LinearProgressIndicator(
                        progress = { game.biteProgress },
                        Modifier.fillMaxWidth(.7f).height(10.dp).clip(RoundedCornerShape(8.dp)),
                        color = Color(0xFFFF7A45)
                    )
                }
                FishingPhase.FIGHT -> Prompt(if (game.reeling) "REELING IN" else "HOLD TO REEL", Green)
                FishingPhase.ESCAPED -> Prompt(game.statusMessage ?: "It got away", Color(0xFFFF8B78))
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun Prompt(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 18.sp, fontWeight = FontWeight.Black,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/** Keep the fish inside the moving window: catch fills, tension drops. */
@Composable
private fun ReelGauge(game: GameViewModel, modifier: Modifier = Modifier) {
    val zone = game.zoneSize()
    val inZone = game.fishInZone()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(46.dp).fillMaxHeight(.5f).clip(RoundedCornerShape(23.dp))
                .background(Color(0xCC03253C))
                .border(3.dp, lerp(Aqua, Color(0xFFFF4E3A), game.tension), RoundedCornerShape(23.dp))
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
                val track = maxHeight
                Box(
                    Modifier.fillMaxWidth().height(track * zone)
                        .offset(y = track * (1f - zone - game.barPosition))
                        .clip(RoundedCornerShape(19.dp))
                        .background(if (inZone) Color(0x995BE07A) else Color(0x66FFFFFF))
                )
                Box(
                    Modifier.size(30.dp)
                        .offset(y = track * (1f - game.fishPosition) - 15.dp)
                        .align(Alignment.TopCenter)
                ) {
                    val hooked = game.hookedFish
                    if (hooked != null) {
                        FishImage(hooked, Modifier.fillMaxSize())
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.width(14.dp).fillMaxHeight(.5f).clip(RoundedCornerShape(7.dp)).background(Color(0xCC03253C))
        ) {
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(game.catchProgress.coerceIn(0f, 1f))
                    .align(Alignment.BottomCenter).clip(RoundedCornerShape(7.dp)).background(Gold)
            )
        }
    }
}

private fun zoneAmbientFish(zone: Int) = when (zone) {
    0 -> R.drawable.common_fish_1
    1 -> R.drawable.rare_fish_2
    2 -> R.drawable.rare_fish_4
    3 -> R.drawable.deep_sea_fish_1
    else -> R.drawable.deep_sea_fish_3
}

@Composable
private fun ResultScreen(game: GameViewModel) {
    val result = game.lastCatch ?: return
    val sound = LocalGameSound.current
    LaunchedEffect(result) {
        sound?.play(
            when {
                result.treasureName != null -> "chest"
                result.fish?.rarity == Rarity.LEGENDARY || result.isNew -> "rare"
                else -> "catch"
            }
        )
    }
    OceanBackground(R.drawable.deep_ocean_background_asset) {
        Column(
            Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (result.isNew) "NEW DISCOVERY!" else if (result.fish != null) "YOU CAUGHT!" else "TREASURE FOUND!",
                color = Gold, fontSize = 25.sp, fontWeight = FontWeight.Black
            )
            Spacer(Modifier.height(16.dp))
            GlassPanel(Modifier.fillMaxWidth()) {
                val fish = result.fish
                if (fish != null) {
                    FishImage(fish, Modifier.fillMaxWidth().height(210.dp))
                } else if (result.treasureImage != null) {
                    Image(
                        painterResource(result.treasureImage), null,
                        Modifier.fillMaxWidth().height(210.dp), contentScale = ContentScale.Fit
                    )
                }
                Text(
                    result.fish?.name ?: result.treasureName.orEmpty(),
                    color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
                )
                result.fish?.let {
                    Text(it.rarity.label, color = Color(it.rarity.color), fontWeight = FontWeight.Bold)
                    Text("%.2f kg".format(result.weight), color = Aqua, fontSize = 18.sp)
                    Text("Value: ${(it.value * (1 + result.weight / 20)).roundToInt()} gold", color = Gold)
                }
                if (result.treasureName != null) {
                    Text("+${result.gold} gold", color = Gold, fontSize = 18.sp)
                    if (result.pearls > 0) Text("+${result.pearls} pearls", color = Color(0xFFE1D9FF))
                }
            }
            Spacer(Modifier.height(18.dp))
            if (result.fish != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GameButton("KEEP", { game.collectResult(false) }, Modifier.weight(1f), Green)
                    GameButton("SELL", { game.collectResult(true) }, Modifier.weight(1f))
                }
            } else {
                GameButton("COLLECT", { game.collectResult(true) }, Modifier.fillMaxWidth(.7f))
            }
        }
    }
}

@Composable
private fun CollectionScreen(game: GameViewModel) {
    ScreenFrame(game, "FISH COLLECTION", R.drawable.deep_ocean_background_asset) {
        val discovered = game.player.catches.count { it.value > 0 }
        Column(Modifier.fillMaxSize()) {
            Text(
                "$discovered / ${GameContent.fish.size} species discovered",
                color = Aqua, modifier = Modifier.fillMaxWidth().padding(10.dp), textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(10.dp, 0.dp, 10.dp, 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(GameContent.fish) { fish ->
                    val count = game.player.catches[fish.id] ?: 0
                    GlassPanel(Modifier.height(190.dp)) {
                        if (count > 0) {
                            FishImage(fish, Modifier.fillMaxWidth().height(95.dp))
                            Text(fish.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(fish.rarity.label, color = Color(fish.rarity.color), fontSize = 12.sp)
                            Text("Caught: $count", color = Aqua, fontSize = 12.sp)
                        } else {
                            Box(Modifier.fillMaxWidth().height(105.dp), contentAlignment = Alignment.Center) {
                                Text("?", color = Color.White.copy(alpha = .35f), fontSize = 62.sp, fontWeight = FontWeight.Black)
                            }
                            Text("Undiscovered", color = Color.Gray, fontWeight = FontWeight.Bold)
                            Text("Depth ${fish.minDepth}+ m", color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TreasureScreen(game: GameViewModel) {
    val treasures = listOf(
        "Captain's Chest" to R.drawable.treasure_chest_1,
        "Ancient Chest" to R.drawable.treasure_chest_2,
        "Royal Chest" to R.drawable.treasure_chest_3,
        "Ancient Amulet" to R.drawable.ancient_ocean_amulet_asset,
        "Golden Compass" to R.drawable.explorer_compass_asset,
        "Pearl" to R.drawable.pearl_asset
    )
    ScreenFrame(game, "TREASURE COLLECTION", R.drawable.sunken_ruins_background_asset) {
        LazyVerticalGrid(
            GridCells.Fixed(2), contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(treasures) { item ->
                val count = game.player.treasures[item.first] ?: 0
                GlassPanel(Modifier.height(185.dp)) {
                    if (count > 0) {
                        Image(painterResource(item.second), null, Modifier.fillMaxWidth().height(110.dp), contentScale = ContentScale.Fit)
                        Text(item.first, color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text("Found: $count", color = Gold)
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("?", color = Color.White.copy(.3f), fontSize = 64.sp, fontWeight = FontWeight.Black)
                                Text("Undiscovered", color = Color.Gray)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpgradesScreen(game: GameViewModel) {
    ScreenFrame(game, "EXPEDITION UPGRADES", R.drawable.shallow_ocean_background_asset) {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp, 16.dp, 14.dp, 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                UpgradeCard(
                    "Fishing Rod", "Reach greater depths", game.player.rodLevel,
                    R.drawable.fishing_rod_asset, game.upgradeCost(game.player.rodLevel),
                    game.player.gold >= game.upgradeCost(game.player.rodLevel)
                ) { game.upgrade("rod") }
            }
            item {
                UpgradeCard(
                    "Fishing Boat", "Capacity and expedition range", game.player.boatLevel,
                    R.drawable.fishing_boat_asset, game.upgradeCost(game.player.boatLevel),
                    game.player.gold >= game.upgradeCost(game.player.boatLevel)
                ) { game.upgrade("boat") }
            }
            item {
                UpgradeCard(
                    "Lucky Gear", "Better rare catch chance", game.player.luckLevel,
                    R.drawable.fishing_equipment_2, game.upgradeCost(game.player.luckLevel),
                    game.player.gold >= game.upgradeCost(game.player.luckLevel)
                ) { game.upgrade("luck") }
            }
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.fishing_bait_1), null, Modifier.size(100.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Bait Pack", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("+5 bait", color = Aqua)
                            GameButton("BUY • 100", game::buyBait, enabled = game.player.gold >= 100)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpgradeCard(
    title: String, subtitle: String, level: Int, @DrawableRes image: Int,
    cost: Int, affordable: Boolean, onClick: () -> Unit
) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(image), null, Modifier.size(120.dp), contentScale = ContentScale.Fit)
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp)
                Text("Level $level / 8", color = Gold, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color(0xFFC6EAF4), fontSize = 12.sp)
                Spacer(Modifier.height(7.dp))
                GameButton(
                    if (level >= 8) "MAX LEVEL" else "UPGRADE • $cost",
                    onClick, enabled = affordable && level < 8, soundName = "upgrade"
                )
            }
        }
    }
}

@Composable
private fun QuestsScreen(game: GameViewModel) {
    data class Quest(val id: String, val title: String, val current: Int, val target: Int, val gold: Int, val pearls: Int)
    val rareCaught = GameContent.fish.filter { it.rarity >= Rarity.RARE }.sumOf { game.player.catches[it.id] ?: 0 }
    val quests = listOf(
        Quest("catch10", "Catch 10 fish", game.player.totalCatches, 10, 500, 2),
        Quest("depth100", "Reach 100 m depth", game.player.bestDepth, 100, 650, 3),
        Quest("rare3", "Catch 3 rare fish", rareCaught, 3, 800, 5),
        Quest("species8", "Discover 8 species", game.player.catches.size, 8, 1200, 8)
    )
    ScreenFrame(game, "CAPTAIN'S QUESTS", R.drawable.sunken_ruins_background_asset) {
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp, 16.dp, 14.dp, 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(quests) { quest ->
                val complete = quest.current >= quest.target
                val claimed = quest.id in game.claimedQuests
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(quest.title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (quest.current.toFloat() / quest.target).coerceIn(0f, 1f) },
                        Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(8.dp)),
                        color = if (complete) Green else Aqua
                    )
                    Text("${minOf(quest.current, quest.target)} / ${quest.target}", color = Color.White)
                    Text("${quest.gold} gold • ${quest.pearls} pearls", color = Gold)
                    if (complete) {
                        GameButton(if (claimed) "CLAIMED" else "CLAIM", {
                            game.claimQuest(quest.id, quest.gold, quest.pearls)
                        }, enabled = !claimed)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(game: GameViewModel) {
    ScreenFrame(game, "SETTINGS", R.drawable.deep_ocean_background_asset) {
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassPanel(Modifier.fillMaxWidth()) {
                SettingToggle("Music", game.player.music) { game.setOption("music", it) }
                SettingToggle("Sound effects", game.player.sound) { game.setOption("sound", it) }
                SettingToggle("Vibration", game.player.vibration) { game.setOption("vibration", it) }
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Language", color = Color.White, fontWeight = FontWeight.Bold)
                    Text("English", color = Gold, fontWeight = FontWeight.Bold)
                }
            }
            GlassPanel(Modifier.fillMaxWidth()) {
                Text("HELP & LEGAL", color = Gold, fontWeight = FontWeight.Black)
                LegalRow("Privacy Policy") { game.navigate(GameScreen.PRIVACY) }
                LegalRow("Support") { game.navigate(GameScreen.SUPPORT) }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Deep Bass Quest\nVersion 1.0.0\nProgress is saved on this device.",
                color = Color.White.copy(.7f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(54.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Green)
        )
    }
}

@Composable
private fun LegalRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold)
        Text("›", color = Aqua, fontSize = 22.sp)
    }
}

@Composable
private fun WebPageScreen(game: GameViewModel, title: String, url: String) {
    var failed by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(Color(0xFF061D2D))) {
        Header(title) { game.back() }
        if (failed) {
            Column(
                Modifier.fillMaxSize().padding(30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("This page needs an internet connection.", color = Color.White, textAlign = TextAlign.Center, fontSize = 18.sp)
                Spacer(Modifier.height(15.dp))
                GameButton("TRY AGAIN", {
                    failed = false
                    reloadKey++
                })
                Text(
                    "The game itself remains fully playable offline.",
                    color = Color.White.copy(.65f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp)
                )
            }
        } else {
            key(reloadKey) {
                AndroidView(
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(AndroidColor.WHITE)
                            settings.javaScriptEnabled = false
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun onReceivedError(
                                    view: WebView?, request: WebResourceRequest?, error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) failed = true
                                }
                            }
                            loadUrl(url)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ScreenFrame(
    game: GameViewModel,
    title: String,
    @DrawableRes background: Int,
    content: @Composable () -> Unit
) {
    OceanBackground(background) {
        Column(Modifier.fillMaxSize()) {
            Header(title, game::back)
            TopStats(game)
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@Composable
private fun Header(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(54.dp).background(DeepNavy).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RoundBack(onBack)
        Text(
            title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp,
            modifier = Modifier.weight(1f), textAlign = TextAlign.Center
        )
        Spacer(Modifier.size(40.dp))
    }
}

@Composable
private fun TopStats(game: GameViewModel, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(Color(0xD9021A2B)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End
    ) {
        StatPill(R.drawable.gold_bar_asset, game.player.gold.toString())
        Spacer(Modifier.width(7.dp))
        StatPill(R.drawable.pearl_asset, game.player.pearls.toString())
        Spacer(Modifier.width(7.dp))
        StatPill(R.drawable.fishing_bait_1, game.player.bait.toString())
    }
}

@Composable
private fun StatPill(@DrawableRes icon: Int, value: String) {
    Row(
        Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(Color(0xFF0C4260))
            .padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(icon), null, Modifier.size(26.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(6.dp))
        Text(value, color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
    }
}

@Composable
private fun RoundBack(onClick: () -> Unit) {
    val sound = LocalGameSound.current
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Ocean.darken(.3f))
            .clickable {
                sound?.play("click")
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(Ocean.lighten(.2f), Ocean))),
            contentAlignment = Alignment.Center
        ) {
            Text("‹", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun OceanBackground(@DrawableRes image: Int, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF021C30))) {
        Image(painterResource(image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color(0x4400172B)))
        content()
    }
}

@Composable
private fun GlassPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.shadow(7.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp))
            .background(Navy).border(1.dp, Color(0x664ED5EB), RoundedCornerShape(16.dp)).padding(13.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

/**
 * Chunky arcade button: gradient face, solid bottom lip and a press that
 * sinks the face into the lip, so taps feel physical.
 */
@Composable
private fun GameButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Gold,
    enabled: Boolean = true,
    soundName: String = "click",
    height: Dp = 54.dp,
    fontSize: TextUnit = 15.sp
) {
    val sound = LocalGameSound.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val lip = 5.dp
    val sink by animateDpAsState(if (pressed && enabled) lip else 0.dp, label = "press")
    val face = if (enabled) color else Color(0xFF63767F)
    val shadow = if (enabled) face.darken(.34f) else Color(0xFF3F4C53)
    val label = if (enabled) face.darken(.72f) else Color(0xFFD3DBDF)

    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(shadow)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                sound?.play(soundName)
                onClick()
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Box(
            Modifier.fillMaxWidth().height(height - lip).offset(y = sink)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(face.lighten(.22f), face)))
                .border(2.dp, Color(0x4DFFFFFF), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                color = label,
                fontWeight = FontWeight.Black,
                fontSize = fontSize,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
    }
}

@Composable
private fun SmallMenuButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GameButton(
        text = text,
        onClick = onClick,
        modifier = modifier.width(152.dp),
        color = Ocean,
        height = 50.dp,
        fontSize = 13.sp
    )
}

private fun Color.darken(amount: Float) = Color(
    red = red * (1f - amount), green = green * (1f - amount), blue = blue * (1f - amount), alpha = alpha
)

private fun Color.lighten(amount: Float) = Color(
    red = red + (1f - red) * amount,
    green = green + (1f - green) * amount,
    blue = blue + (1f - blue) * amount,
    alpha = alpha
)

/** Colour morphs reuse a base sprite, so tint them while keeping the shading. */
@Composable
private fun FishImage(fish: Fish, modifier: Modifier = Modifier) {
    Image(
        painterResource(fish.image), fish.name,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        colorFilter = fish.tint?.let { ColorFilter.tint(Color(it), BlendMode.Modulate) }
    )
}
