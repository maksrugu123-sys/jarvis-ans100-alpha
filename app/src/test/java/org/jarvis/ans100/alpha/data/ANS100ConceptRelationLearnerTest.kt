package org.jarvis.ans100.alpha.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ANS100ConceptRelationLearnerTest {
    @Test
    fun learnsOnlyExplicitSubjectRelationObjectTriples() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("Процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "ВЫПОЛНЯЕТ", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )

        val found = learner.find("ПРОЦЕССОР", "выполняет")
        assertEquals(1, found.size)
        assertEquals("инструкции", found.single().objectValue)
        assertEquals(2, found.single().support)
        assertTrue(learner.find("процессор", "хранит").isEmpty())
    }

    @Test
    fun relationSnapshotRestoresExactTriples() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )
        val restored = ANS100ConceptRelationLearner()
        restored.restoreSnapshot(learner.exportSnapshot())
        assertEquals(learner.find("процессор"), restored.find("процессор"))
        assertEquals(learner.find("память"), restored.find("память"))
    }

    @Test
    fun rejectsBlankOrOversizedRelationTraining() {
        val learner = ANS100ConceptRelationLearner()
        try {
            learner.train(listOf(ANS100ConceptRelationLearner.RelationExample(" ", "делает", "вещь")))
            throw AssertionError("blank terms must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        try {
            learner.train(List(8_193) {
                ANS100ConceptRelationLearner.RelationExample("s$it", "r", "o$it")
            })
            throw AssertionError("too many unique triples must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
    @Test
    fun extractsRelationsFromSentencesUsingKnownRelationPhrases() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )

        val extracted = learner.extractFromText(
            "Процессор выполняет команды. Память хранит файлы.",
        )

        assertEquals(2, extracted.size)
        assertTrue(extracted.contains(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "команды"),
        ))
        assertTrue(extracted.contains(
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "файлы"),
        ))
    }

    @Test
    fun contradictorySentenceIsReportedAndNotLearned() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "является", "устройством")),
        )

        val report = learner.learnFromText(
            "Процессор является программой.",
            exclusiveRelations = setOf("является"),
        )

        assertEquals(1, report.conflicts.size)
        assertEquals(listOf("устройством"), report.conflicts.single().existingObjects)
        assertEquals(listOf("программой"), report.conflicts.single().proposedObjects)
        assertTrue(report.accepted.isEmpty())
        assertEquals("устройством", learner.find("процессор", "является").single().objectValue)
    }

    @Test
    fun unknownRelationPhrasesAreNotGuessed() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )

        assertTrue(learner.extractFromText("Память сохраняет файлы.").isEmpty())
    }

    @Test
    fun multipleObjectsAreAllowedUnlessRelationIsDeclaredExclusive() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные")),
        )

        val report = learner.learnFromText("Память хранит фотографии.")

        assertTrue(report.conflicts.isEmpty())
        assertEquals(2, learner.find("память", "хранит").size)
    }

    @Test
    fun separatesTwoExplicitSubjectsAndTheirKnownRelations() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
            learner.extractFromText("Процессор выполняет инструкции и память хранит данные."),
        )
    }

    @Test
    fun addMergesSupportWithoutReplacingExistingRelations() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
        )

        learner.add(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
        )

        assertEquals(2, learner.find("память", "хранит").single().support)
        assertEquals(1, learner.find("процессор", "выполняет").single().support)
    }

    @Test
    fun explicitlyLearnedInflectionAliasesMapToCanonicalRelation() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        learner.addRelationAliases("выполняет", listOf("выполнял", "выполняют", "выполняя"))

        val extracted = learner.extractFromText(
            "Процессор выполняет команды. Процессор выполнял расчёты. Процессор выполняют тесты.",
        )

        assertEquals(3, extracted.size)
        assertTrue(extracted.all { it.relation == "выполняет" })
        assertEquals(listOf("команды", "расчеты", "тесты"), extracted.map { it.objectValue })
    }

    @Test
    fun relationAliasesSurviveSnapshotAndRejectAmbiguousAssignments() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        learner.addRelationAliases("выполняет", listOf("выполнял"))
        learner.addRelationAliases("хранит", listOf("сохраняет"))
        val restored = ANS100ConceptRelationLearner()
        restored.restoreSnapshot(learner.exportSnapshot())
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "команды")),
            restored.extractFromText("Процессор выполнял команды."),
        )
        try {
            restored.addRelationAliases("хранит", listOf("выполнял"))
            throw AssertionError("an alias cannot map to two canonical relations")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun legacyRelationSnapshotsAreRejected() {
        val bytes = java.io.ByteArrayOutputStream().also { buffer ->
            java.io.DataOutputStream(buffer).use { output ->
                output.writeInt(0x414E4352)
                output.writeInt(1)
                output.writeUTF("процессор")
                output.writeUTF("выполняет")
                output.writeUTF("инструкции")
                output.writeInt(2)
            }
        }.toByteArray()
        val legacy = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val learner = ANS100ConceptRelationLearner()
        try {
            learner.restoreSnapshot(legacy)
            throw AssertionError("legacy snapshot must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: only the current snapshot format is supported.
        }
    }

    @Test
    fun explicitlyLearnedReverseWordOrderMapsObjectRelationSubjectCorrectly() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        learner.addReverseRelationPatterns("выполняет", listOf("выполняет"))

        val extracted = learner.extractFromText("Инструкции выполняет процессор.")
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            extracted,
        )
    }

    @Test
    fun reversePatternsArePersistedAndCannotCollideWithForwardAliases() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        learner.addReverseRelationPatterns("выполняет", listOf("выполняет"))
        val restored = ANS100ConceptRelationLearner()
        restored.restoreSnapshot(learner.exportSnapshot())
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            restored.extractFromText("Инструкции выполняет процессор."),
        )
        try {
            restored.addRelationAliases("выполняет", listOf("выполняет"))
            throw AssertionError("same surface cannot have two word-order meanings")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun reverseOrderIsNotGuessedWithoutExplicitSupervision() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
        ))
        assertTrue(learner.extractFromText("Инструкции выполняет процессор.").isEmpty())
    }


    @Test
    fun explicitlyLearnedSubjectAndObjectInflectionsNormalizeToCanonicalTerms() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессора", "процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкции", "инструкциями"))

        val extracted = learner.extractFromText(
            "Процессором выполняет инструкции. Процессора выполняет инструкциями.",
        )

        assertEquals(2, extracted.size)
        assertTrue(extracted.all {
            it == ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")
        })
    }

    @Test
    fun termAliasesSurviveSnapshotAndRejectCrossCanonicalAmbiguity() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задача"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкциями"))
        val restored = ANS100ConceptRelationLearner()
        restored.restoreSnapshot(learner.exportSnapshot())

        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            restored.extractFromText("Процессором выполняет инструкциями."),
        )
        try {
            restored.addSubjectAliases("контроллер", listOf("процессором"))
            throw AssertionError("one surface form cannot map to two canonical subjects")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun termAliasesRequireCanonicalTermsInTheCorrectTripleRole() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        try {
            learner.addSubjectAliases("инструкция", listOf("инструкции"))
            throw AssertionError("object terms cannot be registered as subject canonicals")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        try {
            learner.addObjectAliases("процессор", listOf("процессором"))
            throw AssertionError("subject terms cannot be registered as object canonicals")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun replacingRelationTableClearsAliasesBoundToPreviousFacts() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкциями"))

        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкциями"),
        ))

        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкциями")),
            learner.extractFromText("Процессором выполняет инструкциями."),
        )
    }

    @Test
    fun addingCanonicalTermsCannotShadowExistingAliases() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задача"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкциями"))

        try {
            learner.add(listOf(
                ANS100ConceptRelationLearner.RelationExample("процессором", "создаёт", "ядро"),
            ))
            throw AssertionError("a new canonical subject cannot shadow a supervised alias")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        try {
            learner.add(listOf(
                ANS100ConceptRelationLearner.RelationExample("контроллер", "создаёт", "инструкциями"),
            ))
            throw AssertionError("a new canonical object cannot shadow a supervised alias")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun extractsKnownTermsFromSentencesWithModifiersAndAdverbialPhrases() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкции"))

        val extracted = learner.extractFromText(
            "Вчера новый процессор очень быстро выполняет инструкции в несколько потоков.",
        )

        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            extracted,
        )
    }

    @Test
    fun extractsKnownTermsFromModifiedReverseOrderClauses() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
        ))
        learner.addSubjectAliases("процессор", listOf("процессором"))
        learner.addObjectAliases("инструкция", listOf("инструкции", "инструкциями"))
        learner.addReverseRelationPatterns("выполняет", listOf("выполняет"))

        val extracted = learner.extractFromText(
            "Все инструкции в этом тесте выполняет современный процессор.",
        )

        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            extracted,
        )
    }

    @Test
    fun rejectsClausesContainingMultipleKnownSubjectOrObjectCandidates() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задача"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "файл"),
        ))
        learner.addObjectAliases("инструкция", listOf("инструкции"))
        learner.addObjectAliases("задача", listOf("задачи"))

        assertTrue(
            learner.extractFromText("Процессор и контроллер выполняет инструкции.").isEmpty(),
        )
        assertTrue(
            learner.extractFromText("Процессор выполняет инструкции и задачи.").isEmpty(),
        )
    }

        @Test
    fun resolvesSubjectAndObjectPronounsAcrossAdjacentSentences() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "инструкции"),
        ))

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "инструкции"),
            ),
            learner.extractFromText("Процессор выполняет инструкции. Он управляет ими."),
        )
    }

    @Test
    fun carriesSubjectAcrossMultiplePredicatesWhenTheyAgree() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "контролирует", "потоки"),
        ))

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "контролирует", "потоки"),
            ),
            learner.extractFromText(
                "Процессор выполняет инструкции и управляет вычислениями. Он контролирует потоки.",
            ),
        )
    }

    @Test
    fun doesNotGuessObjectAntecedentWhenPreviousSentenceHasDifferentObjects() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
        ))

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
            ),
            learner.extractFromText(
                "Процессор выполняет инструкции и управляет вычислениями. Он контролирует ими.",
            ).take(2),
        )
        assertTrue(
            learner.extractFromText(
                "Процессор выполняет инструкции и управляет вычислениями. Он контролирует ими.",
            ).drop(2).isEmpty(),
        )
    }

    @Test
    fun resolvesPronounToUniqueSubjectFromImmediatelyPreviousSentence() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
        ))

        val extracted = learner.extractFromText(
            "Процессор выполняет инструкции. Он управляет вычислениями.",
        )

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
            ),
            extracted,
        )
    }

    @Test
    fun doesNotResolvePronounWhenPreviousSentenceHasNoUniqueRelationSubject() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задачи"),
        ))

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
            learner.extractFromText(
                "Процессор выполняет инструкции, а память хранит данные. Он запускает задачи.",
            ),
        )
        assertTrue(
            learner.extractFromText(
                "Неизвестный объект работает. Он запускает задачи.",
            ).isEmpty(),
        )
    }

    @Test
    fun pronounResolutionDoesNotCrossAnUnrelatedSentence() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
        ))

        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            learner.extractFromText(
                "Процессор выполняет инструкции. Погода сегодня хорошая. Он управляет вычислениями.",
            ),
        )
    }

    @Test
    fun extractsTwoRelationsFromExplicitlyCoordinatedClauses() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))

        val extracted = learner.extractFromText(
            "Процессор выполняет инструкции, а память хранит данные.",
        )

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
            extracted,
        )
    }

    @Test
    fun splitsTwoClausesJoinedByAndWithoutMixingTheirTerms() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))

        val extracted = learner.extractFromText(
            "Процессор выполняет инструкции и память хранит данные.",
        )

        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
            extracted,
        )
    }

    @Test
    fun rejectsThreePredicateClausesAndUnclearBoundaries() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задачи"),
        ))

        assertTrue(
            learner.extractFromText(
                "Процессор выполняет инструкции, память хранит данные, контроллер запускает задачи.",
            ).isEmpty(),
        )
        assertTrue(
            learner.extractFromText("Процессор выполняет инструкции память хранит данные.").isEmpty(),
        )
    }

    @Test
    fun resolvesSubjectPronounAcrossTwoPreviousSentences() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "контролирует", "потоки"),
        ))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "контролирует", "потоки"),
            ),
            learner.extractFromText("Процессор выполняет инструкции. Процессор управляет вычислениями. Он контролирует потоки."),
        )
    }

    @Test
    fun doesNotGuessSubjectWhenRecentSentenceHistoryContainsDifferentEntities() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задачи"),
        ))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ),
            learner.extractFromText("Процессор выполняет инструкции. Память хранит данные. Он запускает задачи."),
        )
    }

    @Test
    fun resolvesObjectPronounOnlyWhenRecentObjectHistoryAgrees() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "обрабатывает", "инструкции"),
        ))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("процессор", "обрабатывает", "инструкции"),
            ),
            learner.extractFromText("Процессор выполняет инструкции. Процессор проверяет инструкции. Процессор обрабатывает их."),
        )
    }

    @Test
    fun doesNotReuseAntecedentsAfterAnUnrelatedSentence() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
        ))
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            learner.extractFromText("Процессор выполняет инструкции. Погода сегодня хорошая. Он управляет вычислениями."),
        )
    }

    @Test
    fun expiresAntecedentsOlderThanTheThreeSentenceWindow() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "файлы"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "фотографии"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "резервные копии"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "задачи"),
        ))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "файлы"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "фотографии"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "резервные копии"),
                ANS100ConceptRelationLearner.RelationExample("память", "хранит", "задачи"),
            ),
            learner.extractFromText(
                "Процессор выполняет инструкции. Память хранит данные. Память хранит файлы. " +
                    "Память хранит фотографии. Память хранит резервные копии. Она хранит задачи.",
            ),
        )
    }

    @Test
    fun rejectsSubjectPronounsWithMismatchedGrammaticalGender() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "управляет", "вычислениями"),
        ))
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            learner.extractFromText("Процессор выполняет инструкции. Она управляет вычислениями."),
        )
    }

    @Test
    fun resolvesSubjectPronounsWhenGenderAndNumberAgree() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессоры", "выполняют", "задачи"),
            ANS100ConceptRelationLearner.RelationExample("процессоры", "контролируют", "потоки"),
        ))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессоры", "выполняют", "задачи"),
                ANS100ConceptRelationLearner.RelationExample("процессоры", "контролируют", "потоки"),
            ),
            learner.extractFromText(
                "Процессоры выполняют задачи. Процессоры контролируют потоки. Они выполняют задачи.",
            ).distinct(),
        )
    }

    @Test
    fun rejectsObjectPronounWithIncompatibleNumber() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкции"),
        ))
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")),
            learner.extractFromText("Процессор выполняет инструкции. Процессор проверяет его."),
        )
    }

    @Test
    fun rejectsPronounResolutionForGrammaticallyAmbiguousAntecedent() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "система"),
            ANS100ConceptRelationLearner.RelationExample("память", "использует", "ресурсы"),
        ))
        learner.addObjectAliases("система", listOf("систему"))
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("память", "хранит", "система")),
            learner.extractFromText("Память хранит систему. Она использует ресурсы."),
        )
    }

    @Test
    fun learnsUniqueMasculineAndFeminineTermFormsFromAcceptedExamples() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("система", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("система", "обрабатывает", "данные"),
        ))
        val firstObservation = listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию"),
            ANS100ConceptRelationLearner.RelationExample("системы", "хранит", "данные"),
        )
        val secondObservation = listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "проверяет", "инструкцию"),
            ANS100ConceptRelationLearner.RelationExample("системы", "обрабатывает", "данные"),
        )
        assertEquals(0, learner.learnTermAliasesFromExamples(firstObservation))
        assertEquals(3, learner.learnTermAliasesFromExamples(secondObservation))
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            learner.extractFromText("Процессором выполняет инструкцию."),
        )
    }

    @Test
    fun blocksAnObservedFormIfItBecomesAnotherCanonicalEntity() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкция"),
        ))
        val observation = listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию"),
        )
        assertEquals(0, learner.learnTermAliasesFromExamples(observation))
        learner.add(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "обрабатывает", "данные"),
        ))
        assertEquals(0, learner.learnTermAliasesFromExamples(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "проверяет", "инструкцию"),
        )))
        assertEquals(
            listOf(
                ANS100ConceptRelationLearner.RelationExample("процессором", "обрабатывает", "данные"),
            ),
            learner.extractFromText("Процессором обрабатывает данные."),
        )
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию")),
            learner.extractFromText("Процессором выполняет инструкцию."),
        )
    }

    @Test
    fun learnedTermFormsSurviveSnapshotRoundTrip() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция"),
            ANS100ConceptRelationLearner.RelationExample("процессор", "проверяет", "инструкция"),
        ))
        learner.learnTermAliasesFromExamples(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию"),
        ))
        learner.learnTermAliasesFromExamples(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессором", "проверяет", "инструкцию"),
        ))
        val restored = ANS100ConceptRelationLearner()
        restored.restoreSnapshot(learner.exportSnapshot())
        assertEquals(
            listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")),
            restored.extractFromText("Процессором выполняет инструкцию."),
        )
    }

    @Test
    fun repeatedExamplesInsideOneBatchDoNotCountAsIndependentConfirmations() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкция")))
        val repeated = List(5) { ANS100ConceptRelationLearner.RelationExample("процессором", "выполняет", "инструкцию") }
        assertEquals(0, learner.learnTermAliasesFromExamples(repeated))
        assertEquals(emptyList<ANS100ConceptRelationLearner.RelationExample>(), learner.extractFromText("Процессором выполняет инструкцию."))
    }

    @Test
    fun discoversRelationBetweenTwoKnownEntitiesWithoutAutomaticallyLearningIt() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = learner.discoverRelationCandidates("Процессор контролирует память. Процессор контролирует память эффективно.").single()
        assertEquals("процессор", candidate.subject)
        assertEquals("контролирует", candidate.relation)
        assertEquals("память", candidate.objectValue)
        assertTrue(!candidate.alreadyKnown)
        assertTrue(learner.find("процессор", "контролирует").isEmpty())
        assertTrue(learner.confirmDiscoveredRelation(candidate))
        assertEquals("память", learner.find("процессор", "контролирует").single().objectValue)
        assertTrue(!learner.confirmDiscoveredRelation(candidate))
    }

    @Test
    fun relationDiscoveryRejectsSentencesWithMoreThanTwoKnownEntityMentions() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("контроллер", "запускает", "задачи"),
        ))
        assertTrue(learner.discoverRelationCandidates(
            "Процессор контролирует память через контроллер.",
        ).isEmpty())
    }

    @Test
    fun relationCandidateConfirmationRejectsChangedOrUnverifiedEvidence() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = learner.discoverRelationCandidates("Процессор контролирует память.").single()
        try {
            learner.confirmDiscoveredRelation(candidate.copy(objectValue = "инструкции"))
            throw AssertionError("candidate must be revalidated against its evidence")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun relationDiscoveryRequiresTwoDistinctEvidenceSentencesAndRejectsConflicts() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val single = learner.discoverRelationCandidates(
            "Процессор контролирует память.",
        ).single()
        assertEquals(1, single.supportCount)
        assertTrue(!single.isConfirmable)

        val repeated = learner.discoverRelationCandidates(
            "Процессор контролирует память. Процессор контролирует память.",
        ).single()
        assertEquals(1, repeated.supportCount)
        assertTrue(!repeated.isConfirmable)

        val supported = learner.discoverRelationCandidates(
            "Процессор контролирует память. Процессор контролирует память эффективно.",
        ).single()
        assertEquals(2, supported.supportCount)
        assertTrue(supported.isConfirmable)
    }

    @Test
    fun relationDiscoveryMarksCompetingObjectsAsConflicts() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
            ANS100ConceptRelationLearner.RelationExample("диск", "сохраняет", "файлы"),
        ))
        val candidates = learner.discoverRelationCandidates(
            "Процессор контролирует память. Процессор контролирует диск.",
        )
        assertEquals(2, candidates.size)
        assertTrue(candidates.all { it.conflictingObjects.isNotEmpty() && !it.isConfirmable })
    }

    @Test
    fun relationConfirmationRequiresDistinctIndependentSentenceEvidence() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = learner.discoverRelationCandidates(
            "Процессор контролирует память. Процессор контролирует память.",
        ).single()
        try {
            learner.confirmDiscoveredRelation(candidate)
            throw AssertionError("duplicate sentence evidence must not confirm a fact")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    @Test
    fun confirmedRelationProvenanceSurvivesSnapshotRoundTrip() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = learner.discoverRelationCandidates("Процессор контролирует память. Процессор контролирует память эффективно.").single()
        assertTrue(learner.confirmDiscoveredRelation(candidate))
        val restored = ANS100ConceptRelationLearner().also { it.restoreSnapshot(learner.exportSnapshot()) }
        val record = restored.provenanceFor("процессор", "контролирует", "память")
        assertEquals("DISCOVERED_FROM_TEXT", record?.source)
        assertEquals("CONFIRMED", record?.decision)
        assertEquals(2, record?.evidenceSentences?.size)
    }

    @Test
    fun rejectedDiscoveryIsAuditableWithoutBecomingKnowledge() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции"),
            ANS100ConceptRelationLearner.RelationExample("память", "хранит", "данные"),
        ))
        val candidate = learner.discoverRelationCandidates("Процессор контролирует память.").single()
        assertTrue(learner.recordRejectedDiscovery(candidate, "insufficient evidence"))
        assertTrue(learner.find("процессор", "контролирует").isEmpty())
        val restored = ANS100ConceptRelationLearner().also { it.restoreSnapshot(learner.exportSnapshot()) }
        assertEquals("REJECTED: insufficient evidence", restored.rejectedDiscoveryRecords().single().decision)
    }
    @Test
    fun mergedTrainingExamplesUpdateRelationProvenanceSource() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")))
        learner.add(listOf(ANS100ConceptRelationLearner.RelationExample("процессор", "выполняет", "инструкции")))
        assertEquals("TRAINING_DATA_MERGE", learner.provenanceFor("процессор", "выполняет", "инструкции")?.source)
    }
    @Test
    fun reviewMarksExistingFactDisputedAndResolutionKeepsBothFactsAuditable() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт а"),
        ))
        val conflicts = learner.reviewStoredRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт б")),
            setOf("страна"),
        )
        assertEquals(1, conflicts.size)
        assertEquals("DISPUTED", learner.provenanceFor("столица", "страна", "факт а")?.reviewStatus)
        learner.add(listOf(ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт б")))
        assertTrue(learner.resolveRelationReview("столица", "страна", "факт б", "new evidence reviewed"))
        assertEquals("CONFIRMED", learner.provenanceFor("столица", "страна", "факт б")?.reviewStatus)
        assertEquals("SUPERSEDED", learner.provenanceFor("столица", "страна", "факт а")?.reviewStatus)
        assertEquals(listOf("факт б"), learner.find("столица", "страна").map { it.objectValue })
        val restored = ANS100ConceptRelationLearner().also { it.restoreSnapshot(learner.exportSnapshot()) }
        assertEquals("SUPERSEDED", restored.provenanceFor("столица", "страна", "факт а")?.reviewStatus)
    }

    @Test
    fun polarityExtractionRecognizesNarrowRussianNegation() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(
            ANS100ConceptRelationLearner.RelationExample("процессор", "имеет статус", "активен"),
            ANS100ConceptRelationLearner.RelationExample("сервер", "является", "доступным"),
        ))

        val russian = learner.extractWithPolarityFromText("Процессор не имеет статус активен.")
        assertEquals(1, russian.size)
        assertTrue(russian.single().denied)

        val positive = learner.extractWithPolarityFromText("Процессор имеет статус активен.")
        assertEquals(1, positive.size)
        assertTrue(!positive.single().denied)
    }

    @Test
    fun currentRelationSnapshotRejectsEveryLegacyVersion() {
        val learner = ANS100ConceptRelationLearner()
        val legacyMagics = listOf(0x414E4351, 0x414E4352, 0x414E4353, 0x414E4354, 0x414E4355, 0x414E4356)
        legacyMagics.forEach { magic ->
            val bytes = java.io.ByteArrayOutputStream().also { out ->
                java.io.DataOutputStream(out).use { it.writeInt(magic) }
            }.toByteArray()
            val encoded = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            var rejected = false
            try { learner.restoreSnapshot(encoded) } catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
        }
    }

    @Test
    fun disputedFactsHaveZeroHeuristicConfidenceUntilExplicitlyResolved() {
        val learner = ANS100ConceptRelationLearner()
        learner.train(listOf(ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт а")))
        assertTrue((learner.relationConfidence("столица", "страна", "факт а") ?: 0.0) > 0.0)
        learner.reviewStoredRelations(
            listOf(ANS100ConceptRelationLearner.RelationExample("столица", "страна", "факт б")),
            setOf("страна"),
        )
        assertEquals(0.0, learner.relationConfidence("столица", "страна", "факт а") ?: -1.0, 0.0001)
    }

}