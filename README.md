# EduPulse AI – Web Security Compliance Assistant

Multi-tenant compliance & audit assistant built on an Advanced RAG pipeline, focused on
web application security. It ingests official OWASP guidance and lets users ask questions
in natural language, check internal security policies against OWASP standards (gap analysis)
and get answers with exact source citations.

**Current scope: Epic 1 – RAG (deadline December 7).** Multi-tenancy and gap analysis are part
of the full project vision and come in later epics.

## Document topic: OWASP web application security

Knowledge base built only from credible, official sources:

- **OWASP Top 10** (2021, 2025) – the most critical web application security risks
- **OWASP ASVS** (Application Security Verification Standard) – detailed security requirements
- **OWASP Cheat Sheet Series** – practical prevention guidance
- **MITRE CWE** – common weakness definitions referenced by OWASP

New editions of these documents are ingested as new versions, without duplicating existing content.

Example questions:
- "How do I prevent SQL injection in a Spring Boot application?"
- "What changed in Broken Access Control between Top 10 2021 and 2025?"
- "Which ASVS requirements does our internal password policy not cover?"

## Tech stack

- Java 21, Spring Boot 4.0.7, Spring Cloud 2025.1.2
- Spring AI 2.0.0 (ChatClient, VectorStore, RetrievalAugmentationAdvisor)
- Qdrant 1.17 – vector store, accessed via gRPC (used instead of pgvector, as agreed in the lab)
- PostgreSQL 16 – relational data (planned: ingestion manifest, document versions)
- OpenAI – gpt-4o-mini (chat), text-embedding-3-small (embeddings)
- Cross-encoder reranker `BAAI/bge-reranker-base` (pinned revision), served on CPU by Hugging Face
  Text Embeddings Inference
- Docker & Docker Compose, Maven multi-module build

## Architecture

One microservice per story, following the course template:

| Module           | Story                          | Status      |
|------------------|--------------------------------|-------------|
| `ingest-static`  | 1 – Static ingestion           | PDF ingestion + checksum updates |
| `ingest-dynamic` | 2 – Dynamic ingestion          | internet sources + versioning (S2-T1/T2) |
| `retrieval-pre`  | 3 – Pre-retrieval pipeline     | Tasks 1, 2 done |
| `retrieval-post` | 4 – Post-retrieval & grounding | Tasks 1, 2 done (Task 3 covered as a bonus) |
| `eureka-server`  | Infrastructure (discovery)     | running, all services registered |
| `api-gateway`    | Infrastructure (port 8080)     | running, the only public entry point |
| `reranker`       | Infrastructure for Story 4     | cross-encoder container, internal only |

How a question is answered:

```
question → retrieval-pre: normalize (S3-T2) → validate filter (S3-T1) → Qdrant top 20 (threshold 0.30)
         → retrieval-post (through Eureka): rerank the first 10 → 5 (S4-T1) → neighbor stitching (S4-T2)
         → citation headers [source, version, page] → gpt-4o-mini answers only from this context
```

If `retrieval-post` or the reranker is unavailable, the original vector-search order is kept, so a
question still gets an answer.

Only the gateway (port 8080) is public. The services have no published port and are reached through
the gateway as `http://localhost:8080/<service-name>/...` (routes come from Eureka). Qdrant, PostgreSQL
and the Eureka dashboard are bound to localhost only. Eureka starts first; every service waits for it
to be healthy and then registers by name. The shared chunk metadata contract is in
[docs/metadata-schema.md](docs/metadata-schema.md).

## Getting started

1. Clone the repository.
2. Copy `.env.example` to `.env` and fill in `LLM_API_KEY`, `POSTGRES_PASSWORD` and `QDRANT_API_KEY`
   (never commit `.env`). Compose refuses to start if a required value is empty.
3. Start everything:
   ```bash
   docker compose up --build -d
   docker compose ps
   ```
   The Eureka dashboard at http://localhost:8761 lists the registered services.
   On the first start the `reranker` container downloads its model (about 1.1 GB) into the
   `reranker-models` volume. If it stays unhealthy after the download, run `docker compose restart reranker`.
   Until it is ready, questions are still answered, without reranking.
4. Ingest documents (static PDFs and/or remote sources). See
   [Ingestion](#ingestion) and [End-to-end test](#end-to-end-test-ingest--ask--answer).
5. Ask a question through the gateway:
   ```bash
   curl.exe -X POST -H "Content-Type: text/plain" --data "How do I prevent SQL injection?" http://localhost:8080/retrieval-pre/api/compliance/ask
   ```
   With no documents ingested yet, the expected answer is "I don't know".
   On Windows PowerShell, use `curl.exe` instead of `curl`.

## Ingestion

### Static PDFs (`ingest-static`)

`ingest-static` creates the Qdrant collection `edupulse_rag` when its container starts
(`initialize-schema: true`). It is the only service that does this.

Ingest one PDF through the gateway:

```bash
curl.exe -X POST "http://localhost:8080/ingest-static/api/ingest?file=owasp/top10/owasp-top10-2021.pdf"
```

The whole corpus (144 documents, about 2.5 minutes) takes longer than the gateway's 60-second timeout,
so run it inside the container:

```bash
docker exec edupulse-ingest-static wget -q -O - -T 3600 --post-data='' http://localhost:8080/api/ingest
```

Startup stays idle unless `APP_INGEST_ON_STARTUP=true`, so a restart does not re-embed the corpus.
Unchanged files (same SHA-256 in the Postgres manifest) are skipped. Changed files are replaced
atomically. Each result has `status`: `CREATED`, `UPDATED` or `SKIPPED`. An unknown file, a non-PDF,
an empty PDF, or a path outside `resources/` returns `400`.

### Remote sources (`ingest-dynamic`)

```bash
curl.exe -X POST "http://localhost:8080/ingest-dynamic/api/ingest"
```

- Empty body: uses the demo sources from `application.yaml` (web page, remote PDF, repo markdown).
- JSON body: `{ "sources": [ { "type": "WEB_PAGE"|"REMOTE_PDF"|"REPO_DOCS", "url": "...", "docId": "...", "name": "...", "version": 2 } ] }`
- Optional `?version=N` sets an explicit next version for sources that do not carry their own `version`.
- Same logical `doc_id` keeps older chunks and marks them `is_latest = "false"`; the new edition is
  `is_latest = "true"`. Unchanged content (same checksum) is `SKIPPED`.
- HTML boilerplate (nav/footer/scripts) is removed. Each chunk stores `source_url` and `fetched_at`.
- One failed source is marked `FAILED` in the report and does not stop the rest of the batch.
- Domains outside `INGEST_ALLOWED_DOMAINS` or payloads larger than `INGEST_MAX_SIZE_MB` are rejected.

## End-to-end test (ingest → ask → answer)

With the stack running (`docker compose up --build -d` and Eureka showing the services):

1. Ingest a static PDF (or the full corpus via `docker exec` as above):
   ```bash
   curl.exe -X POST "http://localhost:8080/ingest-static/api/ingest?file=owasp/top10/owasp-top10-2021.pdf"
   ```
2. Ingest a remote source (optional; creates or bumps a versioned `doc_id`):
   ```bash
   curl.exe -X POST "http://localhost:8080/ingest-dynamic/api/ingest"
   ```
3. Ask without a version — retrieval defaults to `is_latest == "true"`:
   ```bash
   curl.exe -X POST -H "Content-Type: text/plain" --data "How do I prevent SQL injection?" "http://localhost:8080/retrieval-pre/api/compliance/ask"
   ```
   Expect an answer grounded in the ingested context, with citation headers like
   `[source:..., version:..., page:...]`.
4. Ask an older edition explicitly (after a second dynamic ingest of the same `doc_id`):
   ```bash
   curl.exe -X POST -H "Content-Type: text/plain" --data "What is broken access control?" "http://localhost:8080/retrieval-pre/api/compliance/ask?version=1"
   ```
   Or with a filter: `?filter=doc_id == 'owasp-top10' AND version == 1`.
5. Out-of-scope questions should answer "I don't know".

Automated checks: `./mvnw test`. Gateway smoke tests:
[postman/retrieval-pre.postman_collection.json](postman/retrieval-pre.postman_collection.json).

## API – retrieval-pre

`POST /retrieval-pre/api/compliance/ask` (through the gateway) – body: the question (plain text);
optional `filter`, `version` and `threshold` URL parameters.

- By default the search includes `is_latest == "true"` so only the newest edition of each document is used.
- `?version=N` selects that edition explicitly (and turns off the default latest filter).
- `threshold`: similarity threshold (0.0 – 1.0) for this request only, e.g. `?threshold=0.5`. Without it the
  configured value is used (`SIMILARITY_THRESHOLD`, 0.30). A value outside 0–1 or not a number returns `400`.
- Allowed filter fields: `doc_id`, `source`, `version`, `is_latest`, `page`
- Operators: `==`, `!=`, `in`, `>`, `>=`, `<`, `<=`, combined with `AND` / `OR` (or `&&` / `||`)
- Example: `?filter=source == 'owasp-top10-2021.pdf' AND page > 3`
- Prefer the words `AND` / `OR`: the gateway's web server rejects an unencoded `|`, so `||` only works
  when it is URL-encoded (`%7C%7C`).
- An invalid filter returns `400` with the reason and the list of valid fields.
- Before the search, the question is normalized: polite prefixes ("please", "can you tell me", ...)
  and trailing question marks are removed. The original and the normalized question are logged.

## API – retrieval-post

- `POST /api/postprocess` – called by `retrieval-pre` with the question and the retrieved chunks; returns the
  chunks to use and the steps applied (`rerank` or `rerank-skipped`, then `stitch`).
  - **Reranking (S4-T1):** the first 10 retrieved chunks (`RERANK_TOP_N`) are scored by the cross-encoder and
    the best 5 are kept. Added latency on CPU: about 4–5 s. 10 was chosen over 20 after measuring both
    (better MRR, half the time).
  - **Neighbor stitching (S4-T2):** each kept chunk is joined with the chunks before and after it in the same
    document version (`doc_id` + `version` + `chunk_index`), the overlap text is removed, and all passages stay
    within a 6000-token budget.
- `POST /api/eval/reranker` – runs the reranker evaluation on the golden set
  (`src/main/resources/eval/golden-set.json`). Results: [docs/reranker-evaluation.md](docs/reranker-evaluation.md).

## Testing

- Unit and HTTP tests: `./mvnw test`
- Postman collection (runs through the gateway): [postman/retrieval-pre.postman_collection.json](postman/retrieval-pre.postman_collection.json)
- Reranker evaluation (about 5 minutes, with the full corpus ingested):
  ```bash
  docker exec edupulse-retrieval-post wget -q -O - -T 900 --post-data='' http://localhost:8080/api/eval/reranker
  ```


## Team

| Member               | Epic 1 (RAG) responsibilities                            |
|----------------------|----------------------------------------------------------|
| Rautoiu Marco Andrei | Story 1 & 2 (tasks 1, 2) – static and dynamic ingestion  |
| Nica Maria Cristina  | Story 3 & 4 (tasks 1, 2) – pre- and post-retrieval       |

## Progress log

| Date       | Done | Issues / decisions |
|------------|------|--------------------|
| 2026-11-16 | Repository setup, README, Docker Compose with Qdrant + PostgreSQL, first RAG service with an `/ask` endpoint and source citations. | Topic chosen: OWASP. Qdrant chosen instead of pgvector (gRPC). |
| 2026-11-20 | Restructured to the course template: parent POM, Spring Boot 4 / Spring AI 2, `retrieval-pre` and `retrieval-post` modules, shared Dockerfile, compose and `.env` aligned (localhost-only ports). Shared metadata schema. **S3-T1 safe metadata filtering done** (whitelist, 400 with valid fields, AND/OR, 20 tests, Postman collection). | Qdrant upgraded to 1.17 to match the Spring AI 2.0 client. The OpenAI base URL needs the `/v1` suffix in Spring AI 2.0. Spring AI's Qdrant filters don't support booleans, so `is_latest` is stored as a string. Web sources use a logical `doc_id`, so new OWASP editions become versions of one document. |
| 2026-11-22 | Collected official OWASP Top 10 2021 and 2025, ASVS 5.0.0, the Cheat Sheet Series, and the CWE Top 25 (2025) into `resources/owasp`. | Top 10 and the cheat sheets have no official PDF, so those files render the official Markdown. ASVS is the release PDF. The full CWE PDF is about 50 MB, so the corpus uses the official Top 25 view. Provenance is in `resources/owasp/SOURCES.txt`. |
| 2026-11-22 | Added the `ingest-static` skeleton on the shared Dockerfile. It is the only service with `initialize-schema: true`, and `./resources` is mounted read-only. | Retrieval services wait for this container so they do not race to create the Qdrant collection. |
| 2026-11-22 | **S1-T1 PDF ingestion done**: token chunks with overlap, stable `doc_id`, metadata contract (`page_number` renamed to `page`, `is_latest` stored as `"true"`/`"false"`), deterministic point ids, 13 tests. | Spring AI 2.0.0 `TokenTextSplitter` has no overlap setting, so overlap uses the same cl100k tokenizer. |
| 2026-11-22 | Filter fix found with the Postman collection: `\|\|` and `[ ]` in filters now work. | Tomcat rejected these unencoded characters (RFC 7230) before the request reached the app; fixed with `server.tomcat.relaxed-query-chars`. |
| 2026-11-23 | End-to-end test on real data: ingestion → question → answer with citations. Similarity threshold set to 0.30. Query normalization added to `retrieval-pre`. | The template's 0.70 rejected every relevant question. Measured with `text-embedding-3-small`: OWASP questions score 0.42–0.62, unrelated questions 0.07–0.14. |
| 2026-11-28 | **S3-T2 query normalization done**: 18-case table, idempotence check, ReDoS test (adversarial inputs under 500 ms), original query in the logs, edge cases. 51 new tests (71 in `retrieval-pre`). | Queries above 2000 characters are not normalized, which bounds the regex work per request. |
| 2026-11-28 | Threshold check on the running stack: **10 out-of-scope questions, all refused** with "I don't know" (highest score 0.18); OWASP questions answered with citations (top scores 0.53–0.62). All 84 automated tests and the 11 Postman requests pass. | Supports the 0.30 threshold: it sits between the highest unrelated score (0.18) and the lowest relevant score (0.42). |
| 2026-11-28 | Citation headers now include the document version: `[source:..., version:..., page:...]`, with 2 tests. With this, **S4-T3 citations and grounding** (not required for teams of two) is covered: headers, context-only prompt, "I don't know" below the threshold, threshold justified with data. | Missing metadata is shown as `unknown` instead of failing the request. |
| 2026-11-28 | Added the **Eureka service registry** (`eureka-server`, dashboard on localhost:8761 only). `ingest-static`, `retrieval-pre` and `retrieval-post` register in it and start only after it is healthy. 87 automated tests pass. | Next: `api-gateway` on port 8080, after which the temporary ports 8081 and 8082 are removed. |
| 2026-11-28 | Added the **API gateway** (`api-gateway`, Spring Cloud Gateway with Eureka routing). It is now the only public port (8080); the temporary service ports 8081 and 8082 were removed. The Postman collection runs through the gateway (11/11). 91 automated tests pass. | Postman sends filters partly encoded, and the gateway encoded them a second time. A gateway filter now re-encodes the query consistently. An unencoded `\|` is rejected by the gateway's web server, so filters use the words `AND` / `OR`. |
| 2026-12-04 | `retrieval-pre` now sends the retrieved chunks to `retrieval-post` through Eureka (one service per story). If `retrieval-post` does not answer, the original order is kept. | Tested live by stopping `retrieval-post`: questions are still answered. |
| 2026-12-04 | **S4-T2 neighbor stitching done**: neighbors by `doc_id` + `version` + `chunk_index`, overlap text removed, token budget, never crosses documents or versions, 10 tests (first, last and single-chunk documents included). On real data chunk 10 becomes passage 9–11. | The token budget is 6000 instead of the template's 2000: chunks are about 800 tokens, so 2000 would leave room for only two chunks. |
| 2026-12-04 | **S4-T1 reranker done**: cross-encoder `BAAI/bge-reranker-base` (pinned revision, TEI `cpu-1.7` container), top 20 → top 5, original order when the reranker fails, 6 tests. Full corpus ingested (144 documents, 2453 chunks). Golden set of 28 questions: **recall@5 0.964 → 1.000**, MRR@5 0.823 → 0.794, added latency about 9.5 s on CPU. 117 automated tests pass. | The reranker reads at most 512 tokens while chunks are about 800, which likely explains the lower MRR. Details and options in [docs/reranker-evaluation.md](docs/reranker-evaluation.md). |
| 2026-12-04 | **Faster answers: 17–31 s → 9–11 s.** The reranker now scores the first 10 chunks instead of 20, and the neighbor lookups for stitching run in parallel. Re-measured on the golden set with 10: recall@5 0.964 → 1.000 and **MRR@5 0.823 → 0.890** (with 20 it was 0.794), reranking about 5 s instead of 9.5 s. 118 automated tests pass. | With 20 candidates, chunks ranked 11–20 sometimes outscored the right one. The template value 20 stays available through `RERANK_TOP_N`. |
| 2026-12-06 | **S1-T2 update process done**: checksum manifest in Postgres, unchanged PDFs skipped, atomic staging replace, previous version intact when staging fails, orphan chunk ids removed when the chunk count shrinks. | `version` stays 1 for static files. |
| 2026-12-06 | **S2-T1 internet ingestion done**: new `ingest-dynamic` service for web pages, remote PDFs and repo docs; domain allowlist and size limit; HTML boilerplate stripped; `source_url` / `fetched_at` stored; one failed source does not stop the batch. | Collection creation remains exclusive to `ingest-static`. |
| 2026-12-07 | **S2-T2 versioning done**: new editions of the same `doc_id` keep older chunks with `is_latest = "false"`; optional explicit `version` on ingest and on `/ask`; retrieval defaults to latest; 2-version unit test. README covers ingestion and the full ingest → ask → answer path. | Default latest filter is applied in `retrieval-pre` when neither `version` nor `is_latest` is in the request. |

## What is left (Epic 1, deadline December 7)

| Owner | Task | Due | Notes |
|-------|------|-----|-------|
| Marco | S1-T1 follow-ups | – | Document the manual check of 20 random chunks; add a multi-column PDF to the sample set; `resources/owasp/SOURCES.txt` still mentions a removed script and XML archive. |
| Marco | **S1-T2 Update process** | done | Checksum comparison, unchanged files skipped, atomic replacement, previous version intact on failure, chunk-count test. `version` is still fixed to 1. |
| Marco | **S2-T1 Internet ingestion** | done | New `ingest-dynamic` module: web page, remote PDF, third-party repo docs, boilerplate removed, `source_url` and `fetched_at` stored, one failed source does not stop the batch. |
| Marco | **S2-T2 Versioning** | done | Old versions kept with `is_latest = "false"`, explicit version parameter, test with two versions. Web sources use a logical `doc_id` (see the metadata schema). |
| Maria | Default to the latest version | done (with S2-T2) | `retrieval-pre` adds `is_latest == "true"` when no version / `is_latest` is requested; `?version=N` selects an older edition. |
| Both | Final integration and delivery | Dec 6–7 | End-to-end test through the gateway, README review, release tag `v1.0.0`, demo rehearsal. |

Done since the list was written: S4-T1 reranker, S4-T2 neighbor stitching, the `retrieval-pre` ↔
`retrieval-post` connection and the full corpus ingestion.

**Open questions for the product owner:** agreement on the 0.30 similarity threshold, the 6000-token
stitching budget and reranking the first 10 chunks instead of 20; whether to use smaller chunks or a
longer-input reranker (see the reranker evaluation); whether the OWASP documents may stay in the repository; whether rendered PDFs of the official
Markdown count as credible sources; how peer review should be shown while everyone works on `main`.
