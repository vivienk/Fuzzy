package com.fuzzy.christmas.content

import com.fuzzy.christmas.model.*
import com.fuzzy.christmas.network.TripoGiftClient
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialPointerEvent
import com.pico.spatial.ui.geometry.Offset3D
import kotlinx.coroutines.*
import org.json.JSONArray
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
private fun Entity.transform() = components[TransformComponent::class.java]

private const val TAG = "FuzzyWorlds"
private const val SOUNDTRACK_TAG = "FuzzySoundtrack"

private data class MusicChoice(val asset: String, val title: String, val artist: String)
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

/**
 * Owns every Java wrapper associated with one native world. PICO recycles entities that are not
 * strongly referenced, so retaining only the top-level scene is not sufficient for dynamically
 * loaded children and entities returned by findEntity().
 */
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
    @Suppress("unused") val retainedEntities: List<Entity>,
) {
    var playback: AnimationPlaybackController? = null
    private val activityPlaybacks = mutableListOf<AnimationPlaybackController>()
    val generatedGifts = mutableMapOf<Int, Entity>()

    @MainThread
    fun playActivity(name: String): Boolean {
        val animation = world.getAnimationResources().firstOrNull { it.getName() == name } ?: return false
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
            WinterWorld.Candy -> "candy-sky.glb"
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
            }
            if (island == WinterWorld.Academy) {
                scene.findEntity("Letter delivery owl").makeTarget("owl", Vector3(1.6f, 1.6f, 1.6f))
            }
            if (island == WinterWorld.Candy) {
                scene.findEntity("Gingerbread postman").makeTarget("postman", Vector3(1.5f, 2f, 1.5f))
                scene.findEntity("Candy cane greeter").makeTarget("greeter", Vector3(1.4f, 1.8f, 1.4f))
                scene.findEntity("Santa cookie").makeTarget("santa-cookie", Vector3(1.5f, 1.8f, 1.5f))
                scene.findEntity("Wrapped gift courier").makeTarget("courier", Vector3(1.5f, 1.8f, 1.5f))
            }
        }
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
        val present = load("christmas-gift.glb")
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
    val scope = rememberCoroutineScope()
    // A receiver starts with Santa's gift, then deliberately opens into the card world.
    var greeting by remember(island) { mutableStateOf(GreetingState(opened = false, lightsOn = true, kept = prefs.getBoolean("christmas_kept", false))) }
    var editor by remember(island) { mutableStateOf(EditorState.restore(prefs.getString("message", null), prefs.getString("decorations", null), prefs.getBoolean("mail_read", false))) }
    var draft by remember(island) { mutableStateOf(editor.note) }
    var giftPrompt by remember(island) { mutableStateOf("A tiny snow globe with a glowing North Pole village") }
    var saving by remember(island) { mutableStateOf(false) }
    var showLetter by remember(island) { mutableStateOf(false) }
    // Android's accessibility/developer animation scale must not freeze spatial-world animation.
    // Pausing is an explicit in-app choice only.
    var paused by remember { mutableStateOf(false) }
    var musicEnabled by remember { mutableStateOf(true) }
    var saveCardPrompt by remember { mutableStateOf(false) }
    val openedReceiverGifts = remember(island) { mutableStateListOf<Int>() }
    var musicTrack by remember(island) { mutableStateOf(prefs.getString("music_track", musicChoices.first().asset) ?: musicChoices.first().asset) }
    val selectedMusic = musicChoices.firstOrNull { it.asset == musicTrack } ?: musicChoices.first()
    val soundtrack = remember(context, musicTrack) { createSoundtrack(context.applicationContext, musicTrack) }
    var loading by remember(island) { mutableStateOf(true) }
    var error by remember(island) { mutableStateOf<String?>(null) }
    var status by remember(island) { mutableStateOf("A little Christmas warmth, waiting for you.") }
    var generatingSlot by remember(island) { mutableStateOf<Int?>(null) }
    var generationProgress by remember(island) { mutableFloatStateOf(0f) }
    var fishingUntil by remember(island) { mutableLongStateOf(0L) }
    var reelDeadline by remember(island) { mutableLongStateOf(0L) }
    var fishingStep by remember(island) { mutableIntStateOf(0) }
    var fishCaught by remember(island) { mutableIntStateOf(0) }
    var activeObjectTarget by remember(island) { mutableStateOf<String?>(null) }
    var giftRevealSlot by remember(island) { mutableIntStateOf(-1) }
    var giftRevealUntil by remember(island) { mutableLongStateOf(0L) }
    var mooseThoughtIndex by remember(island) { mutableStateOf<Int?>(null) }
    var carrierOffset by remember(island) { mutableStateOf<Vector3?>(null) }
    var dragYaw by remember(island) { mutableFloatStateOf(0f) }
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
    val reveal by animateFloatAsState(if (opened) 1f else 0f, tween(if (paused) 0 else 900), label = "unwrap")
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
    LaunchedEffect(opened, loading, error) {
        if (!opened && !loading && error == null) {
            delay(3_500)
            if (!greeting.opened) {
                greeting = greeting.unwrap()
                status = "Your Christmas surprise is unwrapping…"
            }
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
            delay(2_400L)
            mooseThoughtIndex = null
        }
    }
    LaunchedEffect(fishingStep) {
        if (fishingStep == 2) {
            delay(1_400)
            fishingStep = 3
            reelDeadline = SystemClock.uptimeMillis() + 2_000L
            status = "A fish is biting—reel it in!"
            delay(2_000)
            if (fishingStep == 3 && SystemClock.uptimeMillis() >= reelDeadline) {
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
                    .putBoolean("mail_read", candidate.read).putBoolean("christmas_kept", greeting.kept || keep)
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
        status = "You caught a sparkling winter fish!"
    }
    fun selectMusic(choice: MusicChoice) {
        if (choice.asset == musicTrack) return
        vinylSwapStarted = SystemClock.uptimeMillis()
        musicTrack = choice.asset
        musicEnabled = true
        prefs.edit().putString("music_track", choice.asset).apply()
        status = "${choice.title} is now playing."
    }
    fun readMail() {
        showLetter = true
        if (!editor.read) save(editor.copy(read = true), "Your note is open.")
    }
    fun generateFromGiftBox(slot: Int) {
        val existing = currentScene?.takeIf { it.island == island }?.generatedGifts ?: return
        if (saving || generatingSlot != null || slot != existing.size || slot !in 0..2) return
        if (giftPrompt.trim().length < 3) { status = "Describe the gift in at least three characters."; return }
        generatingSlot = slot
        generationProgress = 0f
        status = "Submitting your gift to Tripo…"
        scope.launch {
            try {
                val task = TripoGiftClient.begin(giftPrompt.trim())
                var current = task
                while (!current.finished) {
                    delay(2_000)
                    current = TripoGiftClient.status(task.taskId)
                    generationProgress = current.progress / 100f
                    status = "Tripo is making your gift… ${current.progress}%"
                }
                status = "Downloading your finished gift…"
                val model = TripoGiftClient.download(context, task.taskId)
                val generated = Entity.loadSuspend(uriString = model.toURI().toString())
                val scene = currentScene?.takeIf { it.island == island } ?: error("The world changed before the gift arrived.")
                val anchor = scene.giftBoxAnchors.getOrNull(slot) ?: error("Gift box location is unavailable.")
                generated.transform()?.apply {
                    setPosition(Vector3(anchor.x, anchor.y + .8f, anchor.z))
                    // A generated asset is authored at real-object scale; match the readable
                    // miniature scale of the card rather than silently substituting a preset.
                    setScaleVector(Vector3(3.24f))
                }
                scene.world.addChild(generated)
                scene.generatedGifts[slot]?.let { old -> if (old.valid) { old.removeFromParent(); old.destroy() } }
                scene.generatedGifts[slot] = generated
                save(editor, "Your Tripo gift is ready in Gift box ${slot + 1}.")
            } catch (failure: Throwable) {
                android.util.Log.e(TAG, "Tripo gift generation failed", failure)
                status = failure.message ?: "Tripo could not make this gift. Please try again."
            } finally {
                generationProgress = 0f
                generatingSlot = null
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
        when (action) {
            "unwrap" -> if (!opened) {
                greeting = greeting.unwrap()
                status = "Your winter world is unwrapping…"
            }
            "music" -> {
                musicEnabled = !musicEnabled
                status = if (musicEnabled) "The record player is playing." else "The record player is paused."
            }
            "feed-adult", "feed-calf", "fish", "owl", "postman", "greeter", "santa-cookie", "courier" -> activeObjectTarget = action
        }
        action?.removePrefix("gift-")?.toIntOrNull()?.let { slot ->
            if (creatorMode) generateFromGiftBox(slot)
            else if (slot !in openedReceiverGifts) {
                openedReceiverGifts += slot
                giftRevealSlot = slot
                giftRevealUntil = SystemClock.uptimeMillis() + 2_800L
                // A quiet, short bell-like acknowledgement; the reveal itself carries the visual delight.
                android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 24).startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 110)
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
    } else Modifier
    SpatialView(
        modifier = Modifier.fillMaxSize().then(worldGestureModifier),
        initial = { content, attachments ->
            content.addEntity(sceneRoot)
            attachments.entity("backdrop")?.let {
                attachmentEntities["backdrop"] = it
                it.transform()?.setPosition(Vector3(-.36f, .18f, -.38f))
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
                // Keep Create inside the headset's lower central field rather than below it.
                it.transform()?.setPosition(Vector3(.08f, -.08f, .82f))
                it.enabled = true
                content.addEntity(it)
            }
            attachments.entity("open-gift")?.let {
                attachmentEntities["open-gift"] = it
                // This is intentionally a native spatial control rather than a mesh hit target:
                // it is the dependable, discoverable way into a receiver's card.
                it.transform()?.setPosition(Vector3(0f, .42f, .72f))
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
        },
        update = { _, _ ->
            // Receiver mode is intentionally world-first: no editor panel until they choose to create.
            attachmentEntities["controls"]?.enabled = creatorMode && opened
            attachmentEntities["music"]?.enabled = opened && !creatorMode && currentScene != null
            attachmentEntities["create"]?.enabled = opened && !creatorMode && openedReceiverGifts.size >= 3
            attachmentEntities["title"]?.enabled = opened
            attachmentEntities["backdrop"]?.enabled = opened
            attachmentEntities["open-gift"]?.enabled = !opened && !loading && error == null
            entryGiftTarget.enabled = !opened && !loading && error == null
            // Fishing has its own compact in-world reel pill; other characters retain the shared bubble.
            // The fish bubble is the ice-fishing elf's direct, always discoverable start control.
            attachmentEntities["fishing"]?.enabled = opened && island == WinterWorld.Village &&
                (activeObjectTarget == null || activeObjectTarget == "fish")
            // The bucket arrives with the first catch, rather than reading as a HUD element at entry.
            attachmentEntities["fishing-bucket"]?.enabled = island == WinterWorld.Village && fishCaught > 0
            attachmentEntities["fish-count"]?.enabled = island == WinterWorld.Village && fishCaught > 0
            attachmentEntities["fishing-status"]?.enabled = activeObjectTarget == "fish" && fishingStep in setOf(0, 1, 2, 3, 4, 5)
            attachmentEntities["gift-reveal"]?.enabled = SystemClock.uptimeMillis() < giftRevealUntil
            attachmentEntities["gift-progress"]?.enabled = generatingSlot != null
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
            // A receiver should see only the wrapped gift at entry.  Keeping the scene alive
            // here made a small island leak out beside the box before it was opened.
            scene?.world?.enabled = activeScene != null && opened
            scene?.gift?.enabled = activeScene != null && reveal < .95f
            activeScene?.let { activeWorld ->
                activeWorld.world.transform()?.apply {
                    setPosition(island.position)
                    setScaleVector(Vector3(maxOf(.01f, reveal * island.scale * gestureScale)))
                    setEulerAngles(EulerAngles(0f, island.viewYaw + angle + dragYaw, 0f))
                }
                activeWorld.setMotionRunning(opened && !paused)
                activeWorld.sky?.enabled = opened
                val recordAngle = if (musicEnabled) (clock * 280f) % 360f else 0f
                activeWorld.recordPlayer?.findEntity("Spinning record")?.transform()?.setEulerAngles(EulerAngles(0f, recordAngle, 0f))
                activeWorld.recordPlayer?.findEntity("Record label")?.transform()?.setEulerAngles(EulerAngles(0f, recordAngle, 0f))
                activeWorld.gift.transform()?.apply {
                    val tease = 1f + .075f * sin(SystemClock.uptimeMillis() / 290f)
                    setPosition(Vector3(0f, -.27f, .72f))
                    setScaleVector(Vector3(maxOf(.01f, (1f - reveal) * .92f * tease)))
                    // Keep the wrapped presentation level; a rotating roll made it look like
                    // the package and its glass action were physically colliding.
                    setEulerAngles(EulerAngles(0f, reveal * 120f, 0f))
                }
                activeWorld.treeLights?.enabled = true
                activeWorld.effectsRoot?.enabled = opened && !paused
                activeWorld.parcelParts.forEachIndexed { slot, parts ->
                    parts.forEach { it.enabled = if (creatorMode) slot >= editor.decorations.size else slot !in openedReceiverGifts }
                }
                // Imported emissive materials are inconsistent on PICO hardware, so make every
                // unopened present visibly inviting with a pulsing native point-light.
                activeWorld.giftBoxes.forEachIndexed { slot, box ->
                    if (box == null) return@forEachIndexed
                    val unopened = !creatorMode && slot !in openedReceiverGifts
                    val pulse = 18f + 14f * ((sin(clock * 4.4f + slot) + 1f) * .5f)
                    box.components.set(PointLightComponent(Color4(1f, .66f, .14f, 1f), if (unopened) pulse else 0f, .9f))
                }
                for ((key, node) in activeWorld.variants) {
                    node.enabled = if (creatorMode) {
                        editor.decorations.getOrNull(key.first) == key.second && key.first !in activeWorld.generatedGifts
                    } else {
                        key.first in openedReceiverGifts && key.second == DECORATION_TYPES[key.first]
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
                    fish.enabled = fishingStep == 4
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
                val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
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
            attachmentEntities["moose-thought"]?.let { bubble ->
                val anchor = when (mooseThoughtIndex) {
                    0 -> Vector3(2.84f, 2.35f, 2.67f)
                    1 -> Vector3(4.06f, 1.95f, 2.10f)
                    else -> null
                }
                bubble.enabled = island == WinterWorld.Village && opened && activeScene != null && anchor != null
                anchor?.let {
                    val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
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
                val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                bubble.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * anchor.y,
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
            fun placeFishingAttachment(entity: Entity, anchor: Vector3) {
                val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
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
                val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
                val scale = island.scale * reveal * gestureScale
                sparkle.transform()?.setPosition(Vector3(
                    island.position.x + scale * (anchor.x * cos(radians) + anchor.z * sin(radians)),
                    island.position.y + scale * (anchor.y + 1.3f),
                    island.position.z + scale * (-anchor.x * sin(radians) + anchor.z * cos(radians)),
                ))
            }
            attachmentEntities["gift-progress"]?.let { card ->
                val slot = generatingSlot ?: return@let
                val anchor = activeScene?.giftBoxAnchors?.getOrNull(slot) ?: return@let
                val radians = (island.viewYaw + angle + dragYaw) * PI.toFloat() / 180f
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
                AttachmentPanel(id = "title") {
                    Column(Modifier.width(850.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("fuzzy", color = Cocoa, fontWeight = FontWeight.Bold, fontSize = 38.sp)
                        Text(if (creatorMode) island.title else "A Surprise Card from Santa", color = Cocoa, fontSize = 23.sp)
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
                        Text("A gift from Santa", color = Cocoa, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Button(
                            onClick = {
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
                            modifier = Modifier.size(width = 54.dp, height = 38.dp),
                        )
                        if (!editor.read) {
                            Text("1", modifier = Modifier.align(Alignment.TopEnd).padding(3.dp), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                AttachmentPanel(id = "letter") {
                    Column(Modifier.width(700.dp).heightIn(max = 900.dp).clip(RoundedCornerShape(32.dp)).background(Color(0xFFFFF8E8)).padding(32.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text("A LITTLE LETTER, JUST FOR YOU", color = Cranberry, fontSize = 16.sp)
                        Text("From my world to yours", color = Cocoa, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text(editor.note, color = Cocoa, fontFamily = FontFamily.Cursive, fontSize = 32.sp, lineHeight = 46.sp)
                        Text("♡", color = Cranberry, fontSize = 36.sp)
                        Action("Close note") { showLetter = false }
                    }
                }
                AttachmentPanel(id = "moose-thought") {
                    Button(
                        onClick = {
                            when (mooseThoughtIndex) {
                                0 -> { currentScene?.playActivity("Feed Adult moose"); status = "The adult moose happily takes the carrot." }
                                1 -> { currentScene?.playActivity("Feed Moose calf"); status = "The little moose takes its carrot." }
                            }
                            mooseThoughtIndex = null
                        },
                        modifier = Modifier.size(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x78FFFAF0), contentColor = Cocoa),
                    ) { Text("🥕", fontSize = 21.sp) }
                }
                AttachmentPanel(id = "create") {
                    if (saveCardPrompt) {
                        Column(Modifier.width(500.dp).clip(RoundedCornerShape(34.dp)).background(Color(0xF0F5F0EE)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Do you want to save this 3D card?", color = Cocoa, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text("Your receiver world will be kept on this device.", color = Cocoa, fontSize = 16.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Action("Save & create") { save(editor, "3D card saved.", keep = true); setCreatorMode(true); saveCardPrompt = false; openedReceiverGifts.clear(); editor = EditorState(); status = "Choose a theme for your new card." }
                                Action("Cancel") { saveCardPrompt = false }
                            }
                        }
                    } else if (!creatorMode) {
                        Column(Modifier.width(390.dp).clip(RoundedCornerShape(28.dp)).background(Color(0x82FFFFFF)).border(1.dp, Color.White.copy(.9f), RoundedCornerShape(28.dp)).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Pass on the Christmas spirit and create a card for your loved ones!", color = Cocoa, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Action("Create a card") { saveCardPrompt = true }
                        }
                    } else {
                        Action("← Receiver view") { setCreatorMode(false); openedReceiverGifts.clear(); status = "Receiver view restored." }
                    }
                }
                AttachmentPanel(id = "fishing") {
                    Box(Modifier.width(125.dp).clip(RoundedCornerShape(62.dp)).background(Color(0x72FFFFFF)).border(1.dp, Color.White.copy(.85f), RoundedCornerShape(62.dp))) {
                    Column(Modifier.padding(9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val target = activeObjectTarget?.let(objectTargets::get)
                        val fishingBubble = activeObjectTarget == null || activeObjectTarget == "fish"
                        Text(if (activeObjectTarget == "fish" && fishingStep == 4) "🐟" else if (fishingBubble) "🐟" else target?.icon ?: "✨", fontSize = 19.sp)
                        Text(if (activeObjectTarget == "fish") when (fishingStep) { 2 -> "Line is in…"; 3 -> "Fish bite!"; 4 -> "You caught one!"; else -> "Want to fish?" } else if (fishingBubble) "Ice fishing" else target?.title.orEmpty(), color = Cocoa, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        when (activeObjectTarget) {
                            "fish" -> when (fishingStep) {
                                0, 1 -> Action("Cast line") { fishingStep = 2; fishingUntil = SystemClock.uptimeMillis() + 2_000L }
                                3 -> Action("Reel in") { reelInFish() }
                                4 -> Action("Again") { fishingStep = 1 }
                            }
                            "feed-adult" -> Action("Offer carrot") { currentScene?.playActivity("Feed Adult moose"); status = "The adult moose happily takes the carrot."; activeObjectTarget = null }
                            "feed-calf" -> Action("Offer carrot") { currentScene?.playActivity("Feed Moose calf"); status = "The little moose takes its carrot."; activeObjectTarget = null }
                            null -> Action("Go fishing") { activeObjectTarget = "fish"; fishingStep = 0 }
                            else -> Action(target?.actionLabel ?: "Interact") { status = "${target?.title} says hello!"; activeObjectTarget = null }
                        }
                    }
                    Button(onClick = { fishingStep = 0; activeObjectTarget = null }, modifier = Modifier.align(Alignment.TopEnd).size(24.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0x82FFFFFF), contentColor = Cocoa)) { Text("×", fontSize = 14.sp) }
                    }
                }
                AttachmentPanel(id = "fishing-bucket") {
                    Text("🪣", fontSize = 25.sp)
                }
                AttachmentPanel(id = "fish-count") {
                    Text("+$fishCaught 🐟", color = Color(0xFFFFD46A), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                AttachmentPanel(id = "fishing-status") {
                    val label = when (fishingStep) {
                        0, 1 -> "🎣  Cast line"
                        2 -> "〰  Line cast"
                        3 -> "🎣  Reel in!"
                        4 -> "🐟  Caught! · again"
                        else -> "↻  Too slow · try again"
                    }
                    Button(
                        onClick = {
                            when (fishingStep) {
                                0, 1, 4, 5 -> { fishingStep = 2; fishingUntil = SystemClock.uptimeMillis() + 2_000L; status = "Line cast—wait for a bite." }
                                3 -> reelInFish()
                            }
                        },
                        modifier = Modifier.height(32.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x72FFFFFF), contentColor = Cocoa),
                    ) { Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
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
                        Text(if (opened) "Make it yours." else "Someone is thinking of you.", color = Cocoa, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        for (choice in WinterWorld.values()) {
                            Action(choice.title, enabled = choice != island && !saving && !loading) { select(choice) }
                        }
                        if (creatorMode && opened && error == null) {
                            Text("A note for someone you love", color = Cocoa, fontSize = 20.sp)
                            TextField(value = draft, onValueChange = { draft = it.take(500) }, modifier = Modifier.fillMaxWidth(), enabled = !saving,
                                singleLine = false, minLines = 3, maxLines = 5, textStyle = TextStyle(color = Cocoa, fontSize = 22.sp))
                            Text("${draft.length} / 500", color = Cocoa, fontSize = 15.sp)
                            Action("Add note to mailbox", !saving && draft.isNotBlank()) {
                                editor.withNote(draft)?.let { save(it, "Your note is in the mailbox. Tap the envelope.") }
                            }
                            Text("A little more magic", color = Cocoa, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text("Soundtrack", color = Cocoa, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text("Choose the music your receiver will hear.", color = Cocoa.copy(.7f), fontSize = 16.sp)
                            musicChoices.forEach { choice ->
                                Action(if (choice.asset == musicTrack) "✓ ${choice.title}" else choice.title, !saving) { selectMusic(choice) }
                                Text(choice.artist, color = Cocoa.copy(.58f), fontSize = 13.sp)
                            }
                            Text("Describe a one-of-a-kind gift, then tap the next glowing gift box. Tripo will create that gift—no preset is selected.", color = Cocoa, fontSize = 18.sp)
                            TextField(value = giftPrompt, onValueChange = { giftPrompt = it.take(300) }, modifier = Modifier.fillMaxWidth(), enabled = !saving && generatingSlot == null,
                                singleLine = false, minLines = 2, maxLines = 3, textStyle = TextStyle(color = Cocoa, fontSize = 20.sp))
                            Text("Pinch-drag left/right to turn the island. Pinch with both hands and spread them apart to enlarge it.", color = Cocoa, fontSize = 18.sp)
                            val tripoCount = currentScene?.generatedGifts?.size ?: 0
                            Text("$tripoCount / 3 Tripo gifts made · Tap the next gift box to begin", color = Cocoa, fontSize = 15.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Action(if (paused) "Resume effects" else "Pause effects") { paused = !paused }
                                Action(if (musicEnabled) "Pause music" else "Play music", soundtrack != null) { musicEnabled = !musicEnabled }
                                Action("Read mailbox", !saving) { readMail() }
                            }
                            Action("Check headset controls") { openDiagnostics() }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Action(if (saving) "Saving…" else if (greeting.kept) "Kept ♥" else "Keep ♥", !saving) { save(editor, "Kept on this device.", keep = true) }
                                Action("Wrap again", !saving) { greeting = greeting.wrapAgain(); showLetter = false }
                            }
                        } else if (error == null) {
                            Text("A gift card from Santa. Tap any wrapped box to open its surprise.", color = Cocoa, fontSize = 22.sp)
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
private fun WorldBackdrop(island: WinterWorld, clock: Float, paused: Boolean) {
    val motion = if (paused) 0f else clock
    Canvas(Modifier.width(2700.dp).height(1500.dp)) {
        val sky = when (island) {
            WinterWorld.Village -> listOf(Color(0xFF101A35), Color(0xFF202C49), Color(0xFF41465D), Color(0xFF806370))
            WinterWorld.Academy -> listOf(Color(0xFF303451), Color(0xFF8986A7), Color(0xFFBBB2C6))
            WinterWorld.Candy -> listOf(Color(0xFF83B6D6), Color(0xFFA7C7DC), Color(0xFFC6CBDC), Color(0xFFD9CFCF))
        }
        drawRect(Brush.verticalGradient(sky))

        if (island == WinterWorld.Village) {
            val drift = sin(motion * .18f) * size.width * .025f
            val cyan = Path().apply {
                moveTo(-size.width * .05f + drift, size.height * .40f)
                cubicTo(size.width * .24f, size.height * .15f, size.width * .48f, size.height * .42f, size.width * 1.06f, size.height * .20f)
            }
            val violet = Path().apply {
                moveTo(-size.width * .05f - drift, size.height * .27f)
                cubicTo(size.width * .31f, size.height * .48f, size.width * .60f, size.height * .08f, size.width * 1.06f, size.height * .34f)
            }
            drawPath(cyan, Color(0x403CFFE4), style = Stroke(size.height * .08f))
            drawPath(violet, Color(0x356F77FF), style = Stroke(size.height * .065f))
        }

        if (island == WinterWorld.Candy) {
            repeat(9) { index ->
                val x = size.width * ((index * 29 % 97) / 100f)
                val y = size.height * (.14f + (index % 4) * .12f)
                drawCircle(Color.White.copy(alpha = .30f), size.width * (.035f + (index % 3) * .012f), Offset(x, y))
            }
        } else {
            repeat(58) { index ->
                val x = size.width * ((index * 37 % 101) / 100f)
                val baseY = size.height * ((index * 53 % 91) / 100f)
                val snow = (baseY + motion * (18f + index % 9) + index * 11f) % size.height
                val radius = if (index % 7 == 0) 4.5f else 2.5f
                drawCircle(Color.White.copy(alpha = if (index % 5 == 0) .85f else .58f), radius, Offset(x, snow))
            }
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
