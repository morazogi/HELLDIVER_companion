package com.example.helldivers2wrist_pad.systems

/**
 * Pure path/naming logic for enemy images bundled in app assets.
 *
 * Layout (built by tools/build_enemy_app_images.py from the full-quality
 * library in assets/enemies/):
 *   enemies/<faction>/<enemy>/icon.webp
 *   enemies/<faction>/<enemy>/parts/<part>-<view>.webp
 *
 * Highlight images come from the Helldivers Wiki anatomy tables; a part
 * with no image on the wiki simply has no file, and the UI says so instead
 * of showing a wrong picture.
 */
object EnemyImageLogic {

    /** Preferred display order when a part has several views. */
    val VIEW_ORDER = listOf("front", "side", "rear", "back", "left", "right", "top", "bottom")

    fun slug(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    fun enemyDir(faction: String, enemy: String): String =
        "enemies/${slug(faction)}/${slug(enemy)}"

    fun iconPath(faction: String, enemy: String): String =
        "${enemyDir(faction, enemy)}/icon.webp"

    fun partsDir(faction: String, enemy: String): String =
        "${enemyDir(faction, enemy)}/parts"

    /**
     * Views available for [part] given the file names in the parts
     * directory, in [VIEW_ORDER]. A file named exactly "<part>.webp" is
     * the view-less highlight and is reported as a null view. Numbered
     * variants ("hull-side-1.webp") count as their base view.
     */
    fun viewsFor(part: String, fileNames: List<String>): List<String?> {
        val base = slug(part)
        val views = mutableListOf<String?>()
        for (name in fileNames) {
            val stem = name.removeSuffix(".webp")
            when {
                stem == base -> views.add(null)
                stem.startsWith("$base-") -> {
                    val suffix = stem.removePrefix("$base-")
                    val view = suffix.substringBefore('-')
                    if (view in VIEW_ORDER && view !in views) views.add(view)
                }
            }
        }
        return views.sortedBy { it?.let(VIEW_ORDER::indexOf) ?: -1 }
    }

    /** Asset path for one part view, or null when that view has no file. */
    fun partImagePath(
        faction: String,
        enemy: String,
        part: String,
        view: String?,
        fileNames: List<String>,
    ): String? {
        val base = slug(part)
        val stem = if (view == null) base else "$base-$view"
        // Exact match first, then a numbered variant of the same view.
        val match = fileNames.firstOrNull { it == "$stem.webp" }
            ?: fileNames.filter { it.startsWith("$stem-") }.sorted().firstOrNull()
            ?: return null
        return "${partsDir(faction, enemy)}/$match"
    }
}
