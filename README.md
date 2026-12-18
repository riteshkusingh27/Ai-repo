# AskRepo

AskRepo indexes a public GitHub repository at an immutable commit and answers questions about it with links to the source lines. The backend is a Spring Boot modular monolith. The frontend is a separately runnable React application.

## Run locally

Install JDK 21 or newer, Docker Compose, Node 24, and Ollama. Run these commands from the repository root on Windows.

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# Replace the sample PostgreSQL password in .env before starting the database.
docker compose up -d --wait postgres
ollama pull nomic-embed-text:v1.5
ollama pull qwen2.5-coder:0.5b
.\mvnw.cmd '-Dspring-boot.run.profiles=local' spring-boot:run
```

Run the frontend in a second terminal.

```powershell
cd frontend
npm ci
npm run dev
```

Open the address printed by Vite, create an account, add a public GitHub repository, and select **Index repository**. Open chat when the repository is ready. Vite proxies `/api` to the backend, which binds to loopback by default. Check the backend directly with PowerShell.

```powershell
Invoke-RestMethod 'http://127.0.0.1:8080/api/v1/health'
```

On Linux or macOS, use `./mvnw` instead of `.\mvnw.cmd`.

## Architecture

```mermaid
flowchart LR
    UI["React / Vite"] --> API["Spring MVC API"]
    API --> DB[("PostgreSQL + pgvector")]
    W["Leased indexing worker"] --> DB
    W --> GH["GitHub REST API"]
    W --> E["Ollama embeddings through Spring AI"]
    API --> E
    API --> L["Ollama chat through Spring AI"]
    UI -. "Server-sent events" .-> API
```

1. A repository submission creates a database-backed job. A worker claims it with `FOR UPDATE SKIP LOCKED`, resolves the default branch to a commit, and reads files from that commit's tree. Leases and claim tokens allow retries and reject writes from stale workers.
2. Ingestion filters binary files, generated output, oversized content, and common credential patterns. JavaParser identifies Java symbols. Other files use bounded overlapping line windows. PostgreSQL stores source paths, chunks, hashes, and model-specific embeddings.
3. A query resolves an authorized, ready snapshot. Semantic search ranks by cosine distance and keyword search uses PostgreSQL text search. Reciprocal Rank Fusion combines rank positions while keeping source locations.
4. Spring AI sends bounded context to the chat model. The application treats repository text as untrusted data and checks returned citation IDs before persisting the answer. Conversation history stays pinned to its original snapshot.

The HTTP request reaches Spring MVC's `DispatcherServlet`, which finds the controller mapped by `@RestController` and `@GetMapping` or `@PostMapping`. Jakarta validation checks incoming DTOs. The service boundary owns application logic and transactions, and Jackson serializes response records. DTOs keep API fields independent of database entities.

| Location | Responsibility |
| --- | --- |
| `health`, `repository`, `web` | Liveness, repository registration and ownership, and API problem responses |
| `github`, `ingestion`, `chunking`, `indexing` | Remote Git objects, filtering, line-aware code splitting, and leased jobs |
| `ai`, `search`, `chat` | Provider adapters, embeddings and retrieval, cited answers, streaming, and conversation history |
| `auth` | Account registration, model-independent session authorization, cookies, and CSRF protection |
| `src/main/resources/db/migration` | Flyway migrations for PostgreSQL, pgvector, ownership, and chat history |
| `frontend`, `ops`, `deploy` | React UI, evaluation and query-plan tooling, and release proxy configuration |

## Database

| Tables | Purpose |
| --- | --- |
| `accounts`, `auth_sessions` | Account records, BCrypt password hashes, and expiring hashed access and refresh tokens |
| `repositories`, `repository_snapshots` | Account-scoped repository registrations and one snapshot per Git commit |
| `source_files`, `code_chunks`, `code_embeddings` | Sanitized source text, exact line ranges, and indexed vectors with model metadata |
| `indexing_jobs` | Durable queue, attempts, lease, stage, and outcome |
| `conversations`, `messages`, `message_sources` | Pinned chat history and saved citations |

Docker stores PostgreSQL data in a named volume. HikariCP manages reusable JDBC connections. Flyway applies and records versioned migrations, then Hibernate validates its mappings against the schema. Application timestamps use UTC. If you created data before ownership was introduced, the migration preserves those unassigned repositories. An operator can assign a legacy repository to a verified account by setting its `repositories.account_id` to that account's ID after confirming ownership.

## API

All application routes are under `/api/v1`.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/health` | AskRepo liveness |
| GET | `/auth/csrf`, `/auth/me` | CSRF token and current account |
| POST | `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout` | Account and session lifecycle |
| GET, POST | `/repositories` | List and register repositories |
| GET, DELETE | `/repositories/{id}` | Read or delete an owned repository |
| POST | `/repositories/{id}/index` | Queue indexing |
| GET | `/repositories/{id}/status` | Latest indexing job status |
| POST | `/repositories/{id}/search` | Search with `query`, optional `limit`, and `SEMANTIC`, `KEYWORD`, or `HYBRID` mode |
| POST | `/repositories/{id}/chat` | Get a cited answer using `question` and optional `conversationId` |
| POST | `/repositories/{id}/chat/stream` | SSE `metadata`, `content`, `citations`, `completion`, and `error` events |
| GET, POST | `/repositories/{id}/conversations` | List and create snapshot-pinned conversations |
| DELETE | `/repositories/{id}/conversations/{conversationId}` | Delete a conversation |
| GET | `/repositories/{id}/conversations/{conversationId}/messages` | Read history using the `before` cursor |

For Postman, keep the cookie jar enabled. Fetch `/auth/csrf`, copy `token` to the `X-XSRF-TOKEN` header for the login or register request, then fetch it again after authentication. The application uses opaque tokens with server-side expiry and rotation. The browser stores them as HttpOnly cookies and the database stores their hashes. The default access lifetime is 15 minutes and the refresh session lasts 14 days. Logout revokes both.

A JWT-based service validates the signature and expiry of an access token and uses its refresh flow to issue a replacement. AskRepo implements expiry and rotation through stored hashes, which also lets logout revoke access immediately.

## Configuration

| Setting | Purpose |
| --- | --- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT` | Local PostgreSQL settings |
| `ASKREPO_DB_URL` | Full JDBC URL override |
| `ASKREPO_GITHUB_TOKEN` | Optional token for GitHub API limits |
| `OLLAMA_BASE_URL`, `ASKREPO_CHAT_MODEL` | Ollama endpoint and chat model |
| `ASKREPO_AI_EMBEDDING_MODEL`, `ASKREPO_AI_EMBEDDING_REVISION`, `ASKREPO_AI_DIMENSIONS` | Embedding configuration and fingerprint |
| `ASKREPO_AI_CONNECT_TIMEOUT`, `ASKREPO_AI_READ_TIMEOUT` | HTTP timeouts for the AI provider |
| `ASKREPO_CACHE_ENABLED`, `ASKREPO_REDIS_HOST`, `ASKREPO_REDIS_PORT`, `ASKREPO_REDIS_PASSWORD` | Optional Redis cache |
| `ASKREPO_BIND_ADDRESS`, `ASKREPO_SECURE_COOKIES` | HTTP bind address and TLS cookie mode |
| `ASKREPO_TLS_DIR`, `ASKREPO_HTTPS_BIND`, `ASKREPO_HTTPS_PORT` | TLS certificate directory and release listener |
| `ASKREPO_BACKEND_URL`, `VITE_API_BASE` | Local Vite proxy target and optional frontend API base |

Changing the embedding fingerprint requires reindexing. The default 768-dimensional model has a cosine HNSW index. Other supported dimensions use exact search. Redis caches only public GitHub commit-to-tree identifiers after GitHub metadata has confirmed public access. The worker continues via GitHub when Redis is unavailable. Start Redis locally with `docker compose --profile cache up -d redis` and enable it in the backend configuration. Kafka is deferred because PostgreSQL already provides durable, recoverable single-application job delivery. There is no independent consumer or event-volume requirement in this design.

## Testing and evaluation

```powershell
$env:JAVA_TOOL_OPTIONS = '-Duser.timezone=UTC'
$env:ASKREPO_RUN_DB_TESTS = 'true'
$env:ASKREPO_WORKER_ENABLED = 'false'
.\mvnw.cmd -B verify
cd frontend
npm ci
npm test
npm run build
```

Enable the database tests only against an isolated development database. They use real PostgreSQL and pgvector and fixture models instead of requiring paid calls. Individual AI and streaming tests exercise provider adapters and fragmented SSE parsing. The optional opt-in run below measures real outputs against the small, manually labeled Spoon-Knife dataset. Index that repository, set `ASKREPO_REPOSITORY_ID`, `ASKREPO_EVAL_EMAIL`, and `ASKREPO_EVAL_PASSWORD`, then run `node ops/evaluate.mjs`. It reports recall, mean reciprocal rank, request latency, and citation precision. Review groundedness manually against the linked lines. `ops/explain-search.sql` provides PostgreSQL execution plans for a selected snapshot.

GitHub Actions passed 31 backend tests and two frontend tests, built the Vite bundle, and checked the frontend and health API through the Docker TLS stack. In the GitHub HTTP fixture, resolving a repository took three API requests on a cold cache and two when reusing the immutable tree identifier.

The authenticated localhost smoke test used fixture models to index three files from the [Spoon-Knife snapshot](https://github.com/octocat/Spoon-Knife/tree/d0dd1f61b33d64e29d8bc1372a94ef6a2fee76a9), return a commit-pinned citation for `index.html`, and persist the exchange. The following retrieval baseline used deterministic fixture embeddings, four questions, and a limit of two results.

| Mode | Recall@2 | MRR | Mean request time |
| --- | --- | --- | --- |
| Semantic | 1.00 | 1.000 | 587 ms |
| Keyword | 0.50 | 0.500 | 733 ms |
| Hybrid | 1.00 | 0.875 | 1,244 ms |

The PostgreSQL execution plan used the ready-snapshot index and the cosine HNSW index for the 768-dimensional query. The baseline keyword plan also exposed a missed lookup for the HTML `title` tag. Migration V7 adds normalized terms to retain tags and code symbols, and regenerates stored keyword data for existing snapshots.

After V7, a CPU-only Ollama run indexed all three files using `all-minilm:l6-v2` (384 dimensions). The same four questions produced the following retrieval measurements on localhost.

| Mode | Recall@2 | MRR | Mean request time |
| --- | --- | --- | --- |
| Semantic | 1.00 | 0.875 | 234 ms |
| Keyword | 1.00 | 0.750 | 99 ms |
| Hybrid | 1.00 | 0.875 | 244 ms |

The `smollm2:135m` smoke test completed synchronous chat and SSE and persisted both turns. The synchronous title question returned the insufficient-evidence response with an empty citation list. These retrieval measurements describe one small repository and four questions. Answer groundedness across repositories remains unmeasured.

## Containers and backups

Build the release images and run the TLS stack with the commands below. Set `ASKREPO_TLS_DIR` to a local directory containing `fullchain.pem` and `privkey.pem` readable by the Nginx container's non-root user. Supply trusted certificates for public use. The default release bind address is loopback.

```sh
docker compose -f compose.yml -f compose.prod.yml config --quiet
docker compose -f compose.yml -f compose.prod.yml up -d --build --wait
```

Nginx proxies the same-origin API, forwards SSE without response buffering, and loads the configured TLS certificates. The backend and Nginx run as non-root users and expose container health checks. GitHub Actions runs the backend and frontend tests and builds the frontend.

Create a database dump inside the PostgreSQL container and copy it to a protected backup location. Use a fresh database for restore verification.

```sh
docker compose exec -T postgres pg_dump -U askrepo -d askrepo -Fc -f /tmp/askrepo.dump
docker compose cp postgres:/tmp/askrepo.dump ./target/askrepo.dump
docker compose cp ./target/askrepo.dump postgres:/tmp/askrepo-restore.dump
docker compose exec -T postgres createdb -U askrepo askrepo_restore
docker compose exec -T postgres pg_restore -U askrepo -d askrepo_restore --exit-on-error --no-owner /tmp/askrepo-restore.dump
```

Credential detection is heuristic. Relevant content may be filtered or truncated, and citation validation checks IDs and source ranges without proving every generated claim. Retrieval performance varies with repository size and model choice. Larger scale, broader language-aware parsing, and independent event consumers can be evaluated with a larger corpus.
