# 万象引擎（Wanxiang Engine）

[![CI](https://github.com/CHENZHIJIE255/wanxiang-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/CHENZHIJIE255/wanxiang-engine/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/CHENZHIJIE255/wanxiang-engine)](https://github.com/CHENZHIJIE255/wanxiang-engine/releases/latest)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)

[English](README.en.md) | 中文

一个本地运行的 AI 文字跑团引擎：用确定性规则引擎管理世界状态、角色知识与秘密边界，让大模型负责叙事和角色表演，同时支持多剧本、存档回滚、AI 剧本工坊和剧本包导入导出。

- 本地优先：数据保存在本机，不需要账号和云端服务
- 兼容 OpenAI 接口：支持 DeepSeek、OpenAI、OpenRouter、Ollama、LM Studio 等
- 内置离线 Mock 模式，不配置模型也可以体验流程
- 中文 / English 双语界面

## 界面预览

| 剧本门户 | 游玩界面 |
| --- | --- |
| ![剧本门户](docs/screenshots/portal-zh.png) | ![游玩界面](docs/screenshots/play-zh.png) |

![AI 剧本工坊](docs/screenshots/editor-zh.png)

## 为什么是「引擎」而不是聊天套壳

- **状态由引擎拥有**：时间、地点、物品、支线、关系、事件和记忆都有确定性的数据结构与校验规则；大模型只提交叙事或结构化提案，校验与审校通过后才会落库。
- **秘密与知识边界隔离**：每个角色和玩家只能看到自己应该知道的信息；真名、秘密、私聊、隐藏事实不会因为放进同一段上下文而互相泄漏。
- **可回滚、可恢复**：回合失败不会破坏当前进度；支持回合快照、回滚和命名存档槽，出问题可以退回上一步。
- **剧本即文件夹**：剧本是 `scenarios/<id>/` 下的 JSON + Markdown 文件包，适合用 Git 管理、分享和导入导出；AI 编辑器只在草稿沙箱中修改文件。
- **本地优先**：H2 数据库与文件存档都在本机，API Key 只保存在本地配置文件，不依赖作者服务器。

## 主要功能

### 游玩

- 多剧本门户：选择、导入、导出和切换剧本
- 五阶段回合流水线：世界事实 → 角色 Agent → 叙事 → 状态记录 → 审校
- 角色拥有独立知识、记忆、关系与目标，不会共享不该知道的秘密
- 结构化记忆、线索图鉴、物品栏、支线任务、威胁、定时事件
- 关系与态度、劝说提案、异步私聊、队伍与 NPC 状态
- 自定义主角卡，可调整公开身份、性格、能力、物品、动机、秘密和信念
- 命名存档槽、导出/导入存档、回滚到之前回合
- SSE 阶段进度，叙事通过校验与审校后一次性展示，不提前流式泄漏未审校内容
- 支持中文和英文剧本提示词

### 剧本创作

- 文件式剧本包，方便用 Git 管理和分享
- 结构化校验：字段类型、引用、ID、路径、结局规则等
- 编辑器 AI 助手：工具调用、阶段门禁、修订快照、文件 diff
- 隔离试玩：试玩数据与正式剧本、存档分离
- 发布为新剧本，不覆盖已有剧本和存档
- 导入/导出 SillyTavern Character Card V2 和 World Info / 角色卡

### 模型设置

- 网页内配置服务商、Base URL、模型和 API Key，保存后立即生效
- 支持本机 / 内网模型端点（可不填 Key）
- 可单独配置剧本创作模型参数
- 可调整各阶段上下文 token 预算
- 可选的 AI 助手联网检索与网页读取（默认关闭）

## 快速开始

### 环境要求

- **Windows 便携版**：Windows 10/11 x64；包内已内置精简 JRE 17，通常无需安装 Java
- **从源码运行**：JDK 17+ 与 Maven；只运行后端不需要 Node.js（仓库已提交前端构建产物）
- **修改前端 / 开发测试**：Node.js 20+（`web/` 使用 Vue 3 + Vite 6 + Naive UI）
- **浏览器**：最近两年的 Chrome / Edge / Firefox / Safari

### Windows 便携版

从 [Releases](https://github.com/CHENZHIJIE255/wanxiang-engine/releases/latest) 下载最新 `Wanxiang-Engine-*-Windows.zip`，解压后双击 `run.bat`（或运行 `scripts\run.ps1`），浏览器打开：

```text
http://localhost:18080
```

详细说明见 [Windows 使用说明](scripts/windows/README-Windows.txt)（英文版见 [README-Windows-en.txt](scripts/windows/README-Windows-en.txt)）。首次运行时如出现 Windows 防火墙提示，允许“专用网络”访问即可；不要将该服务直接暴露到公网。

### 从源码运行

需要 JDK 17+ 和 Maven：

```bash
git clone https://github.com/CHENZHIJIE255/wanxiang-engine.git
cd wanxiang-engine
mvn -q -DskipTests package
java -Dfile.encoding=UTF-8 -jar target/wanxiang-engine-0.1.0.jar --server.port=18080
```

浏览器打开 <http://localhost:18080>。

也可以使用脚本：

```bash
scripts/run.sh      # Linux / macOS
scripts\run.bat     # Windows CMD
scripts\run.ps1     # Windows PowerShell
```

修改前端源码后需要重新构建静态产物：

```bash
cd web
npm ci
npm run build       # 输出到 src/main/resources/static/
```

> `scripts/run.sh` 在未指定 `WANXIANG_RUN_JAR` 时，会自动在 `target/` 的本地构建产物与 `deploy.sh` 复制出的 `runtime/` 稳定副本之间选择较新的 jar：
> - 本地 `mvn package` 后直接运行，使用最新 `target/` jar；
> - `scripts/deploy.sh` 会把 jar 复制到 `runtime/` 并让线上服务从该副本启动，这样其他终端执行 `mvn clean` 不会删除正在运行的 jar；
> - 如需固定 jar，使用 `WANXIANG_RUN_JAR=target/wanxiang-engine-0.1.0.jar scripts/run.sh`。

### 配置模型

默认启动在离线 Mock 模式。首次启动后进入页面右上角「API 设置」（或访问 <http://localhost:18080/#setup>）：

1. 选择服务商预设（DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / 自定义）
2. 填写 API Key（本机端点可留空）
3. 确认 Base URL 和模型名
4. 点击「保存并测试连接」

配置保存在本地 `config/llm-settings.json`。不配置也可以保持离线 Mock 模式，用于体验界面和回合流程。

常用 OpenAI 兼容端点示例：

| 服务 | Base URL | 说明 |
| --- | --- | --- |
| DeepSeek | `https://api.deepseek.com/v1` | 需要 API Key |
| OpenAI | `https://api.openai.com/v1` | 需要 API Key |
| OpenRouter | `https://openrouter.ai/api/v1` | 需要 API Key |
| Ollama | `http://localhost:11434/v1` | 本机端点通常不需要 Key |
| LM Studio | `http://localhost:1234/v1` | 本机端点通常不需要 Key |

也可以用环境变量启动真实模型：

```bash
LLM_MOCK=false \
LLM_BASE_URL=https://api.deepseek.com/v1 \
LLM_API_KEY=sk-xxxx \
LLM_MODEL=deepseek-chat \
java -jar target/wanxiang-engine-0.1.0.jar --server.port=18080
```

## 隐私与数据安全

- 这是一个本地单用户应用，不提供账号系统，也不连接项目作者的服务器
- API Key 只保存在本机 `config/llm-settings.json`，接口只返回脱敏值
- 日志、错误响应和 Prompt 审计在写入前会做 Key 脱敏
- 不内置遥测和统计上报
- 联网检索 / 网页读取默认关闭，在设置中显式开启后才会访问外网
- 不要将没有身份认证的服务直接暴露到公网；需要远程访问时请放在可信网络或反向代理认证之后
- 默认监听所有网卡；如只需本机访问，可在启动参数加 `--server.address=127.0.0.1`，或在 `config/application.yml` 中设置 `server.address: 127.0.0.1`
- 默认仅允许同源访问；确需跨域（如本地前端开发端口）时通过 `wanxiang.web.allowed-origins` 显式填写精确 Origin 列表，禁止 `*`
- 导入外部剧本或参考资料前请确认来源可信；剧本内容和网页内容都可能包含针对 AI 的诱导文本
- 不要在公开 Issue 中附带真实 API Key、`config/llm-settings.json`、`data/` 存档、提示词审计或秘密内容；安全问题请通过 GitHub Security Advisory 私下反馈（如仓库未启用，可联系维护者）

## 目录结构

```text
scenarios/                 剧本包（内置中文、英文两个示例剧本）
web/                       前端源码（Vue 3 + Vite + Naive UI）与 E2E 测试
src/main/java/             后端源码（Spring Boot）
src/main/resources/        提示词 XML、静态前端产物、数据库迁移
src/test/java/             后端测试
docs/screenshots/          README 界面截图
scripts/                   启动、部署与 Windows 打包脚本
config/                    本地配置目录（密钥文件不随仓库提交）
data/                      本地运行数据（存档、快照、日志，不随仓库提交）
THIRD_PARTY_NOTICES.md     第三方组件与许可证说明
LICENSE                    Apache License 2.0
```

剧本包采用文件形式，例如：

```text
scenarios/<scenario-id>/
  scenario.json
  world/
  characters/
  arcs/
  templates/
  prompts/
```

## 开发与测试

```bash
# 后端测试与覆盖率门禁（LINE >= 80%）
mvn verify

# 仅跑测试
mvn test

# 单独运行某个测试
mvn -q -Dtest=TurnPipelineIntegrationTest test

# 前端开发 / 构建
cd web
npm install
npm run dev
npm run build

# 前端组件单测与 i18n 完整性检查
cd web
npm run test:unit
npm run check:i18n

# 前端 E2E（需要先启动后端或使用 PLAYWRIGHT_BASE_URL）
cd web
npm run test:e2e

# 打包 Windows 便携版（内置 JRE，输出到 target/dist）
mvn -q -DskipTests package
scripts/package-windows.sh
```

CI（GitHub Actions）会运行后端 `mvn verify`、前端单元测试 / i18n 检查 / 构建，以及 Playwright E2E（使用 Mock 模型启动临时后端）。

## 当前状态与已知限制

当前版本处于早期阶段（0.1.x）：接口、剧本格式和存档格式可能随版本演进，升级前建议备份 `data/` 与 `config/`。

- 面向本地单用户使用，没有账号、权限、多人协作或公网托管能力
- 需要自备兼容 OpenAI 接口的模型服务，或使用离线 Mock 模式体验流程
- 真实模型的叙事质量取决于所选模型；AI 生成内容可能出错，建议使用校验、审校与回滚
- 移动端没有专门适配，主要面向桌面浏览器

## 常见问题

**启动后一直是 Mock 模式 / 没有调用模型？**  
默认是 Mock 模式。进入右上角「API 设置」填写并保存配置后立即生效；也可用 `LLM_MOCK=false` 等环境变量启动真实模型。

**模型连接失败？**  
确认 Base URL（多数服务以 `/v1` 结尾）、API Key 和模型名；本地 Ollama / LM Studio 需要先启动对应服务。少数兼容端点不支持 JSON mode 时，可在本地 `config/application.yml` 中设置 `wanxiang.llm.json-mode: false` 后重启。

**端口 18080 被占用？**  
Linux / macOS 可用 `PORT=18081 scripts/run.sh`；Windows CMD 可先 `set PORT=18081` 再运行 `run.bat`；或直接在 `java -jar` 命令后加 `--server.port=18081`。

**数据保存在哪里？如何重置？**  
存档、快照、日志和审计保存在 `data/`，模型设置保存在 `config/llm-settings.json`。重置前请先停止服务并备份；删除对应目录会清空进度或设置。

**Windows 提示找不到 Java / 无法访问？**  
便携版请保持 `jre/` 目录与 `run.bat` 在同一层目录；如使用源码运行需安装 JDK 17+。启动失败可查看 `data/logs/app.log`。

## 示例剧本

仓库内置两个演示剧本：

- `scenarios/timecop_1924`：中文示例剧本
- `scenarios/harbor_signal`：英文示例剧本（English demo）

你也可以：

- 在门户页导入其他剧本 zip
- 在「AI 剧本工坊」从空白/现有剧本创建自己的剧本
- 通过 AI 助手辅助生成、校验、试玩和发布

## 验证下载文件

Release 资产旁附有 `.sha256` 校验文件，可验证下载文件是否完整：

```powershell
# Windows PowerShell
Get-FileHash .\Wanxiang-Engine-0.1.0-Windows.zip -Algorithm SHA256
```

```bash
# Linux / macOS
sha256sum -c Wanxiang-Engine-0.1.0-Windows.zip.sha256
```

公开仓库通过 GitHub Actions 构建的 Release 会生成 Artifact Attestation，可使用 GitHub CLI 验证构建来源：

```bash
gh attestation verify Wanxiang-Engine-0.1.0-Windows.zip -R CHENZHIJIE255/wanxiang-engine
```

也可以从源码自行构建：

```bash
git checkout v0.1.0
cd web && npm ci && npm run build && cd ..
mvn -q -DskipTests package
```

## 参与贡献

欢迎提交 Issue 和 Pull Request；提交前请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)，安全漏洞请按 [SECURITY.md](SECURITY.md) 私下报告，不要公开提交：

- 报告问题时请附上版本、操作系统、复现步骤和相关日志（先脱敏，不要贴 API Key、真实存档或秘密内容）
- 提交前运行 `mvn verify`，以及 `cd web && npm run test:unit && npm run check:i18n && npm run build`；前端 E2E 可用 `cd web && npm run test:e2e`
- 修改 `web/src` 后请运行 `npm run build` 并一并提交 `src/main/resources/static/` 产物
- 不引入 AGPL 代码；新增第三方依赖时同步更新 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- API 错误统一为英文 JSON；前端文案保持中文 / 英文双语对齐
- 除非另有说明，贡献内容按本项目的 Apache-2.0 许可证发布

## 第三方依赖

第三方组件与许可证信息见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 许可证

本项目基于 [Apache License 2.0](LICENSE) 开源，许可证全文见根目录的 `LICENSE` 文件。
