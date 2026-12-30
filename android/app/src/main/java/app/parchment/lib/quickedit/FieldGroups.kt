package app.parchment.lib.quickedit

import app.parchment.types.FieldDefinition

/**
 * `field-groups.ts`: a preset's fields sorted into sections, yes/no fields gathered as chips, dependent fields hidden
 * until the field they depend on says they apply.
 */
object FieldGroups {
    enum class SectionId(val key: String) {
        Basics("basics"), Features("features"), Hours("hours"), Address("address"), Contact("contact"), More("more");

        val titleKey: String get() = "quickEdit.section.$key"
    }

    data class Section(val id: SectionId, val fields: List<FieldDefinition>, val filled: Int)

    private val checkTypes = setOf("check", "defaultCheck", "onewayCheck")
    private val contactKeys = setOf("phone", "mobile", "fax", "email", "website", "url", "contact:phone", "contact:website", "contact:email")
    private val explicitDependencies = mapOf(
        "opening_hours/drive_through" to "drive_through",
        "toilets/disposal" to "toilets",
        "toilets/wheelchair" to "toilets",
        "toilets/menstrual_products" to "toilets",
        "changing_table/location" to "changing_table",
        "smoking/outside" to "smoking",
        "internet_access/ssid" to "internet_access",
        "internet_access/fee" to "internet_access",
        "self_service/laundry" to "self_service",
    )
    private val absentValues = setOf("no", "none", "false")

    fun isCheck(field: FieldDefinition) = field.type in checkTypes

    fun sectionFor(field: FieldDefinition): SectionId = when {
        isCheck(field) -> SectionId.Features
        field.type == "address" -> SectionId.Address
        field.key.startsWith("addr:") || field.key == "building" || field.key == "level" -> SectionId.Address
        "opening_hours" in field.key || field.key.endsWith("_hours") -> SectionId.Hours
        field.key in contactKeys || field.key.startsWith("contact:") -> SectionId.Contact
        field.primary == true -> SectionId.Basics
        else -> SectionId.More
    }

    private fun dependencyId(field: FieldDefinition): String? {
        explicitDependencies[field.id]?.let { return it }
        val slash = field.id.lastIndexOf('/')
        return if (slash > 0) field.id.substring(0, slash) else null
    }

    fun isVisible(field: FieldDefinition, fields: List<FieldDefinition>, tags: Map<String, String>): Boolean {
        val dependencyId = dependencyId(field) ?: return true
        if (!tags[field.key].isNullOrEmpty()) return true
        val key = fields.firstOrNull { it.id == dependencyId }?.key ?: dependencyId
        val value = tags[key]
        return !value.isNullOrEmpty() && value !in absentValues
    }

    fun group(fields: List<FieldDefinition>, tags: Map<String, String>): List<Section> {
        val seen = mutableSetOf<String>()
        val buckets = mutableMapOf<SectionId, MutableList<FieldDefinition>>()
        for (field in fields) {
            if (!seen.add(field.id) || !isVisible(field, fields, tags)) continue
            buckets.getOrPut(sectionFor(field)) { mutableListOf() } += field
        }
        return SectionId.entries.mapNotNull { id ->
            buckets[id]?.takeIf { it.isNotEmpty() }?.let { Section(id, it, it.count { field -> hasValue(field, tags) }) }
        }
    }

    fun hasValue(field: FieldDefinition, tags: Map<String, String>): Boolean {
        if (field.type == "address") return tags.keys.any { it.startsWith("addr:") }
        if (!tags[field.key].isNullOrEmpty()) return true
        return tags.keys.any { it.startsWith("${field.key}:") }
    }

    /** One line saying what a collapsed section holds. */
    fun preview(section: Section, tags: Map<String, String>): String = when (section.id) {
        SectionId.Features -> section.fields.filter { tags[it.key] == "yes" }.joinToString(", ") { it.label }
        SectionId.Hours -> tags["opening_hours"].orEmpty()
        SectionId.Address -> {
            val street = listOfNotNull(tags["addr:housenumber"], tags["addr:street"]).filter { it.isNotEmpty() }.joinToString(" ")
            listOf(street, tags["addr:city"].orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
        }
        SectionId.Contact -> tags["phone"] ?: tags["website"] ?: tags["email"] ?: ""
        SectionId.Basics, SectionId.More -> section.fields.filter { hasValue(it, tags) }.joinToString(", ") { it.label }
    }
}

/** `TagFieldRow.vue`'s choice of control for a field, and how each reads and writes its tags. */
enum class FieldWidget {
    Text, Number, Tel, Url, Email, Textarea, Hours, Address, Combo,

    /** `semiCombo`: one key holding `a;b`. */
    Multi,

    /** `multiCombo`: `<key><option>=yes` per chosen option. */
    MultiPrefix;

    companion object {
        val addressKeys = listOf("addr:housenumber", "addr:street", "addr:unit", "addr:city", "addr:postcode")

        fun of(field: FieldDefinition): FieldWidget {
            if (field.key == "opening_hours") return Hours
            val hasOptions = !field.options.isNullOrEmpty()
            return when (field.type) {
                "address" -> Address
                "combo", "typeCombo", "networkCombo", "access", "radio" -> if (hasOptions) Combo else Text
                "semiCombo", "manyCombo" -> Multi
                "multiCombo" -> MultiPrefix
                "number", "roadspeed", "roadheight" -> Number
                "tel" -> Tel
                "url" -> Url
                "email" -> Email
                "textarea" -> Textarea
                else -> Text
            }
        }

        /** The key holding the field's value now: the first of its alternative keys present, else its own. */
        fun activeKey(field: FieldDefinition, tags: Map<String, String>): String = field.keys?.firstOrNull { it in tags } ?: field.key

        fun multiValues(value: String?): List<String> = value.orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }

        fun prefixValues(field: FieldDefinition, tags: Map<String, String>): List<String> =
            tags.filter { (key, value) -> key.startsWith(field.key) && value == "yes" }.keys.map { it.removePrefix(field.key) }.sorted()

        /** The writes that make a multiCombo hold exactly [values]; null removes a tag. */
        fun prefixWrites(field: FieldDefinition, tags: Map<String, String>, values: List<String>): List<Pair<String, String?>> =
            prefixValues(field, tags).filter { it !in values }.map { field.key + it to null } + values.map { field.key + it to "yes" }

        /** The tri-state chip's next value: unset → yes → no → unset. */
        fun nextCheck(value: String?): String? = when (value.orEmpty()) {
            "" -> "yes"
            "yes" -> "no"
            else -> null
        }
    }
}
