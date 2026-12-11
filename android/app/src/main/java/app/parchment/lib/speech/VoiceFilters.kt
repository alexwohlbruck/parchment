package app.parchment.lib.speech

/** `voice-filters.ts`: narrowing the voice list by region and gender. Null filters let everything through. */
object VoiceFilters {
    fun baseLanguage(tag: String): String = tag.split('-', '_').first().lowercase()

    /** The region subtag, e.g. `GB` from `en-GB`. */
    fun region(language: String): String? = language.split('-', '_').getOrNull(1)?.uppercase()

    /** The regions the language's voices cover, in first-seen order. */
    fun regions(languages: List<String>, language: String): List<String> =
        languages.filter { baseLanguage(it) == language }.mapNotNull(::region).distinct()

    fun genders(genders: List<String?>): List<String> = genders.filterNotNull().distinct().sorted()

    fun matches(language: String, gender: String?, region: String?, wantedGender: String?): Boolean =
        (region == null || region(language) == region) && (wantedGender == null || gender == wantedGender)
}
