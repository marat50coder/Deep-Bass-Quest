import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// ╔══════════════════════════════════════════════════════════════════════════╗
// ║  Per-build identity generator                                             ║
// ║                                                                           ║
// ║  A single secret in tide.properties (tide.seed) is expanded here into     ║
// ║  the full set of storage names, bridge tokens, cipher parameters, timing  ║
// ║  constants and the User-Agent version tuple that this binary is compiled  ║
// ║  with. The expansion happens on the build host; only the results land in  ║
// ║  BuildConfig, so the recipe never rides along inside the APK.             ║
// ║                                                                           ║
// ║  Every shipped title draws its own seed, so no two binaries agree on a    ║
// ║  preference filename, a JS marker, an encoded byte block or a timing      ║
// ║  literal — the details a static clustering pass keys on even after class  ║
// ║  names have been mangled.                                                 ║
// ╚══════════════════════════════════════════════════════════════════════════╝

val tideFile = rootProject.file("tide.properties")
val tide = Properties().apply {
    if (tideFile.exists()) tideFile.inputStream().use { load(it) }
}
fun opt(name: String, orElse: String = ""): String =
    (tide.getProperty(name) ?: orElse).trim()

val seed        = opt("tide.seed", "REPLACE-PER-TITLE")
val bundleId    = opt("tide.bundleId", "com.deepbassquest.deepbassquestgame")
val storeLabel  = opt("tide.appLabel", "Deep Bass Quest")
val vCode       = opt("tide.versionCode", "1").toInt()
val vName       = opt("tide.versionName", "1.0.0")

if (seed == "REPLACE-PER-TITLE") {
    logger.warn(
        "[tide] tide.properties absent or tide.seed still the placeholder. The " +
        "build works, but every generated token is the default and must not ship. " +
        "Run `gradlew tideSeed`, paste it into tide.properties."
    )
}

// ── Deterministic stream from the seed ──────────────────────────────────────
// A domain-separated, repeatedly-hashed digest of the seed is turned into a
// 64-bit state and walked with a xorshift generator. Same seed → same build;
// a one-character change → a build that shares nothing with the previous one.
class SeedStream(secret: String) {
    private var state: Long = run {
        var d = MessageDigest.getInstance("SHA-256")
            .digest(("dbq.tide.identity/2" + '\u001f' + secret).toByteArray(Charsets.UTF_8))
        repeat(6) { d = MessageDigest.getInstance("SHA-256").digest(d) }
        var lo = 0L; var hi = 0L
        for (i in 0 until 8) lo = (lo shl 8) or (d[i].toLong() and 0xFF)
        for (i in 24 until 32) hi = (hi shl 8) or (d[i].toLong() and 0xFF)
        (lo * 0x9E3779B97F4A7C15uL.toLong()) xor hi
    }
    private fun next(): Long {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 7)
        x = x xor (x shl 17)
        state = x
        return x and Long.MAX_VALUE
    }
    fun int(lo: Int, hi: Int): Int = (next() % (hi - lo + 1)).toInt() + lo
    fun long(lo: Long, hi: Long): Long = next() % (hi - lo + 1) + lo
    fun <T> among(items: List<T>): T = items[(next() % items.size).toInt()]
    fun word(minLen: Int, maxLen: Int): String {
        val alphabet = ('a'..'z').toList()
        val len = int(minLen, maxLen)
        return (0 until len).map { alphabet[(next() % alphabet.size).toInt()] }.joinToString("")
    }
}
val rng = SeedStream(seed)

fun quote(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// ── Cipher parameters for the runtime string mask (see keel/Unmask.kt) ──────
val maskKey: IntArray = IntArray(rng.int(28, 44)) { rng.int(0, 255) }
val maskMul: Int      = rng.int(3, 255) or 1
val maskOff: Int      = rng.int(0, 255)
val maskMode: Int     = opt("tide.codecMode", "2").toInt().coerceIn(1, 3)

fun mixByte(i: Int): Int = when (maskMode) {
    1    -> (i * maskMul + maskOff + (i shr 2)) and 0xFF
    2    -> ((i + 1) * maskMul + (maskOff xor i)) and 0xFF
    else -> (i * i * maskMul + maskOff) and 0xFF
}
fun mask(text: String): String {
    if (text.isBlank()) return "new int[0]"
    val bytes = text.toByteArray(Charsets.UTF_8)
    val n = maskKey.size
    val hex = bytes.mapIndexed { i, raw ->
        val enc = ((raw.toInt() and 0xFF) xor (maskKey[i % n] and 0xFF) xor mixByte(i)) and 0xFF
        "0x%02X".format(enc)
    }.joinToString(",")
    return "new int[]{$hex}"
}

// ── Generated identifiers, constants and markers ────────────────────────────
val storeOpen  = "p_" + rng.word(6, 10)
val storeLock  = "v_" + rng.word(6, 10)
val fMode      = rng.word(5, 9)
val fDest      = rng.word(5, 9)
val fTtl       = rng.word(5, 9)
val fCold      = rng.word(5, 9)
val fSnooze    = rng.word(5, 9)
val fGrant     = rng.word(5, 9)
val fOsDeny    = rng.word(5, 9)
val fToken     = rng.word(5, 9)
val fKbPort    = rng.word(5, 9)
val fKbLand    = rng.word(5, 9)

val insetMark  = "__" + rng.word(4, 8)
val kbMark     = "__" + rng.word(4, 8)
val jsBridge   = rng.word(5, 9).replaceFirstChar { it.uppercase() }

val channelId  = "n_" + rng.word(6, 10)
val channelName = rng.among(listOf(
    "Promotions", "Bonuses", "Updates", "Offers", "Rewards", "Deals", "News", "Highlights"
))

// Drawn last so appending future values never shifts the tokens above — an
// already-published title must keep finding its own state after an update.
val fOsAsked   = rng.word(5, 9)

// Fixed by product design, not a fingerprint: a skipped prompt returns in 3 days.
val snoozeSeconds  = 3L * 24 * 60 * 60
val tConfig        = rng.long(12_000L, 20_000L)
val tAttrFirst     = rng.long(24_000L, 36_000L)
val tAttrBack      = rng.long(8_000L, 13_000L)
val tDeepLink      = rng.long(4_000L, 6_500L)
val tGrace         = rng.long(2_800L, 4_800L)
val tInset         = rng.long(550L, 1_300L)
val tPulse         = rng.long(3_200L, 6_000L)
val hopBudget      = rng.int(5, 8)

val chromeMajor = rng.among(listOf(146, 147, 148, 149, 150))
val chromeBuild = rng.int(6900, 7900)
val chromePatch = rng.int(40, 250)

// ── Signing ─────────────────────────────────────────────────────────────────
val signProps = Properties()
val signFile = rootProject.file("keystore/keystore.properties")
val signable = signFile.exists()
if (signable) signFile.inputStream().use { signProps.load(it) }

android {
    namespace = "com.deepbassquest.deepbassquestgame"
    compileSdk = 36

    defaultConfig {
        applicationId = bundleId
        minSdk = 24
        targetSdk = 36
        versionCode = vCode
        versionName = vName

        manifestPlaceholders["storeLabel"]     = storeLabel
        manifestPlaceholders["notifChannelId"] = channelId
        manifestPlaceholders["oneLinkHost"]    = opt("tide.oneLinkHost", "nolink.invalid")
        manifestPlaceholders["oneLinkVerify"]  = opt("tide.oneLinkVerify", "false")

        buildConfigField("String",  "IDENT_BUNDLE",  quote(bundleId))
        buildConfigField("String",  "IDENT_LABEL",   quote(storeLabel))
        buildConfigField("String",  "UA_TAG_TOKEN",  quote(opt("tide.uaAppToken", "App")))
        buildConfigField("boolean", "UA_TAG_ON",     (opt("tide.uaAppSuffix", "false") == "true").toString())

        buildConfigField("int[]", "CRYPT_ENDPOINT", mask(opt("tide.configEndpoint")))
        buildConfigField("int[]", "CRYPT_TRACKER",  mask(opt("tide.appsFlyerKey")))
        buildConfigField("int[]", "CRYPT_FBPROJ",   mask(opt("tide.firebaseProject")))

        buildConfigField("int[]", "MASK_KEY", "new int[]{${maskKey.joinToString(",") { "0x%02X".format(it) }}}")
        buildConfigField("int",   "MASK_MUL",  maskMul.toString())
        buildConfigField("int",   "MASK_OFF",  maskOff.toString())
        buildConfigField("int",   "MASK_MODE", maskMode.toString())

        buildConfigField("String", "STORE_OPEN", quote(storeOpen))
        buildConfigField("String", "STORE_LOCK", quote(storeLock))
        buildConfigField("String", "F_MODE",     quote(fMode))
        buildConfigField("String", "F_DEST",     quote(fDest))
        buildConfigField("String", "F_TTL",      quote(fTtl))
        buildConfigField("String", "F_COLD",     quote(fCold))
        buildConfigField("String", "F_SNOOZE",   quote(fSnooze))
        buildConfigField("String", "F_GRANT",    quote(fGrant))
        buildConfigField("String", "F_OSDENY",   quote(fOsDeny))
        buildConfigField("String", "F_OSASK",    quote(fOsAsked))
        buildConfigField("String", "F_TOKEN",    quote(fToken))
        buildConfigField("String", "F_KBP",      quote(fKbPort))
        buildConfigField("String", "F_KBL",      quote(fKbLand))

        buildConfigField("String", "JS_INSET_MARK", quote(insetMark))
        buildConfigField("String", "JS_KB_MARK",    quote(kbMark))
        buildConfigField("String", "JS_BRIDGE",     quote(jsBridge))

        buildConfigField("String", "CH_ID",    quote(channelId))
        buildConfigField("String", "CH_LABEL", quote(channelName))

        buildConfigField("long", "TTL_SNOOZE_S",   "${snoozeSeconds}L")
        buildConfigField("long", "T_CONFIG_MS",    "${tConfig}L")
        buildConfigField("long", "T_ATTR_FIRST_MS","${tAttrFirst}L")
        buildConfigField("long", "T_ATTR_BACK_MS", "${tAttrBack}L")
        buildConfigField("long", "T_DEEPLINK_MS",  "${tDeepLink}L")
        buildConfigField("long", "T_GRACE_MS",     "${tGrace}L")
        buildConfigField("long", "T_INSET_MS",     "${tInset}L")
        buildConfigField("long", "T_PULSE_MS",     "${tPulse}L")
        buildConfigField("int",  "HOP_BUDGET",     hopBudget.toString())

        buildConfigField("int", "CH_MAJOR", chromeMajor.toString())
        buildConfigField("int", "CH_BUILD", chromeBuild.toString())
        buildConfigField("int", "CH_PATCH", chromePatch.toString())
    }

    signingConfigs {
        if (signable) create("release") {
            storeFile     = rootProject.file(signProps["storeFile"] as String)
            storePassword = signProps["storePassword"] as String
            keyAlias      = signProps["keyAlias"] as String
            keyPassword   = signProps["keyPassword"] as String
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (signable) signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            buildConfigField("String", "FORCE_URL", "\"\"")
        }
        debug {
            versionNameSuffix = "-debug"
            buildConfigField("String", "FORCE_URL", quote(opt("tide.debugForceUrl")))
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    bundle {
        language { enableSplit = true }
        density  { enableSplit = true }
        abi      { enableSplit = true }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Firebase plugin only once its config file is in place. Keeps the project
// buildable until the Firebase credentials are provided.
if (rootProject.file("app/google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

dependencies {
    // ── Native game (white part) — Jetpack Compose ──
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // ── Gray flow (dependency versions intentionally staggered per title) ──
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.11.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging-ktx")
    implementation("com.google.firebase:firebase-analytics-ktx")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    implementation("com.google.firebase:firebase-appcheck-debug")

    implementation("com.appsflyer:af-android-sdk:6.15.2")
    implementation("com.android.installreferrer:installreferrer:2.2")
}

// ── tideSeed: print a fresh seed to paste into tide.properties ───────────────
tasks.register("tideSeed") {
    group = "tide"
    description = "Print a fresh cryptographic seed for tide.properties."
    doLast {
        val raw = ByteArray(24)
        SecureRandom().nextBytes(raw)
        println("tide.seed = " + Base64.getUrlEncoder().withoutPadding().encodeToString(raw))
    }
}

// ── tideReport: dump the generated identity for cross-title diffing ──────────
tasks.register("tideReport") {
    group = "tide"
    description = "Print the generated per-title identity (do not commit output)."
    doLast {
        println("── tide identity (seed ${seed.take(6)}…) ──")
        println("bundle        = $bundleId")
        println("prefs open    = $storeOpen")
        println("prefs lock    = $storeLock")
        println("channel       = $channelId ($channelName)")
        println("js marks      = $insetMark / $kbMark  bridge=$jsBridge")
        println("cipher        = mode $maskMode mul=$maskMul off=$maskOff keylen=${maskKey.size}")
        println("timings ms    = cfg $tConfig / first $tAttrFirst / back $tAttrBack")
        println("hop budget    = $hopBudget")
        println("chrome UA     = $chromeMajor.0.$chromeBuild.$chromePatch")
    }
}
