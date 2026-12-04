# Reranker evaluation (Story 4, Task 1)

Measured on 2026-12-04 on the full OWASP corpus (144 documents, 2453 chunks).

## Method

- **Golden set:** 28 questions in [`retrieval-post/src/main/resources/eval/golden-set.json`](../retrieval-post/src/main/resources/eval/golden-set.json),
  each with the document(s) that contain the answer. The questions are phrased differently from the document titles.
- **Retrieval:** the same as the running pipeline: chunks from Qdrant (`text-embedding-3-small`, similarity
  threshold 0.30), best first.
- **Compared rankings (top-K = 5):**
  - *without reranking*: the first 5 chunks in vector-similarity order;
  - *with reranking*: the first top-N chunks are scored by the cross-encoder `BAAI/bge-reranker-base`
    (revision `2cfc18c9415c912f9d8155881c133215df768a70`, served by Text Embeddings Inference `cpu-1.7`)
    and the best 5 are kept. Two values of top-N were measured: 20 and 10.
- **Relevance:** a chunk is relevant when its `source` is one of the expected documents.
- **Metrics:** recall@5 (a relevant chunk is in the first 5) and MRR@5 (1 / rank of the first relevant chunk, 0 if none).
- **How to run it:** with the stack running,
  `docker exec edupulse-retrieval-post wget -q -O - -T 900 --post-data='' http://localhost:8080/api/eval/reranker`
  (it uses the configured top-N; about 3 minutes with top-N 10).

## Results

| Metric (top 5)                     | Without reranking | Reranking top-N 20 | **Reranking top-N 10 (chosen)** |
|------------------------------------|-------------------|--------------------|---------------------------------|
| recall@5                           | 0.964             | 1.000              | **1.000**                       |
| MRR@5                              | 0.823             | 0.794              | **0.890**                       |
| per question: better / worse / same| –                 | 5 / 6 / 17         | **7 / 3 / 18**                  |
| added latency (average, CPU)       | –                 | 9.5 s              | **5.3 s**                       |
| reranker failures                  | –                 | 0 of 28            | 0 of 28                         |

In every case the relevant document was already among the first 6 chunks of the vector search.

## Decision: top-N = 10

With top-N 10 the reranker **improves both metrics** over the vector-search order (recall@5 0.964 → 1.000,
MRR@5 0.823 → 0.890) and takes about half the time of top-N 20. With top-N 20, MRR@5 dropped to 0.794: the
extra candidates (ranks 11–20) sometimes outscored the right chunk. A likely reason is that
`bge-reranker-base` reads at most **512 tokens**, while the chunks are about **800 tokens**, so it judges each
chunk on its first two thirds only.

With top-N 10:
- improved: secrets management (not in the top 5 → rank 3), SQL injection (5 → 4), SSRF, OS command
  injection, deserialization, open redirects and HSTS (2 or 3 → 1);
- worse: password storage (2 → 3), TLS settings and IDOR (1 → 2).

The value is set by `RERANK_TOP_N` in `.env` (default 10). The template's example of 20 remains available.

## End-to-end response time (through the gateway)

| Configuration                                              | Typical question |
|------------------------------------------------------------|------------------|
| Reranking 20 chunks, neighbor lookups one after another    | 17–31 s          |
| **Reranking 10 chunks, neighbor lookups in parallel**      | **9–11 s**       |

Time per step after the change: vector search about 2 s, reranking about 4.5 s, stitching about 0.3 s,
answer generation by gpt-4o-mini about 5 s. The reranker runs on CPU; a GPU would remove most of its time.

## Possible next steps (to agree with the product owner)

- Smaller chunks (≤ 512 tokens) so the cross-encoder sees the whole chunk, or a reranker with a longer input
  (for example `BAAI/bge-reranker-v2-m3`, slower on CPU).
- Chunk-level relevance labels in the golden set (Story 4, Task 4) for a finer measurement.
