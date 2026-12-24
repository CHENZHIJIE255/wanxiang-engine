# Wanxiang Engine

English | [中文](README.md)

A local AI tabletop RPG engine. Deterministic engine state tracks the world, character knowledge, and secret boundaries, while the LLM handles prose and character performance. Includes a multi-scenario portal, rollback saves, an AI scenario studio, and scenario import/export.

- Local-first: data stays on your machine; no account or cloud service required
- OpenAI-compatible models: DeepSeek, OpenAI, OpenRouter, Ollama, LM Studio, and custom endpoints
- Offline Mock mode works without an API key
- Bilingual Chinese / English UI

## Features

### Play

- Multi-scenario portal with scenario import/export
- Five-stage turn pipeline: world facts → character agents → narrative → recorder → review
- Per-character knowledge, memories, relationships, and goals; secrets stay isolated per observer
- Structured memory, clue codex, inventory, side quests, threats, and scheduled events
- Relationships, persuasion proposals, async private messages, party and NPC status
- Custom protagonist cards with public identity, persona, abilities, items, motives, secrets, and beliefs
- Named save slots, save import/export, and rollback to earlier turns
- SSE stage progress; narration is shown only after validation and review
- Supports both Chinese and English scenario prompts

### Scenario authoring

- File-based scenario packages that work well with Git
- Structural validation for field types, references, IDs, paths, and ending rules
- Editor AI assistant with tool calling, stage gates, revision snapshots, and diffs
- Isolated preview runs separated from real scenarios and saves
- Publish always creates a new scenario ID without overwriting existing scenarios or saves
- Import/export SillyTavern Character Card V2 and World Info / character cards

### Model settings

- Configure provider, Base URL, model, and API key in the web UI; changes take effect immediately
- Supports local/LAN model endpoints without an API key
- Optional separate model profile for the scenario editor
- Configurable context token budgets per stage
- Optional web search / webpage fetch for the editor assistant (disabled by default)

## Quick Start

### Windows portable package

Download the Windows portable package from Releases, extract it, and double-click `run.bat` (or run `scripts\run.ps1`). Open:

```text
http://localhost:18080
```

The package bundles a slim JRE 17, so Java does not need to be installed separately.

### From source

Requires Java 17 and Maven:

```bash
mvn -q -DskipTests package
java -Dfile.encoding=UTF-8 -jar target/wanxiang-engine-0.1.0.jar --server.port=18080
```

Open <http://localhost:18080>.

Or use a launcher script:

```bash
scripts/run.sh      # Linux / macOS
scripts\run.bat     # Windows CMD
scripts\run.ps1     # Windows PowerShell
```

> Unless `WANXIANG_RUN_JAR` is set, `scripts/run.sh` picks the newer jar between the local build in `target/` and the stable copy in `runtime/` written by `scripts/deploy.sh`:
> - after a local `mvn package`, it runs the fresh `target/` jar;
> - `scripts/deploy.sh` copies the jar to `runtime/` and starts the live service from that copy so `mvn clean` in the workspace cannot delete the jar of a running process;
> - set `WANXIANG_RUN_JAR=target/wanxiang-engine-0.1.0.jar scripts/run.sh` to force a specific jar.

### Configure a model

Open **API Settings** from the top-right corner of the portal:

1. Choose a provider preset (DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / Custom)
2. Enter an API key (not required for local endpoints)
3. Confirm the Base URL and model name
4. Click "Save and test connection"

Settings are stored locally in `config/llm-settings.json`. You can also stay in offline Mock mode to explore the UI and turn flow without a key.

Environment variables are also supported:

```bash
LLM_MOCK=false \
LLM_BASE_URL=https://api.deepseek.com/v1 \
LLM_API_KEY=sk-xxxx \
LLM_MODEL=deepseek-chat \
java -jar target/wanxiang-engine-0.1.0.jar --server.port=18080
```

## Privacy and Safety

- This is a local single-user application without an account system or author-run servers
- API keys stay in local `config/llm-settings.json`; API responses only return masked values
- Logs, error responses, and prompt audit files redact keys before writing
- No built-in telemetry or analytics
- Web search/page fetch is disabled by default and only works after explicit opt-in
- Do not expose the service directly to the public internet without authentication; use a trusted network or authenticated reverse proxy
- Same-origin access is enforced by default; if cross-origin access is explicitly needed (e.g. a local frontend dev server), set `wanxiang.web.allowed-origins` to an explicit comma-separated Origin list (`*` is rejected)
- Treat external scenarios and reference material as untrusted input; AI scenario text and fetched webpages can contain prompt-injection attempts

## Repository Layout

```text
scenarios/                 Scenario packages (Chinese and English demos included)
web/                       Frontend source (Vue 3 + Vite + Naive UI)
src/main/java/             Backend source (Spring Boot)
src/main/resources/        Prompt XML, static frontend bundle, DB migrations
scripts/                   Launch, packaging, and deployment scripts
config/                    Local configuration (secret files are not committed)
data/                      Local runtime data (saves, snapshots, logs; not committed)
```

A scenario package is a directory under `scenarios/<scenario-id>/`:

```text
scenarios/<scenario-id>/
  scenario.json
  world/
  characters/
  arcs/
  templates/
  prompts/
```

## Development and Testing

```bash
# Backend tests + coverage gate (LINE >= 80%)
mvn verify

# Tests only
mvn test

# Run a single test class
mvn -q -Dtest=TurnPipelineIntegrationTest test

# Frontend development / build / unit tests / i18n check
cd web
npm install
npm run dev
npm run test:unit
npm run check:i18n
npm run build

# Frontend E2E (start a backend first or set PLAYWRIGHT_BASE_URL)
cd web
npm run test:e2e

# Build Windows portable package (bundled JRE; output under target/dist)
mvn -q -DskipTests package
scripts/package-windows.sh
```

This is an early 0.x release; APIs, scenario formats, and save formats may evolve. Back up `data/` and `config/` before upgrading.

When upgrading from a pre-rename version, if `data/wanxiang.mv.db` does not exist yet and `data/lingdi.mv.db` is found, startup automatically copies the legacy database to `data/wanxiang.mv.db` (the old file is kept as a backup). Set `--wanxiang.migrate-legacy-data=false` to disable it.

## Bundled Scenarios

- `scenarios/timecop_1924` — Chinese demo scenario
- `scenarios/harbor_signal` — English demo scenario

You can also import scenario zips from the portal or create scenarios in the AI Scenario Studio.

## Verifying Downloads

Release assets include `.sha256` files:

```powershell
# Windows PowerShell
Get-FileHash .\Wanxiang-Engine-0.1.0-Windows.zip -Algorithm SHA256
```

```bash
# Linux / macOS
sha256sum -c Wanxiang-Engine-0.1.0-Windows.zip.sha256
```

Public release builds use GitHub Actions and include Artifact Attestations (for releases built after attestation support was added):

```bash
gh attestation verify Wanxiang-Engine-0.1.0-Windows.zip -R CHENZHIJIE255/wanxiang-engine
```

Or build from source:

```bash
git checkout v0.1.0
cd web && npm ci && npm run build && cd ..
mvn -q -DskipTests package
```

## Third-party Dependencies

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

This project is licensed under the [Apache License 2.0](LICENSE). See the `LICENSE` file in the repository root for the full license text.
