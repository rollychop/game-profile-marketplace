package com.rollychop.profiles.data

import com.rollychop.profiles.model.AppUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface UpdateStep {
    data object Idle : UpdateStep
    /** [part] is from 0 to 1, or null when unknown. */
    data class Loading(val part: Float?) : UpdateStep
    data object Ready : UpdateStep
    /** The phone wants a yes in its settings before this app may install anything. */
    data object Allow : UpdateStep
    data class Failed(val message: String) : UpdateStep
}

/** Gets a newer version onto the phone. Copies from Google Play use Google's own way, because Play forbids any other. */
interface Updater {
    val step: StateFlow<UpdateStep>
    fun start(u: AppUpdate, required: Boolean)
    fun install()
    /** The app is on screen again, perhaps back from the phone's settings. */
    fun resumed() = Unit
}

/** Lets a tester see every step without a server or a new version. */
class PretendUpdater(private val scope: CoroutineScope) : Updater {
    override val step = MutableStateFlow<UpdateStep>(UpdateStep.Idle)
    override fun start(u: AppUpdate, required: Boolean) {
        if (step.value is UpdateStep.Loading) return
        step.value = UpdateStep.Loading(0f)
        scope.launch { for (i in 1..20) { delay(120); step.value = UpdateStep.Loading(i / 20f) }; step.value = UpdateStep.Ready }
    }
    override fun install() { step.value = UpdateStep.Failed("Test data: there is nothing to install.") }
}
