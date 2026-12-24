万象引擎 Wanxiang Engine __VERSION__ - Windows 便携包
================================================

一、启动
1. 将 zip 解压到任意文件夹（尽量使用普通英文/中文路径）。
2. 本包已内置 Windows x64 精简 JRE 17（jre/ 目录），通常无需安装 Java。
3. 双击 run.bat（推荐），或右键 run.ps1 选择“使用 PowerShell 运行”。
4. 浏览器会自动打开 http://localhost:18080 。
   如未自动打开，请手动访问该地址。
5. 首次运行如出现 Windows 防火墙提示，允许“专用网络”访问即可。
6. 修改端口：在 CMD 中执行 `set PORT=18081` 后再运行 run.bat。

二、配置模型
1. 首次启动默认是离线 Mock 模式；可先体验界面和回合流程。
2. 打开页面右上角「API 设置」（或访问 http://localhost:18080/#setup）。
3. 选择服务商预设（DeepSeek / OpenAI / OpenRouter / Ollama / LM Studio / 自定义），填写 API Key、Base URL、Model。
4. 本机/内网地址（如 http://localhost:11434/v1）可以不填 API Key；远程服务需要填写。
5. 配置保存在本机 config/llm-settings.json，不会上传到其他服务器。
6. 页面中不包含任何默认 API Key；config/application.example.yml 仅为示例配置。

三、数据位置与升级
- 存档、日志、快照和运行数据保存在当前目录的 data/ 下。
- 升级版本前请备份 data/ 与 config/。
- 旧版 data/lingdi.mv.db 会在新库不存在时于启动时自动复制为 data/wanxiang.mv.db（保留旧文件备份）。
- 不要把 data/ 或带 API Key 的 config/llm-settings.json 发给别人。

四、安全提示
- 本程序为本地单用户服务，没有登录认证；不要直接暴露到公网。
- 联网检索 / 网页读取默认关闭，开启后 AI 编辑器才会访问外网。
- 导入外部剧本或参考资料前请确认来源可信。
- 项目不收集遥测数据；API Key 在日志与错误输出中会脱敏。

五、目录说明
- wanxiang-engine-__VERSION__.jar：引擎主程序
- jre/：Windows x64 精简 Java 运行环境
- run.bat / run.ps1：启动脚本
- scenarios/：示例剧本
- config/application.example.yml：配置示例
- LICENSE / THIRD_PARTY_NOTICES.md：项目许可证与第三方组件说明
- VERSION.txt：版本、提交号与校验信息

更多说明见项目主页的 README。
