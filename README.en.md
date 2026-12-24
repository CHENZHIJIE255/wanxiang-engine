# Wanxiang Engine

[![CI](https://github.com/CHENZHIJIE255/wanxiang-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/CHENZHIJIE255/wanxiang-engine/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/CHENZHIJIE255/wanxiang-engine)](https://github.com/CHENZHIJIE255/wanxiang-engine/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

English | [中文](README.md)

A local AI tabletop RPG engine. A deterministic rules engine owns world state, character knowledge, and secret boundaries, while the LLM handles prose and character performance. Includes a multi-scenario portal, rollback saves, an AI scenario studio, and scenario import/export.

- Local-first: data stays on your machine; no account or cloud service required
- OpenAI-compatible models: DeepSeek, OpenAI, OpenRouter, Ollama, LM Studio, and custom endpoints
- Offline Mock mode works without an API key
- Bilingual Chinese / English UI

## Screenshots

| Scenario Portal | Play View |
| --- | --- |
| ![Scenario Portal](docs/screenshots/portal-en.png) | ![Play View](docs/screenshots/play-en.png) |

![AI Scenario Studio](docs/screenshots/editor-en.png)

## Why an engine instead of a chat wrapper?

- **The engine owns state**: time, location, inventory, side quests, relationships, events, and memories all have deterministic structures and validation rules. The LLM only proposes narration or structured updates; they are committed after validation and review.
- **Knowledge and secret isolation**: each character and the player only see what they are supposed to know. True names, secrets, private messages, and hidden facts do not leak just because they share a prompt.
- **Rollback and recovery**: a failed turn does not corrupt the current progress. Turn snapshots, rollback, and named save slots let you step back when needed.
- **Scenarios are folders**: a scenario is a JSON + Markdown package under `scenarios/<id>/`, easy to version with Git and share or import/export. The AI editor only writes inside a draft sandbox.
- **Local-first**: the H2 database and file saves stay on your machine, and API keys live only in a local config file. No author-run servers are involved.

## Features

### Play

- Multi-scenario portal with scenario import/export
- Five-stage turn pipeline: world facts → character agents → narrative → state recording → review
- Per-character knowledge, memories, relationships, and goals; secrets stay isolated per observer
- Structured memory, clue codex, inventory, side quests, threats, and scheduled events
- Relationships, persuasion proposals, async private messages, party and NPC status
- Custom protagonist cards with public identity, persona, abilities, items, motives, secrets, and beliefs
- Named save slots, save import/export, and rollback to earlier turns
- SSE stage progress; narration is shown only after validation and review, never streamed before approval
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

### Requirements

- **Windows portable package**: Windows 10/11 x64; a slim JRE 17 is bundled, so Java usually does not need to be installed
- **Run from source**: JDK 17+ and Maven; Node.js is not required just to run the backend (the frontend build output is committed)
- **Frontend development / tests**: Node.js 20+ (`web/` uses Vue 3 + Vite 6 + Naive UI)
- **Browser**: a recent Chrome / Edge / Firefox / Safari

### Windows portable package

Download the latest `Wanxiang-Engine-*-Windows.zip` from [Releases](https://github.com/CHENZHIJIE255/wanxiang-engine/releases/latest), extract it, and double-click `run.bat` (or run `scripts\run.ps1`). Open:

```text
http://localhost:18080
```

See [README-Windows-en.txt](scripts/windows/README-Windows-en.txt) for details (Chinese version: [README-Windows.txt](scripts/windows/README-Windows.txt)). If Windows Firewall prompts on first launch, allow Private networks only; do not expose this service directly to the public internet.

### From source

Requires JDK 17+ and Maven:

```bash
git clone https://github.com/CHENZHIJIE255/wanxiang-engine.git
cd wanxiang-engine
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

After changing frontend source, rebuild the static bundle:

```bash
cd web
npm ci
npm run build       # outputs to src/main/resources/static/
```

> Unless `WANXIANG_RUN_JAR` is set, `scripts/run.sh` picks the newer jar between the local build in `target/` and the stable copy in `runtime/` written by `scripts/deploy.sh`:
> - after a local `mvn package`, it runs the fresh `target/` jar;
> - `scripts/deploy.sh` copies the jar to `runtime/` and starts the live service from that copy so `mvn clean` in the workspace cannot delete the jar of a running process;
> - set `WANXIANG_RUN_JAR=target/wanxiang-engine-0.1.0.jar scripts/run.sh` to force a specific jar.

### Configure a model

The app starts in offline Mock mode by default. Open **API Settings** from the top-right corner of the portal (or visit <http://localhost:18080/#setup>):

1. Choose a provider preset (DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / Custom)
2. Enter an API key (not required for local endpoints)
3. Confirm the Base URL and model name
4. Click "Save and test connection"

Settings are stored locally in `config/llm-settings.json`. You can also stay in offline Mock mode to explore the UI and turn flow without a key.

Common OpenAI-compatible endpoints:

| Provider | Base URL | Notes |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com/v1` | API key required |
| OpenAI | `https://api.openai.com/v1` | API key required |
| OpenRouter | `https://openrouter.ai/api/v1` | API key required |
| Ollama | `http://localhost:11434/v1` | Local endpoint; usually no key |
| LM Studio | `http://localhost:1234/v1` | Local endpoint; usually no key |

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
- The server listens on all interfaces by default; add `--server.address=127.0.0.1` to the launch command or set `server.address: 127.0.0.1` in `config/application.yml` to restrict it to this machine
- Same-origin access is enforced by default; if cross-origin access is explicitly needed (e.g. a local frontend dev server), set `wanxiang.web.allowed-origins` to an explicit comma-separated Origin list (`*` is rejected)
- Treat external scenarios and reference material as untrusted input; AI scenario text and fetched webpages can contain prompt-injection attempts
- Never post real API keys, `config/llm-settings.json`, `data/` saves, prompt audits, or secret content in public issues. Report security issues privately through GitHub Security Advisories (or contact the maintainer if advisories are not enabled)

## Repository Layout

```text
scenarios/                 Scenario packages (Chinese and English demos included)
web/                       Frontend source (Vue 3 + Vite + Naive UI) and E2E tests
src/main/java/             Backend source (Spring Boot)
src/main/resources/        Prompt XML, static frontend bundle, DB migrations
src/test/java/             Backend tests
docs/screenshots/          Screenshots used in the README
scripts/                   Launch, deployment, and Windows packaging scripts
config/                    Local configuration (secret files are not committed)
data/                      Local runtime data (saves, snapshots, logs; not committed)
THIRD_PARTY_NOTICES.md     Third-party components and licenses
LICENSE                    Apache License 2.0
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

CI (GitHub Actions) runs backend `mvn verify`, frontend unit tests / i18n check / build, and Playwright E2E against a temporary backend in Mock model mode.

## Status and Known Limitations

This is an early 0.1.x release: APIs, scenario formats, and save formats may evolve. Back up `data/` and `config/` before upgrading.

- Designed for local single-user use; there are no accounts, permissions, multiplayer collaboration, or public hosting features
- You need an OpenAI-compatible model endpoint, or you can use the offline Mock mode to explore the flow
- Real-model narration quality depends on the chosen model; AI-generated content can be wrong, so use validation, review, and rollback
- There is no dedicated mobile layout; it targets desktop browsers

## FAQ

**It stays in Mock mode and never calls a model.**  
Mock mode is the default. Open **API Settings** in the top-right corner, fill in and save a configuration, and it takes effect immediately. You can also start with environment variables such as `LLM_MOCK=false`.

**The model connection fails.**  
Check the Base URL (most providers use a `/v1` suffix), API key, and model name. Local Ollama / LM Studio must be running first. If an endpoint does not support JSON mode, set `wanxiang.llm.json-mode: false` in a local `config/application.yml` and restart.

**Port 18080 is already in use.**  
On Linux/macOS run `PORT=18081 scripts/run.sh`; on Windows CMD run `set PORT=18081` before `run.bat`; or add `--server.port=18081` to the `java -jar` command.

**Where is my data, and how do I reset it?**  
Saves, snapshots, logs, and audits live under `data/`; model settings live in `config/llm-settings.json`. Stop the service and back up first; deleting those directories clears progress or settings.

**Windows cannot find Java or the page will not load.**  
Keep the `jre/` directory next to `run.bat` in the portable package, or install JDK 17+ when running from source. Check `data/logs/app.log` if startup fails.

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

Public release builds use GitHub Actions and include Artifact Attestations:

```bash
gh attestation verify Wanxiang-Engine-0.1.0-Windows.zip -R CHENZHIJIE255/wanxiang-engine
```

Or build from source:

```bash
git checkout v0.1.0
cd web && npm ci && npm run build && cd ..
mvn -q -DskipTests package
```

## Contributing

Issues and pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first; report security issues privately as described in [SECURITY.md](SECURITY.md) rather than opening a public issue:

- When reporting a problem, include the version, OS, reproduction steps, and relevant logs; redact API keys, real saves, and secret content first
- Before submitting, run `mvn verify`, and `cd web && npm run test:unit && npm run check:i18n && npm run build`; frontend E2E is available via `cd web && npm run test:e2e`
- After changing `web/src`, run `npm run build` and commit the `src/main/resources/static/` output as well
- Do not introduce AGPL code; update [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) when adding third-party dependencies
- Keep API errors as English JSON and keep Chinese / English frontend messages aligned
- Unless stated otherwise, contributions are licensed under the project's Apache-2.0 license

## Third-party Dependencies

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

This project is licensed under the [Apache License 2.0](LICENSE). See the `LICENSE` file in the repository root for the full license text.
