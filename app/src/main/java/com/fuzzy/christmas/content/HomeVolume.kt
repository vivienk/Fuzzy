package com.fuzzy.christmas.content

import com.fuzzy.christmas.model.*
import com.fuzzy.christmas.network.FuzzyCardClient
import com.fuzzy.christmas.network.TripoGiftClient
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.MainThread
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.platform.containers.OpenStageResult
import com.pico.spatial.ui.platform.containers.StageStyle
import com.pico.spatial.ui.platform.containers.openStage
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.geometry.Offset3D
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

private val Cream = Color(0xFFFFF6EB)
private val Cocoa = Color(0xFF50392E)
private val Cranberry = Color(0xFFAC5144)
private data class NativeEffect(val entity: Entity, val kind: String, val position: Vector3, val phase: Float, val tree: Boolean, val size: Float, val opacity: OpacityControllerComponent)
private data class ObjectTargetSpec(val title: String, val icon: String, val actionLabel: String, val anchor: Vector3)
private val objectTargets = mapOf(
    "feed-adult" to ObjectTargetSpec("Hungry moose", "🥕", "Offer carrot", Vector3(2.84f, 2.35f, 2.67f)),
    "feed-calf" to ObjectTargetSpec("Little moose", "🥕", "Offer carrot", Vector3(4.06f, 1.95f, 2.10f)),
    "fish" to ObjectTargetSpec("Ice fishing", "🎣", "Cast line", Vector3(6.12f, 2.12f, .30f)),
    "owl" to ObjectTargetSpec("Winter post owl", "✉", "Send letter", Vector3(-2.8f, 5.45f, 3f)),
    "postman" to ObjectTargetSpec("Gingerbread postman", "✉", "Deliver card", Vector3(-3.18f, 1.45f, 3.25f)),
    "greeter" to ObjectTargetSpec("Candy cane greeter", "🍭", "Say hello", Vector3(-.07f, 1.55f, 2.68f)),
    "santa-cookie" to ObjectTargetSpec("Santa cookie", "🎅", "Make a wish", Vector3(.86f, 1.75f, .27f)),
    "courier" to ObjectTargetSpec("Gift courier", "🎁", "Open delivery", Vector3(3.17f, 1.4f, 3.42f)),
)
/**
 * Every character that reacts when tapped: it hops with a squash and stretch, a heart and its
 * own icon pop up over its head, and a chime plays. [height] is roughly the character's head
 * height above its feet, in the character's own (unscaled) units.
 */
private data class Reactor(val node: String, val key: String, val title: String, val icon: String, val height: Float, val lines: List<String>)
// The walking elves, wizards and Candy Land cookies keep the lines they had in the web card;
// each tap says the next line in turn. Everyone else has short lines in the same spirit.
private val reactors = mapOf(
    WinterWorld.Village to listOf(
        Reactor("Walking elf 1", "elf-1", "A busy elf", "🎁", 1.7f, listOf("👋 🎄", "🎁 ✨")),
        Reactor("Walking elf 2", "elf-2", "A busy elf", "⭐", 1.7f, listOf("☃️ ❄️", "🧣 💙")),
        Reactor("Walking elf 3", "elf-3", "A busy elf", "🎄", 1.7f, listOf("🍪 🥛", "🎅 ❤️")),
        Reactor("Walking elf 4", "elf-4", "A busy elf", "🎁", 1.7f, listOf("🚂 🔔", "🦌 ✨")),
        Reactor("Gift maker 1", "gift-maker-1", "A gift-wrapping elf", "🎀", 1.7f, listOf("🎀 Wrapped with love!", "✂️ Snip, fold, tie!")),
        Reactor("Gift maker 2", "gift-maker-2", "A gift-wrapping elf", "🎀", 1.7f, listOf("🎁 One more bow!", "✨ Nearly ready!")),
        Reactor("Ice fishing elf", "fishing-elf", "The ice-fishing elf", "🐟", 1.5f, listOf("🎣 Shh, they're biting!", "🐟 Want a turn?")),
    ),
    WinterWorld.Academy to listOf(
        Reactor("Letter delivery owl", "owl", "The winter post owl", "✉", .9f, listOf("✉ Post for you!", "🦉 Hoo-hoo!")),
        Reactor("Snowy post owl", "snowy-owl", "A snowy owl", "🦉", .9f, listOf("🦉 Hoo-hoo!", "❄️ Lovely snow tonight!")),
        Reactor("Sapphire academy mage", "mage", "The academy mage", "✨", 1.3f, listOf("✨ Starlight!", "🌟 Make a wish!")),
        Reactor("Bookbinder apprentice", "apprentice", "The bookbinder's apprentice", "📖", 1.3f, listOf("📖 A page of magic!", "🪄 Mischief managed!")),
        Reactor("Owl post broom rider", "broom-rider", "The broom rider", "🧹", 1.2f, listOf("🧹 Catch the breeze!", "🌙 See you by moonrise!")),
        Reactor("Polar bear", "polar-bear", "The polar bear", "❄", 1.2f, listOf("❄️ Brrr-illiant!", "🐻‍❄️ Big snowy hug!")),
    ),
    WinterWorld.Candy to listOf(
        Reactor("Gingerbread postman", "postman", "The gingerbread postman", "✉", 1.9f, listOf("✉ A letter for you!", "📮 Fresh from the oven!")),
        Reactor("Candy cane greeter", "greeter", "The candy cane greeter", "🍭", 1.6f, listOf("🍭 One peppermint spin!")),
        Reactor("Santa cookie", "santa-cookie", "The Santa cookie", "🎅", 1.6f, listOf("🎅 A tip of my hat to you!")),
        Reactor("Wrapped gift courier", "courier", "The gift courier", "🎁", 1.6f, listOf("🎁 Special delivery!")),
        Reactor("Raspberry gummy bear", "gummy-raspberry", "A raspberry gummy bear", "🍬", 1.6f, listOf("🍬 So sweet of you!", "💗 Bear hug!")),
        Reactor("Lime gummy bear", "gummy-lime", "A lime gummy bear", "🍬", 1.6f, listOf("🍬 Zesty hello!", "💚 Bear hug!")),
        Reactor("Tangerine gummy bear", "gummy-tangerine", "A tangerine gummy bear", "🍬", 1.6f, listOf("🍬 Hi, sugar!", "🧡 Bear hug!")),
    ),
)
// Owl wings flap from code: the wing tracks in the Wizard world's clip did not move on PICO.
// [centre] and [swing] are degrees about the wing's z axis; [sign] mirrors the two sides.
private class OwlWing(val entity: Entity, val sign: Float, val centre: Float, val swing: Float, val flapsPerSecond: Float)
private const val REACTION_MILLIS = 1_100L
// A hand pinch takes a moment; two seconds to reel in was too tight on the headset.
private const val REEL_WINDOW_MILLIS = 3_500L

// Moose feeding is prompted by a single, occasional thought bubble.  Keeping the two moose
// out of the always-visible character set prevents duplicate carrots over the same characters.
private val characterBubbleKeys = objectTargets.keys - setOf("fish", "feed-adult", "feed-calf")
private val santaGiftIdeas = listOf(
    "A tiny red bicycle with a holly-filled basket",
    "A steaming mug of cocoa with tiny marshmallows",
    "A cozy snow globe with a miniature Christmas village",
    "A cheerful little reindeer wearing a cranberry scarf",
    "A golden music box with a dancing snowflake",
    "A hand-painted sled piled with wrapped presents",
)
private fun Entity.transform() = components[TransformComponent::class.java]

private const val TAG = "FuzzyWorlds"
// Email sending needs the /api/email endpoint deployed with a Resend key. Until then the
// creator only sees the copyable link; flip this to true once delivery is live.
private const val EMAIL_DELIVERY_ENABLED = false
private const val SOUNDTRACK_TAG = "FuzzySoundtrack"

private data class MusicChoice(val asset: String, val title: String, val artist: String)
private data class NoteFontChoice(val key: String, val label: String, val resource: Int)
private val noteFontChoices = listOf(
    NoteFontChoice("some_weatz", "Some Weatz", com.fuzzy.christmas.R.font.some_weatz),
    NoteFontChoice("better_grade", "Better Grade", com.fuzzy.christmas.R.font.better_grade),
    NoteFontChoice("bright_sunshine", "Bright Sunshine", com.fuzzy.christmas.R.font.bright_sunshine),
    NoteFontChoice("bulgatti", "Bulgatti", com.fuzzy.christmas.R.font.bulgatti),
    NoteFontChoice("cookie_monster", "Cookie Monster", com.fuzzy.christmas.R.font.cookie_monster),
    NoteFontChoice("gracility", "Gracility", com.fuzzy.christmas.R.font.gracility),
    NoteFontChoice("great_day", "Great Day", com.fuzzy.christmas.R.font.great_day),
    NoteFontChoice("hello_ketta", "Hello Ketta", com.fuzzy.christmas.R.font.hello_ketta),
    NoteFontChoice("lovely_home", "Lovely Home", com.fuzzy.christmas.R.font.lovely_home),
    NoteFontChoice("motterdam", "Motterdam", com.fuzzy.christmas.R.font.motterdam),
    NoteFontChoice("new_christmas_two", "New Christmas Two", com.fuzzy.christmas.R.font.new_christmas_two),
    NoteFontChoice("bleury_saint", "Bleury Saint", com.fuzzy.christmas.R.font.bleury_saint),
    NoteFontChoice("chalk_hand_lettering", "Chalk Hand Lettering", com.fuzzy.christmas.R.font.chalk_hand_lettering),
    NoteFontChoice("shine", "Shine", com.fuzzy.christmas.R.font.shine),
    NoteFontChoice("sweet_getaway", "Sweet Getaway", com.fuzzy.christmas.R.font.sweet_getaway),
    NoteFontChoice("simple_reason", "The Simple Reason", com.fuzzy.christmas.R.font.simple_reason),
)
@Composable
private fun noteFontFamily(key: String): FontFamily = FontFamily(Font(noteFontChoices.firstOrNull { it.key == key }?.resource ?: com.fuzzy.christmas.R.font.some_weatz))
private val musicChoices = listOf(
    MusicChoice("toymakers-workshop.mp3", "Toymaker's Workshop", "Fuzzy original"),
    MusicChoice("chasing-snowflakes.mp3", "Chasing Snowflakes", "Geoff Harvey · Purple Planet Music"),
    MusicChoice("christmas-jazz.mp3", "Christmas Jazz", "Maarten Schellekens · Sorriso"),
    MusicChoice("christmas-coming.mp3", "It's Christmas Coming", "Serjilio"),
    MusicChoice("snowbound-bossa.mp3", "Snowbound Bossa", "Veslair Music"),
)

private fun createSoundtrack(context: Context, asset: String): MediaPlayer? = runCatching {
    val descriptor = context.assets.openFd(asset)
    MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
        descriptor.close()
        isLooping = true
        setVolume(1f, 1f)
        prepare()
    }
}.onFailure { android.util.Log.e(SOUNDTRACK_TAG, "Could not prepare $asset", it) }
    .getOrNull()

private enum class WinterWorld(
    val title: String,
    val asset: String,
    val mailbox: Vector3,
    val position: Vector3,
    val scale: Float,
    val viewYaw: Float,
    val animation: String? = null,
) {
    Village(
        "North Pole – Santa Village",
        "north-pole.glb",
        Vector3(0f, .28f, 0f),
        Vector3(-.372f, -.208f, .008f),
        .05173221f,
        -18f,
        "Santa flight",
    ),
    Academy(
        "Wizardry Magic Christmas",
        "academy.glb",
        Vector3(0f, .28f, 0f),
        Vector3(-.354f, -.331f, 0f),
        .06728761f,
        -30f,
        "Winter post",
    ),
    Candy(
        "Funky Candy Land",
        "candy.glb",
        Vector3(0f, .28f, 0f),
        Vector3(-.363f, -.315f, -.004f),
        .06753891f,
        -30f,
        "Candy village greetings",
    ),
}

private const val UNPACK_MILLIS = 2_600

// Progress of one beat of the unpacking within the whole 0..1 timeline.
private fun beat(progress: Float, start: Float, end: Float) = ((progress - start) / (end - start)).coerceIn(0f, 1f)
private fun easeOut(t: Float) = 1f - (1f - t) * (1f - t) * (1f - t)
private fun easeInOut(t: Float) = t * t * (3f - 2f * t)
// Settles slightly past the target and back, like a flap dropping onto the table.
private fun easeOutBack(t: Float): Float {
    val overshoot = 1.9f
    val u = t - 1f
    return 1f + (overshoot + 1f) * u * u * u + overshoot * u * u
}

// Each wall's hinge axis, chosen so a positive fold swings the wall outward.
private val giftWalls = listOf(
    Triple("Gift wall front", Vector3(1f, 0f, 0f), .40f),
    Triple("Gift wall right", Vector3(0f, 0f, -1f), .44f),
    Triple("Gift wall back", Vector3(-1f, 0f, 0f), .48f),
    Triple("Gift wall left", Vector3(0f, 0f, 1f), .52f),
)

/** Poses the receiver's present for [progress] through its unpacking (0 = wrapped). */
private fun unpackGift(gift: Entity, progress: Float) {
    val now = SystemClock.uptimeMillis()
    gift.transform()?.apply {
        // A wrapped present breathes gently to invite a tap; opening starts with a squash and
        // wiggle, and the flattened box finally shrinks away under the growing world.
        val tease = if (progress <= 0f) 1f + .05f * sin(now / 290f) else 1f
        val squash = sin(PI.toFloat() * beat(progress, 0f, .16f)) * .12f
        val vanish = 1f - easeInOut(beat(progress, .80f, 1f))
        val size = .92f * tease * vanish
        setPosition(Vector3(0f, -.27f, .72f))
        setScaleVector(Vector3(maxOf(.001f, size * (1f + squash * .5f)), maxOf(.001f, size * (1f - squash)), maxOf(.001f, size * (1f + squash * .5f))))
        val wiggle = sin(beat(progress, .02f, .24f) * PI.toFloat() * 3f) * 7f * (1f - beat(progress, .02f, .24f))
        setEulerAngles(EulerAngles(0f, 0f, wiggle))
    }
    // The bow springs up, spins and pops out of sight.
    gift.findEntity("Gift bow")?.transform()?.apply {
        val t = beat(progress, .10f, .32f)
        setPosition(Vector3(0f, .035f + .16f * easeOut(t), 0f))
        setEulerAngles(EulerAngles(0f, 400f * easeOut(t), 0f))
        setScaleVector(Vector3(maxOf(.001f, 1f + .25f * sin(PI.toFloat() * t) - easeInOut(beat(progress, .22f, .34f)))))
    }
    // The lid lifts straight up, tips back and drifts away behind the box.
    gift.findEntity("Gift lid")?.transform()?.apply {
        val t = easeOut(beat(progress, .24f, .56f))
        setPosition(Vector3(.06f * t, .185f + .34f * t, -.30f * t))
        setEulerAngles(EulerAngles(-75f * t, 0f, 18f * t))
        setScaleVector(Vector3(maxOf(.001f, 1f - easeInOut(beat(progress, .46f, .62f)))))
    }
    // The walls fall open one after another until the box lies flat.
    giftWalls.forEach { (name, axis, start) ->
        val fold = 96f * easeOutBack(beat(progress, start, start + .20f))
        gift.findEntity(name)?.transform()?.setEulerAngles(EulerAngles(axis.x * fold, 0f, axis.z * fold))
    }
    // Warm light swells inside as the box opens, then gives way to the world.
    gift.findEntity("Gift glow")?.transform()?.setScaleVector(
        Vector3(maxOf(0f, 1.25f * easeOut(beat(progress, .42f, .70f)) - 1.25f * easeInOut(beat(progress, .78f, .96f)))),
    )
}

private val WinterWorld.stageSky get() = when (this) {
    WinterWorld.Village -> "stage-north-pole.glb"
    WinterWorld.Academy -> "stage-wizard.glb"
    WinterWorld.Candy -> "stage-candyland.glb"
}

/**
 * Owns every Java wrapper associated with one native world. PICO recycles entities that are not
 * strongly referenced, so retaining only the top-level scene is not sufficient for dynamically
 * loaded children and entities returned by findEntity().
 */
/** A loaded character and the scale it rests at, which a reaction hop always returns to. */
private class PlacedReactor(val spec: Reactor, val entity: Entity, val restScale: Vector3)

private class WorldScene(
    val island: WinterWorld,
    val world: Entity,
    val gift: Entity,
    val effectsRoot: Entity?,
    val sky: Entity?,
    val miniaturesRoot: Entity,
    val recordPlayer: Entity?,
    val treeLights: Entity?,
    val effects: List<NativeEffect>,
    val variants: Map<Pair<Int, String>, Entity>,
    val giftBoxes: List<Entity?>,
    val parcelParts: List<List<Entity>>,
    val giftBoxAnchors: List<Vector3?>,
    val carrier: Entity?,
    val caughtFish: Entity?,
    val interactions: Map<Entity, String>,
    val characters: Map<String, PlacedReactor>,
    val wings: List<OwlWing>,
    @Suppress("unused") val retainedEntities: List<Entity>,
) {
    var playback: AnimationPlaybackController? = null
    private val activityPlaybacks = mutableListOf<AnimationPlaybackController>()
    val generatedGifts = mutableMapOf<Int, Entity>()
    /** Tripo task behind each generated gift, so a shared card's web link can show the same gifts. */
    val giftTasks = mutableMapOf<Int, String>()

    @MainThread
    fun playActivity(name: String): Boolean {
        val animation = world.getAnimationResources().firstOrNull { it.getName().equals(name, ignoreCase = true) } ?: return false
        activityPlaybacks += world.playAnimation(animation)
        return true
    }

    @MainThread
    fun attachTo(root: Entity) {
        // Do not disable the imported world while the receiver is looking at the wrapped gift.
        // On PICO OS, disabling an animated root can permanently suspend its child clips. A tiny
        // scale keeps it invisible until reveal while leaving all authored animation alive.
        world.transform()?.setScaleVector(Vector3(.0001f))
        root.addChild(world)
        root.addChild(gift)
        // Receiver mode must never flash the selected world before the present is opened.
        world.enabled = true
        gift.enabled = true
        // Asset exports have changed their animation names across versions. Run every authored
        // loop, instead of relying on a single fragile name match: this restores characters,
        // flight, smoke, and other authored island motion together.
        val worldAnimations = world.getAnimationResources()
        // Feeding is a deliberate player action, not an ambient moose loop. The V3 export
        // contains these clips beside the ambient clips, so never start them automatically.
        val automaticAnimations = worldAnimations.filterNot { animation ->
            animation.getName() in setOf("Feed Adult moose", "Feed Moose calf")
        }
        automaticAnimations.forEach { animation ->
            val controller = world.playAnimation(animation.repeat(Int.MAX_VALUE))
            activityPlaybacks += controller
            if (playback == null) playback = controller
            android.util.Log.i(TAG, "Playing ${animation.getName()} for ${island.name}")
        }
        if (worldAnimations.isEmpty()) android.util.Log.w(TAG, "No authored animations in ${island.name}")
        // The V3 sky packs have their own authored loops; start them explicitly on PICO.
        sky?.getAnimationResources()?.forEach { animation ->
            activityPlaybacks += sky.playAnimation(animation.repeat(Int.MAX_VALUE))
        }
    }

    @MainThread
    fun setMotionRunning(running: Boolean) {
        activityPlaybacks.forEach { controller -> if (running) controller.resume() else controller.pause() }
    }

    @MainThread
    fun destroy() {
        playback?.stop()
        activityPlaybacks.forEach { it.stop() }
        activityPlaybacks.clear()
        generatedGifts.values.forEach { entity -> if (entity.valid) { entity.removeFromParent(); entity.destroy() } }
        generatedGifts.clear()
        giftTasks.clear()
        playback = null
        (retainedEntities.asReversed() + listOfNotNull(effectsRoot, sky, miniaturesRoot)).forEach { entity ->
            if (entity.valid) {
                entity.removeFromParent()
                entity.destroy()
            }
        }
        listOf(world, gift).forEach { entity ->
            if (entity.valid) {
                entity.removeFromParent()
                entity.destroy()
            }
        }
    }
}

@Composable
fun HomeVolume() {
    val context = LocalContext.current
    val settings = remember { context.getSharedPreferences("fuzzy_worlds", 0) }
    // A newly opened card is always Santa's North Pole surprise. Creator theme selection is
    // session-only, so a previous Wizard/Candyland edit never changes a receiver's first reveal.
    var selected by remember { mutableStateOf(WinterWorld.Village) }
    var diagnostics by remember { mutableStateOf(false) }
    // Creator/receiver is a card-level mode, not a per-theme property. Keeping it here prevents
    // changing North Pole/Wizard/Candyland from rebuilding the user into receiver mode.
    var creatorMode by remember { mutableStateOf(false) }
    if (diagnostics) {
        InteractionDiagnostics { diagnostics = false }
    } else {
        WorldVolume(selected, creatorMode, setCreatorMode = { creatorMode = it }, openDiagnostics = { diagnostics = true }) { next ->
            settings.edit().putString("world", next.name).apply()
            selected = next
        }
    }
}

@MainThread
private suspend fun loadWorldScene(context: Context, island: WinterWorld): WorldScene {
    val loadedRoots = mutableListOf<Entity>()

    suspend fun load(asset: String): Entity {
        android.util.Log.i(TAG, "Loading asset $asset")
        // PICO's loader suspends while native I/O runs. Starting it from Dispatchers.IO can leave
        // the native entity lifecycle on that worker and stalls large scenes on the OS 6 emulator.
        val entity = Entity.loadSuspend(uriString = "asset://$asset")
        loadedRoots += entity
        android.util.Log.i(
            TAG,
            "Loaded asset $asset; main=${android.os.Looper.myLooper() == android.os.Looper.getMainLooper()}",
        )
        return entity
    }

    try {
        android.util.Log.i(TAG, "Loading ${island.name}")
        val scene = load(island.asset)
        // PICO hand/controller rays only target entities that have both an interaction marker and
        // collision volume. The authored meshes have no simple shared collider, so add one around
        // the whole raw island; the normal world scale also scales this hit volume.
        // The generated North Pole world has no separate `TreeLights` node. Give the actual
        // Christmas tree a warm persistent point light so its garlands stay visibly lit.
        val treeLights = scene.findEntity("Christmas tree · star, golden garlands and baubles")?.also {
            it.enabled = true
            it.components.set(PointLightComponent(Color4(1f, .76f, .30f, 1f), 48f, 1.35f))
        }
        if (island == WinterWorld.Village) {
            // The igloo meshes were authored slightly smaller than the rest of the village.
            scene.findEntity("Ice igloo by the inlet")?.transform()?.setScaleVector(Vector3(1.5375f))
            scene.findEntity("Little ice igloo")?.transform()?.setScaleVector(Vector3(1.425f))
        }
        // Soft, broad fill light makes the complete island readable in a real headset, while the
        // warmer tree light above preserves the festive focal glow.
        val fillLight = Entity().also {
            it.components.set(DirectionalLightComponent(Color4(1f, .89f, .76f, 1f), 1_500f))
            it.transform()?.setEulerAngles(EulerAngles(-35f, 22f, 0f))
            scene.addChild(it)
        }

        // Restore the authored North Pole glow/spark/smoke layer. This was disconnected while
        // making world loading safer, which made the scene feel flat and unresponsive.
        // Restore the authored animated atmosphere bundled with the previous complete build.
        val skyAsset = when (island) {
            WinterWorld.Village -> "village-sky.glb"
            WinterWorld.Academy -> "academy-sky.glb"
            WinterWorld.Candy -> "candy-sky-360.glb"
        }
        val sky = load(skyAsset).also(scene::addChild)
        val effectStem = when (island) {
            WinterWorld.Village -> "village"
            WinterWorld.Academy -> "academy"
            WinterWorld.Candy -> "candy"
        }
        val effectsRoot: Entity? = load("world-effects/$effectStem-effects.glb").also(scene::addChild)
        val effects = effectsRoot?.let { root ->
            val json = JSONArray(context.assets.open("world-effects/$effectStem-effects.json").bufferedReader().use { it.readText() })
            (0 until json.length()).mapNotNull { index ->
                val item = json.getJSONObject(index)
                // Earlier authored effect packs name their meshes sequentially rather than
                // repeating a name in JSON. Support both forms so one missing field never
                // prevents the world itself from opening.
                val node = root.findEntity(item.optString("name", "Atmosphere $index")) ?: return@mapNotNull null
                val p = item.getJSONArray("position")
                val opacity = OpacityControllerComponent(.7f)
                node.components.set(opacity)
                // PICO OS does not reliably render the authored transparent glow material.
                // Pair every glow sprite with a soft native light so the Christmas lighting
                // remains visible on headset hardware.
                if (item.getString("kind") == "glow") {
                    node.components.set(PointLightComponent(Color4(1f, .55f, .16f, 1f), 9f, .18f))
                }
                NativeEffect(
                    node, item.getString("kind"), Vector3(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat()),
                    item.getDouble("phase").toFloat(), item.optBoolean("tree", false), item.optDouble("size", 1.0).toFloat(), opacity,
                )
            }
        } ?: emptyList()

        val miniaturesRoot = load("village-decorations.glb")
        scene.addChild(miniaturesRoot)
        // Music is controlled from a 2D liquid-glass attachment, not a world prop. Keeping it
        // out of the island prevents the player from colliding with the scenery.
        val recordPlayer: Entity? = null
        val boxes = (0..2).map { scene.findEntity("Gift box $it") }
        boxes.forEach { box ->
            box?.components?.set(PointLightComponent(Color4(1f, .72f, .22f, 1f), 26f, .75f))
        }
        val giftBoxAnchors = boxes.map { box -> box?.convertPositionTo(Vector3(0f), scene) }
        val parcelParts = boxes.mapIndexed { slot, box ->
            listOfNotNull(box, scene.findEntity("Gift lid $slot"))
        }
        val variants = buildMap {
            for (slot in 0..2) {
                for (kind in DECORATION_TYPES) {
                    val item = miniaturesRoot.findEntity("Decor_${slot}_${kind}") ?: continue
                    boxes[slot]?.let { box ->
                        item.transform()?.apply {
                            setPosition(box.convertPositionTo(Vector3(0f), miniaturesRoot))
                            setScaleVector(Vector3(4.5f))
                        }
                    }
                    item.enabled = false
                    put(slot to kind, item)
                }
            }
        }

        val carrier = when (island) {
            WinterWorld.Village -> scene.findEntity("Christmas mailbox")
            WinterWorld.Academy -> scene.findEntity("Letter delivery owl")
            WinterWorld.Candy -> scene.findEntity("Gingerbread postman")
        }
        val caughtFish = scene.findEntity("Caught winter fish")?.also { it.enabled = false }
        val interactions = buildMap<Entity, String> {
            fun Entity?.makeTarget(action: String, size: Vector3) {
                this ?: return
                components.set(InteractableComponent())
                components.set(CollisionComponent(listOf(ShapeResource.createBox(size)), PhysicsMaterialResource()))
                put(this, action)
            }
            boxes.forEachIndexed { slot, box -> box.makeTarget("gift-$slot", Vector3(1.6f, 1.4f, 1.6f)) }
            if (island == WinterWorld.Village) {
                scene.findEntity("Adult moose").makeTarget("feed-adult", Vector3(2.0f, 2.0f, 2.0f))
                scene.findEntity("Moose calf").makeTarget("feed-calf", Vector3(1.7f, 1.6f, 1.7f))
                scene.findEntity("Fishing hole").makeTarget("fish", Vector3(1.8f, .7f, 1.8f))
                // The fish itself is part of the game too: tapping it plays the next step.
                scene.findEntity("Caught winter fish").makeTarget("fish", Vector3(1.2f, 1.2f, 1.2f))
            }
            // Characters stand on their origin, so their tap box is raised to cover them from
            // feet to head rather than being centred on the feet.
            reactors[island].orEmpty().forEach { spec ->
                val character = scene.findEntity(spec.node) ?: return@forEach
                character.components.set(InteractableComponent())
                character.components.set(CollisionComponent(
                    listOf(ShapeResource.createBox(Vector3(1.3f, spec.height * 1.25f, 1.3f)).offsetByTranslation(Vector3(0f, spec.height * .55f, 0f))),
                    PhysicsMaterialResource(),
                ))
                put(character, spec.key)
            }
        }
        val characters = reactors[island].orEmpty().mapNotNull { spec ->
            val entity = scene.findEntity(spec.node) ?: return@mapNotNull null
            spec.key to PlacedReactor(spec, entity, entity.transform()?.scaleVector ?: Vector3(1f))
        }.toMap()
        android.util.Log.i(TAG, "${island.name} reactors: ${characters.keys.joinToString()}")
        // Ranges are read from the authored flap: the post owl's wings sweep 45–113°, the snowy
        // owl's 43–97°, with the left wing of each model turning the opposite way to the other.
        val wings = buildList {
            fun owl(name: String, leftSign: Float, centre: Float, swing: Float, flaps: Float) {
                scene.findEntity(name)?.getChildren()?.filter { it.getName() == "Wing" }?.forEach { wing ->
                    val left = (wing.transform()?.position?.x ?: 0f) < 0f
                    add(OwlWing(wing, if (left) leftSign else -leftSign, centre, swing, flaps))
                }
            }
            if (island == WinterWorld.Academy) {
                owl("Letter delivery owl", 1f, 79f, 34f, 1.6f)
                owl("Snowy post owl", -1f, 70f, 27f, 2f)
            }
        }
        if (island == WinterWorld.Academy) android.util.Log.i(TAG, "Owl wings: ${wings.size}")
        val lanterns = listOf(
            "Lantern glass",
            "Lantern glass.001",
            "Lantern glass.002",
            "Lantern glass.003",
        ).mapNotNull { name ->
            scene.findEntity(name)?.also {
                it.components.set(PointLightComponent(Color4(1f, .67f, .30f, 1f), 8f, .40f))
            }
        }
        // Built in parts (bow, lid, hinged walls, inner glow) so opening it can unpack the box.
        val present = load("unpacking-gift.glb")
        present.components.set(InteractableComponent())
        present.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(1.8f, 1.8f, 1.8f))), PhysicsMaterialResource()))
        present.components.set(PointLightComponent(Color4(1f, .72f, .24f, 1f), 34f, 1.1f))

        val retainedEntities = buildList {
            treeLights?.let(::add)
            add(fillLight)
            addAll(effects.map { it.entity })
            addAll(variants.values)
            addAll(parcelParts.flatten())
            recordPlayer?.let(::add)
            carrier?.let(::add)
            caughtFish?.let(::add)
            addAll(lanterns)
        }
        android.util.Log.i(TAG, "Loaded ${island.name}")
        return WorldScene(
            island = island,
            world = scene,
            gift = present,
            effectsRoot = effectsRoot,
            sky = sky,
            miniaturesRoot = miniaturesRoot,
            recordPlayer = recordPlayer,
            treeLights = treeLights,
            effects = effects,
            variants = variants,
            giftBoxes = boxes,
            parcelParts = parcelParts,
            giftBoxAnchors = giftBoxAnchors,
            carrier = carrier,
            caughtFish = caughtFish,
            interactions = interactions + (present to "unwrap"),
            characters = characters,
            wings = wings,
            retainedEntities = retainedEntities,
        )
    } catch (failure: Throwable) {
        // Loading may fail after some roots were created. Explicit cleanup prevents PICO's weak
        // reference recycler from releasing those roots later on a background GC thread.
        loadedRoots.asReversed().forEach { entity ->
            if (entity.valid) {
                entity.removeFromParent()
                entity.destroy()
            }
        }
        throw failure
    }
}

@Composable
private fun WorldVolume(
    island: WinterWorld,
    creatorMode: Boolean,
    setCreatorMode: (Boolean) -> Unit,
    openDiagnostics: () -> Unit,
    select: (WinterWorld) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(island) { context.getSharedPreferences(if (island == WinterWorld.Village) "fuzzy_keepsakes_v2" else "fuzzy_keepsakes_${island.name}", 0) }
    // Music belongs to the card, rather than a particular theme.  Theme-specific preferences
    // caused a switch to Wizard/Candy to silently replace the creator's selected track.
    val musicPrefs = remember(context) { context.getSharedPreferences("fuzzy_music", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    // A receiver starts with Santa's gift, then deliberately opens into the card world.
    var greeting by remember(island) { mutableStateOf(GreetingState(opened = false, lightsOn = true, kept = prefs.getBoolean("christmas_kept", false))) }
    // To/From belong to the card, like its music, so they carry across every world.
    val cardPrefs = remember(context) { context.getSharedPreferences("fuzzy_card", Context.MODE_PRIVATE) }
    var editor by remember(island) { mutableStateOf(EditorState.restore(prefs.getString("message", null), prefs.getString("decorations", null), prefs.getBoolean("mail_read", false), prefs.getString("note_font", null), cardPrefs.getString("note_to", null), cardPrefs.getString("note_from", null))) }
    var draft by remember(island) { mutableStateOf(editor.note) }
    // To/From are written straight into the card as they're typed, so the letter always shows them.
    // The fields keep exactly what's typed (spaces included); the card keeps the tidied name.
    var toDraft by remember(island) { mutableStateOf(editor.to) }
    var fromDraft by remember(island) { mutableStateOf(editor.from) }
    fun setNames(to: String = toDraft, from: String = fromDraft) {
        toDraft = to.take(NAME_LIMIT)
        fromDraft = from.take(NAME_LIMIT)
        editor = editor.withNames(toDraft, fromDraft)
        cardPrefs.edit().putString("note_to", editor.to).putString("note_from", editor.from).apply()
    }
    // Creator cards start as genuinely empty presents. A creator can write an idea or invite
    // Santa to suggest one; no preset is silently selected for a generated gift.
    val giftPrompts = remember(island) { mutableStateListOf("", "", "") }
    var recipientEmail by remember(island) { mutableStateOf("") }
    // Temporary no-account sharing creates an immutable public card URL.  Keep it in the
    // creator session so its owner can copy it or return to the local preview.
    var sharedCardUrl by remember(island) { mutableStateOf<String?>(null) }
    var sharedCardId by remember(island) { mutableStateOf<String?>(null) }
    var emailing by remember(island) { mutableStateOf(false) }
    var emailedTo by remember(island) { mutableStateOf<String?>(null) }
    var fontPickerExpanded by remember(island) { mutableStateOf(false) }
    var saving by remember(island) { mutableStateOf(false) }
    // A received card is read before it is explored. Closing the letter is the deliberate
    // transition into the living world behind it.
    var showLetter by remember(island) { mutableStateOf(false) }
    // Android's accessibility/developer animation scale must not freeze spatial-world animation.
    // Pausing is an explicit in-app choice only.
    var paused by remember { mutableStateOf(false) }
    var musicEnabled by remember { mutableStateOf(true) }
    val openedReceiverGifts = remember(island) { mutableStateListOf<Int>() }
    var giftHintVisible by remember(island) { mutableStateOf(false) }
    var musicTrack by remember { mutableStateOf(musicPrefs.getString("music_track", musicChoices.first().asset) ?: musicChoices.first().asset) }
    val selectedMusic = musicChoices.firstOrNull { it.asset == musicTrack } ?: musicChoices.first()
    val soundtrack = remember(context, musicTrack) { createSoundtrack(context.applicationContext, musicTrack) }
    var loading by remember(island) { mutableStateOf(true) }
    var error by remember(island) { mutableStateOf<String?>(null) }
    var status by remember(island) { mutableStateOf("A little Christmas warmth, waiting for you.") }
    val generatingSlots = remember(island) { mutableStateListOf<Int>() }
    var generationProgress by remember(island) { mutableFloatStateOf(0f) }
    var fishingUntil by remember(island) { mutableLongStateOf(0L) }
    var reelDeadline by remember(island) { mutableLongStateOf(0L) }
    var fishingStep by remember(island) { mutableIntStateOf(0) }
    var fishCaught by remember(island) { mutableIntStateOf(0) }
    var activeObjectTarget by remember(island) { mutableStateOf<String?>(null) }
    var giftRevealSlot by remember(island) { mutableIntStateOf(-1) }
    var giftRevealUntil by remember(island) { mutableLongStateOf(0L) }
    var mooseThoughtIndex by remember(island) { mutableStateOf<Int?>(null) }
    var mooseFedUntil by remember(island) { mutableLongStateOf(0L) }
    var reactingCharacter by remember(island) { mutableStateOf<String?>(null) }
    var reactionStarted by remember(island) { mutableLongStateOf(0L) }
    var reactionLine by remember(island) { mutableStateOf("") }
    val reactionVisits = remember(island) { mutableMapOf<String, Int>() }
    // Creator gifts are shown while being made, then wrapped so the receiver unboxes them.
    var giftsWrapped by remember(island) { mutableStateOf(false) }
    var skyStageOpen by remember { mutableStateOf(false) }
    // A creator previewing their own card sees it exactly as a receiver will: wrapped first.
    var previewingCard by remember(island) { mutableStateOf(false) }
    val bell = remember { runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 24) }.getOrNull() }
    DisposableEffect(bell) { onDispose { bell?.release() } }
    var carrierOffset by remember(island) { mutableStateOf<Vector3?>(null) }
    var dragYaw by remember(island) { mutableFloatStateOf(0f) }
    var autoSpin by remember(island) { mutableStateOf(true) }
    var gestureScale by remember(island) { mutableFloatStateOf(1f) }
    var twoHandStartDistance by remember(island) { mutableFloatStateOf(0f) }
    var twoHandStartScale by remember(island) { mutableFloatStateOf(1f) }
    var musicOffsetX by remember(island) { mutableFloatStateOf(0f) }
    var musicOffsetY by remember(island) { mutableFloatStateOf(0f) }
    var draggingMusic by remember { mutableStateOf(false) }
    var vinylSwapStarted by remember(island) { mutableLongStateOf(0L) }
    val pinchPoints = remember(island) { mutableMapOf<PointerId, Offset3D>() }
    val tapStarts = remember(island) { mutableMapOf<PointerId, Pair<Entity?, Offset3D>>() }
    var attempt by remember(island) { mutableIntStateOf(0) }
    var clock by remember(island) { mutableFloatStateOf(0f) }
    val sceneRoot = remember { Entity() }
    // A stable invisible collider for the entry gift. Unlike imported mesh children, this entity
    // consistently receives a PICO hand/controller ray on the first frame.
    val entryGiftTarget = remember {
        Entity().also {
            it.components.set(InteractableComponent())
            it.components.set(CollisionComponent(listOf(ShapeResource.createBox(Vector3(2.6f, 2.6f, 2.6f))), PhysicsMaterialResource()))
            it.transform()?.setPosition(Vector3(0f, -.04f, .72f))
        }
    }
    val attachmentEntities = remember { mutableMapOf<String, Entity>() }
    var currentScene by remember { mutableStateOf<WorldScene?>(null) }
    var pendingScene by remember { mutableStateOf<WorldScene?>(null) }
    // Creator mode begins inside a blank, editable world. Only a receiver needs to unwrap
    // Santa's presentation gift before the world appears.
    val opened = creatorMode || greeting.opened
    // Tree lighting is part of the Christmas world, not an optional action.
    val lit = true
    // Opening plays as an unpacking: the bow pops off, the lid lifts away, the walls fold flat
    // around a warm glow, and only then does the world grow out of the open box. Re-wrapping
    // (a creator's preview) snaps straight back to the closed present.
    val unpack by animateFloatAsState(
        if (opened) 1f else 0f,
        if (opened && !paused) tween(UNPACK_MILLIS, easing = LinearEasing) else snap(),
        label = "unpack",
    )
    val reveal by animateFloatAsState(
        if (opened) 1f else 0f,
        if (opened && !paused) tween(1_100, delayMillis = (UNPACK_MILLIS * .62f).toInt()) else snap(),
        label = "unwrap",
    )
    val angle by animateFloatAsState(if (greeting.turned) 180f else 0f, tween(if (paused) 0 else 1000), label = "turn")
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> active = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(soundtrack) {
        onDispose {
            runCatching { soundtrack?.stop() }
            soundtrack?.release()
        }
    }
    LaunchedEffect(soundtrack, musicEnabled, active) {
        soundtrack ?: return@LaunchedEffect
        runCatching {
            if (musicEnabled && active) {
                soundtrack.start()
                android.util.Log.i(SOUNDTRACK_TAG, "Playing Toymaker's Workshop")
            } else if (soundtrack.isPlaying) {
                soundtrack.pause()
            }
        }.onFailure { android.util.Log.e(SOUNDTRACK_TAG, "Could not update soundtrack playback", it) }
    }
    DisposableEffect(sceneRoot) {
        onDispose {
            currentScene?.destroy()
            pendingScene?.destroy()
            attachmentEntities.values.forEach { entity ->
                if (entity.valid) {
                    entity.removeFromParent()
                    entity.destroy()
                }
            }
            attachmentEntities.clear()
            if (sceneRoot.valid) sceneRoot.destroy()
        }
    }
    // PICO OS 6 can briefly start an ADB-launched container and immediately pause it before
    // the user sees it. Loading a native scene in that interval leaves the loader pending.
    // Wait for a stable foreground lifecycle before creating scene entities.
    LaunchedEffect(island, attempt, active) {
        if (!active) return@LaunchedEffect
        delay(650)
        if (!active) return@LaunchedEffect
        loading = true
        error = null
        try {
            pendingScene = loadWorldScene(context, island)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            android.util.Log.e(TAG, "Failed to load ${island.name}", failure)
            error = "${island.title} could not load. Select Retry."
            loading = false
        }
    }
    // PICO OS occasionally fails to route the very first hand-pinch after an app launches.
    // The receiver card therefore has a graceful self-opening fallback; a button or present
    // select still opens it immediately when the input event is available.
    LaunchedEffect(opened, loading, error, previewingCard) {
        // A creator previewing their card opens the present themselves, so they get much longer.
        if (!opened && !loading && error == null) {
            delay(if (previewingCard) 12_000 else 3_500)
            if (!greeting.opened) {
                greeting = greeting.unwrap()
                status = "Your Christmas surprise is unwrapping…"
            }
        }
    }
    LaunchedEffect(island) { SkyEnvironment.asset = island.stageSky }
    // The 360° sky surrounds the viewer only after the present is opened, so the wrapped gift
    // keeps its quiet entrance. If PICO refuses the Stage, the in-volume sky dome remains.
    LaunchedEffect(opened, active) {
        if (!opened || !active || skyStageOpen) return@LaunchedEffect
        val result = runCatching {
            context.openStage(SKY_STAGE_ID, StageStyle.Full)
        }.onFailure { android.util.Log.e(TAG, "Could not open the sky stage", it) }.getOrNull()
        android.util.Log.i(TAG, "Sky stage result: $result")
        skyStageOpen = result is OpenStageResult.Allowed
    }
    LaunchedEffect(opened, creatorMode, loading, error) {
        if (opened && !creatorMode && !loading && error == null) {
            showLetter = true
            // Persistence is handled by the normal mailbox action after this welcome view;
            // keeping this transition local avoids doing I/O while the scene is attaching.
            // Santa's welcome note is always set in Some Weatz; a previewed card keeps the
            // creator's chosen handwriting.
            editor = if (previewingCard) editor.copy(read = true) else editor.copy(read = true, noteFont = "some_weatz")
        }
    }
    LaunchedEffect(opened, previewingCard) {
        if (opened && previewingCard) musicEnabled = true
    }
    LaunchedEffect(opened, creatorMode, loading, openedReceiverGifts.size) {
        giftHintVisible = false
        if (opened && !creatorMode && !loading && openedReceiverGifts.size < 3) {
            delay(120_000L)
            if (openedReceiverGifts.size < 3) giftHintVisible = true
        }
    }
    LaunchedEffect(currentScene, island, opened, paused) {
        currentScene?.playback?.let {
            // PICO may report the spatial volume as background while it is still visible in the
            // user's space. Treat only the in-card pause control as a request to stop motion.
            if (currentScene?.island == island && opened && !paused) it.resume()
            else it.pause()
        }
    }
    LaunchedEffect(currentScene, island, opened, paused, loading) {
        if (opened && !paused && !loading) {
            val scene = currentScene?.takeIf { it.island == island } ?: return@LaunchedEffect
            var last = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { now ->
                    val delta = (now - last) / 1_000_000_000f
                    if (delta >= 1f / 30f) {
                        clock += delta.coerceAtMost(.1f)
                        // Coordinate conversion can transiently fail while PICO swaps native
                        // scene handles; it must not cancel the frame loop that drives effects.
                        carrierOffset = runCatching {
                            scene.carrier?.convertPositionTo(Vector3(0f), scene.world)
                        }.getOrNull()
                        last = now
                    }
                }
            }
        }
    }
    LaunchedEffect(island, opened, loading) {
        mooseThoughtIndex = null
        if (island != WinterWorld.Village || !opened || loading) return@LaunchedEffect
        while (isActive) {
            delay(Random.nextLong(4_500L, 8_000L))
            mooseThoughtIndex = Random.nextInt(2)
            delay(5_000L)
            mooseThoughtIndex = null
        }
    }
    // Keyed on the start time, so tapping again (the next line) keeps the bubble up a full turn.
    LaunchedEffect(reactionStarted) {
        if (reactingCharacter != null) {
            delay(2_800L)
            reactingCharacter = null
        }
    }
    // Each step gets its own effect run: changing fishingStep restarts this effect, so the bite
    // and the timeout must live in separate branches (in one run, the timeout was cancelled).
    LaunchedEffect(fishingStep) {
        when (fishingStep) {
            2 -> {
                delay(1_400)
                reelDeadline = SystemClock.uptimeMillis() + REEL_WINDOW_MILLIS
                status = "A fish is biting—reel it in!"
                bell?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 90)
                fishingStep = 3
            }
            3 -> {
                delay(REEL_WINDOW_MILLIS)
                fishingStep = 5
                status = "Too slow, try again!"
            }
        }
    }
    fun save(candidate: EditorState, message: String, keep: Boolean = false) {
        if (saving) return
        saving = true
        scope.launch {
            val succeeded = withContext(Dispatchers.IO) {
                prefs.edit().putString("message", candidate.note).putString("decorations", candidate.decorations.joinToString(","))
                    .putBoolean("mail_read", candidate.read).putString("note_font", candidate.noteFont).putBoolean("christmas_kept", greeting.kept || keep)
                    .putBoolean("tree_lit", lit).commit()
            }
            if (succeeded) { editor = candidate; if (keep) greeting = greeting.saveResult(true); status = message }
            else status = "Could not save on this device. Please try again."
            saving = false
        }
    }
    fun reelInFish() {
        if (fishingStep != 3) return
        if (SystemClock.uptimeMillis() > reelDeadline) {
            fishingStep = 5
            status = "Too slow, try again!"
            return
        }
        fishingStep = 4
        fishCaught++
        fishingUntil = SystemClock.uptimeMillis() + 2_400L
        bell?.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 160)
        status = "You caught a sparkling winter fish!"
    }
    // One fishing action for every way in: the bubble, the status pill, the hole, the elf and
    // the fish. A tap while a fish is biting reels it in; a tap while waiting does nothing (so
    // an eager second tap can't restart the cast); any other tap casts the line.
    fun playFishing(source: String) {
        android.util.Log.i(TAG, "Fishing tap from $source at step $fishingStep")
        activeObjectTarget = "fish"
        when (fishingStep) {
            3 -> reelInFish()
            2 -> status = "Wait for a bite…"
            else -> {
                fishingStep = 2
                fishingUntil = SystemClock.uptimeMillis() + 2_000L
                status = "Line cast—wait for a bite."
            }
        }
    }
    fun react(key: String) {
        val spec = currentScene?.characters?.get(key)?.spec ?: objectTargets[key]?.let { Reactor("", key, it.title, it.icon, 1.5f, listOf("${it.icon} Hello!")) }
        val visits = reactionVisits[key] ?: 0
        reactionVisits[key] = visits + 1
        reactionLine = spec?.lines?.takeIf { it.isNotEmpty() }?.let { it[visits % it.size] } ?: "♥"
        android.util.Log.i(TAG, "Reaction $key says $reactionLine")
        reactingCharacter = key
        reactionStarted = SystemClock.uptimeMillis()
        bell?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 110)
        status = "${spec?.title ?: "A friend"} waves hello!"
    }
    fun selectMusic(choice: MusicChoice) {
        if (choice.asset == musicTrack) return
        vinylSwapStarted = SystemClock.uptimeMillis()
        musicTrack = choice.asset
        musicEnabled = true
        musicPrefs.edit().putString("music_track", choice.asset).apply()
        status = "${choice.title} is now playing."
    }
    fun readMail() {
        showLetter = true
        if (!editor.read) save(editor.copy(read = true), "Your note is open.")
    }
    fun generateFromGiftBox(slot: Int) {
        val existing = currentScene?.takeIf { it.island == island }?.generatedGifts ?: return
        val prompt = giftPrompts.getOrNull(slot)?.trim().orEmpty()
        if (saving || slot in generatingSlots || slot in existing || slot !in 0..2) return
        if (prompt.length < 3) { status = "Describe Gift ${slot + 1} in at least three characters."; return }
        generatingSlots += slot
        generationProgress = 0f
        status = "Submitting Gift ${slot + 1} to Tripo…"
        scope.launch {
            try {
                val task = TripoGiftClient.begin(prompt)
                var current = task
                while (!current.finished) {
                    delay(2_000)
                    current = TripoGiftClient.status(task.taskId)
                    generationProgress = current.progress / 100f
                status = "Tripo is making Gift ${slot + 1}… ${current.progress}%"
                }
                status = "Downloading your finished gift…"
                val model = TripoGiftClient.download(context, task.taskId)
                // Let PICO construct the canonical file:// URI. On Android, File.toURI()
                // produced file:/..., which the spatial loader rejects.
                val generated = Entity.loadSuspend(model)
                val scene = currentScene?.takeIf { it.island == island } ?: error("The world changed before the gift arrived.")
                val anchor = scene.giftBoxAnchors.getOrNull(slot) ?: error("Gift box location is unavailable.")
                generated.transform()?.apply {
                    setPosition(Vector3(anchor.x, anchor.y + .8f, anchor.z))
                    // A generated asset is authored at real-object scale; match the readable
                    // miniature scale of the card rather than silently substituting a preset.
                    // Tripo meshes arrive much larger than the miniature card props. Keep the
                    // generated surprise at 30% of the former size (70% smaller).
                    setScaleVector(Vector3(.972f))
                }
                scene.world.addChild(generated)
                scene.generatedGifts[slot]?.let { old -> if (old.valid) { old.removeFromParent(); old.destroy() } }
                scene.generatedGifts[slot] = generated
                scene.giftTasks[slot] = task.taskId
                save(editor, "Your Tripo gift is ready in Gift box ${slot + 1}.")
            } catch (failure: Throwable) {
                android.util.Log.e(TAG, "Tripo gift generation failed", failure)
                status = failure.message ?: "Tripo could not make this gift. Please try again."
            } finally {
                generationProgress = 0f
                generatingSlots.remove(slot)
            }
        }
    }
    fun handleWorldTap(target: Entity?) {
        val scene = currentScene?.takeIf { it.island == island } ?: return
        // The opening gift is deliberately generous: a tap anywhere on its large presentation
        // opens the card even if PICO's first-frame mesh raycast lands on a child without a collider.
        if (!opened) {
            greeting = greeting.unwrap()
            status = "Your Christmas surprise is unwrapping…"
            return
        }
        // The ray can hit a rendered child mesh rather than the named entity carrying the
        // collider. Walk upward so a tap on the visible fishing hole/gift/moose resolves to its
        // interaction target.
        var hit: Entity? = target
        var action: String? = null
        repeat(12) {
            action = hit?.let(scene.interactions::get)
            if (action != null) return@repeat
            hit = hit?.getParent()
        }
        android.util.Log.i(TAG, "World tap action=$action")
        when (action) {
            "unwrap" -> if (!opened) {
                greeting = greeting.unwrap()
                status = "Your winter world is unwrapping…"
            }
            "music" -> {
                musicEnabled = !musicEnabled
                status = if (musicEnabled) "The record player is playing." else "The record player is paused."
            }
            "feed-adult" -> {
                scene.playActivity("Feed Adult moose")
                mooseThoughtIndex = 0
                mooseFedUntil = SystemClock.uptimeMillis() + 2_200L
                status = "The moose happily takes the carrot."
            }
            "feed-calf" -> {
                scene.playActivity("Feed Moose calf")
                mooseThoughtIndex = 1
                mooseFedUntil = SystemClock.uptimeMillis() + 2_200L
                status = "The little moose takes its carrot."
            }
            "fish" -> playFishing("world")
            "fishing-elf" -> { react("fishing-elf"); playFishing("elf") }
            in scene.characters.keys -> react(action!!)
        }
        action?.removePrefix("gift-")?.toIntOrNull()?.let { slot ->
            if (creatorMode) generateFromGiftBox(slot)
            else if (slot !in openedReceiverGifts) {
                openedReceiverGifts += slot
                giftRevealSlot = slot
                giftRevealUntil = SystemClock.uptimeMillis() + 2_800L
                bell?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 110)
                status = "A special Christmas gift is revealed!"
            }
        }
    }
    // Both the wrapped entry gift and the opened world are children of sceneRoot. Targeting only
    // the world excluded the sibling gift, so its click handler never received a headset event.
    val dragTarget = sceneRoot.takeIf { currentScene?.island == island }
    // Before opening, leave the input stream entirely to the native glass button. The island
    // gesture layer is introduced only after it can no longer steal the receiver's first pinch.
    val worldGestureModifier = if (opened) {
        Modifier.pointerInput(dragTarget) {
            detectSpatialPointerEvent(
                context = context,
                // Do not bind this listener to the root. PICO reports the actual hit child
                // (gift mesh/collider), and a root-only target rule discards that first tap.
                targetedToEntity = null,
            ) { events ->
                events.forEach { pointer ->
                    if (pointer.isDownEvent()) tapStarts[pointer.pointerId] = pointer.targetedEntity to pointer.position3D
                    if (pointer.isUpEvent()) {
                        val start = tapStarts.remove(pointer.pointerId)
                        val dx = (start?.second?.x ?: pointer.position3D.x) - pointer.position3D.x
                        val dy = (start?.second?.y ?: pointer.position3D.y) - pointer.position3D.y
                        val dz = (start?.second?.z ?: pointer.position3D.z) - pointer.position3D.z
                        // A true click must finish near the original hit; hand movement/pinching
                        // over a character cannot trigger an action by accident.
                        if (start != null && dx * dx + dy * dy + dz * dz < 900f) handleWorldTap(start.first)
                    }
                    if (pointer.pressed) pinchPoints[pointer.pointerId] = pointer.position3D
                    if (pointer.isUpEvent()) pinchPoints.remove(pointer.pointerId)
                }
                val hands = pinchPoints.values.take(2)
                if (hands.size == 2) {
                    val dx = hands[0].x - hands[1].x
                    val dy = hands[0].y - hands[1].y
                    val dz = hands[0].z - hands[1].z
                    val distance = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1f)
                    if (twoHandStartDistance == 0f) {
                        twoHandStartDistance = distance
                        twoHandStartScale = gestureScale
                        status = "Two-hand resize — move hands apart to enlarge."
                    } else {
                        gestureScale = (twoHandStartScale * distance / twoHandStartDistance)
                            .coerceIn(.75f, 1.65f)
                    }
                } else {
                    twoHandStartDistance = 0f
                }
                // Let the dedicated single-hand drag recognizer handle rotation below.
                false
            }
        }.pointerInput(dragTarget) {
            detectSpatialDragGesture(
                context = context,
                onDragStart = { target, _ ->
                    draggingMusic = target == attachmentEntities["music"]
                    status = if (draggingMusic) "Dragging music player." else "Dragging the island — release to set its view."
                },
                onDrag = { drag ->
                    // Spatial drag positions are reported in pixels. A gentle conversion keeps
                    // both a controller ray and a hand pinch comfortably controllable.
                    if (draggingMusic) {
                        musicOffsetX = (musicOffsetX + drag.dragAmount.x * .0012f).coerceIn(-.35f, .65f)
                        musicOffsetY = (musicOffsetY - drag.dragAmount.y * .0012f).coerceIn(-.45f, .45f)
                    } else if (pinchPoints.size < 2) {
                        dragYaw = (dragYaw + drag.dragAmount.x * .16f).coerceIn(-170f, 170f)
                    }
                },
                onDragEnd = { status = if (draggingMusic) "Music player placed." else "Island view updated."; draggingMusic = false },
                onDragCancel = { draggingMusic = false; status = "Drag cancelled." },
            )
        }
    } else Modifier.pointerInput(Unit) {
        // While the present is wrapped, any completed tap on it opens it. The "Open your
        // surprise" button remains, but it should not be the only way in: when it sat out of
        // view, a creator previewing their card had no way to open the present at all.
        detectSpatialPointerEvent(context = context, targetedToEntity = null) { events ->
            if (events.any { it.isUpEvent() } && !greeting.opened && !creatorMode) {
                android.util.Log.i(TAG, "Present tapped open")
                greeting = greeting.unwrap()
                status = "Your Christmas surprise is unwrapping…"
            }
            false
        }
    }
    SpatialView(
        modifier = Modifier.fillMaxSize().then(worldGestureModifier),
        initial = { content, attachments ->
            content.addEntity(sceneRoot)
            attachments.entity("backdrop")?.let {
                attachmentEntities["backdrop"] = it
                it.transform()?.setPosition(Vector3(-.36f, .18f, -.38f))
                content.addEntity(it)
            }
            attachments.entity("snowfall")?.let {
                attachmentEntities["snowfall"] = it
                // Attachment panels capture hand/controller rays even where transparent. In front
                // of the island this panel swallowed every bubble and character tap, so it sits
                // behind the island, just ahead of the backdrop.
                it.transform()?.setPosition(Vector3(0f, .48f, -.34f))
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("controls")?.let {
                attachmentEntities["controls"] = it
                // Keep the editor in the user's near-right field of view, clearly forward of the
                // island. This avoids the prior far-edge position being clipped by headset FOV.
                it.enabled = true
                it.transform()?.setPosition(Vector3(.48f, .28f, .92f))
                content.addEntity(it)
            }
            attachments.entity("music")?.let {
                attachmentEntities["music"] = it
                // Receiver music lives in the same friendly near-right zone as Creator tools.
                it.transform()?.setPosition(Vector3(.48f, .28f, .92f))
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("create")?.let {
                attachmentEntities["create"] = it
                // Receiver creation is a small companion action directly below the record
                // player, not a blocking world-size popup.
                it.transform()?.setPosition(Vector3(.48f, -.20f, .92f))
                it.enabled = true
                content.addEntity(it)
            }
            attachments.entity("spin-control")?.let {
                attachmentEntities["spin-control"] = it
                it.enabled = false
                // Bottom-left, mirroring "Create a world" on the right, so nothing sits above the island.
                it.transform()?.setPosition(Vector3(-.82f, -.20f, .92f))
                content.addEntity(it)
            }
            attachments.entity("open-gift")?.let {
                attachmentEntities["open-gift"] = it
                // This is intentionally a native spatial control rather than a mesh hit target:
                // it is the dependable, discoverable way into a receiver's card.
                // Just above and in front of the box, so it is in view whenever the box is.
                it.transform()?.setPosition(Vector3(0f, .06f, .95f))
                content.addEntity(it)
            }
            sceneRoot.addChild(entryGiftTarget)
            attachments.entity("fishing")?.let {
                attachmentEntities["fishing"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("fishing-bucket")?.let {
                attachmentEntities["fishing-bucket"] = it
                content.addEntity(it)
            }
            attachments.entity("fish-count")?.let {
                attachmentEntities["fish-count"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("fishing-status")?.let {
                attachmentEntities["fishing-status"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("gift-reveal")?.let {
                attachmentEntities["gift-reveal"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("gift-progress")?.let {
                attachmentEntities["gift-progress"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("title")?.let {
                attachmentEntities["title"] = it
                it.transform()?.setPosition(Vector3(-.45f, .82f, .10f))
                content.addEntity(it)
            }
            attachments.entity("mailbox")?.let {
                attachmentEntities["mailbox"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("letter")?.let {
                attachmentEntities["letter"] = it
                it.enabled = false
                it.transform()?.setPosition(Vector3(-.40f, .22f, 1.0f))
                content.addEntity(it)
            }
            attachments.entity("moose-thought")?.let {
                attachmentEntities["moose-thought"] = it
                it.enabled = false
                content.addEntity(it)
            }
            characterBubbleKeys.forEach { action ->
                attachments.entity("character-$action")?.let {
                    attachmentEntities["character-$action"] = it
                    it.enabled = false
                    content.addEntity(it)
                }
            }
            attachments.entity("gift-hint")?.let {
                attachmentEntities["gift-hint"] = it
                it.enabled = false
                content.addEntity(it)
            }
            attachments.entity("reaction")?.let {
                attachmentEntities["reaction"] = it
                it.enabled = false
                content.addEntity(it)
            }
        },
        update = { _, _ ->
            // Receiver mode is intentionally world-first: no editor panel until they choose to create.
            attachmentEntities["controls"]?.enabled = creatorMode && opened
            attachmentEntities["music"]?.enabled = opened && !creatorMode && currentScene != null
            val activeCharacterActions = when (island) {
                WinterWorld.Village -> setOf("feed-adult", "feed-calf")
                WinterWorld.Academy -> setOf("owl")
                WinterWorld.Candy -> setOf("postman", "greeter", "santa-cookie", "courier")
            }
            characterBubbleKeys.forEach { action ->
                // While a character is speaking, its speech bubble takes the place of its icon.
                attachmentEntities["character-$action"]?.enabled = opened && !creatorMode && currentScene != null &&
                    action in activeCharacterActions && reactingCharacter != action
            }
            attachmentEntities["gift-hint"]?.enabled = opened && !creatorMode && giftHintVisible && currentScene != null
            // Creation is available directly below the record player once the receiver world is
            // open. It must not silently disappear because an optional gift was left unopened.
            attachmentEntities["create"]?.enabled = opened && !creatorMode && currentScene != null
            attachmentEntities["spin-control"]?.enabled = opened && !creatorMode && currentScene != null
            attachmentEntities["title"]?.enabled = opened
            // Candy Land now has a real enclosing native sky dome. Do not place the old flat
            // backdrop card in front of it, or it would break the 360° illusion.
            attachmentEntities["backdrop"]?.enabled = opened && island != WinterWorld.Candy && !skyStageOpen
            // The flat snow panel is only a fallback; the Stage brings real 3D snowfall around the viewer.
            attachmentEntities["snowfall"]?.enabled = opened && currentScene != null && !skyStageOpen
            attachmentEntities["open-gift"]?.enabled = !opened && !loading && error == null
            entryGiftTarget.enabled = !opened && !loading && error == null
            // Fishing has its own compact in-world reel pill; other characters retain the shared bubble.
            // The fish bubble is the ice-fishing elf's direct, always discoverable start control.
            // Always available in the North Pole: tapping another character used to hide it for good.
            attachmentEntities["fishing"]?.enabled = opened && island == WinterWorld.Village
            // The bucket arrives with the first catch, rather than reading as a HUD element at entry.
            attachmentEntities["fishing-bucket"]?.enabled = opened && island == WinterWorld.Village && fishCaught > 0
            attachmentEntities["fish-count"]?.enabled = opened && island == WinterWorld.Village && fishCaught > 0
            // The status pill shows the game's state once a line has been cast.
            attachmentEntities["fishing-status"]?.enabled = opened && island == WinterWorld.Village && fishingStep in 2..5
            attachmentEntities["gift-reveal"]?.enabled = SystemClock.uptimeMillis() < giftRevealUntil
            attachmentEntities["gift-progress"]?.enabled = generatingSlots.isNotEmpty()
            attachmentEntities["music"]?.transform()?.setPosition(
                Vector3(.48f + musicOffsetX, .28f + musicOffsetY, .92f),
            )
            var scene = currentScene
            pendingScene?.let { incoming ->
                if (incoming.island == island) {
                    scene?.destroy()
                    incoming.attachTo(sceneRoot)
                    currentScene = incoming
                    scene = incoming
                    carrierOffset = null
                    loading = false
                    android.util.Log.i(TAG, "Attached ${island.name}")
                } else {
                    incoming.destroy()
                }
                pendingScene = null
            }

            val activeScene = scene?.takeIf { it.island == island }
            // One shared yaw keeps every attached bubble/card exactly over its world object
            // while the island eases through its ambient rotation.
            val worldYaw = island.viewYaw + angle + dragYaw + if (autoSpin) clock * 3.2f * (clock / 5f).coerceIn(0f, 1f) else 0f
            // A receiver should see only the wrapped gift at entry.  Keeping the scene alive
            // here made a small island leak out beside the box before it was opened.
            scene?.world?.enabled = activeScene != null && opened
            scene?.gift?.enabled = activeScene != null && unpack < .999f
            activeScene?.let { activeWorld ->
                activeWorld.world.transform()?.apply {
                    // Give each world the gentle living turn of the card reference. It eases in
                    // over the first few seconds so it never fights a user's manual drag.
                    setPosition(island.position)
                    // The floor must stay far below the island's own scale (~0.05). At 0.01 the
                    // wrapped-gift scene showed a fifth-size island behind the box whenever PICO
                    // did not honour the disabled flag on the animated world.
                    setScaleVector(Vector3(maxOf(.0001f, reveal * island.scale * gestureScale)))
                    setEulerAngles(EulerAngles(0f, worldYaw, 0f))
                }
                activeWorld.setMotionRunning(opened && !paused)
                activeWorld.sky?.enabled = opened && !skyStageOpen
                val recordAngle = if (musicEnabled) (clock * 280f) % 360f else 0f
                activeWorld.recordPlayer?.findEntity("Spinning record")?.transform()?.setEulerAngles(EulerAngles(0f, recordAngle, 0f))
                activeWorld.recordPlayer?.findEntity("Record label")?.transform()?.setEulerAngles(EulerAngles(0f, recordAngle, 0f))
                unpackGift(activeWorld.gift, unpack)
                activeWorld.treeLights?.enabled = true
                activeWorld.effectsRoot?.enabled = opened && !paused
                activeWorld.parcelParts.forEachIndexed { slot, parts ->
                    // Creator presents stay wrapped until their Tripo gift finishes, then rewrap
                    // when the creator wraps the card for sending.
                    parts.forEach { it.enabled = if (creatorMode) slot !in activeWorld.generatedGifts || giftsWrapped else slot !in openedReceiverGifts }
                }
                activeWorld.generatedGifts.forEach { (slot, gift) ->
                    gift.enabled = if (creatorMode) !giftsWrapped else slot in openedReceiverGifts
                }
                // Imported emissive materials are inconsistent on PICO hardware, so make every
                // unopened present visibly inviting with a pulsing native point-light.
                activeWorld.giftBoxes.forEachIndexed { slot, box ->
                    if (box == null) return@forEachIndexed
                    val unopened = (!creatorMode && slot !in openedReceiverGifts) ||
                        (creatorMode && (slot !in activeWorld.generatedGifts || giftsWrapped))
                    val pulse = 18f + 14f * ((sin(clock * 4.4f + slot) + 1f) * .5f)
                    box.components.set(PointLightComponent(Color4(1f, .66f, .14f, 1f), if (unopened) pulse else 0f, .9f))
                }
                for ((key, node) in activeWorld.variants) {
                    node.enabled = if (creatorMode) {
                        // A blank creator gift box stays truly empty. The generated GLB becomes
                        // its content only after a prompt has been made, so no reindeer leaks
                        // through a present before the creator prepares it.
                        false
                    } else {
                        // A generated gift replaces the preset surprise in its box.
                        key.first in openedReceiverGifts && key.first !in activeWorld.generatedGifts &&
                            key.second == DECORATION_TYPES[key.first]
                    }
                }
                for (fx in activeWorld.effects) {
                    fx.entity.enabled = !fx.tree || lit
                    if (!fx.entity.enabled) continue
                    val frame = effectFrame(fx.kind, clock, fx.phase, fx.size)
                    fx.entity.transform()?.apply {
                        setPosition(Vector3(fx.position.x + frame.dx, fx.position.y + frame.dy, fx.position.z))
                        setScaleVector(Vector3(frame.scale))
                    }
                    fx.opacity.opacity = frame.opacity
                }
                activeWorld.world.findEntity("Ice fishing elf")?.takeIf { SystemClock.uptimeMillis() < fishingUntil }?.transform()?.let { fisher ->
                    val pull = sin(SystemClock.uptimeMillis() / 140f) * 24f
                    fisher.setEulerAngles(EulerAngles(pull, 0f, 0f))
                }
                activeWorld.caughtFish?.let { fish ->
                    fish.enabled = opened && fishingStep == 4
                    if (fishingStep == 4) {
                        val now = SystemClock.uptimeMillis()
                        val lift = (1f - ((fishingUntil - now).coerceIn(0L, 2_400L) / 2_400f))
                        fish.transform()?.apply {
                            // The fish follows the end point of the existing white line from the elf's rod.
                            setPosition(Vector3(5.90f, .18f + lift * .98f, 1.48f))
                            setEulerAngles(EulerAngles(sin(now / 105f) * 18f, 0f, cos(now / 125f) * 16f))
                        }
                    }
                }
            }

            // The alert follows the mailbox, while facing the reader for a reliable tap target.
            attachmentEntities["mailbox"]?.let { alert ->
                alert.enabled = activeScene != null && opened && !loading && error == null && !showLetter
                val radians = worldYaw * PI.toFloat() / 180f
                val anchor = carrierOffset
                val x = anchor?.x ?: island.mailbox.x
                val z = anchor?.z ?: island.mailbox.z
                // A local +2.2 is about 12 cm at the island's normal scale: clearly above the
                // post/owl/postman instead of visually merging into the delivered object.
                val y = anchor?.let { it.y + 2.2f } ?: island.mailbox.y + 2.2f
                val scale = island.scale * reveal * gestureScale
                alert.transform()?.setPosition(
                    Vector3(
                        island.position.x + scale * (x * cos(radians) + z * sin(radians)),
                        island.position.y + scale * y,
                        island.position.z + scale * (-x * sin(radians) + z * cos(radians)) + .04f,
                    )
                )
            }
            attachmentEntities["letter"]?.enabled = activeScene != null && showLetter && opened
            // Character actions are small icon bubbles in the world itself, not a menu. Their
            // transform uses the same island yaw as the object so they never drift apart while
            // the card is turning.
            characterBubbleKeys.forEach { action ->
                attachmentEntities["character-$action"]?.let { bubble ->
                    val anchor = objectTargets[action]?.anchor ?: return@let
                    val radians = worldYaw * PI.toFloat() / 180f
                    val scale = island.scale * reveal * gestureScale
                    bubble.transform()?.setPosition(Vector3(
                        island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                        island.position.y + scale * (anchor.y + .42f),
                        island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                    ))
                }
            }
            // Reactions: the tapped character hops (two decaying squash-and-stretch bounces on
            // its scale, which no world animation touches, so walking characters keep walking)
            // and a heart bubble rides above its head, following it as it moves.
            val reactionProgress = (SystemClock.uptimeMillis() - reactionStarted).toFloat() / REACTION_MILLIS
            if (!paused) {
                val seconds = SystemClock.uptimeMillis() / 1000f
                activeScene?.wings?.forEach { wing ->
                    val angle = wing.centre + wing.swing * sin(seconds * wing.flapsPerSecond * 2f * PI.toFloat())
                    wing.entity.transform()?.setEulerAngles(EulerAngles(0f, 0f, wing.sign * angle))
                }
            }
            activeScene?.characters?.values?.forEach { placed ->
                val wave = if (placed.spec.key == reactingCharacter && reactionProgress < 1f) {
                    sin(reactionProgress * 4f * PI.toFloat()) * (1f - reactionProgress)
                } else 0f
                val rest = placed.restScale
                placed.entity.transform()?.setScaleVector(Vector3(rest.x * (1f - .12f * wave), rest.y * (1f + .28f * wave), rest.z * (1f - .12f * wave)))
            }
            attachmentEntities["reaction"]?.let { bubble ->
                val placed = reactingCharacter?.let { activeScene?.characters?.get(it) }
                bubble.enabled = opened && placed != null
                val position = placed?.entity?.transform()?.position ?: return@let
                val radians = worldYaw * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                val headY = position.y + placed.spec.height * placed.restScale.y + .35f
                bubble.transform()?.setPosition(Vector3(
                    island.position.x + scale * (position.x * cos(radians) + position.z * sin(radians)),
                    island.position.y + scale * headY,
                    island.position.z + scale * (-position.x * sin(radians) + position.z * cos(radians)),
                ))
            }
            attachmentEntities["gift-hint"]?.let { hint ->
                val slot = (0..2).firstOrNull { it !in openedReceiverGifts }
                val anchor = slot?.let { activeScene?.giftBoxAnchors?.getOrNull(it) }
                if (anchor != null) {
                    val radians = worldYaw * PI.toFloat() / 180f
                    val scale = island.scale * reveal * gestureScale
                    hint.transform()?.setPosition(Vector3(
                        island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                        island.position.y + scale * (anchor.y + 1.20f),
                        island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                    ))
                }
            }
            attachmentEntities["moose-thought"]?.let { bubble ->
                val anchor = when (mooseThoughtIndex) {
                    0 -> Vector3(2.84f, 2.35f, 2.67f)
                    1 -> Vector3(4.06f, 1.95f, 2.10f)
                    else -> null
                }
                bubble.enabled = island == WinterWorld.Village && opened && activeScene != null && anchor != null
                anchor?.let {
                    val radians = worldYaw * PI.toFloat() / 180f
                    val scale = island.scale * reveal * gestureScale
                    bubble.transform()?.setPosition(Vector3(
                        island.position.x + scale * (it.x * cos(radians) + it.z * sin(radians)),
                        island.position.y + scale * it.y,
                    island.position.z + scale * (-it.x * sin(radians) + it.z * cos(radians)),
                    ))
                }
            }
            // Fishing instructions belong to the character, not a floating control window.
            attachmentEntities["fishing"]?.let { bubble ->
                val anchor = objectTargets["fish"]?.anchor ?: return@let
                val radians = worldYaw * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                bubble.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * anchor.y,
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
            fun placeFishingAttachment(entity: Entity, anchor: Vector3) {
                val radians = worldYaw * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                entity.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * anchor.y,
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
            attachmentEntities["fishing-bucket"]?.let { placeFishingAttachment(it, Vector3(5.55f, .35f, .36f)) }
            attachmentEntities["fish-count"]?.let { placeFishingAttachment(it, Vector3(5.55f, 1.15f, .36f)) }
            attachmentEntities["fishing-status"]?.let { placeFishingAttachment(it, Vector3(5.90f, .72f, 1.48f)) }
            attachmentEntities["gift-reveal"]?.let { sparkle ->
                val anchor = activeScene?.giftBoxAnchors?.getOrNull(giftRevealSlot) ?: return@let
                val radians = worldYaw * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                sparkle.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * (anchor.y + 1.3f),
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
            attachmentEntities["gift-progress"]?.let { card ->
                val slot = generatingSlots.firstOrNull() ?: return@let
                val anchor = activeScene?.giftBoxAnchors?.getOrNull(slot) ?: return@let
                val radians = worldYaw * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                card.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * (anchor.y + 1.18f),
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
        },
        attachments = {
                AttachmentPanel(id = "backdrop") {
                    WorldBackdrop(island, clock, paused)
                }
                AttachmentPanel(id = "snowfall") {
                    IslandSnowfall(clock, paused)
                }
                AttachmentPanel(id = "title") {
                    Column(Modifier.width(850.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("fuzzy", color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 38.sp)
                        Text(if (creatorMode) island.title else "A Surprise Card from ${editor.signature}", color = Cocoa, fontSize = 23.sp)
                    }
                }
                AttachmentPanel(id = "open-gift") {
                    Column(
                        Modifier.width(300.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(Color(0x35FFF8ED))
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(if (editor.to.isNotBlank()) "For ${editor.to}, from ${editor.signature}" else "A gift from ${editor.signature}", color = Cocoa, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = {
                                android.util.Log.i(TAG, "Open-gift button tapped")
                                greeting = greeting.unwrap()
                                status = "Your Christmas surprise is unwrapping…"
                            },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0x2AFFFFFF), contentColor = Cocoa),
                        ) { Text("Open your surprise", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                AttachmentPanel(id = "mailbox") {
                    Box(contentAlignment = Alignment.Center) {
                        Button(
                            onClick = { readMail() },
                            enabled = !saving,
                            modifier = Modifier.size(64.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Cocoa),
                        ) { }
                        Image(
                            painter = painterResource(com.fuzzy.christmas.R.drawable.letter_holly_brown),
                            contentDescription = "Open letter",
                            modifier = Modifier.size(width = 46.dp, height = 32.dp),
                        )
                        if (!editor.read) {
                            Text("1", modifier = Modifier.align(Alignment.TopEnd).padding(3.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                AttachmentPanel(id = "letter") {
                    Column(Modifier.width(760.dp).heightIn(max = 900.dp).clip(RoundedCornerShape(30.dp)).background(Color(0xFFFFFCF2)).border(2.dp, Color(0xFFE8D7BB), RoundedCornerShape(30.dp)).padding(34.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("A little note for you", color = Cranberry, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Dear ${editor.greetingName},", color = Cocoa, fontFamily = FontFamily.Cursive, fontSize = 34.sp)
                        Text(editor.note, color = Cocoa, fontFamily = noteFontFamily(editor.noteFont), fontSize = 30.sp, lineHeight = 45.sp)
                        Text("With Christmas warmth,\n${editor.signature}", color = Cocoa, fontFamily = noteFontFamily(editor.noteFont), fontSize = 27.sp, lineHeight = 38.sp)
                        Button(
                            onClick = { showLetter = false },
                            modifier = Modifier.fillMaxWidth().height(58.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF07B70), contentColor = Color.White),
                        ) { Text("Explore your world →", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                AttachmentPanel(id = "moose-thought") {
                    val justFed = SystemClock.uptimeMillis() < mooseFedUntil
                    IconBubble(
                        icon = if (justFed) "♥" else "🥕",
                        width = 44.dp,
                        background = Color(0x78FFFAF0),
                        fontSize = 19.sp,
                        onClick = {
                            android.util.Log.i(TAG, "Bubble tap moose-thought index=$mooseThoughtIndex")
                            if (mooseThoughtIndex != null) bell?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 110)
                            when (mooseThoughtIndex) {
                                0 -> {
                                    currentScene?.playActivity("Feed Adult moose")
                                    mooseFedUntil = SystemClock.uptimeMillis() + 2_200L
                                    status = "The adult moose happily takes the carrot."
                                }
                                1 -> {
                                    currentScene?.playActivity("Feed Moose calf")
                                    mooseFedUntil = SystemClock.uptimeMillis() + 2_200L
                                    status = "The little moose takes its carrot."
                                }
                            }
                        },
                    )
                }
                characterBubbleKeys.forEach { action ->
                    AttachmentPanel(id = "character-$action") {
                        val reacting = reactingCharacter == action
                        IconBubble(
                            icon = if (reacting) "♥" else objectTargets[action]?.icon ?: "✨",
                            width = if (reacting) 40.dp else 34.dp,
                            background = Color(0x86FFFDF6),
                            fontSize = 15.sp,
                            onClick = { react(action) },
                        )
                    }
                }
                AttachmentPanel(id = "reaction") {
                    // A speech bubble, styled like the web card's: cream, rounded, one line.
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp))
                            .background(Color(0xF5FFF9ED))
                            .border(1.dp, Color.White, RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(reactionLine, color = Cocoa, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                AttachmentPanel(id = "gift-hint") {
                    IconBubble(
                        icon = "🎁",
                        width = 38.dp,
                        background = Color(0x8EFFF4CE),
                        fontSize = 17.sp,
                        onClick = {
                            (0..2).firstOrNull { it !in openedReceiverGifts }?.let { slot ->
                                openedReceiverGifts += slot
                                giftHintVisible = false
                                giftRevealSlot = slot
                                giftRevealUntil = SystemClock.uptimeMillis() + 2_800L
                                status = "A special Christmas gift is revealed!"
                            }
                        },
                    )
                }
                AttachmentPanel(id = "create") {
                    Action("Create a world") {
                        // Preserve the received card automatically, then start the blank creator flow.
                        save(editor, "3D card saved.", keep = true)
                        setCreatorMode(true)
                        openedReceiverGifts.clear()
                        giftsWrapped = false
                        sharedCardUrl = null
                        sharedCardId = null
                        emailedTo = null
                        previewingCard = false
                        editor = EditorState()
                        // A new card is for someone new, but it's still from the same sender.
                        setNames(to = "", from = fromDraft)
                        status = "Choose a theme for your new card."
                    }
                }
                AttachmentPanel(id = "spin-control") {
                    IconBubble(
                        icon = if (autoSpin) "⏸" else "↻",
                        width = 42.dp,
                        background = Color(0x78FFFAF0),
                        fontSize = 18.sp,
                        onClick = {
                            autoSpin = !autoSpin
                            status = if (autoSpin) "Island rotation resumed." else "Island rotation stopped for a closer look."
                        },
                    )
                }
                AttachmentPanel(id = "fishing") {
                    // The elf gets one small thought bubble.  The separate compact pill below is
                    // the only place that shows Cast/Reel status, which keeps both elements centered.
                    IconBubble(
                        icon = if (fishingStep == 4) "🐟" else "🎣",
                        width = 44.dp,
                        background = Color(0x78FFFAF0),
                        fontSize = 18.sp,
                        // The thought bubble is the cast action itself, then the reel.
                        onClick = { playFishing("bubble") },
                    )
                }
                AttachmentPanel(id = "fishing-bucket") {
                    Text("🪣", fontSize = 25.sp)
                }
                AttachmentPanel(id = "fish-count") {
                    Text("+$fishCaught 🐟", color = Color(0xFFFFD46A), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                AttachmentPanel(id = "fishing-status") {
                    val label = when (fishingStep) {
                        0, 1 -> "🎣 Cast"
                        2 -> "〰 Cast"
                        3 -> "🎣 Reel!"
                        4 -> "🐟 Again"
                        else -> "↻ Try again"
                    }
                    IconBubble(
                        icon = label,
                        width = 92.dp,
                        height = 28.dp,
                        background = Color(0x72FFFFFF),
                        fontSize = 9.sp,
                        bold = true,
                        onClick = { playFishing("pill") },
                    )
                }
                AttachmentPanel(id = "gift-reveal") {
                    GiftRevealSparkles(clock)
                }
                AttachmentPanel(id = "gift-progress") {
                    Column(
                        Modifier.width(180.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x86FFFFFF))
                            .border(1.dp, Color.White.copy(.9f), RoundedCornerShape(20.dp)).padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Making your gift", color = Cocoa, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Canvas(Modifier.width(150.dp).height(8.dp).padding(top = 6.dp)) {
                            drawRoundRect(Color(0x3370564A), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f))
                            drawRoundRect(Color(0xFFFFCD6C), size = androidx.compose.ui.geometry.Size(size.width * generationProgress.coerceIn(.04f, 1f), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f))
                        }
                        Text("${(generationProgress * 100).toInt()}%", color = Cocoa.copy(.75f), fontSize = 10.sp)
                    }
                }
                AttachmentPanel(id = "music") {
                    GlassMusicPlayer(
                        choice = selectedMusic,
                        playing = musicEnabled,
                        clock = clock,
                        vinylSwapStarted = vinylSwapStarted,
                        onToggle = { musicEnabled = !musicEnabled },
                        onPrevious = {
                            val index = musicChoices.indexOfFirst { it.asset == musicTrack }
                            selectMusic(musicChoices[(index - 1 + musicChoices.size) % musicChoices.size])
                        },
                        onNext = {
                            val index = musicChoices.indexOfFirst { it.asset == musicTrack }
                            selectMusic(musicChoices[(index + 1) % musicChoices.size])
                        },
                    )
                }
                AttachmentPanel(id = "controls") {
                    Column(
                        Modifier.width(480.dp).heightIn(max = 820.dp)
                            .clip(RoundedCornerShape(36.dp))
                            .background(Color(0xECF1E7E2))
                            .border(2.dp, Color.White.copy(alpha = .82f), RoundedCornerShape(36.dp))
                            .padding(22.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(if (creatorMode) "Create a snowy card" else "Someone is thinking of you.", color = Cocoa, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        if (creatorMode) {
                            // Who the card is for and from — shown in the letter's greeting and sign-off.
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("To:", color = Cocoa, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                                TextField(value = toDraft, onValueChange = { setNames(to = it) }, modifier = Modifier.weight(1f), singleLine = true,
                                    placeholder = { Text("Their name", color = Cocoa.copy(.45f), fontSize = 16.sp) }, textStyle = TextStyle(color = Cocoa, fontSize = 16.sp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("From:", color = Cocoa, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                                TextField(value = fromDraft, onValueChange = { setNames(from = it) }, modifier = Modifier.weight(1f), singleLine = true,
                                    placeholder = { Text("Your name", color = Cocoa.copy(.45f), fontSize = 16.sp) }, textStyle = TextStyle(color = Cocoa, fontSize = 16.sp))
                            }
                        }
                        Text(if (creatorMode) "Choose a theme, then make three gifts for your card." else if (editor.from.isNotBlank()) "A gift card from ${editor.from}. Tap any wrapped box to open its surprise." else "A gift card from Santa. Tap any wrapped box to open its surprise.", color = Cocoa.copy(.72f), fontSize = 16.sp)
                        for (choice in WinterWorld.values()) {
                            Action(choice.title, enabled = choice != island && !saving && !loading) {
                                // Keep the card's selected track while comparing worlds.
                                select(choice)
                            }
                        }
                        if (creatorMode && opened && error == null) {
                            val readySlots = currentScene?.generatedGifts?.keys.orEmpty()
                            Text("Build three little surprises", color = Cocoa, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text("Choose an idea from Santa's shelf or describe something one-of-a-kind. Tripo sculpts every custom idea into the matching glowing present.", color = Cocoa.copy(.72f), fontSize = 16.sp)
                            Text("↓ Scroll for your note, music, and delivery details", color = Cranberry.copy(.82f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            (0..2).forEach { slot ->
                                val isReady = slot in readySlots
                                val isMaking = slot in generatingSlots
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White.copy(.48f)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text("Present ${slot + 1}" + if (isReady) " · ready" else if (isMaking) " · being made" else " · waiting", color = Cocoa, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                    TextField(value = giftPrompts[slot], onValueChange = { giftPrompts[slot] = it.take(300) }, modifier = Modifier.fillMaxWidth(), enabled = !saving && !isMaking && !isReady,
                                        singleLine = false, minLines = 1, maxLines = 2, textStyle = TextStyle(color = Cocoa, fontSize = 16.sp))
                                    Text("Choose a pre-made idea", color = Cocoa.copy(.72f), fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Action("🚲") { giftPrompts[slot] = "A tiny red bicycle with a holly-filled basket" }
                                        Action("☕") { giftPrompts[slot] = "A warm cup of hot cocoa with marshmallows" }
                                        Action("🦌") { giftPrompts[slot] = "A friendly little reindeer with a cranberry scarf" }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Action("Ask Santa") {
                                            giftPrompts[slot] = santaGiftIdeas.random()
                                            status = "Santa suggested an idea for Present ${slot + 1}."
                                        }
                                        Action(if (isReady) "Gift ${slot + 1} is ready" else if (isMaking) "Generating…" else "Generate", enabled = !saving && !isMaking && !isReady) { generateFromGiftBox(slot) }
                                    }
                                }
                            }
                            Text("New note", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            TextField(value = draft, onValueChange = { draft = it.take(500) }, modifier = Modifier.fillMaxWidth(), singleLine = false, minLines = 2, maxLines = 3, textStyle = TextStyle(color = Cocoa, fontSize = 16.sp))
                            Text("Choose handwriting", color = Cocoa, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Action("${noteFontChoices.firstOrNull { it.key == editor.noteFont }?.label ?: "Some Weatz"}  ▾") {
                                fontPickerExpanded = !fontPickerExpanded
                            }
                            if (fontPickerExpanded) {
                                noteFontChoices.forEach { choice ->
                                    Action((if (editor.noteFont == choice.key) "✓ " else "") + choice.label) {
                                        editor = editor.copy(noteFont = choice.key)
                                        fontPickerExpanded = false
                                        status = "${choice.label} selected for your letter."
                                    }
                                }
                            }
                            Text("A little Christmas warmth from me to you.", color = Cocoa, fontFamily = noteFontFamily(editor.noteFont), fontSize = 25.sp, lineHeight = 34.sp)
                            Action("Save note") { editor.withNote(draft)?.let { save(it, "Your note is saved.") } }
                            Text("Choose music", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            musicChoices.forEach { choice -> Action((if (choice.asset == musicTrack) "✓ " else "") + choice.title) { selectMusic(choice) } }
                            Text("Share your card", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(if (EMAIL_DELIVERY_ENABLED) "Wrap your gifts so they stay a surprise until opened, then email it from here or copy the link." else "Wrap your gifts so they stay a surprise until opened, then paste the link into any email or message.", color = Cocoa.copy(.72f), fontSize = 14.sp)
                            if (readySlots.size < 3) Text("Finish all three gifts before wrapping (${readySlots.size}/3 ready).", color = Cocoa.copy(.65f), fontSize = 14.sp)
                            // Santa signs only the welcome card; a card someone makes always carries their name.
                            if (editor.from.isBlank() && sharedCardUrl == null) Text("Add your name in From at the top so they know who it's from.", color = Cranberry.copy(.82f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Action(if (sharedCardUrl != null) "Gifts wrapped ✓" else "Wrap gift", enabled = readySlots.size == 3 && editor.from.isNotBlank() && !saving && sharedCardUrl == null) {
                                giftsWrapped = true
                                status = "Wrapping your gifts…"
                                val cardEditor = editor.withNote(draft) ?: editor
                                val theme = when (island) {
                                    WinterWorld.Village -> "north-pole"
                                    WinterWorld.Academy -> "wizard"
                                    WinterWorld.Candy -> "candyland"
                                }
                                val snapshot = JSONObject()
                                    .put("note", cardEditor.note)
                                    .put("to", cardEditor.to)
                                    .put("from", cardEditor.from)
                                    .put("noteFont", cardEditor.noteFont)
                                    .put("decorations", JSONArray(cardEditor.decorations))
                                    .put("giftPrompts", JSONArray(giftPrompts.toList()))
                                    .put("generatedSlots", JSONArray(readySlots.toList()))
                                    .put("giftTasks", JSONArray((0..2).map { currentScene?.giftTasks?.get(it).orEmpty() }))
                                saving = true
                                scope.launch {
                                    try {
                                        val shared = FuzzyCardClient.create(theme, musicTrack, snapshot)
                                        editor = cardEditor
                                        sharedCardUrl = shared.shareUrl
                                        sharedCardId = shared.id
                                        status = "Your gifts are wrapped and your card link is ready."
                                    } catch (failure: Throwable) {
                                        status = failure.message ?: "Could not create a share link. Please try again."
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                            sharedCardUrl?.let { url ->
                                Text("Your card link", color = Cocoa, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(url, color = Cranberry, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Action("Copy URL") {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Fuzzy card", url))
                                        status = "Card URL copied."
                                    }
                                    Action("Preview in Fuzzy") {
                                        // Start from the receiver's first scene: the wrapped present,
                                        // with the soundtrack rewound to play from the top on opening.
                                        runCatching { soundtrack?.pause(); soundtrack?.seekTo(0) }
                                        musicEnabled = false
                                        previewingCard = true
                                        showLetter = false
                                        openedReceiverGifts.clear()
                                        // A preview starts as fresh as a receiver's first visit:
                                        // no catch in the bucket, no fish on the line, no reactions.
                                        fishCaught = 0
                                        fishingStep = 0
                                        fishingUntil = 0L
                                        activeObjectTarget = null
                                        reactingCharacter = null
                                        mooseThoughtIndex = null
                                        giftRevealUntil = 0L
                                        greeting = greeting.copy(opened = false)
                                        setCreatorMode(false)
                                        status = "Open your present to preview the card."
                                    }
                                }
                            }
                            if (EMAIL_DELIVERY_ENABLED) sharedCardId?.let { cardId ->
                                Text("Email your card" + if (editor.to.isNotBlank()) " to ${editor.to}" else "", color = Cocoa, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                TextField(value = recipientEmail, onValueChange = { recipientEmail = it.trim().take(254) }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !emailing,
                                    placeholder = { Text("name@example.com", color = Cocoa.copy(.45f), fontSize = 16.sp) }, textStyle = TextStyle(color = Cocoa, fontSize = 16.sp))
                                Action(if (emailing) "Sending…" else if (emailedTo == recipientEmail && recipientEmail.isNotEmpty()) "Sent ✓" else "Send email",
                                    enabled = !emailing && recipientEmail.contains('@') && emailedTo != recipientEmail) {
                                    val address = recipientEmail
                                    emailing = true
                                    status = "Sending your card to $address…"
                                    scope.launch {
                                        try {
                                            FuzzyCardClient.email(cardId, address)
                                            emailedTo = address
                                            status = "Your card is on its way to $address."
                                            android.util.Log.i(TAG, "Card emailed")
                                        } catch (failure: Throwable) {
                                            status = failure.message ?: "The email couldn't be sent. Copy the link instead."
                                            android.util.Log.w(TAG, "Card email failed: ${failure.message}")
                                        } finally {
                                            emailing = false
                                        }
                                    }
                                }
                            } ?: Text("After wrapping, you can email the card or copy its link.", color = Cocoa.copy(.62f), fontSize = 13.sp)
                            else Text("This link works without an account.", color = Cocoa.copy(.62f), fontSize = 13.sp)
                            Text("Pinch-drag the island to turn it.", color = Cocoa.copy(.62f), fontSize = 14.sp)
                        }
                        if (error != null) Action("Retry") { error = null; loading = true; greeting = greeting.wrapAgain(); showLetter = false; attempt++ }
                        Text(error ?: if (loading) "Preparing your Christmas village…" else if (saving) "Saving on this device…" else status, color = Cranberry, fontSize = 18.sp)
                        Text("Tripo gifts are generated online · Notes save on this device", color = Cocoa.copy(alpha = .7f), fontSize = 14.sp)
                    }
                }
            }
        )
}

@Composable
private fun GlassMusicPlayer(
    choice: MusicChoice,
    playing: Boolean,
    clock: Float,
    vinylSwapStarted: Long,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val elapsed = (SystemClock.uptimeMillis() - vinylSwapStarted).coerceAtLeast(0L)
    val swap = (elapsed / 520f).coerceIn(0f, 1f)
    val vinylDrop = if (vinylSwapStarted == 0L || swap >= 1f) 0f else (1f - swap) * -.34f
    Column(
        Modifier.width(360.dp).clip(RoundedCornerShape(34.dp))
            .background(Color(0x9AFFFFFF)).border(1.dp, Color.White.copy(.72f), RoundedCornerShape(34.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(Modifier.fillMaxWidth().height(214.dp)) {
            val board = Color(0xDDF6F1EE)
            val shadow = Color(0x260F0A08)
            val center = Offset(size.width * .47f, size.height * .51f)
            val radius = size.minDimension * .335f
            drawRoundRect(board, cornerRadius = androidx.compose.ui.geometry.CornerRadius(26f, 26f))
            drawRoundRect(shadow, topLeft = Offset(7f, 9f), size = size.copy(width = size.width - 12f, height = size.height - 14f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f))
            drawCircle(Color(0xFF191719), radius = radius, center = center + Offset(0f, vinylDrop * size.height))
            drawCircle(Color(0xFF302B31), radius = radius * .72f, center = center + Offset(0f, vinylDrop * size.height), style = Stroke(width = 2.5f))
            drawCircle(Color(0xFFF4D7A1), radius = radius * .24f, center = center + Offset(0f, vinylDrop * size.height))
            drawCircle(Cranberry.copy(.75f), radius = radius * .075f, center = center + Offset(0f, vinylDrop * size.height))
            if (playing) {
                val armAngle = clock * 7.2f
                val mark = center + Offset(cos(armAngle) * radius * .58f, sin(armAngle) * radius * .58f + vinylDrop * size.height)
                drawLine(Color(0xAAFFFFFF), center + Offset(0f, vinylDrop * size.height), mark, strokeWidth = 2f)
            }
            // A simple tone arm makes the player unmistakably a turntable at a glance.
            val pivot = Offset(size.width * .82f, size.height * .18f)
            drawCircle(Color(0xFF665C57), radius = 11f, center = pivot)
            drawLine(Color(0xFF665C57), pivot, center + Offset(radius * .50f, -radius * .36f + vinylDrop * size.height), strokeWidth = 7f)
            drawCircle(Color(0xFFBA795F), radius = 6f, center = center + Offset(radius * .50f, -radius * .36f + vinylDrop * size.height))
        }
        Text(choice.title, color = Cocoa, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(choice.artist, color = Cocoa.copy(.62f), fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onPrevious, modifier = Modifier.height(38.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0x50FFFFFF), contentColor = Cocoa)) { Text("‹", fontSize = 21.sp) }
            Button(onClick = onToggle, modifier = Modifier.height(38.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0x90FFFFFF), contentColor = Cocoa)) { Text(if (playing) "Pause" else "Play", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Button(onClick = onNext, modifier = Modifier.height(38.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0x50FFFFFF), contentColor = Cocoa)) { Text("›", fontSize = 21.sp) }
        }
        Text("Pinch-drag to move", color = Cocoa.copy(.48f), fontSize = 10.sp)
    }
}

@Composable
private fun IslandSnowfall(clock: Float, paused: Boolean) {
    val motion = if (paused) 0f else clock
    Canvas(Modifier.width(1500.dp).height(1080.dp)) {
        repeat(132) { index ->
            val lane = ((index * 47) % 101) / 100f
            val speed = 92f + (index % 13) * 12f
            val y = ((index * 71f + motion * speed) % (size.height + 72f)) - 36f
            val sway = sin(motion * (1.15f + index % 4) + index * .73f) * (10f + index % 8)
            val x = size.width * lane + sway
            val radius = when {
                index % 12 == 0 -> 5.2f
                index % 4 == 0 -> 3.4f
                else -> 2.15f
            }
            val alpha = if (index % 7 == 0) .92f else .66f
            drawLine(
                Color.White.copy(alpha = alpha * .32f),
                Offset(x - sway * .18f, y - radius * 7f),
                Offset(x, y + radius),
                strokeWidth = radius * .52f,
            )
            drawCircle(Color.White.copy(alpha = alpha), radius, Offset(x, y))
        }
    }
}

@Composable
private fun WorldBackdrop(island: WinterWorld, clock: Float, paused: Boolean) {
    val motion = if (paused) 0f else clock
    Canvas(Modifier.width(2700.dp).height(1500.dp)) {
        val sky = when (island) {
            WinterWorld.Village -> listOf(Color(0xFF101A35), Color(0xFF202C49), Color(0xFF41465D), Color(0xFF806370))
            WinterWorld.Academy -> listOf(Color(0xFF171B3C), Color(0xFF45466F), Color(0xFF8B93BE), Color(0xFFD9E6F3))
            WinterWorld.Candy -> listOf(Color(0xFF263C63), Color(0xFF6E8EB8), Color(0xFFB8D2E5), Color(0xFFF0F7FB))
        }
        drawRect(Brush.verticalGradient(sky))

        if (island == WinterWorld.Village) {
            // Native adaptation of the supplied 360° aurora: a layered, slowly shifting
            // emerald → violet → magenta light curtain, designed to remain readable on PICO.
            val auroraColors = listOf(
                listOf(Color(0xAA1BFF94), Color(0x865C5BFF), Color(0x7FFF54B4)),
                listOf(Color(0x8F5DFFBF), Color(0xAA9B52FF), Color(0x7FFF63C3)),
                listOf(Color(0x7849E8FF), Color(0x9455FF9E), Color(0x708D4EFF)),
                listOf(Color(0x5BFF64B6), Color(0x8CB661FF), Color(0x55FF4D9D)),
            )
            auroraColors.forEachIndexed { layer, colors ->
                val phase = motion * (.16f + layer * .045f) + layer * 1.7f
                val y = size.height * (.22f + layer * .065f)
                val amplitude = size.height * (.06f + (layer % 2) * .018f)
                val path = Path().apply {
                    moveTo(-size.width * .12f, y + sin(phase) * amplitude)
                    cubicTo(
                        size.width * .14f, y - sin(phase * 1.37f + .8f) * amplitude * 1.45f,
                        size.width * .38f, y + cos(phase * 1.63f) * amplitude * 1.18f,
                        size.width * .58f, y - sin(phase * 1.19f + 2f) * amplitude,
                    )
                    cubicTo(
                        size.width * .74f, y + cos(phase * 1.48f + .5f) * amplitude * 1.42f,
                        size.width * .92f, y - sin(phase * 1.24f) * amplitude * .90f,
                        size.width * 1.12f, y + cos(phase) * amplitude,
                    )
                }
                drawPath(
                    path,
                    brush = Brush.horizontalGradient(colors),
                    style = Stroke(width = size.height * (.042f + layer * .012f)),
                )
            }
            // Occasional bright diagonal meteor, on a repeatable cadence so it stays smooth.
            repeat(3) { star ->
                val cycle = (motion + star * 4.1f) % 12f
                if (cycle < 1.05f) {
                    val progress = cycle / 1.05f
                    val x = size.width * (.14f + star * .30f + progress * .22f)
                    val y = size.height * (.13f + star * .09f + progress * .12f)
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0x00DDF6FF), Color(0xE8FFFFFF)),
                            start = Offset(x - 90f, y - 52f),
                            end = Offset(x, y),
                        ),
                        start = Offset(x - 90f, y - 52f),
                        end = Offset(x, y),
                        strokeWidth = 5f,
                    )
                    drawCircle(Color.White, 5.5f, Offset(x, y))
                }
            }
        }

        // Native Compose snow, deliberately dense and fast enough to remain obvious on a PICO
        // headset. Imported transparent particle assets are unreliable on the OS 6 renderer.
        repeat(190) { index ->
            val baseX = size.width * ((index * 37 % 101) / 100f)
            val baseY = size.height * ((index * 53 % 91) / 100f)
            val speed = 65f + (index % 11) * 11f
            val snow = (baseY + motion * speed + index * 17f) % (size.height + 50f) - 25f
            val x = baseX + sin(motion * (1.2f + index % 5) + index) * (8f + index % 7)
            val radius = if (index % 9 == 0) 5.5f else if (index % 3 == 0) 3.5f else 2.2f
            val alpha = if (index % 6 == 0) .96f else .68f
            drawLine(Color.White.copy(alpha = alpha * .35f), Offset(x, snow - radius * 5f), Offset(x, snow + radius), strokeWidth = radius * .55f)
            drawCircle(Color.White.copy(alpha = alpha), radius, Offset(x, snow))
        }

        if (island == WinterWorld.Academy) {
            repeat(42) { index ->
                val x = size.width * ((index * 17 % 97) / 100f)
                val y = size.height * (.05f + (index * 31 % 42) / 100f)
                val twinkle = .35f + .45f * ((sin(motion * (1.1f + index % 4) + index) + 1f) / 2f)
                drawCircle(Color(0xFFFFF2C4).copy(alpha = twinkle), if (index % 6 == 0) 4f else 2f, Offset(x, y))
            }
            val ridge = Path().apply {
                moveTo(0f, size.height)
                lineTo(0f, size.height * .72f)
                lineTo(size.width * .18f, size.height * .49f)
                lineTo(size.width * .32f, size.height * .71f)
                lineTo(size.width * .53f, size.height * .43f)
                lineTo(size.width * .72f, size.height * .70f)
                lineTo(size.width, size.height * .47f)
                lineTo(size.width, size.height)
                close()
            }
            drawPath(ridge, Color(0x66303451))
        }
    }
}

@Composable
internal fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xA8FFFFFF), contentColor = Cocoa)) {
        Text(label, fontSize = 19.sp)
    }
}

/**
 * A round icon control whose glyph is exactly centred. A Button's content padding and the
 * font's padding nudged emoji off-centre, so the glyph is drawn over an empty button instead
 * (the same layering the mailbox control uses).
 */
@Composable
private fun IconBubble(
    icon: String,
    width: Dp,
    height: Dp = width,
    background: Color,
    fontSize: TextUnit,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    Box(Modifier.size(width, height), contentAlignment = Alignment.Center) {
        Button(
            onClick = onClick,
            modifier = Modifier.matchParentSize(),
            colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = Cocoa),
        ) { }
        BasicText(
            icon,
            style = TextStyle(
                color = Cocoa,
                fontSize = fontSize,
                lineHeight = fontSize,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            ),
        )
    }
}

/** A brief cluster of moving points, so a gift feels magically revealed rather than labelled by an icon. */
@Composable
private fun GiftRevealSparkles(clock: Float) {
    Canvas(Modifier.size(92.dp)) {
        val t = clock * 2.7f
        repeat(15) { index ->
            val phase = index * 1.73f
            val orbit = 10f + ((index % 5) * 8f) + ((sin(t + phase) + 1f) * 7f)
            val x = size.width / 2f + cos(t * (1.2f + index % 3 * .12f) + phase) * orbit
            val y = size.height / 2f + sin(t * (1.5f + index % 4 * .1f) + phase) * orbit
            val alpha = (.32f + .55f * ((sin(t * 2f + phase) + 1f) / 2f)).coerceIn(0f, 1f)
            drawCircle(Color(0xFFFFE9A5).copy(alpha = alpha), 2.5f + (index % 3), Offset(x, y))
        }
        drawCircle(Color.White.copy(alpha = .86f), 6f + sin(t * 3f) * 2f, Offset(size.width / 2f, size.height / 2f))
    }
}
