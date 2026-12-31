package org.jarvis.ans100.alpha.data

import java.util.Locale

enum class LocalTaskOperation {
    SEARCH, EXPLAIN, COMPARE, CREATE, FIX, VERIFY, PLAN, SUMMARIZE, ANALYZE, CALCULATE, UNKNOWN
}

data class LocalRequestSubtask(
    val id: String,
    val objective: String,
    val operation: LocalTaskOperation,
    val dependencyIds: List<String>,
    val sourceStart: Int,
    val sourceEnd: Int,
)

data class LocalTaskDecomposition(
    val source: String,
    val subtasks: List<LocalRequestSubtask>,
    val isMultiStep: Boolean,
    val truncated: Boolean,
    val scope: String = "bounded_lexical_request_decomposition",
)

/**
 * Extracts candidate subgoals from the user's own wording.
 * This is deterministic lexical parsing, not semantic understanding. It preserves
 * source spans, caps the number/size of steps, and never claims a step was executed.
 */
class LocalTaskRequestDecomposer(
    private val maxSubtasks: Int = 6,
    private val maxInputChars: Int = 2_000,
) {
    init {
        require(maxSubtasks in 1..12)
        require(maxInputChars in 64..8_000)
    }

    private val splitMarkers = Regex(
        """(?iu)\s*(?:;|\b(?:а\s+затем|и\s+затем|затем|после\s+этого|потом|далее|and\s+then|then)\b)\s*"""
    )
    private val coordinatedAction = Regex(
        """(?iu)(?:,\s*|\s+(?:и|а\s+также|и\s+ещё|and\s+also|and)\s+)(?=(?:найди|поищи|объясни|расскажи|сравни|создай|напиши|составь|исправь|почини|проверь|протестируй|проанализируй|разбери|спланируй|суммируй|вычисли|посчитай|определи|find|search|explain|compare|create|write|fix|check|verify|test|analyze|plan|summarize|calculate)\b)"""
    )

    fun decompose(input: String): LocalTaskDecomposition {
        val bounded = input.filter { it == '\n' || it == '\t' || it >= ' ' }
            .replace(Regex("""\s+"""), " ").trim().take(maxInputChars)
        if (bounded.isBlank()) return LocalTaskDecomposition(bounded, emptyList(), false, false)

        val rawParts = splitIntoClauses(bounded)
            .map { it.trim().trim(',', '.', ':', ' ') }
            .filter { it.length >= 3 }
        val truncated = rawParts.size > maxSubtasks
        val selected = rawParts.take(maxSubtasks)
        val subtasks = selected.mapIndexed { index, part ->
            val start = bounded.indexOf(part).coerceAtLeast(0)
            LocalRequestSubtask(
                id = "request_step_${index + 1}",
                objective = part.take(240),
                operation = classify(part),
                dependencyIds = if (index == 0) emptyList() else listOf("request_step_${index}"),
                sourceStart = start,
                sourceEnd = (start + part.length).coerceAtMost(bounded.length),
            )
        }
        return LocalTaskDecomposition(bounded, subtasks, subtasks.size > 1, truncated)
    }

    private fun splitIntoClauses(text: String): List<String> =
        splitMarkers.split(text).flatMap { clause ->
            if (isActionClause(clause)) coordinatedAction.split(clause) else listOf(clause)
        }.filter { it.isNotBlank() }

    private fun isActionClause(text: String): Boolean =
        Regex("""(?iu)\b(найди|поищи|объясни|расскажи|сравни|создай|напиши|составь|исправь|проверь|протестируй|проанализируй|разбери|спланируй|суммируй|вычисли|посчитай|определи|find|search|explain|compare|create|write|fix|check|verify|test|analyze|plan|summarize|calculate)\b""")
            .containsMatchIn(text)

    private fun classify(text: String): LocalTaskOperation {
        val value = text.lowercase(Locale.ROOT)
        return when {
            Regex("""(?iu)\b(проверь|проверить|протестируй|протестировать|verify|check|test)\b""").containsMatchIn(value) -> LocalTaskOperation.VERIFY
            Regex("""(?iu)\b(исправь|исправить|почини|починить|fix|repair)\b""").containsMatchIn(value) -> LocalTaskOperation.FIX
            Regex("""(?iu)\b(сравни|сравнить|compare)\b""").containsMatchIn(value) -> LocalTaskOperation.COMPARE
            Regex("""(?iu)\b(объясни|объяснить|расскажи|почему|зачем|как|explain|why|how)\b""").containsMatchIn(value) -> LocalTaskOperation.EXPLAIN
            Regex("""(?iu)\b(создай|создать|напиши|написать|составь|составить|create|write)\b""").containsMatchIn(value) -> LocalTaskOperation.CREATE
            Regex("""(?iu)\b(найди|найти|поищи|поискать|find|search)\b""").containsMatchIn(value) -> LocalTaskOperation.SEARCH
            Regex("""(?iu)\b(спланируй|спланировать|plan)\b""").containsMatchIn(value) -> LocalTaskOperation.PLAN
            Regex("""(?iu)\b(суммируй|суммировать|кратко|summarize)\b""").containsMatchIn(value) -> LocalTaskOperation.SUMMARIZE
            Regex("""(?iu)\b(вычисли|вычислить|посчитай|посчитать|calculate)\b""").containsMatchIn(value) -> LocalTaskOperation.CALCULATE
            Regex("""(?iu)\b(проанализируй|проанализировать|разбери|разобрать|analyze|analyse)\b""").containsMatchIn(value) -> LocalTaskOperation.ANALYZE
            else -> LocalTaskOperation.UNKNOWN
        }
    }
}
