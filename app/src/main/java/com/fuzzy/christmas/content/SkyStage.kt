package com.fuzzy.christmas.content

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.sin

const val SKY_STAGE_ID = "FuzzySky"
private const val TAG = "FuzzySky"

/** The world volume and the immersive sky Stage are separate containers; this is their shared link. */
object SkyEnvironment {
    var asset by mutableStateOf<String?>(null)
}

private class SnowLayer(val entity: Entity, val speed: Float, val height: Float, val sway: Float, val phase: Float)
private class ShootingStar(val entity: Entity, val start: Vector3, val end: Vector3, val delay: Float, val flight: Float, val period: Float)

/** Glb clip playback stayed frozen in the Stage on hardware, so every moving part of a sky is driven here. */
private class SkyMotion(val dome: Entity?, val spinSeconds: Float, val snow: List<SnowLayer>, val stars: List<ShootingStar>, val aurora: AuroraDrift?)

/** A band of aurora just inside the dome that drifts and sways on its own, slower than you'd notice at a glance. */
private class AuroraDrift(val entity: Entity, val spinSeconds: Float, val swayDegrees: Float, val swaySeconds: Float)

private fun Entity.transform() = components[TransformComponent::class.java]
private fun JSONArray.vector() = Vector3(getDouble(0).toFloat(), getDouble(1).toFloat(), getDouble(2).toFloat())

private fun loadMotion(context: Context, asset: String, environment: Entity): SkyMotion {
    val json = JSONObject(context.assets.open(asset.removeSuffix(".glb") + ".json").bufferedReader().use { it.readText() })
    val dome = json.optJSONObject("dome")
    val snow = json.getJSONArray("snow")
    val stars = json.getJSONArray("shootingStars")
    return SkyMotion(
        dome = dome?.let { environment.findEntity(it.getString("node")) },
        spinSeconds = dome?.optDouble("spinSeconds", 0.0)?.toFloat() ?: 0f,
        snow = (0 until snow.length()).mapNotNull { index ->
            val layer = snow.getJSONObject(index)
            environment.findEntity(layer.getString("node"))?.let {
                SnowLayer(it, layer.getDouble("speed").toFloat(), layer.getDouble("height").toFloat(),
                    layer.getDouble("sway").toFloat(), layer.getDouble("phase").toFloat())
            }
        },
        stars = (0 until stars.length()).mapNotNull { index ->
            val star = stars.getJSONObject(index)
            environment.findEntity(star.getString("node"))?.let {
                ShootingStar(it, star.getJSONArray("start").vector(), star.getJSONArray("end").vector(),
                    star.getDouble("delay").toFloat(), star.getDouble("flight").toFloat(), star.getDouble("period").toFloat())
            }
        },
        aurora = json.optJSONObject("aurora")?.let { aurora ->
            environment.findEntity(aurora.getString("node"))?.let {
                AuroraDrift(it, aurora.getDouble("spinSeconds").toFloat(), aurora.getDouble("swayDegrees").toFloat(), aurora.getDouble("swaySeconds").toFloat())
            }
        },
    )
}

private fun SkyMotion.apply(seconds: Float) {
    if (spinSeconds > 0f) dome?.transform()?.setEulerAngles(EulerAngles(0f, (seconds / spinSeconds * 360f) % 360f, 0f))
    aurora?.let {
        val drift = (seconds / it.spinSeconds * 360f) % 360f
        val sway = sin(seconds / it.swaySeconds * 2f * PI.toFloat()) * it.swayDegrees
        it.entity.transform()?.setEulerAngles(EulerAngles(0f, drift + sway, 0f))
    }
    for (layer in snow) {
        val fallen = (seconds * layer.speed) % layer.height
        val sway = sin(fallen / layer.height * 2f * PI.toFloat() * 3f + layer.phase) * layer.sway
        layer.entity.transform()?.setPosition(Vector3(sway, -fallen, 0f))
    }
    for (star in stars) {
        val progress = ((seconds % star.period) - star.delay) / star.flight
        val transform = star.entity.transform() ?: continue
        if (progress !in 0f..1f) {
            // A near-zero scale hides the streak without disabling its entity.
            transform.setScaleVector(Vector3(.0001f))
            continue
        }
        val glow = when {
            progress < .13f -> progress / .13f
            progress > .78f -> (1f - progress) / .22f
            else -> 1f
        }
        transform.setPosition(Vector3(
            star.start.x + (star.end.x - star.start.x) * progress,
            star.start.y + (star.end.y - star.start.y) * progress,
            star.start.z + (star.end.z - star.start.z) * progress,
        ))
        transform.setScaleVector(Vector3(maxOf(.0001f, glow)))
    }
}

@Composable
fun SkyStageContent() {
    val context = LocalContext.current
    val root = remember { Entity() }
    var environment by remember { mutableStateOf<Entity?>(null) }
    var motion by remember { mutableStateOf<SkyMotion?>(null) }
    val asset = SkyEnvironment.asset
    LaunchedEffect(asset) {
        asset ?: return@LaunchedEffect
        try {
            val next = Entity.loadSuspend(uriString = "asset://$asset")
            val nextMotion = loadMotion(context, asset, next)
            environment?.let { if (it.valid) { it.removeFromParent(); it.destroy() } }
            root.addChild(next)
            environment = next
            motion = nextMotion
            android.util.Log.i(TAG, "Showing $asset: ${nextMotion.snow.size} snow layers, ${nextMotion.stars.size} shooting stars, dome=${nextMotion.dome != null}, aurora=${nextMotion.aurora != null}")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            android.util.Log.e(TAG, "Could not load $asset", failure)
        }
    }
    LaunchedEffect(motion) {
        val current = motion ?: return@LaunchedEffect
        val started = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now -> current.apply((now - started) / 1_000_000_000f) }
        }
    }
    DisposableEffect(root) {
        onDispose { if (root.valid) root.destroy() }
    }
    SpatialView(modifier = Modifier.fillMaxSize(), initial = { content, _ -> content.addEntity(root) })
}
