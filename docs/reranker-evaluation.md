# Reranker evaluation (Story 4, Task 1)

Measured on 2026-12-04 on the full OWASP corpus (144 documents, 2453 chunks).

## Method

- **Golden set:** 28 questions in [`retrieval-post/src/main/resources/eval/golden-set.json`](../retrieval-post/src/main/resources/eval/golden-set.json),
  each with the document(s) that contain the answer. The questions are phrased differently from the document titles.
- **Retrieval:** the same as the running pipeline: top-N = 20 chunks from Qdrant (`text-embedding-3-small`,
  similarity threshold 0.30).
- **Compared rankings (top-K = 5):**
  - *without reranking*: the first 5 chunks in vector-similarity order;
  - *with reranking*: the 5 chunks kept by the cross-encoder `BAAI/bge-reranker-base`
    (revision `2cfc18c9415c912f9d8155881c133215df768a70`, served by Text Embeddings Inference `cpu-1.7`).
- **Relevance:** a chunk is relevant when its `source` is one of the expected documents.
- **Metrics:** recall@5 (a relevant chunk is in the first 5) and MRR@5 (1 / rank of the first relevant chunk, 0 if none).
- **How to run it:** with the stack running,
  `docker exec edupulse-retrieval-post wget -q -O - -T 900 --post-data='' http://localhost:8080/api/eval/reranker`
  (about 5 minutes; it calls the embedding API and the reranker once per question).

## Results

| Metric (top 5)                        | Without reranking | With reranking |
|---------------------------------------|-------------------|----------------|
| recall@5                              | 0.964             | **1.000**      |
| MRR@5                                 | **0.823**         | 0.794          |
| relevant chunk among the 20 retrieved | 1.000             | 1.000          |
| added latency (average, CPU)          | –                 | 9.5 s          |
| reranker failures                     | –                 | 0 of 28        |

Per question: **5 better, 6 worse, 17 unchanged**.

- Better: the secrets-management question was not in the top 5 without reranking and reached rank 3;
  SSRF (3 → 2), OS command injection, deserialization and open redirects (2 → 1).
- Worse: password storage (2 → 5); output encoding for XSS, JWT, password reset, TLS settings and IDOR (1 → 2).

## Interpretation

- **Recall@5 improves** (0.964 → 1.000): with reranking, every question has a relevant chunk among the 5 chunks
  sent to the model. This is the criterion that matters most for the answers, because the model sees all 5 chunks.
- **MRR@5 does not improve** (0.823 → 0.794): the reranker often moves the expected document from rank 1 to rank 2.
- Likely causes:
  - `bge-reranker-base` reads at most **512 tokens**, while the chunks are about **800 tokens**, so the
    cross-encoder judges each chunk on its first two thirds only;
  - relevance is counted per document: another OWASP cheat sheet that also answers the question
    (for example the Authentication cheat sheet for a JWT question) counts as "not relevant".
- **Latency:** about 0.5 s per chunk on CPU (9.5 s for 20 chunks). Reranking 10 chunks instead of 20 halves it.

## Possible next steps (to agree with the product owner)

- Smaller chunks (≤ 512 tokens) so the cross-encoder sees the whole chunk, or a reranker with a longer input
  (for example `BAAI/bge-reranker-v2-m3`, slower on CPU).
- Top-N 10 instead of 20 to cut the added latency.
- Chunk-level relevance labels in the golden set (Story 4, Task 4) for a finer measurement.
