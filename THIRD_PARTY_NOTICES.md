# 万象引擎（Wanxiang Engine）第三方组件与许可证说明

本项目自身基于 Apache License 2.0 开源（见根目录 `LICENSE`）。本项目使用以下开源组件，各组件版权归其各自作者所有，许可证全文见对应项目/依赖包中的 LICENSE 与 NOTICE 文件。发布二进制分发包时请随包附带本说明。

## 后端（Java / Maven）

| 组件 | 版本（主要） | 许可证 | 用途 |
|---|---|---|---|
| Spring Boot / Spring Framework / Spring Data JPA / Spring Web | 3.3.4 | Apache-2.0 | 应用框架 |
| H2 Database Engine | 2.x | MPL-2.0 或 EPL-1.0 | 本地嵌入式数据库 |
| Jackson | 2.x | Apache-2.0 | JSON 序列化/反序列化 |
| Jackson XML (`jackson-dataformat-xml`) + Woodstox | 2.17.2 / 6.7.0 | Apache-2.0 | 提示词/标签 XML 配置解析（统一 `PromptXmlConfigs` 加载器） |
| Flyway (`flyway-core`) | 10.x | Apache-2.0 | H2 数据库基线迁移与 schema 版本管理 |
| Project Lombok | 1.18.x | MIT | 编译期样板代码生成 |
| jsoup | 1.17.2 | MIT | HTML 解析 |
| Readability4J | 1.0.8 | Apache-2.0 | 网页正文提取 |
| LangChain4j (`langchain4j-open-ai` 及传递依赖) | 1.25.0 | Apache-2.0 | LLM 接口、OpenAI 兼容调用与流式输出 |
| jtokkit | 1.1.0 | Apache-2.0 | token 计数与 Agent 提示词 token 预算（CL100K_BASE 估算） |
| Apache Commons Imaging | 1.0.0-alpha6 | Apache-2.0 | 读取 PNG 角色卡 tEXt 文本块 |
| java-diff-utils | 4.18 | Apache-2.0 | 修订快照行级 diff（Myers 算法） |

## 前端（Vue / Vite）

| 组件 | 版本（主要） | 许可证 | 用途 |
|---|---|---|---|
| Vue | 3.5.x | MIT | 前端框架 |
| Vue Router / vue-i18n | 11.x（vue-i18n） | MIT | 国际化 |
| Naive UI | 2.45.x | MIT | 组件库 |
| lucide-vue-next | 0.468.x | ISC | 图标 |
| @microsoft/fetch-event-source | 2.0.1 | MIT | 浏览器端 POST SSE 流式接收 |
| CodeMirror 6（codemirror、@codemirror/lang-json、@codemirror/lang-markdown、@codemirror/lint、@codemirror/state、@codemirror/view、@codemirror/theme-one-dark） | 6.x | MIT | 编辑器代码编辑、JSON/Markdown 语法高亮与 JSON lint |
| Vite / @vitejs/plugin-vue | 6.x / 5.x | MIT | 构建工具（仅构建期） |
| Playwright (`@playwright/test`) | 1.66.x | Apache-2.0 | 前端端到端冒烟测试（仅开发/测试依赖） |
| Vitest | 3.2.x | MIT | 前端组件单元测试运行器（仅开发/测试依赖） |
| Vue Test Utils (`@vue/test-utils`) | 2.6.x | MIT | Vue 组件单元测试工具（仅开发/测试依赖） |
| jsdom | 26.x | MIT | 前端组件测试 DOM 环境（仅开发/测试依赖） |

## 运行环境

| 组件 | 许可证 | 说明 |
|---|---|---|
| Eclipse Temurin JRE 17（Windows 便携包内置） | GPLv2 with Classpath Exception | 见包内 `jre/legal` 目录 |

## 兼容格式说明

- SillyTavern Character Card V2（PNG/JSON）与 World Info JSON 的导入/导出为本项目**独立实现的公开数据格式解析**，不包含、不复制 SillyTavern 的源代码。SillyTavern 本身采用 AGPL-3.0，本项目与 SillyTavern 无代码合并或派生关系。
- 本项目支持导入/导出的数据格式仅作为数据交换；不会执行外部角色卡、世界书中的脚本、宏或插件代码。

## 许可证合规提示

- Apache-2.0 组件：允许商用、修改与再分发；再分发时需保留许可证与 NOTICE，并在修改过的文件中标注修改。
- MIT / ISC 组件：再分发时保留版权声明与许可声明。
- MPL-2.0 / EPL-1.0（H2）：允许与闭源代码组合分发，但对 H2 本身或其修改版需继续按原许可证提供源代码。
- 更新依赖版本时请同步核对本文件。
