package app.jections.domain

/** Minimal site view for rotation logic. */
data class RotationSite(val id: Long, val sortOrder: Int, val visible: Boolean, val isUnknown: Boolean = false)

enum class RotationMode {
    /** Follow the user's order: the site after the one used last. */
    ORDERED,
    /** Opt-in: the enabled site that has gone unused the longest (never-used sites first). */
    LEAST_RECENT,
}

object SiteRotation {
    /**
     * Recommends the next injection site.
     *
     * @param sites all sites; hidden sites and the "Unknown" placeholder are never recommended.
     * @param lastUsedBySite epoch ms of each site's most recent *taken* shot.
     * @param lastSiteId site of the most recent taken shot, if any.
     */
    fun next(
        sites: List<RotationSite>,
        lastSiteId: Long?,
        lastUsedBySite: Map<Long, Long>,
        mode: RotationMode,
    ): Long? {
        val candidates = sites.filter { it.visible && !it.isUnknown }.sortedBy { it.sortOrder }
        if (candidates.isEmpty()) return null
        return when (mode) {
            RotationMode.LEAST_RECENT ->
                candidates.minWith(compareBy<RotationSite> { lastUsedBySite[it.id] ?: Long.MIN_VALUE }.thenBy { it.sortOrder }).id
            RotationMode.ORDERED -> {
                val ordered = sites.sortedBy { it.sortOrder }
                val lastIndex = ordered.indexOfFirst { it.id == lastSiteId }
                if (lastIndex < 0) return candidates.first().id
                // Walk forward from the last used site, wrapping, skipping disabled sites.
                for (step in 1..ordered.size) {
                    val s = ordered[(lastIndex + step) % ordered.size]
                    if (s.visible && !s.isUnknown) return s.id
                }
                candidates.first().id
            }
        }
    }
}
