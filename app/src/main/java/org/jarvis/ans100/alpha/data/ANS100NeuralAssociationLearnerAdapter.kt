package org.jarvis.ans100.alpha.data

/**
 * Bridges trusted association feedback from the shared learning cycle to the
 * SQLite-backed neural association eligibility/weight transaction.
 *
 * Experience fields are deliberately structured: input=turn ID,
 * expectedOutcome=candidate ID, observedOutcome=the stable feedback event ID.
 */
class ANS100NeuralAssociationLearnerAdapter(
    private val applyFeedback: (
        turnId: String,
        candidateId: String,
        feedbackId: String,
        reward: Double,
        source: ANS100CandidateFeedbackLearner.FeedbackSource,
    ) -> Int,
) : ANS100AdaptiveLearningCycle.Learner {
    override val domain = ANS100AdaptiveLearningCycle.TaskDomain.CONCEPT_ASSOCIATION

    override fun learn(
        experience: ANS100AdaptiveLearningCycle.Experience,
    ): ANS100AdaptiveLearningCycle.LearningResult {
        require(experience.domain == domain)
        val source = when (experience.source) {
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION ->
                ANS100CandidateFeedbackLearner.FeedbackSource.EXPLICIT_USER
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME ->
                ANS100CandidateFeedbackLearner.FeedbackSource.VERIFIED_EXTERNAL_OUTCOME
            ANS100AdaptiveLearningCycle.EvidenceSource.CONTROLLED_BENCHMARK ->
                return ANS100AdaptiveLearningCycle.LearningResult(
                    false,
                    "Контрольные метки не обучают рабочую ассоциативную сеть.",
                )
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            ANS100AdaptiveLearningCycle.EvidenceSource.IMPLICIT_BEHAVIOR ->
                return ANS100AdaptiveLearningCycle.LearningResult(
                    false,
                    "Самогенерация и неявное поведение не являются обучающей обратной связью.",
                )
        }
        require(experience.input.matches(ID_PATTERN)) { "invalid association turn ID" }
        require(experience.expectedOutcome.matches(CANDIDATE_PATTERN)) { "invalid association candidate ID" }
        require(experience.observedOutcome.matches(ID_PATTERN)) { "invalid association feedback ID" }
        val updated = applyFeedback(
            experience.input,
            experience.expectedOutcome,
            experience.observedOutcome,
            experience.reward,
            source,
        )
        return ANS100AdaptiveLearningCycle.LearningResult(
            applied = updated > 0,
            detail = if (updated > 0) {
                "Ассоциативная сеть обновила синапсов: $updated."
            } else {
                "Оценка обработана, но пригодных нейронных следов для обновления нет.",
            },
        )
    }

    companion object {
        private val ID_PATTERN = Regex("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$")
        private val CANDIDATE_PATTERN = Regex("^neural-association:[a-f0-9]{32}$")
    }
}
