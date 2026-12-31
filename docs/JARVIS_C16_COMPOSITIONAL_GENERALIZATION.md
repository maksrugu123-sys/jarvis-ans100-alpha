# C16 — Compositional generalization benchmark

C16 adds a fifth controlled task family: directed-path reasoning over a small graph.

## Task

The generated prompt supplies a complete directed graph and asks whether a path of at most two edges exists from a source node to a target node. Cases include:
- a direct edge;
- a two-edge path through an intermediate node;
- a disconnected graph with edges that do not connect the requested endpoints.

The existing structured input adapter parses directed edges and the path query. The independent evidence verifier derives YES/NO from the graph; its oracle answer is not placed in the model prompt. Verified training outcomes are passed through the existing adaptive learning path.

## Train/validation separation

- The catalogue version is now v3, so persisted curriculum counters from v2 are not mixed with the new task family.
- Training uses the `train-v3-*` namespace and seeds 0–9999.
- Held-out validation uses the `validation-v3-*` namespace and seeds 10000–19999.
- Validation uses different generated node identities and graph instances from the training batch.
- The existing pre/post validation and regression tracker now includes PATH automatically because it iterates over the family enum.
- Every family retains a baseline training quota; measured weakness can receive extra cases.

## What this demonstrates — and what it does not

This is a narrow compositional generalization experiment: the system must apply a two-edge graph relation to new node names and graph instances, rather than only classify direct positive/negative evidence. The graph shapes are still generated from a small fixed catalogue, and the same three topology patterns recur. Passing this benchmark would not establish broad transfer to arbitrary unseen tasks, natural-language reasoning, or human-like intelligence.

Tests cover generated graph forms, independent oracle labels, split separation, and the expanded family catalogue. They are **AUTHORED, NOT RUN**. No Gradle build, CI run, APK, or device result is claimed.
