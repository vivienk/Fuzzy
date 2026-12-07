package com.fuzzy.christmas.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.gesture.*

/**
 * A deliberately isolated input check. It contains no world entities, animation, persistence, or
 * overlays: a successful result proves that the headset can reach Fuzzy's spatial UI and raw
 * pointer stream before interaction is reintroduced to every world object.
 */
@Composable
internal fun InteractionDiagnostics(onExit: () -> Unit) {
    val context = LocalContext.current
    var rawPointers by remember { mutableIntStateOf(0) }
    var lastEvent by remember { mutableStateOf("Waiting for a hand pinch or controller select…") }
    var buttonPresses by remember { mutableIntStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE17233C))
            .padding(56.dp)
            .pointerInput(Unit) {
                detectSpatialPointerEvent(context = context, targetedToEntity = null) { events ->
                    rawPointers += events.size
                    events.forEach { pointer ->
                        if (pointer.isDownEvent()) lastEvent = "Spatial pointer reached Fuzzy."
                        if (pointer.isUpEvent()) lastEvent = "Select released — raw input is working."
                    }
                    false
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
    ) {
        Text("Headset controls check", color = Color.White, fontSize = 34.sp)
        Text("1. Pinch the test button.  2. Try the controller select.  3. Read the result below.", color = Color(0xFFD9E6FF), fontSize = 20.sp)
        Action("Tap / pinch test · $buttonPresses") {
            buttonPresses++
            lastEvent = "Native PICO button activated successfully."
        }
        Text(lastEvent, color = Color(0xFFFFD889), fontSize = 22.sp)
        Text("Raw spatial events seen: $rawPointers", color = Color(0xFFBBD0F5), fontSize = 18.sp)
        Action("Back to Fuzzy") { onExit() }
    }
}
