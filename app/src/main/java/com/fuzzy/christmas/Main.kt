package com.fuzzy.christmas

import com.fuzzy.christmas.content.HomeVolume
import com.fuzzy.christmas.content.SKY_STAGE_ID
import com.fuzzy.christmas.content.SkyStageContent
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultWindowContainer
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.Stage

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultWindowContainer {
            PicoTheme {
                HomeVolume()
            }
        }
        // A volume clips its content, so a sky inside it only ever reads as a ball around the
        // island. The 360° environment lives in a full-immersion Stage around the viewer.
        Stage(SKY_STAGE_ID) {
            SkyStageContent()
        }
    }
