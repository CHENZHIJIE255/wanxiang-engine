# 参与贡献 / Contributing

感谢愿意改进万象引擎！提交 Issue 或 Pull Request 前请先阅读本文件。

## 开发环境

- JDK 17+
- Maven
- 仅修改后端或运行测试不需要 Node.js
- 修改前端 / 开发测试需要 Node.js 20+（`web/` 使用 Vue 3 + Vite 6 + Naive UI）

## 常用命令

```bash
mvn -q test                                      # 后端测试（内存 H2 + Mock LLM，不需要 API Key）
mvn -q clean verify                              # 全量测试 + JaCoCo 行覆盖率门禁
mvn -q -DskipTests package                       # 生成 target/wanxiang-engine-0.1.0.jar

cd web && npm run test:unit                      # 前端 Vitest
cd web && npm run check:i18n                     # 中英文文案 key / 占位符对齐检查
cd web && npm run build                          # 输出到 src/main/resources/static/
cd web && PLAYWRIGHT_CHANNEL=chrome npm run test:e2e
```

`src/main/resources/static/` 的构建产物已纳入仓库跟踪；修改 `web/src/` 后必须运行 `npm run build` 并一并提交。

## 提交规范

- 一个 Pull Request 聚焦一个明确目标，避免混入无关重构或格式化改动
- 提交前运行 `mvn -q clean verify`；涉及前端时再运行 `npm run test:unit && npm run check:i18n && npm run build`
- 测试与功能行为变化请补充或更新对应测试
- 修复 Bug 时尽量说明根因、影响范围与验证方式

## 代码约定

- Java 函数名、测试方法名使用英文；注释可以使用中文
- 数据与安全边界由引擎拥有：校验、秘密隔离、审校、授权和落库逻辑不要交给模型自由决定
- 不要在 Java、测试或提示词中硬编码示例剧本内容
- 不要在提示词中使用元词「玩家 / 主角」，使用 `{{protagonist}}` 或实际角色名
- API 错误使用英文 JSON：`{"error":"..."}`
- 前端文案同时更新 `web/src/locales/zh.js` 与 `web/src/locales/en.js`
- 不引入 AGPL 代码；新增第三方依赖时同步更新 `THIRD_PARTY_NOTICES.md`
- 除非另有说明，贡献内容按 Apache-2.0 许可证发布

## 提交前检查

- [ ] 没有提交 API Key、`config/llm-settings.json`、`config/application.yml`、`data/`、`backups/` 或真实存档/秘密内容
- [ ] 没有提交 `web/node_modules/` 或临时日志
- [ ] 测试通过，前端构建产物已同步
- [ ] 涉及界面改动时确认中英文文案均正常

## 安全问题

请勿在公开 Issue 中报告安全漏洞，按 [SECURITY.md](SECURITY.md) 私下提交。

---

## English Summary

- Requirements: JDK 17+, Maven; Node.js 20+ only when working on `web/`.
- Run `mvn -q clean verify` before submitting; for frontend changes also run `cd web && npm run test:unit && npm run check:i18n && npm run build`, and commit the updated `src/main/resources/static/` output.
- Keep PRs focused, add tests for behavior changes, use English identifiers for Java methods/tests, keep API errors as English JSON, and update both `zh.js` and `en.js` for UI text.
- Do not commit secrets, `config/application.yml`, `config/llm-settings.json`, `data/`, `backups/`, real saves, or `web/node_modules/`.
- Do not introduce AGPL code; update `THIRD_PARTY_NOTICES.md` for new dependencies.
- Report security issues privately as described in [SECURITY.md](SECURITY.md).
