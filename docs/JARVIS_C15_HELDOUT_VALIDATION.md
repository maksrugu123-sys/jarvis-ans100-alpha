# C15 — Held-out validation and regression-aware curriculum

C15 adds a generated validation split to the Android controlled-training flow.

## What changed

- Training cases use seeds 0–9999 and the `train-v2-*` ID namespace.
- Validation cases use seeds 10000–19999 and the separate `validation-v2-*` namespace. Their generated entity names and prompts therefore do not overlap the training split.
- Each batch runs the same validation catalogue before and after training. The oracle is registered independently from the response engine and derives expected labels from the structured facts.
- Per-family reports count only strictly parsed canonical outputs. A missing, malformed, or failed generation is not counted as a verified validation observation.
- Validation is complete only when all four families have all eight expected observations in both pre- and post-training runs. Otherwise the curriculum cursor and validation statistics are not advanced.
- The adaptive weakness statistics are now accumulated from the post-training held-out validation results, not from training-set accuracy. They are stored under separate validation-prefixed preference keys; older C14 training counters are not mixed into them.
- The regression tracker compares per-family exact-match rates. It marks a result conclusive only with at least four verified observations on both sides and flags a decline of 20 percentage points or more. Baseline quotas for every family remain in place on later batches.

## Limits

This is validation on generated, synthetic, structured relation tasks. It is not evidence of general reasoning, broad language understanding, or competence on arbitrary user tasks. Reusing the same validation cases before and after training makes the comparison paired and controlled, but it does not measure generalization to every possible task; repeated exposure across batches can also make the validation catalogue familiar over time. The pre/post difference can reflect the combined configured pipeline, not solely the sequence decoder.

Kotlin tests have been added for split separation, per-family reporting, incomplete validation, improvement and regression classification. They are **AUTHORED, NOT RUN**. No Gradle build, CI run, APK, or device result is claimed.
