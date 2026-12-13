package com.example.parsley.gs1

/**
 * All GS1 Application Identifiers, read from the vendored GS1 Barcode Syntax Dictionary
 * (`gs1-syntax-dictionary.txt`, see `parser/third_party/gs1-syntax-dictionary/README.md`).
 *
 * Only the parts needed for decoding are kept: AI, the "predefined length / no FNC1" flag,
 * the component specification (type, length, linters) and the title. Pairing attributes
 * (`req=`, `ex=`) and Digital Link keys are ignored for now.
 */
class Gs1Dictionary private constructor(entries: List<Entry>) {

    /** One component of an AI's data field, e.g. `N6,yymmd0` or `[X..17]`. */
    data class Component(
        val type: Char,          // 'N' numeric, 'X' CSET 82, 'Y' CSET 39, 'Z' base64url
        val minLength: Int,
        val maxLength: Int,
        val optional: Boolean,
        val linters: List<String>,
    ) {
        val fixed: Boolean get() = minLength == maxLength
    }

    data class Entry(
        val ai: String,
        /** `*` flag: pre-defined length, never followed by a GS separator. */
        val predefinedLength: Boolean,
        val components: List<Component>,
        val title: String,
    ) {
        /** Total length when every component is mandatory and fixed, else null. */
        val fixedLength: Int? =
            if (components.all { it.fixed && !it.optional }) components.sumOf { it.maxLength } else null
        val maxLength: Int = components.sumOf { it.maxLength }
    }

    private val byAi: Map<String, Entry> = entries.associateBy { it.ai }

    /** AI length (2, 3 or 4) by its first two digits. GS1 keeps this constant per prefix. */
    private val aiLengthByPrefix: Map<String, Int> = entries
        .groupBy { it.ai.substring(0, 2) }
        .mapValues { (prefix, list) ->
            val lengths = list.map { it.ai.length }.toSet()
            require(lengths.size == 1) { "AI prefix $prefix has mixed AI lengths $lengths" }
            lengths.single()
        }

    val size: Int get() = byAi.size

    fun entry(ai: String): Entry? = byAi[ai]

    /** AI length for the 2-digit [prefix], including reserved predefined-length prefixes. */
    fun aiLength(prefix: String): Int? =
        aiLengthByPrefix[prefix] ?: PREDEFINED_LENGTH_PREFIXES[prefix]?.first

    /**
     * Value length for AIs whose prefix is in the GS1 table of predefined-length element
     * strings. Those never need a GS separator, even when this dictionary does not (yet)
     * know the specific AI.
     */
    fun predefinedValueLength(ai: String): Int? {
        entry(ai)?.let { e -> if (e.predefinedLength) return e.fixedLength }
        return PREDEFINED_LENGTH_PREFIXES[ai.take(2)]?.takeIf { it.first == ai.length }?.second
    }

    companion object {
        private const val RESOURCE = "gs1-syntax-dictionary.txt"

        /**
         * GS1 General Specifications, "Element strings with predefined length using GS1
         * Application Identifiers": prefix → (AI length, value length). This table is fixed by
         * GS1 and includes reserved prefixes (04, 14, 18, 19) so readers can skip them.
         */
        val PREDEFINED_LENGTH_PREFIXES: Map<String, Pair<Int, Int>> = mapOf(
            "00" to (2 to 18), "01" to (2 to 14), "02" to (2 to 14), "03" to (2 to 14),
            "04" to (2 to 16), "11" to (2 to 6), "12" to (2 to 6), "13" to (2 to 6),
            "14" to (2 to 6), "15" to (2 to 6), "16" to (2 to 6), "17" to (2 to 6),
            "18" to (2 to 6), "19" to (2 to 6), "20" to (2 to 2), "31" to (4 to 6),
            "32" to (4 to 6), "33" to (4 to 6), "34" to (4 to 6), "35" to (4 to 6),
            "36" to (4 to 6), "41" to (3 to 13),
        )

        val DEFAULT: Gs1Dictionary by lazy {
            val stream = requireNotNull(Gs1Dictionary::class.java.getResourceAsStream(RESOURCE)) {
                "Missing resource $RESOURCE"
            }
            parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }

        private val FLAG_CHARS = "*!?\"$%&'()+,-./:;<=>@[\\]^_`{|}~".toSet()
        private val COMPONENT = Regex("""^(\[)?([NXYZ])(\.\.)?(\d+)(])?((?:,\w+)*)$""")
        private val AI_RANGE = Regex("""^(\d{2,4})(?:-(\d{2,4}))?$""")

        fun parse(text: String): Gs1Dictionary {
            val entries = ArrayList<Entry>()
            text.lineSequence().forEachIndexed { index, line ->
                val content = line.substringBefore('#').trim()
                if (content.isEmpty()) return@forEachIndexed
                val title = line.substringAfter('#', "").trim()
                try {
                    entries += parseLine(content, title)
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("gs1-syntax-dictionary line ${index + 1}: ${e.message}", e)
                }
            }
            return Gs1Dictionary(entries)
        }

        private fun parseLine(content: String, title: String): List<Entry> {
            val tokens = content.split(Regex("\\s+"))
            val range = requireNotNull(AI_RANGE.matchEntire(tokens[0])) { "bad AI '${tokens[0]}'" }
            val first = range.groupValues[1]
            val last = range.groupValues[2].ifEmpty { first }
            require(first.length == last.length) { "bad AI range ${tokens[0]}" }

            var i = 1
            var flags = ""
            if (i < tokens.size && tokens[i].all { it in FLAG_CHARS }) flags = tokens[i++]

            val components = ArrayList<Component>()
            while (i < tokens.size) {
                val m = COMPONENT.matchEntire(tokens[i]) ?: break
                val (open, type, dots, len, close, linters) = m.destructured
                require((open.isEmpty()) == (close.isEmpty())) { "unbalanced [] in '${tokens[i]}'" }
                val max = len.toInt()
                components += Component(
                    type = type[0],
                    minLength = if (dots.isEmpty()) max else 1,
                    maxLength = max,
                    optional = open.isNotEmpty(),
                    linters = linters.split(',').filter { it.isNotEmpty() },
                )
                i++
            }
            require(components.isNotEmpty()) { "no specification" }

            val width = first.length
            return (first.toInt()..last.toInt()).map { n ->
                Entry(
                    ai = n.toString().padStart(width, '0'),
                    predefinedLength = '*' in flags,
                    components = components,
                    title = title,
                )
            }
        }
    }
}
