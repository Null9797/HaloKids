package studio.halohome.halokids.core

internal data class ReleaseVersion(val major: Int, val minor: Int, val patch: Int) :
    Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion) =
        compareValuesBy(this, other, ReleaseVersion::major, ReleaseVersion::minor, ReleaseVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    fun assetPreference(name: String): Int =
        when (name.lowercase()) {
            "halokids-$this.apk" -> 0
            "halokids-$this-release.apk" -> 1
            "halokids-$this-debug.apk" -> 2
            else -> Int.MAX_VALUE
        }

    companion object {
        private val version = Regex("""v?(0|[1-9]\d{0,5})\.(0|[1-9]\d{0,5})\.(0|[1-9]\d{0,5})""")

        fun parse(value: String): ReleaseVersion? {
            val match = version.matchEntire(value.trim()) ?: return null
            val (a, b, c) = match.destructured
            return ReleaseVersion(a.toInt(), b.toInt(), c.toInt())
        }
    }
}

@ConsistentCopyVisibility
internal data class ReleaseRepository private constructor(val path: String) {
    companion object {
        private val coordinate = Regex("""([A-Za-z0-9][A-Za-z0-9-]{0,38})/([A-Za-z0-9_.-]{1,100})""")

        fun parse(input: String): ReleaseRepository? {
            val trimmed = input.trim().trimEnd('/')
            val source =
                if (trimmed.startsWith("https://github.com/", ignoreCase = true))
                    trimmed.substring("https://github.com/".length).removeSuffix(".git")
                else trimmed
            val result = coordinate.matchEntire(source) ?: return null
            if (result.groupValues[2] in setOf(".", "..")) return null
            return ReleaseRepository(source.lowercase())
        }
    }
}

internal const val UPDATE_MAX_BYTES = 128L * 1024 * 1024
