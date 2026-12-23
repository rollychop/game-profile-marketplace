package com.rollychop.profiles.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.rollychop.profiles.data.UpdateStep
import com.rollychop.profiles.data.Updater
import com.rollychop.profiles.model.AppUpdate
import kotlinx.coroutines.flow.MutableStateFlow

/** Google Play's own update flow: in the background when optional, full screen when required. */
class PlayUpdater(private val context: Context, private val activity: () -> Activity?) : Updater {
    override val step = MutableStateFlow<UpdateStep>(UpdateStep.Idle)
    private val manager = AppUpdateManagerFactory.create(context)

    init {
        manager.registerListener { s ->
            when (s.installStatus()) {
                InstallStatus.DOWNLOADING -> step.value = UpdateStep.Loading(if (s.totalBytesToDownload() > 0) s.bytesDownloaded().toFloat() / s.totalBytesToDownload() else null)
                InstallStatus.DOWNLOADED -> step.value = UpdateStep.Ready
                InstallStatus.FAILED -> step.value = UpdateStep.Failed("Google Play could not get the update.")
                InstallStatus.CANCELED -> step.value = UpdateStep.Idle
                else -> Unit
            }
        }
        resumed()
    }

    override fun start(u: AppUpdate, required: Boolean) {
        if (step.value is UpdateStep.Loading) return
        step.value = UpdateStep.Loading(null)
        manager.appUpdateInfo.addOnSuccessListener { info ->
            val type = if (required) AppUpdateType.IMMEDIATE else AppUpdateType.FLEXIBLE
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> step.value = UpdateStep.Ready
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(type) -> ask(info, type)
                // Google can take a while to offer a new version to every phone. Its store page is often ahead.
                else -> { step.value = UpdateStep.Idle; page() }
            }
        }.addOnFailureListener { step.value = UpdateStep.Idle; page() }
    }

    private fun ask(info: AppUpdateInfo, type: Int) {
        val screen = activity() as? ComponentActivity ?: run { step.value = UpdateStep.Idle; return }
        var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
        launcher = screen.activityResultRegistry.register("update", ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) step.value = UpdateStep.Idle
            launcher?.unregister()
        }
        if (!manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(type))) { launcher.unregister(); step.value = UpdateStep.Idle; page() }
    }

    override fun install() { manager.completeUpdate() }

    /** An update can finish loading, or be left half way, while the app is away. */
    override fun resumed() {
        manager.appUpdateInfo.addOnSuccessListener { info ->
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> step.value = UpdateStep.Ready
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) && info.installStatus() != InstallStatus.DOWNLOADING -> ask(info, AppUpdateType.IMMEDIATE)
                // Google's page was closed without telling us, for example because Android had cleared this screen behind it.
                step.value is UpdateStep.Loading && info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.installStatus() !in BUSY -> step.value = UpdateStep.Idle
            }
        }
    }

    private companion object { val BUSY = setOf(InstallStatus.PENDING, InstallStatus.DOWNLOADING, InstallStatus.INSTALLING) }

    private fun page() {
        for (link in listOf("market://details?id=${context.packageName}", "https://play.google.com/store/apps/details?id=${context.packageName}")) {
            try { activity()?.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))); return } catch (_: ActivityNotFoundException) { }
        }
        step.value = UpdateStep.Failed("Open Google Play and update the app there.")
    }
}
