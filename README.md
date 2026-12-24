# 万象引擎（Wanxiang Engine）

[English](README.en.md) | 中文

一个本地运行的 AI 文字跑团引擎：用默认的确定性规则管理世界状态、角色知识与秘密边界，让大模型负责叙事和角色表演，同时支持多剧本、存档回滚、AI 剧本工坊和剧本包导入导出。

- 本地优先：数据保存在本机，不需要账号和云端服务
- 兼容 OpenAI 接口：支持 DeepSeek、OpenAI、OpenRouter、Ollama、LM Studio 等
- 内置离线 Mock 模式，不配置模型也可以体验流程
- 中文 / English 双语界面

## 主要功能

### 游玩

- 多剧本门户：选择、导入、导出和切换剧本
- 五阶段回合流水线：世界事实 → 角色 Agent → 叙事 → 记录 → 审校
- 角色拥有独立知识、记忆、关系与目标，不会共享不该知道的秘密
- 结构化记忆、线索图鉴、物品栏、支线任务、威胁、定时事件
- 关系与态度、劝说提案、异步私聊、队伍与 NPC 状态
- 自定义主角卡，可调整公开身份、性格、能力、物品、动机、秘密和信念
- 命名存档槽、导出/导入存档、回滚到之前回合
- SSE 阶段进度，叙事通过校验后一次性展示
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

### Windows 便携版

从 Releases 下载 Windows 便携包，解压后双击 `run.bat`（或运行 `scripts\run.ps1`），浏览器打开：

```text
http://localhost:18080
```

便携包内置精简 JRE 17，无需另外安装 Java。

### 源码运行

需要 Java 17 和 Maven：

```bash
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

> `scripts/run.sh` 在未指定 `WANXIANG_RUN_JAR` 时，会自动在 `target/` 的本地构建产物与 `deploy.sh` 复制出的 `runtime/` 稳定副本之间选择较新的 jar：
> - 本地 `mvn package` 后直接运行，使用最新 `target/` jar；
> - `scripts/deploy.sh` 会把 jar 复制到 `runtime/` 并让线上服务从该副本启动，这样其他终端执行 `mvn clean` 不会删除正在运行的 jar；
> - 如需固定 jar，使用 `WANXIANG_RUN_JAR=target/wanxiang-engine-0.1.0.jar scripts/run.sh`。

### 配置模型

首次启动后进入页面右上角「API 设置」：

1. 选择服务商预设（DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / 自定义）
2. 填写 API Key（本机端点可留空）
3. 确认 Base URL 和模型名
4. 点击「保存并测试连接」

配置保存在本地 `config/llm-settings.json`。不配置也可以保持离线 Mock 模式，用于体验界面和回合流程。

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
- 默认仅允许同源访问；确需跨域（如本地前端开发端口）时通过 `wanxiang.web.allowed-origins` 显式填写精确 Origin 列表，禁止 `*`
- 导入外部剧本或参考资料前请确认来源可信；剧本内容和网页内容都可能包含针对 AI 的诱导文本

## 目录结构

```text
scenarios/                 剧本包（例如示例子剧本）
web/                       前端源码（Vue 3 + Vite + Naive UI）
src/main/java/             后端源码（Spring Boot）
src/main/resources/        提示词 XML、静态前端产物、数据库迁移
scripts/                   启动与部署脚本
config/                    本地配置目录（密钥文件不随仓库提交）
data/                      本地运行数据（存档、快照、日志，不随仓库提交）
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

当前版本仍处于早期阶段（0.x），接口、剧本格式和存档格式可能随版本演进；升级前建议备份 `data/` 与 `config/`。

从改名前的旧版本升级时，如果新数据库 `data/wanxiang.mv.db` 尚不存在且检测到旧 `data/lingdi.mv.db`，启动时会自动复制迁移旧库（保留旧文件作为备份）；如需关闭迁移可设置 `--wanxiang.migrate-legacy-data=false`。

## 示例剧本

仓库内置两个演示剧本：

- `scenarios/timecop_1924`：中文示例剧本
- `scenarios/harbor_signal`：English demo scenario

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

后续版本在公开仓库通过 GitHub Actions 构建时会生成 Artifact Attestation，可使用 GitHub CLI 验证构建来源：

```bash
gh attestation verify Wanxiang-Engine-0.1.0-Windows.zip -R CHENZHIJIE255/wanxiang-engine
```

也可以从源码自行构建：

```bash
git checkout v0.1.0
cd web && npm ci && npm run build && cd ..
mvn -q -DskipTests package
```

## 第三方依赖

第三方组件与许可证信息见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 许可证

本项目基于 [Apache License 2.0](LICENSE) 开源，许可证全文见根目录的 `LICENSE` 文件。
