package com.fuzzy.christmas.content

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.ui.foundation.content.SpatialView
import kotlinx.coroutines.CancellationException

const val SKY_STAGE_ID = "FuzzySky"
private const val TAG = "FuzzySky"

/** The world volume and the immersive sky Stage are separate containers; this is their shared link. */
object SkyEnvironment {
    var asset by mutableStateOf<String?>(null)
}

@Composable
fun SkyStageContent() {
    val root = remember { Entity() }
    // PICO recycles entities and controllers that are not strongly referenced.
    val playbacks = remember { mutableListOf<AnimationPlaybackController>() }
    var environment by remember { mutableStateOf<Entity?>(null) }
    val asset = SkyEnvironment.asset
    LaunchedEffect(asset) {
        asset ?: return@LaunchedEffect
        try {
            val next = Entity.loadSuspend(uriString = "asset://$asset")
            playbacks.forEach { it.stop() }
            playbacks.clear()
            environment?.let { if (it.valid) { it.removeFromParent(); it.destroy() } }
            root.addChild(next)
            environment = next
            next.getAnimationResources().forEach { playbacks += next.playAnimation(it.repeat(Int.MAX_VALUE)) }
            android.util.Log.i(TAG, "Showing $asset")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            android.util.Log.e(TAG, "Could not load $asset", failure)
        }
    }
    DisposableEffect(root) {
        onDispose {
            playbacks.forEach { it.stop() }
            playbacks.clear()
            if (root.valid) root.destroy()
        }
    }
    SpatialView(modifier = Modifier.fillMaxSize(), initial = { content, _ -> content.addEntity(root) })
}
