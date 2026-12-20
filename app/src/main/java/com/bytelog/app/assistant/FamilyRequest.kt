package com.bytelog.app.assistant

/** Extract an explicit recipient before the personal fast path tries to match a food name. */
internal data class FamilyRequest(val who: String, val foodText: String) {
    companion object {
        private const val MEALS = "breakfast|brunch|lunch|dinner|supper|snacks?|dessert"
        private const val WORD = """[\p{L}][\p{L}'’-]*"""
        private const val PERSON = """(?:my\s+)?$WORD(?:\s+$WORD){0,3}?"""
        private val subject = Regex("""(?i)^(my\s+$WORD(?:\s+$WORD){0,2})\s+(?:had|ate|drank)\s+(.+)$""")
        private val before = Regex("""(?i)^(?:log\s+)?for\s+($PERSON)\s*[:,]\s*(.+)$""")
        private val possessive = Regex("""(?i)\b(?:for|to)\s+($PERSON)['’]s\s+($MEALS)\b""")
        private val recipient = Regex(
            """(?i)\b(?:for|to)\s+(?!(?:(?:my|a|the)\s+)?(?:$MEALS|me|myself|today|yesterday|tomorrow|the day|my diary)\b)""" +
                """($PERSON)(?=\s+(?:(?:for|at|with|as)\s+(?:$MEALS)|yesterday|today|tonight|please)\b|[.!?,]*$)"""
        )

        fun read(text: String): FamilyRequest? {
            val input = text.trim()
            val prefix = subject.find(input) ?: before.find(input)
            if (prefix != null) {
                val who = prefix.groupValues[1]
                if (!Regex("(?i)(?:my )?(?:$MEALS|me|myself)").matches(who)) {
                    return FamilyRequest(who, "Log " + prefix.groupValues[2])
                }
            }
            possessive.find(input)?.let {
                return FamilyRequest(it.groupValues[1], input.replaceRange(it.range, "for " + it.groupValues[2]))
            }
            val match = recipient.find(input) ?: return null
            return FamilyRequest(match.groupValues[1], input.removeRange(match.range).trim())
        }
    }
}
