package se.gendut.klipp

import android.app.Activity
import androidx.compose.ui.Modifier

/**
 * Klipp Lab: interface size and full screen (Settings → Appearance). Klipp took them in as [UiLook] (Appearance.kt);
 * this name stays for the fork's own callers and passes everything through to it - one state, not two.
 */
object Ui17u {
    val SCALES get() = UiLook.SCALES
    var scale: Float
        get() = UiLook.scale
        set(v) { UiLook.scale = v }
    var immersive: Boolean
        get() = UiLook.immersive
        set(v) { UiLook.immersive = v }

    fun applyBars(activity: Activity?) = UiLook.applyBars(activity)
}

/** Klipp Lab: the screen's safe area - Klipp's [safeArea] (the camera hole's own outline in full screen). */
@androidx.compose.runtime.Composable
fun Modifier.safeArea17u(): Modifier = safeArea()
