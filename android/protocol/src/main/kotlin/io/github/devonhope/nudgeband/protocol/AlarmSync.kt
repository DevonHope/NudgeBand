package io.github.devonhope.nudgeband.protocol

/** What to do with the alarm when the app connects to the band. */
sealed interface AlarmSyncAction {
    /** Keep the band's alarm and save it as the app's copy. */
    data class UseBand(val alarm: AlarmConfig) : AlarmSyncAction
    /** Write the app's copy to the band. */
    data class SendToBand(val alarm: AlarmConfig) : AlarmSyncAction
    /** Nothing to do (the band's alarm couldn't be read). */
    data object None : AlarmSyncAction
}

/**
 * Alarm sync rule, run on every connect. Both sides keep the alarm (band in flash, app in its
 * settings). The band wins, except:
 * - [appChangedSinceSync]: the user saved an alarm in the app that hasn't reached the band yet
 *   (e.g. saved while not connected). The newest choice wins, so it is sent.
 * - ![bandHasSavedAlarm]: the band only has its default (after an erase or a full reflash, or
 *   firmware before 0.7 that kept the alarm in RAM only), so the app's copy is sent.
 */
fun decideAlarmSync(
    app: AlarmConfig?,
    appChangedSinceSync: Boolean,
    band: AlarmConfig?,
    bandHasSavedAlarm: Boolean,
): AlarmSyncAction {
    if (band == null) return AlarmSyncAction.None
    if (app != null && app != band && (appChangedSinceSync || !bandHasSavedAlarm)) {
        return AlarmSyncAction.SendToBand(app)
    }
    return AlarmSyncAction.UseBand(band)
}

/** What to do with the night settings on connect (same rule as the alarm). */
sealed interface NightSyncAction {
    data class UseBand(val night: NightConfig) : NightSyncAction
    data class SendToBand(val night: NightConfig) : NightSyncAction
    /** Nothing to do (firmware before 0.10 has no night settings). */
    data object None : NightSyncAction
}

/** Night settings sync on connect: the band wins, unless the app's copy is newer or the band has only its default. */
fun decideNightSync(
    app: NightConfig?,
    appChangedSinceSync: Boolean,
    band: NightConfig?,
    bandHasSavedNight: Boolean,
): NightSyncAction {
    if (band == null) return NightSyncAction.None
    if (app != null && app != band && (appChangedSinceSync || !bandHasSavedNight)) {
        return NightSyncAction.SendToBand(app)
    }
    return NightSyncAction.UseBand(band)
}
