package io.github.devonhope.nudgeband.update

/**
 * Version of an app build or a GitHub release tag, such as "0.6.1", "v0.7.0-beta.2" or "v0.6-test".
 * Ordered like semantic versions: numbers first (missing ones count as 0), then a release sorts
 * after any pre-release of the same numbers ("0.7.0-beta.1" < "0.7.0"), and pre-release labels
 * compare part by part, numbers as numbers ("beta.2" < "beta.10").
 */
class ReleaseVersion private constructor(
    private val numbers: List<Int>,
    private val pre: List<String>,
    val text: String,
) : Comparable<ReleaseVersion> {

    val isPreRelease get() = pre.isNotEmpty()

    override fun compareTo(other: ReleaseVersion): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val c = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        if (pre.isEmpty() || other.pre.isEmpty()) return other.pre.size.coerceAtMost(1) - pre.size.coerceAtMost(1)
        for (i in 0 until minOf(pre.size, other.pre.size)) {
            val a = pre[i]
            val b = other.pre[i]
            val an = a.toIntOrNull()
            val bn = b.toIntOrNull()
            val c = when {
                an != null && bn != null -> an.compareTo(bn)
                an != null -> -1 // numbers sort before words
                bn != null -> 1
                else -> a.compareTo(b)
            }
            if (c != 0) return c
        }
        return pre.size.compareTo(other.pre.size)
    }

    override fun equals(other: Any?) = other is ReleaseVersion && compareTo(other) == 0
    override fun hashCode() = numbers.dropLastWhile { it == 0 }.hashCode() * 31 + pre.hashCode()
    override fun toString() = text

    companion object {
        /** Parses a version or tag; null if it doesn't start with a number (after an optional "v"). */
        fun parse(s: String): ReleaseVersion? {
            val t = s.trim().removePrefix("v").removePrefix("V").substringBefore('+')
            val core = t.substringBefore('-')
            val numbers = core.split('.').map { it.toIntOrNull() ?: return null }
            val pre = if ('-' in t) t.substringAfter('-').split('.', '-').filter { it.isNotEmpty() } else emptyList()
            return ReleaseVersion(numbers, pre, s.trim())
        }
    }
}

/** One GitHub release, as much as the updater needs. */
data class ReleaseInfo(
    val tag: String,
    val name: String,
    val preRelease: Boolean,
    val draft: Boolean,
    val pageUrl: String,
    val apkName: String?,
    val apkUrl: String?,
    /** "sha256:<hex>" from the GitHub API, when it gives one. */
    val apkDigest: String?,
    /** Band firmware for a Bluetooth update ("nudgeband-band-update-fw0.13.0.bin"), if attached. */
    val firmwareName: String? = null,
    val firmwareUrl: String? = null,
    val firmwareDigest: String? = null,
)

/**
 * The newest release that is newer than [current] and has an APK, or null. Drafts are skipped;
 * pre-releases only count when [includePreReleases] is on.
 */
fun pickUpdate(current: String, releases: List<ReleaseInfo>, includePreReleases: Boolean = true): ReleaseInfo? {
    val mine = ReleaseVersion.parse(current) ?: return null
    return releases
        .filter { !it.draft && it.apkUrl != null && (includePreReleases || !it.preRelease) }
        .mapNotNull { r -> ReleaseVersion.parse(r.tag)?.let { it to r } }
        .filter { it.first > mine }
        .maxByOrNull { it.first }
        ?.second
}
