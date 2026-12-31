package org.jarvis.ans100.alpha.data

import org.junit.Assert.*
import org.junit.Test

class ANS100ControlledBenchmarkRunnerTest {
    private fun case() = ANS100ControlledBenchmarkVerifier.BenchmarkCase(
        "positive-case",
        """Use only the supplied facts.

Facts:
- atlas is connected to boreal.

Question: What is the evidence status of 'connected' from atlas to boreal? Answer exactly YES, NO, or UNKNOWN.""",
    )

    @Test fun defaultCatalogueMatchesTheIndependentOracleGrammar() {
        val cases = ANS100ControlledBenchmarkRunner.defaultCases()
        val verifier = ANS100ControlledBenchmarkVerifier(cases)
        assertEquals(6, cases.size)
        assertEquals("YES", verifier.expectedAnswerFor("direct-positive"))
        assertEquals("NO", verifier.expectedAnswerFor("direct-negative"))
        assertEquals("UNKNOWN", verifier.expectedAnswerFor("unknown-relation"))
        assertEquals("CONFLICT", verifier.expectedAnswerFor("conflicting-evidence"))
        assertEquals("YES", verifier.expectedAnswerFor("two-hop-path"))
        assertEquals("NO", verifier.expectedAnswerFor("missing-path"))
    }

    @Test fun rejectsRunnerPromptThatDiffersFromRegisteredOracleInput() {
        val registered = case()
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(registered))
        val altered = registered.copy(structuredInput = registered.structuredInput + "\\n- unrelated is connected to extra.")
        assertThrows(IllegalArgumentException::class.java) {
            ANS100ControlledBenchmarkRunner(
                cases = listOf(altered),
                verifier = verifier,
                generate = { taskId, prompt -> TaskScopedGeneration(taskId, prompt, "YES", emptyList(), false) },
                recordVerifiedOutcome = { _, _ -> false },
            )
        }
    }

    @Test fun runsActualGenerationCallbackAndDoesNotRecordWhenNoTransferWasUsed() {
        val item = case()
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(item))
        var generatedPrompt: String? = null
        var recordCalls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(item),
            verifier = verifier,
            generate = { taskId, prompt ->
                generatedPrompt = prompt
                TaskScopedGeneration(taskId, prompt, "YES", emptyList(), attributionBound = false)
            },
            recordVerifiedOutcome = { _, _ ->
                recordCalls++
                true
            },
        )

        val report = runner.runAll("run-123")

        assertEquals(item.structuredInput, generatedPrompt)
        assertEquals(1, report.passedCount)
        assertEquals(1, report.totalCount)
        assertEquals(0, recordCalls)
        assertFalse(report.results.single().feedbackRecorded)
    }

    @Test fun recordsOnlyVerifierAcceptedFeedbackForBoundTransferredExamples() {
        val item = case()
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(item))
        var recordCalls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(item),
            verifier = verifier,
            generate = { taskId, prompt ->
                TaskScopedGeneration(
                    taskId, prompt, "YES", listOf("representation-1"), attributionBound = true,
                )
            },
            recordVerifiedOutcome = { outcome, independentVerifier ->
                recordCalls++
                independentVerifier.verify(outcome) != null
            },
        )

        val result = runner.runAll("run-456").results.single()

        assertTrue(result.passed)
        assertTrue(result.feedbackRecorded)
        assertEquals(1, result.transferredExampleCount)
        assertEquals(1, recordCalls)
    }

    @Test fun rejectsVerboseGenerationInsteadOfExtractingAnAnswer() {
        val item = case()
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(item))
        var recordCalls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(item),
            verifier = verifier,
            generate = { taskId, prompt ->
                TaskScopedGeneration(
                    taskId, prompt, "The answer is YES because the fact says so.", listOf("representation-2"), true,
                )
            },
            recordVerifiedOutcome = { _, _ ->
                recordCalls++
                true
            },
        )

        val result = runner.runAll("run-789").results.single()

        assertFalse(result.passed)
        assertNull(result.canonicalAnswer)
        assertFalse(result.feedbackRecorded)
        assertEquals(0, recordCalls)
    }

    @Test fun reportsGenerationFailureWithoutAbortingRemainingCases() {
        val first = case()
        val second = first.copy(caseId = "second-case")
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(first, second))
        var calls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(first, second),
            verifier = verifier,
            generate = { taskId, prompt ->
                calls++
                if (calls == 1) error("simulated generator failure")
                TaskScopedGeneration(taskId, prompt, "YES", emptyList(), false)
            },
            recordVerifiedOutcome = { _, _ -> false },
        )

        val report = runner.runAll("run-failure")

        assertEquals(2, report.totalCount)
        assertEquals(1, report.passedCount)
        assertTrue(report.results.first().error!!.contains("simulated"))
    }
}
