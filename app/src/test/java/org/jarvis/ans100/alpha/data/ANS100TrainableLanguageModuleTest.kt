package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100TrainableLanguageModuleTest {
    private class MemoryStorage : ANS100SequenceModelStorage {
        var snapshot: String? = null
        var allowWrite = true
        override fun readSnapshot(): String? = snapshot
        override fun writeSnapshot(snapshot: String): Boolean {
            if (!allowWrite) return false
            this.snapshot = snapshot
            return true
        }
        override fun clearSnapshot(): Boolean {
            snapshot = null
            return true
        }
    }

    @Test
    fun generatedAnswerValidatorRejectsContradictionWithApprovedMemory() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainPairs(List(4) { "процессор" to "выполняет инструкции" }, epochs = 2)
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )
        val approved = listOf("Процессор выполняет инструкции.")

        assertTrue(module.validateGeneratedAnswerAgainstApprovedMemory(
            "Процессор выполняет инструкции.", approved,
        ))
        assertTrue(!module.validateGeneratedAnswerAgainstApprovedMemory(
            "Процессор не выполняет инструкции.", approved,
        ))
        val feedback = module.validateGeneratedAnswerAgainstApprovedMemoryDetailed(
            "Процессор не выполняет инструкции.", approved,
        )
        assertFalse(feedback.accepted)
        assertTrue(feedback.conflictingTerms.contains("инструкции"))
    }

    @Test
    fun trainedWeightsSurviveModuleRecreation() {
        val storage = MemoryStorage()
        val first = ANS100TrainableLanguageModule(storage)
        assertTrue(!first.status().trained)
        first.train(List(8) { "кот ест рыбу." }, epochs = 40)
        val generatedBefore = first.generate("кот")
        assertNotNull(generatedBefore)
        assertNotNull(storage.snapshot)

        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.status().trained)
        assertEquals(generatedBefore, restored.generate("кот"))
    }

    @Test
    fun promptAnswerTrainingPersistsAndRestoresGeneration() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "ест рыбу." }, epochs = 60)
        val before = module.generate("кот")
        assertNotNull(before)

        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(before, restored.generate("кот"))
    }

    @Test
    fun dialogueTrainingPersistsContextConditionedModel() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        val example = ANS100TrainableSequenceDecoder.DialogueTrainingExample(
            context = "[dialogue context] user: привет ans: здравствуй",
            prompt = "что ты ответил?",
            answer = "я поздоровался.",
        )
        module.trainDialoguePairs(List(8) { example }, epochs = 30)
        val context = example.context
        val before = module.generateWithContext(example.prompt, context)
        assertNotNull(before)

        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(before, restored.generateWithContext(example.prompt, context))
    }

    @Test
    fun failedPersistenceDoesNotReplaceActiveModel() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.train(List(8) { "кот ест рыбу." }, epochs = 30)
        val before = module.generate("кот")
        storage.allowWrite = false
        try {
            module.applyFeedback(
                ANS100SequenceFeedbackTrainer.Feedback(
                    prompt = "кот",
                    correctedContinuation = "ест рыбу",
                    source = ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION,
                ),
            )
            throw AssertionError("failed persistence must be reported")
        } catch (_: IllegalStateException) {
            // Expected: active model is not replaced until durable write succeeds.
        }
        assertEquals(before, module.generate("кот"))
    }

    @Test
    fun explicitCorrectionFineTunesAndPersistsTheRecurrentDecoder() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "ест рыбу." }, epochs = 30)
        val before = storage.snapshot

        val report = module.applyFeedback(
            ANS100SequenceFeedbackTrainer.Feedback(
                prompt = "кот",
                correctedContinuation = "ест рыбу.",
                source = ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION,
            ),
        )

        assertNotNull(report)
        assertTrue(storage.snapshot != before)
        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.status().trained)
        assertNotNull(restored.generate("кот"))
    }

    @Test
    fun explicitCorrectionTransfersConceptAssociationToLaterPrompt() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        val examples = listOf(
            "кот" to "ест рыбу",
            "пёс" to "бежит быстро",
            "дом" to "стоит крепко",
            "лес" to "растёт густо",
            "снег" to "тает весной",
            "река" to "течёт быстро",
            "солнце" to "светит ярко",
            "птица" to "летит высоко",
        )
        module.trainPairs(examples, epochs = 12)
        val before = module.associationContext("кот")

        val report = module.applyFeedback(
            ANS100SequenceFeedbackTrainer.Feedback(
                prompt = "кот",
                correctedContinuation = "ест рыбу",
                source = ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION,
            ),
        )

        assertNotNull(report)
        val after = module.associationContext("кот")
        assertTrue(after.contains("ест") || after.contains("рыбу"))
        assertTrue(after != before)
        val restored = ANS100TrainableLanguageModule(storage)
        val restoredHints = restored.associationContext("кот")
        assertTrue(restoredHints.contains("ест") || restoredHints.contains("рыбу"))
    }

    @Test
    fun modelGeneratedFeedbackIsIgnored() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.train(List(8) { "кот ест рыбу." }, epochs = 20)
        val before = storage.snapshot
        val result = module.applyFeedback(
            ANS100SequenceFeedbackTrainer.Feedback(
                prompt = "кот",
                correctedContinuation = "ест рыбу",
                source = ANS100SequenceFeedbackTrainer.Source.MODEL_GENERATED,
            ),
        )
        assertNull(result)
        assertEquals(before, storage.snapshot)
    }
    @Test
    fun corruptSnapshotCanBeExplicitlyDiscardedBeforeRetraining() {
        val storage = MemoryStorage().apply { snapshot = "%%%corrupt%%%" }
        val module = ANS100TrainableLanguageModule(storage)
        assertTrue(module.status().storageError != null)
        try {
            module.trainPairs(List(4) { "вопрос" to "ответ" }, epochs = 2)
            throw AssertionError("training must remain blocked while checkpoint is corrupt")
        } catch (_: IllegalStateException) {
            // Expected until the user explicitly chooses recovery.
        }

        module.resetAfterStorageError()
        assertNull(storage.snapshot)
        assertNull(module.status().storageError)
        assertTrue(!module.status().trained)
        module.trainPairs(List(4) { "вопрос" to "ответ" }, epochs = 2)
        assertTrue(module.status().trained)
    }


    @Test
    fun heldOutValidationKeepsDuplicatePromptsInOnePartition() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        val examples = listOf(
            "Какой язык?" to "Kotlin.",
            "какой   язык?" to "Язык Kotlin.",
            "Что такое память?" to "Хранение данных.",
            "Что такое сеть?" to "Связь устройств.",
            "Что такое нейрон?" to "Вычислительный элемент.",
            "Как работает код?" to "Набор инструкций.",
        )

        val report = module.trainPairsWithHeldOutValidation(
            examples = examples,
            validationFraction = 0.25,
            splitSeed = 17,
            epochs = 2,
        )

        assertEquals(2, report.heldOutExampleCount)
        assertEquals(4, report.trainingExampleCount)
        assertEquals(examples.size, report.trainingExampleCount + report.heldOutExampleCount)
        assertTrue(report.exactMatchRate in 0.0..1.0)
        assertTrue(report.meanTokenOverlap in 0.0..1.0)
        assertTrue(module.status().trained)
        assertNotNull(storage.snapshot)
    }

    @Test
    fun dialogueHistoryTrainingHoldsOutPromptGroupsAndPersistsContextModel() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        val examples = listOf(
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: привет ans: здравствуй", "что ты сказал?", "я поздоровался."),
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: задача ans: понял", "какой следующий шаг?", "проверить результат."),
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: память ans: сохранена", "где она хранится?", "в локальном хранилище."),
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: обучение ans: началось", "что изучаем?", "контекст диалога."),
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: сеть ans: активна", "что делает сеть?", "обрабатывает последовательности."),
            ANS100TrainableSequenceDecoder.DialogueTrainingExample("user: тест ans: готов", "что проверяем?", "качество генерации."),
        )

        val report = module.trainDialoguePairsWithHeldOutValidation(
            examples = examples,
            validationFraction = 0.2,
            splitSeed = 17,
            epochs = 3,
        )
        assertEquals(5, report.trainingExampleCount)
        assertEquals(1, report.heldOutExampleCount)
        assertTrue(report.meanTokenOverlap in 0.0..1.0)
        assertNotNull(storage.snapshot)

        val restored = ANS100TrainableLanguageModule(storage)
        val sample = examples.first()
        assertNotNull(restored.generateWithContext(sample.prompt, sample.context))
    }

    @Test
    fun heldOutValidationRejectsTooFewDistinctPrompts() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        try {
            module.trainPairsWithHeldOutValidation(
                listOf(
                    "один вопрос" to "ответ первый",
                    "ОДИН ВОПРОС" to "ответ второй",
                    "один   вопрос" to "ответ третий",
                    "один вопрос" to "ответ четвёртый",
                ),
                epochs = 2,
            )
            throw AssertionError("validation must require distinct prompt groups")
        } catch (_: IllegalArgumentException) {
            // Expected: a prompt-only split cannot be made without leakage.
        }
    }


    @Test
    fun conceptAssociationsAreTrainedPersistedAndRestoredWithDecoder() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(
            listOf(
                "кот" to "рыба вода",
                "кот" to "рыба",
                "кот" to "дом",
                "пёс" to "рыба",
                "пёс" to "дом",
                "пёс" to "дом",
            ),
            epochs = 3,
        )

        val before = module.relatedConcepts("кот")
        assertTrue(before.any { it.relatedConcept == "рыба" })
        assertTrue(module.associationContext("кот").contains("рыба"))

        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(before, restored.relatedConcepts("кот"))
        assertEquals(module.associationContext("кот"), restored.associationContext("кот"))
    }


    @Test
    fun explicitConceptRelationsPersistWithTheTrainableModule() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "процессор" to "выполняет инструкции" }, epochs = 2)
        val count = module.trainConceptRelations(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "является", "устройством"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )
        assertEquals(2, count)
        assertEquals("инструкции", module.findConceptRelations("процессор", "выполняет").single().objectValue)
        assertTrue(module.relationContext("Что делает процессор?").contains("процессор — выполняет — инструкции"))

        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(
            module.findConceptRelations("процессор", "выполняет"),
            restored.findConceptRelations("ПРОЦЕССОР", "ВЫПОЛНЯЕТ"),
        )
        assertEquals(
            module.findConceptRelations("память"),
            restored.findConceptRelations("память"),
        )
    }


    @Test
    fun sentenceRelationLearningPersistsAcceptedFactsAndReportsConflicts() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "память" to "хранит данные" }, epochs = 2)
        module.trainConceptRelations(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "является", "устройством"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )

        val report = module.learnConceptRelationsFromText(
            "Память хранит файлы. Процессор является программой.",
            exclusiveRelations = setOf("является"),
        )

        assertEquals(2, report.extracted.size)
        assertEquals(1, report.accepted.size)
        assertEquals(1, report.conflicts.size)
        assertEquals("файлы", module.findConceptRelations("память", "хранит")
            .first { it.objectValue == "файлы" }.objectValue)
        assertTrue(module.findConceptRelations("процессор", "является")
            .none { it.objectValue == "программой" })

        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.findConceptRelations("память", "хранит")
            .any { it.objectValue == "файлы" })
        assertTrue(restored.findConceptRelations("процессор", "является")
            .none { it.objectValue == "программой" })
    }

    @Test
    fun addingConceptRelationsPreservesPreviouslyLearnedTriples() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "память" to "хранит данные" }, epochs = 2)
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные")),
        )

        module.addConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )

        assertEquals("данные", module.findConceptRelations("память", "хранит").single().objectValue)
        assertEquals("инструкции", module.findConceptRelations("процессор", "выполняет").single().objectValue)
        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(module.findConceptRelations("память"), restored.findConceptRelations("память"))
        assertEquals(module.findConceptRelations("процессор"), restored.findConceptRelations("процессор"))
    }

    @Test
    fun conceptRelationAliasesPersistThroughModuleSnapshot() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "процессор" to "выполняет инструкции" }, epochs = 2)
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )
        module.addConceptRelationAliases("выполняет", listOf("выполнял", "выполняют"))

        val report = module.learnConceptRelationsFromText("Процессор выполнял команды.")
        assertEquals(1, report.accepted.size)
        assertEquals("команды", module.findConceptRelations("процессор", "выполняет")
            .first { it.objectValue == "команды" }.objectValue)

        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.findConceptRelations("процессор", "выполняет")
            .any { it.objectValue == "команды" })
        val nextReport = restored.learnConceptRelationsFromText("Процессор выполняют тесты.")
        assertEquals(1, nextReport.accepted.size)
        assertTrue(restored.findConceptRelations("процессор", "выполняет")
            .any { it.objectValue == "тесты" })
    }

    @Test
    fun reverseRelationPatternsPersistWithTheTrainableModule() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "процессор" to "выполняет инструкции" }, epochs = 2)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        module.addConceptRelationReversePatterns("выполняет", listOf("выполняет"))
        val report = module.learnConceptRelationsFromText("Инструкции выполняет процессор.")
        assertEquals(1, report.accepted.size)

        val restored = ANS100TrainableLanguageModule(storage)
        val next = restored.learnConceptRelationsFromText("Команды выполняет процессор.")
        assertEquals(1, next.accepted.size)
        assertTrue(restored.findConceptRelations("процессор", "выполняет")
            .any { it.objectValue == "команды" })
    }


    @Test
    fun subjectAndObjectAliasesPersistThroughLanguageModuleSnapshot() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(4) { "процессор" to "выполняет инструкцию" }, epochs = 2)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        module.addConceptSubjectAliases("процессор", listOf("процессором"))
        module.addConceptObjectAliases("инструкция", listOf("инструкциями"))

        val restored = ANS100TrainableLanguageModule(storage)
        val extracted = restored.learnConceptRelationsFromText("Процессором выполняет инструкциями.")
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            extracted.accepted,
        )
        assertTrue(storage.snapshot!!.startsWith("ANS100-MODULE-7::ANS-PART::"))
    }


    @Test
    fun termFormConfidencePersistsAcrossModuleReload() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкция"),
        ))
        assertEquals(0, module.observeConceptTermForms(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию"),
        )))
        assertEquals(2, module.observeConceptTermForms(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "проверяет", "инструкцию"),
        )))
        val restored = ANS100TrainableLanguageModule(storage)
        val report = restored.learnConceptRelationsFromText("Процессором выполняет инструкцию.")
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            report.accepted,
        )
    }

    @Test
    fun trainingFlowLearnsUnknownRelationOnlyFromTwoDistinctSentences() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))

        val report = module.learnConceptRelationsFromTextWithDiscovery(
            "Процессор контролирует память. Процессор контролирует память эффективно.",
        )
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "контролирует", "память")),
            report.accepted,
        )
        assertEquals(0, report.rejectedSentenceCount)
        assertEquals("DISCOVERED_FROM_TEXT", module.conceptRelationProvenance(
            "процессор", "контролирует", "память",
        )?.source)

        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals("память", restored.findConceptRelations("процессор", "контролирует").single().objectValue)
    }

    @Test
    fun trainingFlowDoesNotPersistRelationFromSingleSentence() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))

        val report = module.learnConceptRelationsFromTextWithDiscovery(
            "Процессор контролирует память.",
        )
        assertTrue(report.accepted.isEmpty())
        assertEquals(1, report.rejectedSentenceCount)
        assertTrue(module.findConceptRelations("процессор", "контролирует").isEmpty())
    }

    @Test
    fun trainingFlowRejectsDiscoveredRelationWithCompetingObjects() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("диск", "сохраняет", "файлы"),
        ))

        val report = module.learnConceptRelationsFromTextWithDiscovery(
            "Процессор контролирует память. Процессор контролирует диск.",
        )
        assertTrue(report.accepted.isEmpty())
        assertTrue(report.conflicts.isNotEmpty())
        assertTrue(module.findConceptRelations("процессор", "контролирует").isEmpty())
    }

    @Test
    fun discoveredRelationIsPersistedOnlyAfterExplicitConfirmation() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = module.discoverConceptRelationCandidates("Процессор контролирует память. Процессор контролирует память эффективно.").single()
        assertTrue(module.findConceptRelations("процессор", "контролирует").isEmpty())
        assertTrue(module.confirmConceptRelationCandidate(candidate))
        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals("память", restored.findConceptRelations("процессор", "контролирует").single().objectValue)
    }

    @Test
    fun relationProvenanceIsExposedThroughTrainableModule() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        assertEquals("TRAINING_DATA", module.conceptRelationProvenance("процессор", "выполняет", "инструкции")?.source)
    }
    @Test
    fun rejectedRelationCandidateHistoryPersistsThroughModuleStorage() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = module.discoverConceptRelationCandidates("Процессор контролирует память.").single()
        assertTrue(module.recordRejectedConceptRelationCandidate(candidate, "not enough evidence"))
        assertTrue(module.findConceptRelations("процессор", "контролирует").isEmpty())
        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals(1, restored.rejectedConceptRelationDiscoveries().size)
    }
    @Test
    fun legacyModuleSnapshotIsRejectedInsteadOfSilentlyMigrated() {
        val storage = MemoryStorage()
        storage.writeSnapshot("ANS100-MODULE-5::ANS::ASSOCIATIONS::RELATIONS")
        val module = ANS100TrainableLanguageModule(storage)
        assertTrue(module.status().storageError != null)
    }

    @Test
    fun relationReviewStatusPersistsAcrossModuleReload() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт а"),
        ))
        module.addConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт б"),
        ))
        val conflicts = module.reviewConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт б")),
            setOf("страна"),
        )
        assertEquals(1, conflicts.size)
        val restored = ANS100TrainableLanguageModule(storage)
        assertEquals("DISPUTED", restored.conceptRelationProvenance("столица", "страна", "факт а")?.reviewStatus)
    }

    @Test
    fun everyLegacyModuleSnapshotVersionIsRejected() {
        val legacyVersions = (1..5).map { "ANS100-MODULE-$it::ANS-PART::a::ANS-PART::b::ANS-PART::c" }
        legacyVersions.forEach { snapshot ->
            val storage = MemoryStorage()
            storage.writeSnapshot(snapshot)
            val module = ANS100TrainableLanguageModule(storage)
            assertNotNull(module.status().storageError)
        }
    }

    @Test
    fun approvedMemoryAuditFindsExplicitlyExclusiveRelationConflictWithoutLearningIt() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "имеет статус", "активен")),
        )

        val result = module.auditApprovedMemoryAgainstRequest(
            memoryTexts = listOf("memory-1" to "Процессор имеет статус активен."),
            requestText = "Процессор имеет статус остановлен.",
            exclusivePredicates = setOf("имеет статус"),
        )

        assertTrue(result.hasConflict)
        assertEquals(1, result.comparedMemoryClaims)
        assertEquals(1, result.comparedRequestClaims)
        assertTrue(module.findConceptRelations("процессор", "имеет статус").none {
            it.objectValue == "остановлен"
        })
    }

    @Test
    fun approvedMemoryAuditDetectsExplicitNegationConflict() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "имеет статус", "активен")),
        )

        val result = module.auditApprovedMemoryAgainstRequest(
            memoryTexts = listOf("memory-1" to "Процессор имеет статус активен."),
            requestText = "Процессор не имеет статус активен.",
        )

        assertTrue(result.hasConflict)
        assertEquals(
            ANS100MemorySemanticComparator.ConflictKind.OPPOSITE_POLARITY,
            result.conflicts.single().kind,
        )
    }

    @Test
    fun approvedMemoryAuditDoesNotAssumeEveryRelationIsSingleValued() {
        val module = ANS100TrainableLanguageModule(MemoryStorage())
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )

        val result = module.auditApprovedMemoryAgainstRequest(
            memoryTexts = listOf("memory-1" to "Процессор выполняет инструкции."),
            requestText = "Процессор выполняет команды.",
        )

        assertTrue(!result.hasConflict)
        assertTrue(module.findConceptRelations("процессор", "выполняет").none {
            it.objectValue == "команды"
        })
    }

    @Test
    fun supervisedSpikeTokenReadoutPersistsAndConditionsGeneration() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "кошка ест рыбу." }, epochs = 40)

        val spikes = setOf(44, 45, 46)
        assertTrue(module.trainSpikeTokenReadout(spikes, "кошка ест рыбу.") > 0)
        assertTrue(module.hasSpikeTokenAssociations(spikes))
        assertNotNull(module.generateWithContext("кот", "", spikes))
        assertNotNull(storage.snapshot)

        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.hasSpikeTokenAssociations(spikes))
        assertNotNull(restored.generateWithContext("кот", "", spikes))
    }

    @Test
    fun timestampedSpikeReadoutPersistsAndConditionsGeneration() {
        val storage = MemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(List(8) { "кот" to "кошка ест рыбу." }, epochs = 40)
        val events = listOf(
            AndroidNeuronSpikeEvent(44, 10_000_000L, 1L),
            AndroidNeuronSpikeEvent(45, 20_000_000L, 1L),
            AndroidNeuronSpikeEvent(46, 30_000_000L, 1L),
        )

        assertTrue(module.trainSpikeTokenReadout(events, "кошка ест рыбу.") > 0)
        assertTrue(module.hasSpikeTokenAssociations(events))
        assertNotNull(module.generateWithContext("кот", "", spikeEvents = events))

        val restored = ANS100TrainableLanguageModule(storage)
        assertTrue(restored.hasSpikeTokenAssociations(events))
        assertNotNull(restored.generateWithContext("кот", "", spikeEvents = events))
    }

}
