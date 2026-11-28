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
- Docker & Docker Compose, Maven multi-module build

## Architecture

One microservice per story, following the course template:

| Module           | Story                          | Status      |
|------------------|--------------------------------|-------------|
| `ingest-static`  | 1 – Static ingestion           | PDF ingestion |
| `ingest-dynamic` | 2 – Dynamic ingestion          | planned     |
| `retrieval-pre`  | 3 – Pre-retrieval pipeline     | Tasks 1, 2 done |
| `retrieval-post` | 4 – Post-retrieval & grounding | skeleton    |
| `eureka-server`  | Infrastructure (discovery)     | running, all services registered |
| `api-gateway`    | Infrastructure (port 8080)     | planned     |

Only the gateway will be public. Qdrant, PostgreSQL, the Eureka dashboard and the services are
bound to localhost or reachable only inside the Docker network. Eureka starts first; every service
waits for it to be healthy and then registers by name, so the gateway can route to it. The shared chunk metadata contract is in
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
4. `ingest-static` creates the Qdrant collection `edupulse_rag` when its container starts
   (`initialize-schema: true`). It is the only service that does this. Ingest the PDFs in
   `resources/owasp` (localhost only, until the gateway exists):
   ```bash
   curl -X POST http://localhost:8082/api/ingest
   ```
   One file: `curl -X POST "http://localhost:8082/api/ingest?file=owasp/top10/owasp-top10-2021.pdf"`.
   Startup stays idle unless `APP_INGEST_ON_STARTUP=true`, so a restart does not re-embed the corpus.
5. Ask a question (temporary direct port, localhost only, until the gateway exists):
   ```bash
   curl -X POST -H "Content-Type: text/plain" --data "How do I prevent SQL injection?" http://localhost:8081/api/compliance/ask
   ```
   With no documents ingested yet, the expected answer is "I don't know".

## API – ingest-static

`POST /api/ingest` – chunk every PDF under `resources/` and upsert it into Qdrant.
Optional `file` query parameter: a path relative to that directory.

An unknown file, a non-PDF, an empty PDF, or a path outside the directory returns `400`.
Re-ingesting the same file writes the same point ids, so Qdrant replaces the chunks instead of duplicating them.

## API – retrieval-pre

`POST /api/compliance/ask` – body: the question (plain text); optional `filter` URL parameter.

- Allowed fields: `doc_id`, `source`, `version`, `is_latest`, `page`
- Operators: `==`, `!=`, `in`, `>`, `>=`, `<`, `<=`, combined with `&&` and `||`
- Example: `?filter=source == 'owasp-top10-2021.pdf' && page > 3`
- An invalid filter returns `400` with the reason and the list of valid fields.
- Before the search, the question is normalized: polite prefixes ("please", "can you tell me", ...)
  and trailing question marks are removed. The original and the normalized question are logged.

## Testing

- Unit and HTTP tests: `./mvnw test`
- Postman collection: [postman/retrieval-pre.postman_collection.json](postman/retrieval-pre.postman_collection.json)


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
