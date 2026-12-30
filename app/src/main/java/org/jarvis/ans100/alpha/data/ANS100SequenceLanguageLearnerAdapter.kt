package org.jarvis.ans100.alpha.data

/**
 * Connects the shared adaptive cycle to the durable ANS recurrent text decoder.
 * Only explicit corrections and verified outcomes are supported by the decoder.
 */
class ANS100SequenceLanguageLearnerAdapter(
    private val module: ANS100TrainableLanguageModule,
) : ANS100AdaptiveLearningCycle.Learner {
    override val domain = ANS100AdaptiveLearningCycle.TaskDomain.LANGUAGE

    override fun learn(
        experience: ANS100AdaptiveLearningCycle.Experience,
    ): ANS100AdaptiveLearningCycle.LearningResult {
        val source = when (experience.source) {
            ANS100AdaptiveLearningCycle.EvidenceSource.EXPLICIT_USER_CORRECTION ->
                ANS100SequenceFeedbackTrainer.Source.EXPLICIT_USER_CORRECTION
            ANS100AdaptiveLearningCycle.EvidenceSource.VERIFIED_EXTERNAL_OUTCOME ->
                ANS100SequenceFeedbackTrainer.Source.VERIFIED_EXTERNAL_OUTCOME
            ANS100AdaptiveLearningCycle.EvidenceSource.CONTROLLED_BENCHMARK ->
                return ANS100AdaptiveLearningCycle.LearningResult(
                    false,
                    "Декодер пока не принимает benchmark-метки через этот адаптер.",
                )
            ANS100AdaptiveLearningCycle.EvidenceSource.MODEL_GENERATED,
            ANS100AdaptiveLearningCycle.EvidenceSource.IMPLICIT_BEHAVIOR ->
                return ANS100AdaptiveLearningCycle.LearningResult(
                    false,
                    "Самогенерируемый текст и неявное поведение не являются обучающей разметкой.",
                )
        }
        val report = module.applyFeedback(
            ANS100SequenceFeedbackTrainer.Feedback(
                prompt = experience.input,
                correctedContinuation = experience.expectedOutcome,
                source = source,
            ),
        )
        return if (report == null) {
            ANS100AdaptiveLearningCycle.LearningResult(
                false,
                "Обучение не применено: декодер не обучен или обратная связь отклонена.",
            )
        } else {
            ANS100AdaptiveLearningCycle.LearningResult(
                true,
                "ANS-декодер обновлён на проверенном опыте (" + report.examplesSeen + " примеров).",
            )
        }
    }
}
