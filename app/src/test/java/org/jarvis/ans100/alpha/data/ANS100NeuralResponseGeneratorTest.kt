package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100NeuralResponseGeneratorTest {
    private class RelationMemoryStorage : ANS100SequenceModelStorage {
        var snapshot: String? = null
        override fun readSnapshot(): String? = snapshot
        override fun writeSnapshot(snapshot: String): Boolean {
            this.snapshot = snapshot
            return true
        }
        override fun clearSnapshot(): Boolean {
            snapshot = null
            return true
        }
    }

    @Test
    fun factualQuestionUsesRetrievedRelationInsteadOfGenericTemplateOrDecoder() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Что хранит память?"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("память — хранит — данные"))
        assertTrue(reply.contains("TRAINING_DATA"))
        assertTrue(reply.contains("не независимо проверенные факты"))
        assertEquals("retrieved_concept_relation", generator.lastTrace.strategy)
        assertEquals("persistent_relation_memory_with_provenance", generator.lastTrace.source)
    }

    @Test
    fun connectionQuestionUsesBoundedLearnedPathWithoutCreatingDirectFact() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("данные", "обрабатываются", "мозгом"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Как память связана с мозгом?"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("память — хранит → данные"))
        assertTrue(reply.contains("данные — обрабатываются → мозгом"))
        assertTrue(reply.contains("не доказательство прямой связи"))
        assertTrue(reply.contains("Новые факты не создавались"))
        assertEquals("retrieved_relation_path", generator.lastTrace.strategy)
        assertEquals("persistent_relation_path_with_edge_provenance", generator.lastTrace.source)
        assertTrue(module.findConceptRelations("память").none { it.objectValue == "мозгом" })
    }

    @Test
    fun relationPatternAuditRequiresIndependentRepeatedExamples() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))

        val answer = module.relationPatternAnswer("Какие закономерности ты заметил?")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("содержит → обрабатывает"))
        assertTrue(answer.contains("2 разных промежуточных понятий"))
        assertTrue(answer.contains("предварительная закономерность"))
        assertTrue(answer.contains("не доказывает причинность"))
    }

    @Test
    fun relationPatternAuditLabelsSingleExampleAsWeakEvidence() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
        ))

        val answer = module.relationPatternAnswer("Покажи повторяющиеся закономерности")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("единичное наблюдение"))
        assertTrue(answer.contains("совпадение или случайность не исключены"))
    }

    @Test
    fun relationPatternAuditExcludesCompetingSubjectPredicateValues() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "иота"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))

        val answer = module.relationPatternAnswer("Найди закономерности")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("не использовались (1)"))
        assertFalse(answer.contains("альфа → бета → гамма"))
    }

    @Test
    fun generatorUsesAuditedPatternsForPatternQuestions() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Какие закономерности ты заметил?"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("содержит → обрабатывает"))
        assertEquals("audited_relation_patterns", generator.lastTrace.strategy)
        assertEquals("persistent_relation_pattern_audit_with_conflict_checks", generator.lastTrace.source)
    }

    @Test
    fun relationHypothesisReportsSupportAndObservedCounterexamples() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
            ANS100ConceptRelationLearner.RelationExample("омега", "содержит", "тета"),
            ANS100ConceptRelationLearner.RelationExample("тета", "хранит", "йота"),
        ))

        val answer = module.relationHypothesisAnswer("Построй гипотезу и проверь её")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("Гипотеза: после отношения «содержит» часто встречается «обрабатывает»"))
        assertTrue(answer.contains("Поддержка: 2"))
        assertTrue(answer.contains("наблюдаемые контрпримеры: 1"))
        assertTrue(answer.contains("эвристическая доля поддержки: 66%"))
        assertTrue(answer.contains("не сохранены как факты"))
    }

    @Test
    fun relationHypothesisDoesNotPromoteSingleExampleToHypothesis() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
        ))

        val answer = module.relationHypothesisAnswer("Проверь гипотезу")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("нет гипотез с минимумом 2 подтверждающих примеров"))
    }

    @Test
    fun generatorUsesEvidenceAuditForHypothesisQuestions() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Построй гипотезу по памяти"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("Предварительные гипотезы"))
        assertEquals("audited_relation_hypotheses", generator.lastTrace.strategy)
        assertEquals("persistent_relation_hypothesis_audit_with_counterexamples", generator.lastTrace.source)
    }

    @Test
    fun reasoningCycleComparesCandidatesAndExplainsSelectionWithoutPersistingFacts() {
        val storage = RelationMemoryStorage()
        val module = ANS100TrainableLanguageModule(storage)
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
            ANS100ConceptRelationLearner.RelationExample("омега", "содержит", "тета"),
            ANS100ConceptRelationLearner.RelationExample("тета", "хранит", "йота"),
        ))
        val before = module.findConceptRelations("альфа").size

        val answer = module.relationReasoningAnswer("Проанализируй, что следует из сохранённых знаний")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("Цикл рассуждения"))
        assertTrue(answer.contains("Сбор знаний"))
        assertTrue(answer.contains("Построение и сравнение кандидатов"))
        assertTrue(answer.contains("контрпримеры"))
        assertTrue(answer.contains("Вывод:"))
        assertTrue(answer.contains("не сохранены"))
        assertEquals(before, module.findConceptRelations("альфа").size)
    }

    @Test
    fun reasoningCycleRefusesConclusionWithoutEnoughEvidence() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
        ))

        val answer = module.relationReasoningAnswer("Рассуди по сохранённым знаниям")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("обоснованную гипотезу выбрать нельзя"))
    }

    @Test
    fun generatorUsesEvidenceDrivenReasoningCycle() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Проанализируй, что следует из сохранённых знаний"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("Цикл рассуждения"))
        assertEquals("evidence_driven_relation_reasoning", generator.lastTrace.strategy)
        assertEquals("persistent_relation_evidence_compare_and_select", generator.lastTrace.source)
    }

    @Test
    fun multiStepRequestRunsAnalysisStagesInDependencyOrder() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))

        val answer = module.relationReasoningTaskAnswer(
            "Проанализируй закономерность, затем объясни вывод",
        )

        assertTrue(answer != null)
        assertTrue(answer!!.contains("Этапов: 2"))
        assertTrue(answer.contains("[request_step_1] Проанализируй закономерность"))
        assertTrue(answer.contains("[request_step_2] объясни вывод"))
        assertTrue(answer.contains("Статус: ANALYSIS_COMPLETED"))
        assertTrue(answer.contains("новые факты не сохранены"))
    }

    @Test
    fun unsupportedFirstStepBlocksDependentAnalysisInsteadOfClaimingCompletion() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())

        val answer = module.relationReasoningTaskAnswer("Найди данные, затем проанализируй их")

        assertTrue(answer != null)
        assertTrue(answer!!.contains("Статус: UNSUPPORTED"))
        assertTrue(answer.contains("Статус: BLOCKED"))
        assertTrue(answer.contains("действие не выполнялось"))
    }

    @Test
    fun generatorRoutesMultiStepRequestsToDecomposedReasoning() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(listOf(
            ANS100ConceptRelationLearner.RelationExample("альфа", "содержит", "бета"),
            ANS100ConceptRelationLearner.RelationExample("бета", "обрабатывает", "гамма"),
            ANS100ConceptRelationLearner.RelationExample("дельта", "содержит", "эпсилон"),
            ANS100ConceptRelationLearner.RelationExample("эпсилон", "обрабатывает", "дзета"),
        ))
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val prompt = "Проанализируй закономерность, затем объясни вывод"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("Разбор многошаговой задачи JARVIS"))
        assertEquals("decomposed_evidence_reasoning", generator.lastTrace.strategy)
        assertEquals(
            "bounded_request_decomposition_with_dependency_gated_relation_audits",
            generator.lastTrace.source,
        )
    }

    @Test
    fun responseIsGeneratedWithoutAnyLanguageModel() {
        val generator = ANS100NeuralResponseGenerator()
        val reply = generator.respond(
            "Объясни квантовую физику",
            emptyList(),
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze("Объясни квантовую физику"),
            null,
        )

        assertFalse(reply.startsWith("Попробую ответить по существу"))
        assertTrue(reply.contains("предварительный разбор"))
        assertFalse(reply.contains("нет достаточных сведений"))
        assertEquals("explanation", generator.lastTrace.strategy)
        assertEquals("core_analysis_and_dialogue", generator.lastTrace.source)
    }

    @Test
    fun unknownQuestionStillReceivesAReasonedPreliminaryAnswer() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Почему квантовая физика важна?"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertFalse(reply.startsWith("Попробую ответить по существу"))
        assertTrue(reply.contains("Вероятнее всего"))
        assertFalse(reply.contains("нет достаточных сведений"))
    }

    @Test
    fun capabilityQuestionIsAnsweredDirectlyAcrossNaturalPhrasings() {
        val generator = ANS100NeuralResponseGenerator()
        val prompts = listOf(
            "Что ты умеешь?",
            "Я задаю тебе вопрос: что ты умеешь? И ты называешь свои функции",
            "Назови свои функции и возможности"
        )
        prompts.forEach { prompt ->
            val reply = generator.respond(prompt, emptyList(), emptyList(), null,
                LocalUnderstandingPipeline().analyze(prompt), null)
            assertTrue("Capability prompt was not answered directly: $prompt; reply: $reply",
                reply.startsWith("Я могу вести диалог"))
        }
    }

    @Test
    fun selfDescriptionPromptGetsACompleteIntroduction() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Ты можешь рассказать о себе?"
        val reply = generator.respond(prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null)

        assertTrue(reply.startsWith("Я JARVIS"))
        assertTrue(reply.contains("ANS-100"))
        assertTrue(reply.contains("локальный"))
    }

    @Test
    fun questionAboutGuessingGetsADirectMetaAnswer() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Можешь всегда только догадываться?"
        val reply = generator.respond(prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null)

        assertTrue(reply.startsWith("Нет. Я не должен только догадываться"))
        assertTrue(reply.contains("предварительный ответ"))
    }

    @Test
    fun guessingQuestionIsRecognizedWithNaturalRussianWordOrder() {
        val generator = ANS100NeuralResponseGenerator()
        val prompts = listOf(
            "Можешь всегда только догадываться?",
            "Ты можешь ответить, а не просто догадываться?",
            "Ты умеешь не только предполагать, но и объяснять?"
        )
        prompts.forEach { prompt ->
            val reply = generator.respond(prompt, emptyList(), emptyList(), null,
                LocalUnderstandingPipeline().analyze(prompt), null)
            assertTrue("Prompt was not routed: $prompt; reply: $reply",
                reply.startsWith("Нет. Я не должен только догадываться"))
        }
    }

    @Test
    fun actionReplyRequiresACompletedSymbolicDependencyPlan() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Сделай резервную копию проекта"
        val parsed = LocalUnderstandingPipeline().analyze(prompt)
        val incomplete = parsed.copy(
            reasoningResult = LocalReasoningResult(
                status = LocalReasoningStatus.NO_PLAN,
                actionIds = emptyList(),
                steps = emptyList(),
                exploredStates = 3,
                finalFacts = setOf("message_received", "intent_recognized"),
                missingGoalFacts = setOf("response_context_ready"),
            ),
        )

        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null, incomplete, null,
        )

        assertTrue(reply.contains("проверка зависимостей не нашла полного плана"))
        assertFalse(reply.contains("построил предварительный план"))
        assertFalse(reply.contains("внешние действия выполнялись"))
    }

    @Test
    fun actionReplyUsesOnlyStepsFromSolvedSymbolicPlan() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Сделай резервную копию проекта"
        val parsed = LocalUnderstandingPipeline().analyze(prompt)
        val solved = parsed.copy(
            reasoningResult = LocalReasoningResult(
                status = LocalReasoningStatus.SOLVED,
                actionIds = listOf("review_scope", "prepare_response"),
                steps = listOf("Проверить исходные данные", "Подготовить последовательность резервного копирования"),
                exploredStates = 4,
                finalFacts = setOf("response_context_ready"),
                missingGoalFacts = emptySet(),
            ),
        )

        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null, solved, null,
        )

        assertTrue(reply.contains("Проверить исходные данные"))
        assertTrue(reply.contains("Подготовить последовательность резервного копирования"))
        assertFalse(reply.contains("выполнены"))
        assertTrue(reply.contains("факты не подтверждены"))
    }

    @Test
    fun comparisonWithoutStoredFactsStillProvidesAUsefulFramework() {
        val generator = ANS100NeuralResponseGenerator()
        val prompt = "Сравни трансформер и импульсные нейроны"
        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), null,
        )

        assertTrue(reply.contains("сравнение"))
        assertTrue(reply.contains("назначение и принцип работы"))
        assertTrue(reply.contains("не буду выдумывать победителя"))
    }

    @Test
    fun latestAnswerCorrectionUsesThePersistedPromptAndUpdatesTheDecoder() {
        val modelStorage = object : ANS100SequenceModelStorage {
            var snapshot: String? = null
            override fun readSnapshot(): String? = snapshot
            override fun writeSnapshot(snapshot: String): Boolean {
                this.snapshot = snapshot
                return true
            }
            override fun clearSnapshot(): Boolean {
                snapshot = null
                return true
            }
        }
        val module = ANS100TrainableLanguageModule(modelStorage)
        module.trainPairs(
            listOf(
                "вопрос о погоде" to "сегодня ясно.",
                "вопрос о памяти" to "память хранит контекст.",
                "вопрос о нейронах" to "нейроны обрабатывают сигналы.",
                "вопрос о проекте" to "проект развивается.",
            ),
            epochs = 20,
        )
        val conversationStorage = object : ConversationStorage {
            var value: String? = null
            override fun read(): String? = value
            override fun write(value: String): Boolean {
                this.value = value
                return true
            }
        }
        val learner = object : ANS100AdaptiveLearningCycle.Learner {
            override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE
            override fun learn(
                experience: ANS100AdaptiveLearningCycle.Experience,
            ): ANS100AdaptiveLearningCycle.LearningResult {
                val report = module.trainPairs(listOf(experience.input to experience.expectedOutcome), epochs = 20)
                return ANS100AdaptiveLearningCycle.LearningResult(
                    applied = report.trainingTokenCount > 0,
                    detail = "explicit correction trained the local decoder",
                )
            }
        }
        val cycle = ANS100AdaptiveLearningCycle(listOf(learner))
        val coordinator = LocalConversationCoordinator(
            LocalConversationRepository(conversationStorage),
            ANS100NeuralResponseGenerator(module),
            sequenceLanguageModule = module,
            adaptiveLearningCycle = cycle,
        )
        coordinator.send("Объясни, что такое погода")
        val before = modelStorage.snapshot

        val report = coordinator.correctLatestAnswer("Погода — состояние атмосферы в конкретном месте и времени.")

        assertTrue(report != null)
        assertTrue(report != null)
        assertTrue(modelStorage.snapshot != before)
    }

    @Test
    fun unchangedLatestAnswerIsNotAcceptedAsCorrectionFeedback() {
        val modelStorage = object : ANS100SequenceModelStorage {
            var snapshot: String? = null
            override fun readSnapshot(): String? = snapshot
            override fun writeSnapshot(snapshot: String): Boolean {
                this.snapshot = snapshot
                return true
            }
            override fun clearSnapshot(): Boolean {
                snapshot = null
                return true
            }
        }
        val module = ANS100TrainableLanguageModule(modelStorage)
        module.trainPairs(
            listOf(
                "вопрос о погоде" to "сегодня ясно.",
                "вопрос о памяти" to "память хранит контекст.",
                "вопрос о нейронах" to "нейроны обрабатывают сигналы.",
                "вопрос о проекте" to "проект развивается.",
            ),
            epochs = 20,
        )
        val conversationStorage = object : ConversationStorage {
            var value: String? = null
            override fun read(): String? = value
            override fun write(value: String): Boolean {
                this.value = value
                return true
            }
        }
        val coordinator = LocalConversationCoordinator(
            LocalConversationRepository(conversationStorage),
            ANS100NeuralResponseGenerator(module),
            sequenceLanguageModule = module,
        )
        coordinator.send("Объясни, что такое погода")
        val originalAnswer = coordinator.history().last().text
        val before = modelStorage.snapshot

        val report = coordinator.correctLatestAnswer(originalAnswer)

        assertTrue(report == null)
        assertEquals(before, modelStorage.snapshot)
    }

    @Test
    fun latestAnswerCorrectionDoesNotTrainWithoutACompleteExchange() {
        val module = ANS100TrainableLanguageModule(object : ANS100SequenceModelStorage {
            override fun readSnapshot(): String? = null
            override fun writeSnapshot(snapshot: String): Boolean = true
            override fun clearSnapshot(): Boolean = true
        })
        val coordinator = LocalConversationCoordinator(
            LocalConversationRepository(object : ConversationStorage {
                override fun read(): String? = null
                override fun write(value: String): Boolean = true
            }),
            ANS100NeuralResponseGenerator(module),
            sequenceLanguageModule = module,
        )

        assertTrue(coordinator.correctLatestAnswer("Исправленный ответ") == null)
    }

    @Test
    fun approvedMemoryCanGroundAReplyWithoutLanguageModel() {
        val generator = ANS100NeuralResponseGenerator()
        val memory = LocalWorkspaceMemory(
            id = "approved-android",
            content = "Android поддерживает локальное выполнение приложений.",
            category = "platform",
            updatedAt = "2026-11-22T00:00:00Z",
            userApproved = true,
        )
        val reply = generator.respond(
            "Что известно про Android?",
            emptyList(),
            listOf(memory),
            null,
            LocalUnderstandingPipeline().analyze("Что известно про Android?"),
            null,
        )

        assertTrue(reply.contains("Android поддерживает локальное выполнение"))
        assertEquals(listOf("approved-android"), generator.lastTrace.usedMemoryIds)
        assertEquals("approved_memory_plus_core", generator.lastTrace.source)
    }

    @Test
    fun approvedMemoryConflictStopsGenerationAndRequestsClarification() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("jarvis", "имеет статус", "активен")),
        )
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val memory = LocalWorkspaceMemory(
            id = "jarvis-status",
            content = "JARVIS имеет статус активен.",
            category = "project",
            updatedAt = "2027-01-02T00:00:00Z",
            userApproved = true,
        )
        val prompt = "JARVIS имеет статус остановлен."
        val reply = generator.respond(
            prompt,
            emptyList(),
            listOf(memory),
            null,
            LocalUnderstandingPipeline().analyze(prompt),
            null,
        )

        assertTrue(reply.contains("обнаружено противоречие"))
        assertEquals("approved_memory_conflict_needs_clarification", generator.lastTrace.strategy)
        assertEquals(listOf("jarvis-status"), generator.lastTrace.usedMemoryIds)
    }

    @Test
    fun differentObjectsForNonExclusiveMemoryRelationDoNotBlockReply() {
        val module = ANS100TrainableLanguageModule(RelationMemoryStorage())
        module.trainConceptRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )
        val generator = ANS100NeuralResponseGenerator(sequenceLanguageModule = module)
        val memory = LocalWorkspaceMemory(
            id = "processor-actions",
            content = "Процессор выполняет инструкции.",
            category = "technology",
            updatedAt = "2027-01-02T00:00:00Z",
            userApproved = true,
        )
        val prompt = "Процессор выполняет команды."
        val reply = generator.respond(
            prompt,
            emptyList(),
            listOf(memory),
            null,
            LocalUnderstandingPipeline().analyze(prompt),
            null,
        )

        assertFalse(reply.contains("обнаружено противоречие"))
        assertFalse(generator.lastTrace.strategy == "approved_memory_conflict_needs_clarification")
    }

    @Test
    fun unapprovedMemoryIsNeverUsedForAnswer() {
        val generator = ANS100NeuralResponseGenerator()
        val memory = LocalWorkspaceMemory(
            id = "unapproved",
            content = "Android has a secret feature.",
            category = "private",
            updatedAt = "2026-11-22T00:00:00Z",
            userApproved = false,
        )
        val reply = generator.respond(
            "Что известно про Android?",
            emptyList(),
            listOf(memory),
            null,
            LocalUnderstandingPipeline().analyze("Что известно про Android?"),
            null,
        )

        assertFalse(reply.contains("secret feature"))
        assertTrue(generator.lastTrace.usedMemoryIds.isEmpty())
    }

    @Test
    fun trainedNeuralReadoutMayRouteAnOtherwiseUnknownMessage() {
        val generator = ANS100NeuralResponseGenerator()
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 3,
            processedEvents = 8,
            processedNeuronBatches = 4,
            outputSpikeCount = 1,
            pendingEvents = 0,
            classifierLabel = "greeting",
            classifierConfidenceMargin = 0.8,
            classifierTrainedExamples = 4,
            statePersisted = true,
        )
        val reply = generator.respond(
            "эй, проверка",
            emptyList(),
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze("эй, проверка"),
            neural,
        )

        assertTrue(reply.startsWith("Привет!"))
        assertTrue(generator.lastTrace.usedNeuralReadout)
        assertEquals("trained_neural_readout_plus_core", generator.lastTrace.source)
    }

    @Test
    fun untrainedNeuralReadoutCannotOverrideCoreIntent() {
        val generator = ANS100NeuralResponseGenerator()
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 3,
            processedEvents = 8,
            processedNeuronBatches = 4,
            outputSpikeCount = 1,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
        )
        val reply = generator.respond(
            "Объясни, почему не работает интернет?",
            emptyList(),
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze("Объясни, почему не работает интернет?"),
            neural,
        )

        assertFalse(reply.startsWith("Попробую ответить по существу"))
        assertFalse(generator.lastTrace.usedNeuralReadout)
    }

    @Test
    fun hybridAbstentionCannotBeOverriddenByLearnedDecoderOrFallback() {
        val storage = object : ANS100SequenceModelStorage {
            override fun readSnapshot(): String? = null
            override fun writeSnapshot(snapshot: String): Boolean = true
            override fun clearSnapshot(): Boolean = true
        }
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(
            List(8) { "объясни квантовую физику" to "квантовая физика изучает материю и энергию." },
            epochs = 20,
        )
        val generator = ANS100NeuralResponseGenerator(module)
        val reason = "Недостаточно подтверждённых оснований; ответ временно остановлен."
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 3,
            processedEvents = 20,
            processedNeuronBatches = 8,
            outputSpikeCount = 0,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = hybridDecision(ANS100DecisionStatus.ABSTAINED, reason = reason),
        )

        val reply = generator.respond(
            "Объясни квантовую физику", emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze("Объясни квантовую физику"), neural,
        )

        assertEquals(reason, reply)
        assertEquals("hybrid_abstained", generator.lastTrace.strategy)
        assertEquals("ans100_hybrid_decision", generator.lastTrace.source)
        assertTrue(generator.lastTrace.usedNeuralReadout)
    }

    @Test
    fun hybridClarificationCannotBeBypassedByFastPathOrLearnedDecoder() {
        val generator = ANS100NeuralResponseGenerator()
        val reason = "Какую именно тему продолжить?"
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 2,
            processedEvents = 12,
            processedNeuronBatches = 4,
            outputSpikeCount = 0,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = hybridDecision(ANS100DecisionStatus.NEEDS_CLARIFICATION, reason = reason),
        )

        val reply = generator.respond(
            "Расскажи о себе", emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze("Расскажи о себе"), neural,
        )

        assertEquals(reason, reply)
        assertEquals("hybrid_needs_clarification", generator.lastTrace.strategy)
    }

    @Test
    fun hybridSelectedAnswerRouteIsPassedIntoResponseGeneration() {
        val generator = ANS100NeuralResponseGenerator()
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 4,
            processedEvents = 24,
            processedNeuronBatches = 9,
            outputSpikeCount = 2,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = hybridDecision(ANS100DecisionStatus.SELECTED),
        )
        val prompt = "Объясни квантовую физику"

        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), neural,
        )

        assertTrue(reply.contains("предварительный разбор"))
        assertEquals("hybrid_selected_answer_plus_core", generator.lastTrace.source)
        assertTrue(generator.lastTrace.usedNeuralReadout)
    }

    @Test
    fun selectedNeuralDecisionSignalsReachTheResponseGenerator() {
        val generator = ANS100NeuralResponseGenerator()
        val decision = hybridDecision(
            status = ANS100DecisionStatus.SELECTED,
            supportingEvidenceIds = listOf("evidence_user_message", "evidence_goal"),
            responseGoal = "Объяснить механизм, не выдавая гипотезу за факт",
            responseConstraints = listOf("Отделять обученные связи от проверенных фактов"),
        )
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 4,
            processedEvents = 24,
            processedNeuronBatches = 9,
            outputSpikeCount = 2,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = decision,
        )
        val prompt = "Объясни квантовую физику"

        generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt), neural,
        )

        val decisionContext = generator.buildHybridDecisionContext(decision)
        val generationContext = generator.buildGenerationContext(emptyList(), decisionContext)
        assertTrue(generationContext.contains("[ANS-100 selected response route]"))
        assertTrue(generationContext.contains("Объяснить механизм"))
        assertTrue(decisionContext.contains("evidence_user_message"))
        assertTrue(decisionContext.contains("Отделять обученные связи"))
        assertEquals(ANS100CandidateSlotContract.Slot.ANSWER.candidateId,
            generator.lastTrace.selectedDecisionCandidateId)
        assertEquals(listOf("evidence_user_message", "evidence_goal"),
            generator.lastTrace.selectedDecisionEvidenceIds)
        assertTrue(generator.lastTrace.decisionContextPrepared)
    }

    @Test
    fun learnedConceptAssociationsAreLabeledAndPassedIntoDecoderContext() {
        val generator = ANS100NeuralResponseGenerator()
        val context = generator.buildGenerationContext(
            history = emptyList(),
            learnedAssociationContext = "кот ~ рыба; кот ~ питание",
        )

        assertTrue(context.contains("[learned associations — statistical hints, not verified facts]"))
        assertTrue(context.contains("кот ~ рыба"))
    }

    @Test
    fun selectedNeuralMemoryContentIsPassedIntoDecoderContext() {
        val generator = ANS100NeuralResponseGenerator()
        val memory = LocalWorkspaceMemory(
            id = "selected-memory-jarvis",
            content = "JARVIS хранит одобренные записи и использует их как контекст.",
            category = "project",
            updatedAt = "2026-12-31T00:00:00Z",
            userApproved = true,
        )
        val secondMemory = LocalWorkspaceMemory(
            id = "selected-memory-neurons",
            content = "Нейронный выбор памяти должен ограничивать контекст генератора.",
            category = "architecture",
            updatedAt = "2026-12-31T00:00:00Z",
            userApproved = true,
        )
        val approvedMemories = listOf(memory, secondMemory)
        val decision = hybridDecision(
            status = ANS100DecisionStatus.SELECTED,
            selectedMemoryIds = approvedMemories.map { it.id },
        )
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 4,
            processedEvents = 24,
            processedNeuronBatches = 9,
            outputSpikeCount = 2,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = decision,
        )
        val prompt = "Объясни квантовую физику"

        generator.respond(
            prompt, emptyList(), approvedMemories, null,
            LocalUnderstandingPipeline().analyze(prompt), neural,
        )

        val decisionContext = generator.buildHybridDecisionContext(decision, approvedMemories)
        val generationContext = generator.buildGenerationContext(emptyList(), decisionContext)
        assertTrue(generationContext.contains("JARVIS хранит одобренные записи"))
        assertTrue(generationContext.contains("Нейронный выбор памяти должен ограничивать контекст"))
        assertTrue(generator.lastTrace.decisionMemoryContextPrepared)
        assertEquals(approvedMemories.map { it.id }, generator.lastTrace.selectedDecisionMemoryIds)
        assertEquals(approvedMemories.map { it.id }, generator.lastTrace.usedMemoryIds)
    }

    @Test
    fun hybridDecisionDoesNotUseLexicallyMatchingMemoryNotSelectedByNeurons() {
        val generator = ANS100NeuralResponseGenerator()
        val memory = LocalWorkspaceMemory(
            id = "lexical-only-android",
            content = "Android поддерживает локальное выполнение приложений.",
            category = "platform",
            updatedAt = "2026-12-31T00:00:00Z",
            userApproved = true,
        )
        val decision = hybridDecision(status = ANS100DecisionStatus.SELECTED)
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 4,
            processedEvents = 24,
            processedNeuronBatches = 9,
            outputSpikeCount = 2,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = decision,
        )
        val prompt = "Что известно про Android?"

        val reply = generator.respond(
            prompt, emptyList(), listOf(memory), null,
            LocalUnderstandingPipeline().analyze(prompt), neural,
        )

        assertFalse(reply.contains("Android поддерживает локальное выполнение"))
        assertTrue(generator.lastTrace.usedMemoryIds.isEmpty())
        assertTrue(generator.lastTrace.selectedDecisionMemoryIds.isEmpty())
    }

    @Test
    fun hybridSelectedNonAnswerCandidateIsRejected() {
        val generator = ANS100NeuralResponseGenerator()
        val neural = DialogueNeuralAnalysis(
            networkNeuronCount = 10_000,
            activeFeatureCount = 2,
            processedEvents = 12,
            processedNeuronBatches = 4,
            outputSpikeCount = 1,
            pendingEvents = 0,
            classifierLabel = null,
            classifierConfidenceMargin = null,
            classifierTrainedExamples = 0,
            statePersisted = true,
            hybridDecision = hybridDecision(
                ANS100DecisionStatus.SELECTED,
                selectedCandidateId = ANS100CandidateSlotContract.Slot.CLARIFICATION.candidateId,
            ),
        )

        val reply = generator.respond(
            "Объясни квантовую физику", emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze("Объясни квантовую физику"), neural,
        )

        assertTrue(reply.contains("выбрал не маршрут ответа"))
        assertEquals("hybrid_non_answer_candidate", generator.lastTrace.strategy)
    }

    private fun hybridDecision(
        status: ANS100DecisionStatus,
        reason: String? = null,
        selectedCandidateId: String? = if (status == ANS100DecisionStatus.SELECTED) {
            ANS100CandidateSlotContract.Slot.ANSWER.candidateId
        } else null,
        supportingEvidenceIds: List<String> = emptyList(),
        responseGoal: String = "test response goal",
        responseConstraints: List<String> = emptyList(),
        selectedMemoryIds: List<String> = emptyList(),
    ): ANS100Decision = ANS100Decision(
        turnId = "test-hybrid-turn",
        topologyVersion = ANS100TopologyVersion.HYBRID_SPARSE_POPULATIONS_V1,
        decisionProducer = ANS100DecisionProducer.HYBRID_POPULATION_CONTROLLER_V1,
        status = status,
        candidates = ANS100CandidateSlotContract.Slot.values().map { slot ->
            ANS100Candidate(
                candidateId = slot.candidateId,
                summary = "test candidate ${slot.name}",
                supportingEvidenceIds = if (slot.candidateId == selectedCandidateId) {
                    supportingEvidenceIds
                } else {
                    emptyList()
                },
            )
        },
        selectedCandidateId = selectedCandidateId,
        selectedMemoryIds = selectedMemoryIds,
        abstentionReason = reason,
        uncertainty = if (status == ANS100DecisionStatus.SELECTED) {
            emptySet()
        } else {
            setOf(ANS100UncertaintyKind.AMBIGUOUS_REQUEST)
        },
        responseGoal = responseGoal,
        responseConstraints = responseConstraints,
    )

    @Test
    fun affirmativeFollowThroughAcceptsThePreviousAssistantOffer() {
        val generator = ANS100NeuralResponseGenerator()
        val history = listOf(
            LocalConversationMessage(
                id = "user-previous",
                role = ConversationRole.USER,
                text = "Как улучшить общение JARVIS?",
                createdAtMillis = 1_700_000_000_000L,
            ),
            LocalConversationMessage(
                id = "assistant-previous",
                role = ConversationRole.ASSISTANT,
                text = "Следующий этап — научить генератор учитывать контекст диалога. Хочешь, продолжим?",
                createdAtMillis = 1_700_000_000_001L,
            ),
        )

        val reply = generator.respond(
            "Давай",
            history,
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze("Давай", history),
            null,
        )

        assertTrue(reply.startsWith("Хорошо, продолжаю"))
        assertTrue(reply.contains("Следующий этап"))
        assertFalse(reply.contains("Какую именно тему"))
        assertEquals("continuation", generator.lastTrace.strategy)
    }

    @Test
    fun ellipticalWhyFollowUpKeepsThePreviousAssistantAnswerInContext() {
        val history = listOf(
            LocalConversationMessage("user-1", ConversationRole.USER, "Как работает память JARVIS?", 1L),
            LocalConversationMessage("assistant-1", ConversationRole.ASSISTANT, "Память сохраняет подтверждённые записи.", 2L),
        )
        val understanding = LocalUnderstandingPipeline().analyze("Почему?", history)
        val generator = ANS100NeuralResponseGenerator()
        val reply = generator.respond("Почему?", history, emptyList(), null, understanding, null)
        assertTrue(reply.startsWith("Ты спрашиваешь, почему"))
        assertTrue(reply.contains("Память сохраняет подтверждённые записи"))
        assertEquals("continuation", generator.lastTrace.strategy)
    }

    @Test
    fun detailFollowUpContinuesTheSameTopicInsteadOfRequestingItAgain() {
        val history = listOf(
            LocalConversationMessage("user-1", ConversationRole.USER, "Расскажи про нейронный декодер", 1L),
            LocalConversationMessage("assistant-1", ConversationRole.ASSISTANT, "Декодер строит последовательность токенов.", 2L),
        )
        val understanding = LocalUnderstandingPipeline().analyze("Расскажи подробнее", history)
        val generator = ANS100NeuralResponseGenerator()
        val reply = generator.respond("Расскажи подробнее", history, emptyList(), null, understanding, null)
        assertTrue(reply.startsWith("Конечно. Разверну предыдущую мысль"))
        assertTrue(reply.contains("Декодер строит последовательность токенов"))
    }

    @Test
    fun trainedAnsSequenceDecoderCanProduceChatReplyWithoutLanguageModel() {
        val storage = object : ANS100SequenceModelStorage {
            var value: String? = null
            override fun readSnapshot(): String? = value
            override fun writeSnapshot(snapshot: String): Boolean {
                value = snapshot
                return true
            }
            override fun clearSnapshot(): Boolean {
                value = null
                return true
            }
        }
        val module = ANS100TrainableLanguageModule(storage)
        module.train(List(12) { "кот ест рыбу." }, epochs = 80)
        val generator = ANS100NeuralResponseGenerator(module)

        val reply = generator.respond(
            "кот",
            emptyList(),
            emptyList(),
            null,
            LocalUnderstandingPipeline().analyze("кот"),
        )

        assertTrue(reply.isNotBlank())
        assertTrue(generator.lastTrace.strategy == "learned_sequence_generation")
        assertTrue(generator.lastTrace.source == "trained_ans100_recurrent_decoder")
    }

    @Test
    fun trainedAnsDecoderIsUsedForExplanationPrompts() {
        val storage = object : ANS100SequenceModelStorage {
            var value: String? = null
            override fun readSnapshot(): String? = value
            override fun writeSnapshot(snapshot: String): Boolean {
                value = snapshot
                return true
            }
            override fun clearSnapshot(): Boolean {
                value = null
                return true
            }
        }
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(
            List(12) {
                "объясни квантовую физику" to
                    "квантовая физика изучает материю и энергию."
            },
            epochs = 80,
        )
        val generator = ANS100NeuralResponseGenerator(module)
        val prompt = "объясни квантовую физику"

        val reply = generator.respond(
            prompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(prompt),
        )

        assertTrue(reply.isNotBlank())
        assertEquals("learned_sequence_generation", generator.lastTrace.strategy)
        assertEquals("trained_ans100_recurrent_decoder", generator.lastTrace.source)
    }

    @Test
    fun coordinatorUsesAnsGeneratorWithoutPretrainedWeights() {
        val storage = object : ConversationStorage {
            var value: String? = null
            override fun read(): String? = value
            override fun write(value: String): Boolean {
                this.value = value
                return true
            }
        }
        val repository = LocalConversationRepository(
            storage = storage,
            nowMillis = { 1_700_000_000_000L },
            newId = { prefix -> "$prefix-${System.nanoTime()}" },
        )
        val generator = ANS100NeuralResponseGenerator()
        val core = JarvisCore(repository, generator)

        val messages = core.send("Что ты умеешь?")

        assertTrue(messages.last().text.contains("предобученных весов"))
        assertTrue(core.backendLabel.contains("ANS-100 Neural Response"))
    }
    @Test
    fun trainedDecoderDoesNotOverrideDeterministicMetaAndActionRoutes() {
        val storage = object : ANS100SequenceModelStorage {
            var value: String? = null
            override fun readSnapshot(): String? = value
            override fun writeSnapshot(snapshot: String): Boolean {
                value = snapshot
                return true
            }
            override fun clearSnapshot(): Boolean {
                value = null
                return true
            }
        }
        val module = ANS100TrainableLanguageModule(storage)
        module.trainPairs(
            List(8) { "Ты можешь всегда только догадываться?" to "Да, могу." } +
                List(8) { "Сделай резервную копию проекта" to "Я уже запустил резервное копирование." },
            epochs = 8,
        )
        val generator = ANS100NeuralResponseGenerator(module)

        val metaPrompt = "Можешь всегда только догадываться?"
        val metaReply = generator.respond(
            metaPrompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(metaPrompt), null,
        )
        assertTrue(metaReply.startsWith("Нет. Я не должен только догадываться"))
        assertEquals("meta_reasoning_question", generator.lastTrace.strategy)

        val actionPrompt = "Сделай резервную копию проекта"
        val actionReply = generator.respond(
            actionPrompt, emptyList(), emptyList(), null,
            LocalUnderstandingPipeline().analyze(actionPrompt), null,
        )
        assertTrue(actionReply.isNotBlank())
        assertEquals("action_request", generator.lastTrace.strategy)
        assertFalse(actionReply.contains("Я уже запустил"))
    }


    @Test
    fun learnedGenerationQualityGateAcceptsConfidentNonRepetitiveOutput() {
        val generation = ANS100TrainableSequenceDecoder.Generation(
            text = "Нейроны обрабатывают сигналы.",
            tokens = listOf("ней", "ро", "ны", "об", "ра", "ба", "ты", "ва", "ют"),
            meanTokenConfidence = 0.42,
            stoppedAtEndToken = true,
            unknownPromptTokenCount = 0,
        )

        assertTrue(ANS100NeuralResponseGenerator.isEligibleLearnedGeneration(generation))
    }

    @Test
    fun learnedGenerationQualityGateRejectsLowConfidenceOutput() {
        val generation = ANS100TrainableSequenceDecoder.Generation(
            text = "Случайный набор токенов",
            tokens = listOf("слу", "чай", "ный", "на", "бор"),
            meanTokenConfidence = 0.02,
            stoppedAtEndToken = false,
            unknownPromptTokenCount = 0,
        )

        assertFalse(ANS100NeuralResponseGenerator.isEligibleLearnedGeneration(generation))
    }

    @Test
    fun learnedGenerationQualityGateRejectsRepetitiveOrUnknownOutput() {
        val repetitive = ANS100TrainableSequenceDecoder.Generation(
            text = "да да да да да да да",
            tokens = listOf("да", "да", "да", "да", "да", "да", "да"),
            meanTokenConfidence = 0.9,
            stoppedAtEndToken = false,
            unknownPromptTokenCount = 0,
        )
        val unknownPrompt = repetitive.copy(
            text = "разумный ответ",
            tokens = listOf("ра", "зум", "ный", "от", "вет"),
            unknownPromptTokenCount = 1,
        )

        assertFalse(ANS100NeuralResponseGenerator.isEligibleLearnedGeneration(repetitive))
        assertFalse(ANS100NeuralResponseGenerator.isEligibleLearnedGeneration(unknownPrompt))
    }


    @Test
    fun learnedGenerationQualityReportExplainsAcceptanceAndReturnsBoundedScore() {
        val generation = ANS100TrainableSequenceDecoder.Generation(
            text = "Нейроны обрабатывают сигналы.",
            tokens = listOf("ней", "ро", "ны", "об", "ра", "ба", "ты", "ва", "ют"),
            meanTokenConfidence = 0.42,
            stoppedAtEndToken = true,
            unknownPromptTokenCount = 0,
        )

        val quality = ANS100NeuralResponseGenerator.evaluateLearnedGeneration(generation)

        assertTrue(quality.accepted)
        assertTrue(quality.issues.isEmpty())
        assertTrue(quality.score in 0.58..1.0)
    }

    @Test
    fun learnedGenerationQualityReportIdentifiesMultipleWeaknesses() {
        val generation = ANS100TrainableSequenceDecoder.Generation(
            text = "да да да да да да",
            tokens = listOf("да", "да", "да", "да", "да", "да"),
            meanTokenConfidence = 0.03,
            stoppedAtEndToken = false,
            unknownPromptTokenCount = 2,
        )

        val quality = ANS100NeuralResponseGenerator.evaluateLearnedGeneration(generation)

        assertFalse(quality.accepted)
        assertTrue(quality.issues.contains("unknown_prompt_tokens"))
        assertTrue(quality.issues.contains("low_word_diversity"))
        assertTrue(quality.issues.contains("low_model_confidence"))
        assertTrue(quality.score in 0.0..1.0)
    }


    @Test
    fun learnedGenerationQualityUsesPromptAnchorsOnlyAsAWeakRelevanceSignal() {
        val generation = ANS100TrainableSequenceDecoder.Generation(
            text = "Нейроны обрабатывают сигналы.",
            tokens = listOf("ней", "ро", "ны", "об", "ра", "ба", "ты", "ва", "ют"),
            meanTokenConfidence = 0.42,
            stoppedAtEndToken = true,
            unknownPromptTokenCount = 0,
        )

        val matching = ANS100NeuralResponseGenerator.evaluateLearnedGeneration(
            generation, "Как работают нейроны?",
        )
        val unrelated = ANS100NeuralResponseGenerator.evaluateLearnedGeneration(
            generation, "Расскажи про океан.",
        )

        assertTrue(matching.promptAnchorCoverage > unrelated.promptAnchorCoverage)
        assertTrue(matching.score > unrelated.score)
        assertTrue(unrelated.accepted)
    }

    @Test
    fun taskCompletionAuditNoteClearlyRejectsIncompleteExecution() {
        val audit = LocalTaskCompletionAudit(
            status = LocalTaskCompletionStatus.INCOMPLETE,
            plannedStepCount = 3,
            verifiedStepCount = 1,
            missingStepIds = listOf("search"),
            failedStepIds = listOf("verify"),
            missingDependencyHandoffs = listOf("verify->fix"),
            evidenceMemoryIds = emptyList(),
        )

        val note = ANS100NeuralResponseGenerator.taskCompletionAuditNote(audit)

        assertTrue(note.contains("подтверждено 1 из 3 этапов"))
        assertTrue(note.contains("Полное решение не подтверждено"))
        assertTrue(note.contains("search"))
        assertTrue(note.contains("verify"))
    }

    @Test
    fun taskCompletionAuditNoteDistinguishesVerifiedPlanFromSemanticTruth() {
        val audit = LocalTaskCompletionAudit(
            status = LocalTaskCompletionStatus.VERIFIED_COMPLETE,
            plannedStepCount = 2,
            verifiedStepCount = 2,
            missingStepIds = emptyList(),
            failedStepIds = emptyList(),
            missingDependencyHandoffs = emptyList(),
            evidenceMemoryIds = listOf("memory-1"),
        )

        val note = ANS100NeuralResponseGenerator.taskCompletionAuditNote(audit)

        assertTrue(note.contains("подтверждены все этапы (2/2)"))
        assertTrue(note.contains("не доказывает истинность"))
    }

    @Test
    fun taskCompletionAuditNoteDoesNotInventVerificationWhenNoPlanExists() {
        val audit = LocalTaskCompletionAudit(
            status = LocalTaskCompletionStatus.NO_PLAN,
            plannedStepCount = 0,
            verifiedStepCount = 0,
            missingStepIds = emptyList(),
            failedStepIds = emptyList(),
            missingDependencyHandoffs = emptyList(),
            evidenceMemoryIds = emptyList(),
        )

        assertEquals("", ANS100NeuralResponseGenerator.taskCompletionAuditNote(audit))
    }

    @Test
    fun taskAnswerAuditNoteWarnsWhenOnlySomeStepResultsAreReflected() {
        val audit = LocalTaskAnswerAudit(
            status = LocalTaskAnswerAuditStatus.PARTIALLY_SUPPORTED,
            coverage = 0.4,
            stepCoverage = emptyList(),
            unsupportedStepIds = listOf("summary"),
        )

        val note = ANS100NeuralResponseGenerator.taskAnswerAuditNote(audit)

        assertTrue(note.contains("не всех этапов"))
        assertTrue(note.contains("summary"))
    }

    @Test
    fun taskAnswerAuditNoteDoesNotCallUnsupportedTextVerified() {
        val audit = LocalTaskAnswerAudit(
            status = LocalTaskAnswerAuditStatus.UNSUPPORTED_BY_RESULTS,
            coverage = 0.0,
            stepCoverage = emptyList(),
            unsupportedStepIds = listOf("analysis"),
        )

        val note = ANS100NeuralResponseGenerator.taskAnswerAuditNote(audit)

        assertTrue(note.contains("не найдено лексических подтверждений"))
        assertTrue(note.contains("нельзя считать подтверждённым"))
    }

    @Test
    fun taskAnswerAuditNoteDisclosesWhenAuditCannotRun() {
        val audit = LocalTaskAnswerAudit(
            status = LocalTaskAnswerAuditStatus.NO_VERIFIED_RESULTS,
            coverage = 0.0,
            stepCoverage = emptyList(),
            unsupportedStepIds = emptyList(),
        )

        assertTrue(ANS100NeuralResponseGenerator.taskAnswerAuditNote(audit)
            .contains("нет подтверждённых результатов"))
    }

}
