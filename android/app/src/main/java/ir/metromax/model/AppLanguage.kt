package ir.metromax.model

/**
 * The two UI languages the app ships. The tag is the Android resource qualifier and the stored id;
 * adding a language later means a new entry plus its `values-xx` files, not a new screen.
 */
enum class AppLanguage(val tag: String) {
    PERSIAN("fa"),
    ENGLISH("en");

    val rtl: Boolean get() = this == PERSIAN

    companion object {
        val Default = PERSIAN

        /** Unknown or blank tags fall back to Persian so a corrupt setting cannot crash the start. */
        fun of(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag?.trim(), ignoreCase = true) } ?: Default

        /**
         * First-run preselection only: English when the phone is English, otherwise Persian.
         * The passenger still confirms; this is not the stored choice.
         */
        fun preselect(deviceTag: String?): AppLanguage {
            val primary = deviceTag?.trim()?.substringBefore('-')?.substringBefore('_').orEmpty()
            return if (primary.equals(ENGLISH.tag, ignoreCase = true)) ENGLISH else PERSIAN
        }
    }
}
