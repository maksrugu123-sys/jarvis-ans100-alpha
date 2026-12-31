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

    @Test fun defaultTrainingCatalogueUsesSeparateTrustedInputs() {
        val training = ANS100ControlledBenchmarkRunner.defaultTrainingCases()
        val evaluation = ANS100ControlledBenchmarkRunner.defaultCases()
        val verifier = ANS100ControlledBenchmarkVerifier(training + evaluation)
        assertEquals(4, training.size)
        assertEquals(6, evaluation.size)
        assertTrue(training.map { it.caseId }.intersect(evaluation.map { it.caseId }.toSet()).isEmpty())
        assertEquals("YES", verifier.expectedAnswerFor("train-positive-1"))
        assertEquals("NO", verifier.expectedAnswerFor("train-negative-1"))
        assertEquals("UNKNOWN", verifier.expectedAnswerFor("train-unknown-1"))
        assertEquals("CONFLICT", verifier.expectedAnswerFor("train-conflict-1"))
    }

    @Test fun trainingUsesOracleLabelOnlyAfterIndependentVerification() {
        val training = case()
        val evaluation = ANS100ControlledBenchmarkVerifier.BenchmarkCase(
            "held-out",
            training.structuredInput.replace("atlas", "orion").replace("boreal", "pavo"),
        )
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(training, evaluation))
        val learned = mutableListOf<Triple<String, String, Double>>()
        var generated = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(evaluation),
            verifier = verifier,
            generate = { taskId, prompt ->
                generated++
                // Training response is wrong; the independent oracle must still supply the verified target.
                TaskScopedGeneration(taskId, prompt, if (generated == 1) "NO" else "YES", emptyList(), false)
            },
            recordVerifiedOutcome = { _, _ -> false },
            trainingCases = listOf(training),
            learnVerifiedOutcome = { _, _, expected, observed, reward, _ ->
                learned += Triple(expected, observed, reward)
                true
            },
        )

        val trainingReport = runner.runTrainingBatch("split-run")
        val heldOutReport = runner.runAll("split-run")

        assertEquals(1, trainingReport.independentlyVerified)
        assertEquals(1, trainingReport.languageUpdatesApplied)
        assertEquals(1, learned.size)
        assertEquals(Triple("YES", "NO", -1.0), learned.single())
        assertEquals(1, heldOutReport.totalCount)
        assertEquals(1, heldOutReport.passedCount)
    }

    @Test fun trainingReportCountsOnlyIndependentlyVerifiedFamilyOutcomes() {
        val positive = case().copy(caseId = "train-v2-positive-s4-0")
        val negative = positive.copy(caseId = "train-v2-negative-s4-0",
            structuredInput = positive.structuredInput.replace("is connected to", "is explicitly not connected to"))
        val evaluation = positive.copy(
            caseId = "held-out-family-test",
            structuredInput = positive.structuredInput.replace("atlas", "orion").replace("boreal", "pavo"),
        )
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(positive, negative, evaluation))
        var index = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(evaluation),
            verifier = verifier,
            generate = { taskId, prompt ->
                index++
                TaskScopedGeneration(taskId, prompt, if (index == 1) "YES" else "NO", emptyList(), false)
            },
            recordVerifiedOutcome = { _, _ -> false },
            trainingCases = listOf(positive, negative),
        )
        val report = runner.runTrainingBatch("family-report")
        assertEquals(2, report.independentlyVerified)
        assertEquals(1, report.familyResults.getValue("POSITIVE").exactMatches)
        assertEquals(1, report.familyResults.getValue("NEGATIVE").exactMatches)
    }

    @Test fun invalidTaskCorrelationCannotEnterLanguageTraining() {
        val training = case()
        val evaluation = training.copy(
            caseId = "held-out-correlation",
            structuredInput = training.structuredInput.replace("atlas", "orion").replace("boreal", "pavo"),
        )
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(training, evaluation))
        var learnCalls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(evaluation),
            verifier = verifier,
            generate = { _, prompt ->
                TaskScopedGeneration("wrong-task-id", prompt, "YES", emptyList(), false)
            },
            recordVerifiedOutcome = { _, _ -> false },
            trainingCases = listOf(training),
            learnVerifiedOutcome = { _, _, _, _, _, _ ->
                learnCalls++
                true
            },
        )

        val report = runner.runTrainingBatch("bad-correlation")

        assertEquals(0, report.independentlyVerified)
        assertEquals(0, learnCalls)
        assertEquals(1, report.errors.size)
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

    @Test fun baselineEvaluationCanDisableTransferFeedbackWrites() {
        val item = case()
        val verifier = ANS100ControlledBenchmarkVerifier(listOf(item))
        var recordCalls = 0
        val runner = ANS100ControlledBenchmarkRunner(
            cases = listOf(item),
            verifier = verifier,
            generate = { taskId, prompt ->
                TaskScopedGeneration(taskId, prompt, "YES", listOf("representation-1"), true)
            },
            recordVerifiedOutcome = { _, _ ->
                recordCalls++
                true
            },
        )

        val report = runner.runAll("baseline-run", recordTransferFeedback = false)

        assertEquals(1, report.passedCount)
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

    @Test fun validationReportGroupsOnlyStrictlyParsedGeneratedFamilies() {
        val validation = ANS100ControlledBenchmarkCaseFactory.createValidationCases(
            seed = 10_037,
            casesPerFamily = 1,
        )
        val verifier = ANS100ControlledBenchmarkVerifier(validation)
        val runner = ANS100ControlledBenchmarkRunner(
            cases = validation,
            verifier = verifier,
            generate = { taskId, prompt ->
                val expected = verifier.expectedAnswerFor(validation.first { it.structuredInput == prompt }.caseId)!!
                TaskScopedGeneration(taskId, prompt, expected, emptyList(), false)
            },
            recordVerifiedOutcome = { _, _ -> false },
        )
        val report = runner.runAll("validation-families")
        assertEquals(5, report.passedCount)
        assertEquals(5, report.familyResults.size)
        assertTrue(report.familyResults.values.all { it.verified == 1 && it.exactMatches == 1 })
    }
}
