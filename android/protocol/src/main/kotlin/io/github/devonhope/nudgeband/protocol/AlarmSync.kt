package io.github.devonhope.nudgeband.protocol

/** What to do with the alarm when the app connects to the band. */
sealed interface AlarmSyncAction {
    /** Keep the band's alarm and save it as the app's copy. */
    data class UseBand(val alarm: AlarmConfig) : AlarmSyncAction
    /** Write the app's copy to the band. */
    data class SendToBand(val alarm: AlarmConfig) : AlarmSyncAction
    /**
     * The app has an alarm saved while disconnected that differs from the band's: ask the user
     * which to keep instead of overwriting the band (2026-12-11: a stale 07:45 replaced the band's
     * alarm on connect and rang after the user was already up).
     */
    data class Ask(val app: AlarmConfig, val band: AlarmConfig) : AlarmSyncAction
    /** Nothing to do (the band's alarm couldn't be read). */
    data object None : AlarmSyncAction
}

/**
 * Alarm sync rule, run on every connect. Both sides keep the alarm (band in flash, app in its
 * settings). The band wins, except:
 * - [appChangedSinceSync]: the user saved an alarm in the app that hasn't reached the band yet
 *   (e.g. saved while not connected). It may be stale by now, so the user is asked ([Ask]).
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
    if (app != null && app != band) {
        if (!bandHasSavedAlarm) return AlarmSyncAction.SendToBand(app)
        if (appChangedSinceSync) return AlarmSyncAction.Ask(app, band)
    }
    return AlarmSyncAction.UseBand(band)
}

/** What to do with the one-off alarm on connect. */
sealed interface OneOffSyncAction {
    /** Keep the band's one-off (or none) as the app's copy. */
    data class UseBand(val oneOff: OneOffAlarm) : OneOffSyncAction
    /** Write the app's one-off (or a cancel) to the band. */
    data class SendToBand(val oneOff: OneOffAlarm) : OneOffSyncAction
    /** The band has no one-off alarm (firmware before 0.11). */
    data object None : OneOffSyncAction
}

/**
 * One-off sync on connect. The band wins, except for a one-off the user set or cancelled in the app
 * while disconnected ([appChangedSinceSync]): a cancel is always sent, and a new one-off only while
 * it is still ahead (a one-off is an explicit, dated choice, so it isn't stale until its time has
 * passed; a passed one is dropped and the band's kept).
 */
fun decideOneOffSync(
    app: OneOffAlarm?,
    appChangedSinceSync: Boolean,
    band: OneOffAlarm?,
    nowUtc: Long,
    offsetMinutes: Int,
): OneOffSyncAction {
    if (band == null) return OneOffSyncAction.None
    if (app != null && appChangedSinceSync && !app.sameAs(band)) {
        if (!app.set || app.pending(nowUtc, offsetMinutes)) return OneOffSyncAction.SendToBand(app)
    }
    return OneOffSyncAction.UseBand(band)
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
