# 安全策略 / Security Policy

## 支持版本 / Supported Versions

| Version | Supported |
| --- | --- |
| 0.1.x | ✅ |
| Other / 其他 | ❌ |

## 报告安全漏洞 / Reporting a Vulnerability

请不要在公开 Issue、Discussion 或 Pull Request 中披露安全问题，也不要附带真实的 API Key、存档、秘密文本或个人数据。

请通过 GitHub Private Vulnerability Reporting 私下报告：

<https://github.com/CHENZHIJIE255/wanxiang-engine/security/advisories/new>

报告中请尽量包含：

- 受影响的版本或 commit
- 操作系统与部署方式（Windows 便携版 / 源码运行）
- 漏洞描述与影响范围
- 最小复现步骤或 PoC（如适用）
- 你认为可行的修复方向（可选）

维护者会尽快确认收到并评估影响。修复发布前请避免公开细节。

Please do not disclose security issues in public issues, discussions, or pull requests, and never include real API keys, saves, secret text, or personal data. Report privately through GitHub Private Vulnerability Reporting:

<https://github.com/CHENZHIJIE255/wanxiang-engine/security/advisories/new>

## 安全边界与范围 / Scope

我们关注与以下方面相关的问题：

- API Key、配置文件、运行数据、存档与秘密内容的泄露或越权读取
- 剧本/存档 zip 导入导出中的路径穿越、符号链接或资源耗尽
- 编辑器草稿路径沙箱逃逸、越界读写
- 秘密隔离、知识边界校验、审校失败放行等引擎安全问题
- 默认 CORS、静态资源、本地服务暴露面相关的安全缺陷

以下通常不属于安全漏洞：

- 用户主动将本地服务直接暴露到公网且未加认证、反向代理或访问控制
- 用户把 API Key、真实存档或秘密内容主动发到公开 Issue / 日志中
- 仅影响本地 Mock 模式、且不造成数据越权或代码执行的界面/文案问题

## 安全建议 / Security Tips

- 不要将 `http://localhost:18080` 直接暴露到公网；如需远程访问，请使用 VPN 或带认证的反向代理
- 不要提交 `config/application.yml`、`config/llm-settings.json`、`data/`、`backups/` 或真实剧本存档
- 粘贴日志、截图或 Issue 内容前先脱敏
- 发现密钥可能已泄露时，立即在模型服务商处吊销并更换
