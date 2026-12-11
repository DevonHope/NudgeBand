package io.github.devonhope.nudgeband.protocol

/**
 * The band's advertising packet carries manufacturer data (fw 0.9+): company 0xFFFF (the Bluetooth
 * SIG's "no company" test id), then "N", then a flags byte. Flag bit 0 asks the paired phone to
 * connect and set the time (clock unset, or not synced for 6 hours). Bit 1 (fw 0.10) asks it to
 * download a newly saved night. docs/ble-protocol.md.
 */
object Advertising {
    const val COMPANY_ID = 0xFFFF
    const val MAGIC = 0x4E
    const val FLAG_TIME_SYNC = 0x01
    /** fw 0.10: a finished night is saved on the band that the phone hasn't downloaded yet. */
    const val FLAG_LOG_READY = 0x02

    /** Data and mask for an Android ScanFilter that matches only "time sync wanted". */
    val TIME_SYNC_FILTER_DATA = byteArrayOf(MAGIC.toByte(), FLAG_TIME_SYNC.toByte())
    val TIME_SYNC_FILTER_MASK = byteArrayOf(0xFF.toByte(), FLAG_TIME_SYNC.toByte())

    /** Data and mask for an Android ScanFilter that matches only "new night to sync". */
    val LOG_READY_FILTER_DATA = byteArrayOf(MAGIC.toByte(), FLAG_LOG_READY.toByte())
    val LOG_READY_FILTER_MASK = byteArrayOf(0xFF.toByte(), FLAG_LOG_READY.toByte())

    fun wantsLogSync(data: ByteArray?): Boolean =
        data != null && data.size >= 2 && (data[0].toInt() and 0xFF) == MAGIC &&
            (data[1].toInt() and FLAG_LOG_READY) != 0

    /** [data] is the manufacturer data after the company id, as Android hands it over. */
    fun wantsTimeSync(data: ByteArray?): Boolean =
        data != null && data.size >= 2 && (data[0].toInt() and 0xFF) == MAGIC &&
            (data[1].toInt() and FLAG_TIME_SYNC) != 0
}
