package com.fuzzy.christmas.model

const val DEFAULT_NOTE = "A little Christmas warmth from me to you. Wherever we are, you have a place in my world."
const val NAME_LIMIT = 40
// These remain bundled, offline fallback gifts. Tripo gifts live in their own slots.
val DECORATION_TYPES = listOf("gift", "reindeer", "snowman")

data class EditorState(
    val note: String = DEFAULT_NOTE,
    val decorations: List<String> = emptyList(),
    val read: Boolean = false,
    val noteFont: String = "some_weatz",
    /** Who the card is for and who sent it; blank falls back to "you" and "Santa". */
    val to: String = "",
    val from: String = "",
) {
    fun withNote(value: String): EditorState? = value.trim().takeIf { it.isNotEmpty() && it.length <= 500 }?.let { copy(note = it, read = false) }
    fun withNames(to: String, from: String) = copy(to = cleanName(to), from = cleanName(from))
    /** The letter's greeting and sign-off. */
    val greetingName: String get() = to.ifBlank { "you" }
    val signature: String get() = from.ifBlank { "Santa" }
    fun add(kind: String) = if (kind in DECORATION_TYPES && decorations.size < 3) copy(decorations = decorations + kind) else this
    fun undo() = copy(decorations = decorations.dropLast(1))
    companion object {
        fun cleanName(value: String?) = value.orEmpty().replace(Regex("\\s+"), " ").trim().take(NAME_LIMIT)
        fun restore(note: String?, decorations: String?, read: Boolean, noteFont: String? = null, to: String? = null, from: String? = null) = EditorState(
            note?.takeIf { it.isNotBlank() }?.take(500) ?: DEFAULT_NOTE,
            decorations.orEmpty().split(',').map { if (it == "pine") "reindeer" else it }.filter { it in DECORATION_TYPES }.take(3), read
            , noteFont ?: "some_weatz", cleanName(to), cleanName(from)
        )
    }
}
