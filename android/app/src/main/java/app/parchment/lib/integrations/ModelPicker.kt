package app.parchment.lib.integrations

import kotlinx.serialization.Serializable

/** A hosted model Ask can run on (`LanguageModelOption`). Prices are USD per million tokens. */
@Serializable
data class LanguageModelOption(
    val id: String,
    val name: String,
    val provider: String? = null,
    val inputPrice: Double,
    val outputPrice: Double,
)

/** `SearchPicker.vue` over OpenRouter's models: the recommended ones first, then the rest by lab, and any typed id. */
object ModelPicker {
    data class Option(val id: String, val name: String, val provider: String? = null, val inputPrice: Double? = null)

    sealed interface Heading {
        data object Recommended : Heading
        data class Lab(val name: String) : Heading
        data object Other : Heading
    }

    data class Group(val heading: Heading, val options: List<Option>)

    val recommended = listOf(
        Option("meta/muse-ember-1.1", "Muse Ember 1.1"),
        Option("anthropic/claude-haiku-5.5", "Claude Haiku 5.5"),
        Option("openai/gpt-6.2-sol", "GPT-6.2 Sol"),
        Option("anthropic/claude-sonnet-5.5", "Claude Sonnet 5.5"),
    )

    private fun option(model: LanguageModelOption) = Option(model.id, model.name, model.provider, model.inputPrice)

    /** The selected model as the field shows it: its name when known, else the id. */
    fun current(selected: String?, models: List<LanguageModelOption>): Option? {
        if (selected.isNullOrEmpty()) return null
        return pinned(models).firstOrNull { it.id == selected }
            ?: models.firstOrNull { it.id == selected }?.let(::option)
            ?: Option(selected, selected)
    }

    fun groups(models: List<LanguageModelOption>, selected: String?, query: String): List<Group> {
        val pinnedIds = recommended.map { it.id }.toSet()
        val pinned = pinned(models) + listOfNotNull(current(selected, models)?.takeIf { it.id !in pinnedIds })
        val rest = models.asSequence()
            .filter { it.id !in pinnedIds && it.id != selected }
            .map(::option)
            .filter { matches(it, query) }
            .groupBy { it.provider.orEmpty() }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<Option>>> { it.key.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.key })
            .map { (lab, options) -> Group(if (lab.isEmpty()) Heading.Other else Heading.Lab(lab), options) }
        val shown = pinned.filter { matches(it, query) }
        return (if (shown.isEmpty()) emptyList() else listOf(Group(Heading.Recommended, shown))) + rest
    }

    /** A typed id that isn't listed, offered as "Use …". */
    fun custom(query: String, selected: String?, models: List<LanguageModelOption>): String? {
        val id = query.trim()
        return id.takeIf { '/' in it && ' ' !in it && it != selected && models.none { model -> model.id == it } }
    }

    private fun pinned(models: List<LanguageModelOption>) = recommended.map { pin ->
        models.firstOrNull { it.id == pin.id }?.let { pin.copy(provider = it.provider, inputPrice = it.inputPrice) } ?: pin
    }

    private fun matches(option: Option, query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || listOfNotNull(option.name, option.id, option.provider).any { it.contains(q, ignoreCase = true) }
    }
}
