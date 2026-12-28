package io.github.devonhope.nudgeband.update

import android.bluetooth.BluetoothManager
import android.content.Context
import io.runtime.mcumgr.ble.McuMgrBleTransport
import io.runtime.mcumgr.dfu.FirmwareUpgradeCallback
import io.runtime.mcumgr.dfu.FirmwareUpgradeController
import io.runtime.mcumgr.dfu.mcuboot.FirmwareUpgradeManager
import io.runtime.mcumgr.exception.McuMgrErrorException
import io.runtime.mcumgr.exception.McuMgrException
import io.runtime.mcumgr.managers.DefaultManager
import io.runtime.mcumgr.managers.ImageManager
import io.runtime.mcumgr.McuMgrErrorCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sends band firmware over Bluetooth with Nordic's nRF Connect Device Manager library (MCUmgr,
 * Apache 2.0). The band side is firmware/src/dfu.c; the whole flow is in docs/firmware-updates.md.
 *
 * Steps: [upload] sends the signed image, marks it "test" and restarts the band. MCUboot checks
 * the signature and boots it once. The view model then reconnects, checks the band came back
 * healthy (new version, clock, alarm), and calls [confirm]. Anything else, including never
 * confirming, ends with MCUboot putting the old firmware back at the next restart; [revert]
 * asks for that restart right away.
 */
class BandUpdater(private val context: Context) {

    /** Progress while the image goes over. */
    data class Progress(val stage: String, val percent: Int)

    private fun transport(address: String): McuMgrBleTransport {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: throw McuMgrException("Bluetooth is off or missing")
        return McuMgrBleTransport(context, adapter.getRemoteDevice(address))
    }

    /** Upload + test + restart. Returns when the band is restarting into the new image. */
    suspend fun upload(address: String, image: ByteArray, onProgress: (Progress) -> Unit) {
        val transport = transport(address)
        val done = CompletableDeferred<Unit>()
        val callback = object : FirmwareUpgradeCallback<FirmwareUpgradeManager.State> {
            override fun onUpgradeStarted(controller: FirmwareUpgradeController) {
                onProgress(Progress("Checking the band", 0))
            }

            override fun onStateChanged(prevState: FirmwareUpgradeManager.State, newState: FirmwareUpgradeManager.State) {
                when (newState) {
                    FirmwareUpgradeManager.State.UPLOAD -> onProgress(Progress("Sending", 0))
                    FirmwareUpgradeManager.State.TEST -> onProgress(Progress("Marking for a trial start", 100))
                    FirmwareUpgradeManager.State.RESET -> onProgress(Progress("Restarting the band", 100))
                    else -> Unit
                }
            }

            override fun onUploadProgressChanged(bytesSent: Int, imageSize: Int, timestamp: Long) {
                val pct = if (imageSize > 0) (bytesSent * 100L / imageSize).toInt() else 0
                onProgress(Progress("Sending", pct))
            }

            override fun onUpgradeCompleted() {
                done.complete(Unit)
            }

            override fun onUpgradeFailed(state: FirmwareUpgradeManager.State, error: McuMgrException) {
                done.completeExceptionally(error)
            }

            override fun onUpgradeCanceled(state: FirmwareUpgradeManager.State) {
                done.completeExceptionally(McuMgrException("Update cancelled"))
            }
        }
        val manager = FirmwareUpgradeManager(transport, callback)
        // Confirmed by the app itself once it has checked the band (see class comment).
        manager.setMode(FirmwareUpgradeManager.Mode.TEST_ONLY)
        val settings = FirmwareUpgradeManager.Settings.Builder()
            .setEstimatedSwapTime(SWAP_TIME_MS)
            .setEraseAppSettings(false) // never: the alarm, pairing and nights live there
            .setWindowCapacity(1)
            .build()
        try {
            manager.start(image, settings)
            done.await()
        } finally {
            if (manager.isInProgress) manager.cancel()
            transport.release()
        }
    }

    /**
     * True if the band is running a trial image (the one just sent, not yet confirmed). False if
     * MCUboot refused the new image (bad signature) or already put the old one back: the band
     * then runs a permanent image, possibly with the same version number.
     */
    suspend fun runningTrial(address: String): Boolean = withSmp(address) { t ->
        val running = ImageManager(t).list().images?.firstOrNull { it.image == 0 && it.active }
        running != null && !running.confirmed
    }

    /** Makes the running (trial) image permanent. */
    suspend fun confirm(address: String) = withSmp(address) { ImageManager(it).confirm(null) }

    /** Restarts the band; a trial image that wasn't confirmed is swapped back out. */
    suspend fun revert(address: String) = withSmp(address) { DefaultManager(it).reset() }

    private suspend fun <T> withSmp(address: String, block: (McuMgrBleTransport) -> T): T = withContext(Dispatchers.IO) {
        val t = transport(address)
        try {
            block(t)
        } finally {
            t.release()
        }
    }

    companion object {
        /** Swap of a ~250 kB image in RRAM plus boot; the library waits this long before reconnecting. */
        const val SWAP_TIME_MS = 20_000

        /** True if the band itself refused (dfu_guard.c answers SMP rc 256 + reason). */
        fun refusedByBand(e: Throwable): Boolean =
            e is McuMgrErrorException && e.code == McuMgrErrorCode.PER_USER
    }
}
