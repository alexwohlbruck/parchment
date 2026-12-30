package app.parchment.lib.integrations

import app.parchment.lib.integrations.ModelPicker.Heading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ModelPickerTest {
    private val models = listOf(
        LanguageModelOption("z-ai/glm-6", "GLM 6", "Z.ai", 0.5, 2.0),
        LanguageModelOption("anthropic/claude-haiku-5.5", "Claude Haiku 5.5", "Anthropic", 1.0, 5.0),
        LanguageModelOption("anthropic/claude-opus-5.5", "Claude Opus 5.5", "Anthropic", 5.0, 25.0),
        LanguageModelOption("openrouter/auto", "Auto Router", null, 0.0, 0.0),
        LanguageModelOption("amazon/nova-3", "Nova 3", "amazon", 0.2, 0.8),
    )

    @Test
    fun `recommended first, then labs alphabetically with Other last`() {
        val groups = ModelPicker.groups(models, null, "")
        assertEquals(listOf(Heading.Recommended, Heading.Lab("amazon"), Heading.Lab("Anthropic"), Heading.Lab("Z.ai"), Heading.Other), groups.map { it.heading })
        assertEquals(ModelPicker.recommended.map { it.id }, groups[0].options.map { it.id })
        assertEquals(listOf("anthropic/claude-opus-5.5"), groups[2].options.map { it.id })
    }

    @Test
    fun `recommended models take their lab and price once loaded`() {
        val haiku = ModelPicker.groups(models, null, "")[0].options[1]
        assertEquals("Anthropic", haiku.provider)
        assertEquals(1.0, haiku.inputPrice)
        assertNull(ModelPicker.groups(emptyList(), null, "")[0].options[0].inputPrice)
    }

    @Test
    fun `a selected unlisted model joins the recommended`() {
        val groups = ModelPicker.groups(models, "z-ai/glm-6", "")
        assertEquals("GLM 6", groups[0].options.last().name)
        assertFalse(groups.any { it.heading == Heading.Lab("Z.ai") })
        assertEquals("custom/model", ModelPicker.current("custom/model", models)?.name)
        assertNull(ModelPicker.current("", models))
    }

    @Test
    fun `search matches name, id or lab`() {
        assertEquals(listOf(Heading.Lab("Anthropic")), ModelPicker.groups(models, null, "opus").map { it.heading })
        assertEquals(listOf("amazon/nova-3"), ModelPicker.groups(models, null, "amazon").flatMap { it.options }.map { it.id })
    }

    @Test
    fun `only an unlisted id is offered as custom`() {
        assertEquals("mistral/large-4", ModelPicker.custom(" mistral/large-4 ", null, models))
        assertNull(ModelPicker.custom("anthropic/claude-opus-5.5", null, models))
        assertNull(ModelPicker.custom("mistral", null, models))
        assertNull(ModelPicker.custom("a/b c", null, models))
        assertNull(ModelPicker.custom("a/b", "a/b", models))
    }
}
