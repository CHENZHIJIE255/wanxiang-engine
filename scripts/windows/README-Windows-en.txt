Wanxiang Engine __VERSION__ - Windows Portable Package
====================================================

1. Start
- Extract the zip to any folder (prefer a simple path).
- A slim Windows x64 JRE 17 is bundled in jre/; no separate Java install is normally needed.
- Double-click run.bat (recommended), or right-click run.ps1 and choose "Run with PowerShell".
- Your browser opens http://localhost:18080 automatically. If not, open it manually.
- Allow "Private networks" if Windows Firewall prompts on first launch.
- To change the port: run `set PORT=18081` in CMD before starting run.bat.

2. Model configuration
- The first launch uses Offline Mock mode, so you can explore the UI and turn flow first.
- Open "API Settings" in the top-right corner (or visit http://localhost:18080/#setup).
- Choose a provider preset (DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / Custom), then fill in the API key, Base URL, and model.
- API keys are optional for local/LAN endpoints such as http://localhost:11434/v1; remote services require one.
- Settings are stored locally in config/llm-settings.json and are never uploaded elsewhere.
- No default API key is included. config/application.example.yml is only a sample configuration.

3. Data and upgrades
- Saves, logs, snapshots, and runtime data live under data/ in this folder.
- Back up data/ and config/ before upgrading.
- On startup, a legacy data/lingdi.mv.db is copied to data/wanxiang.mv.db when the new database does not exist yet (the old file is kept as a backup).
- Do not share data/ or a config/llm-settings.json containing your API key.

4. Security notes
- This is a local single-user service with no login; do not expose it directly to the public internet.
- Web search / page fetch is disabled by default; the AI editor only accesses the network when you enable it.
- Only import scenarios and reference files from sources you trust.
- No telemetry is collected; API keys are redacted from logs and error output.

5. Contents
- wanxiang-engine-__VERSION__.jar: main engine
- jre/: bundled Windows x64 runtime
- run.bat / run.ps1: launchers
- scenarios/: sample scenarios (Chinese and English)
- config/application.example.yml: sample configuration
- LICENSE / THIRD_PARTY_NOTICES.md: project license and third-party notices
- VERSION.txt: version, commit, and checksum information

See the project README for more details.
