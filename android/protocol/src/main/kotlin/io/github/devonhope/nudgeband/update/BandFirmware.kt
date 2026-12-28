package io.github.devonhope.nudgeband.update

import io.github.devonhope.nudgeband.protocol.AlarmConfig
import io.github.devonhope.nudgeband.protocol.BandState
import io.github.devonhope.nudgeband.protocol.BandStatus

/** Band firmware version, as MCUboot keeps it in the image header (major.minor.revision). */
data class FirmwareVersion(val major: Int, val minor: Int, val revision: Int = 0) : Comparable<FirmwareVersion> {
    override fun compareTo(other: FirmwareVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.revision })

    override fun toString() = "$major.$minor.$revision"

    companion object {
        private const val IMAGE_MAGIC = 0x96f3b83dL
        private val ASSET = Regex("""-fw(\d+)\.(\d+)\.(\d+)\.bin$""")

        /** The running firmware, from the band's Status (it reports major.minor only). */
        fun of(status: BandStatus) = FirmwareVersion(status.firmwareMajor, status.firmwareMinor, 0)

        /** From a release file name such as "nudgeband-band-update-fw0.13.0.bin". */
        fun fromAssetName(name: String): FirmwareVersion? = ASSET.find(name)?.destructured?.let { (a, b, c) ->
            FirmwareVersion(a.toInt(), b.toInt(), c.toInt())
        }

        /**
         * Version from the start of a signed image file, or null if it isn't an MCUboot image
         * (wrong file picked, or a .hex instead of the .bin).
         */
        fun fromImage(image: ByteArray): FirmwareVersion? {
            if (image.size < 32) return null
            fun u8(i: Int) = image[i].toInt() and 0xFF
            val magic = u8(0).toLong() or (u8(1).toLong() shl 8) or (u8(2).toLong() shl 16) or (u8(3).toLong() shl 24)
            if (magic != IMAGE_MAGIC) return null
            return FirmwareVersion(u8(20), u8(21), u8(22) or (u8(23) shl 8))
        }
    }
}

/** First firmware that can update over Bluetooth (MCUboot + MCUmgr). Older bands need the dock once. */
val FIRST_BLUETOOTH_UPDATE_FIRMWARE = FirmwareVersion(0, 13, 0)

/**
 * Why the band won't take an update right now: the same rules the band enforces itself
 * (firmware/src/dfu_guard.c), checked here first so the app can say why.
 */
enum class UpdateBlock(val message: String) {
    ALARM_BUSY("The alarm or tonight's sleep tracking is running. Update during the day."),
    NEAR_ALARM("The alarm window starts within 2 hours. Update after the alarm."),
    LOW_BATTERY("Battery is under 30 %. Put the band on the dock, then update."),
    DOWNGRADE("This is an older firmware. Put the band on the dock to go back to it."),
    NO_BOOTLOADER("This band has firmware older than 0.13, without Bluetooth updates. Flash 0.13 once through the dock."),
}

const val UPDATE_ALARM_MARGIN_S = 2L * 3600
const val UPDATE_MIN_BATTERY = 30

/**
 * Null if the band should accept [image] now. [alarm] gives the window length (null: assume an
 * hour, the longest the app offers... a safe overestimate).
 */
fun updateBlock(status: BandStatus, alarm: AlarmConfig?, nowUtc: Long, image: FirmwareVersion? = null): UpdateBlock? {
    val running = FirmwareVersion.of(status)
    if (running < FIRST_BLUETOOTH_UPDATE_FIRMWARE) return UpdateBlock.NO_BOOTLOADER
    when (status.state) {
        BandState.TRACKING, BandState.IN_WINDOW, BandState.WAKING, BandState.WAITING_TO_REPEAT, BandState.DONE ->
            return UpdateBlock.ALARM_BUSY
        else -> Unit
    }
    if (status.nightStarted) return UpdateBlock.ALARM_BUSY
    if (status.alarmArmed && status.nextAlarmUtc > 0 && status.timeSet) {
        val windowS = when {
            alarm == null -> 3600L
            alarm.smartWake -> alarm.windowMinutes * 60L
            else -> 0L
        }
        if (nowUtc + UPDATE_ALARM_MARGIN_S >= status.nextAlarmUtc - windowS) return UpdateBlock.NEAR_ALARM
    }
    if (!status.docked && (!status.batteryKnown || status.batteryPercent < UPDATE_MIN_BATTERY)) return UpdateBlock.LOW_BATTERY
    // The band compares revisions too; Status only has major.minor, so only a lower minor counts here.
    if (image != null && image < running && !status.docked) return UpdateBlock.DOWNGRADE
    return null
}

/**
 * The newest release firmware with a higher major.minor than the band's, with the release it comes from.
 * Drafts are skipped; pre-releases only when [includePreReleases] is on.
 */
fun pickFirmware(
    band: FirmwareVersion,
    releases: List<ReleaseInfo>,
    includePreReleases: Boolean = true,
): Pair<ReleaseInfo, FirmwareVersion>? = releases
    .filter { !it.draft && it.firmwareUrl != null && (includePreReleases || !it.preRelease) }
    .mapNotNull { r -> r.firmwareName?.let(FirmwareVersion::fromAssetName)?.let { r to it } }
    // The band's Status reports major.minor only, so a revision bump alone can't be told apart
    // from what the band runs: only a higher major.minor counts as newer (bump the minor for
    // every firmware release).
    .filter { (_, v) -> v.major > band.major || (v.major == band.major && v.minor > band.minor) }
    .maxByOrNull { it.second }
