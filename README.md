# 高考志愿辅助填报系统（gaokao-application-assistant）

基于 Spring Boot + Vue 3 的高考志愿辅助填报系统，提供院校/专业/录取数据查询、一分一段位次换算、智能推荐、志愿方案评估、家长只读查看、管理后台等能力。

## 功能概览

- 院校查询：院校列表、详情、历年投档线
- 专业查询：专业聚合、招生计划、专业录取分
- 录取检索：按省份/年份/科类/批次/分数/位次/院校/专业组合筛选
- 一分一段：分数 ↔ 位次换算、批次控制线
- 智能推荐：结合考生档案与家庭偏好生成冲/稳/保清单
- 志愿填报：方案 CRUD、拖拽排序、确认提交、家长只读查看
- 方案评估：概率内核、风险等级、方案对比、CSV/PDF 导出、只读分享
- AI 志愿助手（DeepSeek）：推荐页内嵌“一句话帮我填条件 + AI 解读”，方案评估页内嵌“AI 体检”；不新增独立 AI 页面，AI 不直接计算位次/概率
- 游客浏览：未登录可查公共数据、体验智能推荐；加入方案/保存等操作提示登录
- 管理后台：数据总览、趋势图、用户管理、参数配置、数据导入状态
- 方案分享：8 位只读分享码，公开 `/share/{code}` 页面，不含账号隐私

## 技术栈

- 后端：Spring Boot 3.4、Spring Cloud Gateway、MyBatis-Plus、MySQL 8、Redis、JWT、PDFBox
- 前端：Vue 3、Vite 6、Element Plus、ECharts、Pinia、Vue Router
- AI：DeepSeek OpenAI 兼容接口（可配置 Base URL/模型；未配置 Key 时 AI 入口自动隐藏，不影响原有功能）
- 数据：招生计划约 329 万行、专业录取约 252 万行、一分一段约 11.5 万行、院校投档约 53.5 万行
- 测试：Python 接口验收脚本、Edge headless UI 冒烟、JMeter 并发测试

## 仓库结构

```text
fyp-server/           Spring Boot 多模块后端
  gaokao-common/      公共组件、JWT、UserContext、异常处理
  gaokao-gateway/     网关鉴权、路由
  user-service/       用户/档案/家长绑定
  data-service/       院校/专业/录取/一分一段/后台数据
  recommend-service/  推荐、概率内核、志愿方案、PDF 导出
fyp-web/              Vue 3 前端
db/                   数据表结构与业务表结构
scripts/              数据导入、清洗、诊断与验收脚本
docs/                 项目说明、JMeter 报告
```

## 本地运行

1. 准备 MySQL 8、Redis，并创建数据库 `gaokao`。
2. 在 `fyp-server/.env` 配置数据库和内部令牌（该文件不会提交到 Git）。
3. 导入数据（数据源不在仓库中，需自备 `gaokao/` arrow 数据集）：
   ```text
   python scripts/import_data.py
   python scripts/refresh_major_stats.py
   python scripts/refresh_filter_options.py
   ```
4. 一键启动后端和前端：
   ```text
   powershell -ExecutionPolicy Bypass -File scripts/start-dev.ps1
   ```
   也可以按模块手动启动（见 `fyp-server/restart-service.ps1`）。
5. 访问 `http://127.0.0.1:5173/`。
6. 生产构建：
   ```text
   powershell -ExecutionPolicy Bypass -File scripts/build-prod.ps1
   ```
7. 可选：配置 AI 志愿助手（DeepSeek）
   - 复制 `fyp-server/.env.example` 为 `fyp-server/.env`，或在已有 `.env` 中补充：
     ```text
     DEEPSEEK_API_KEY=sk-你的Key
     AI_BASE_URL=https://api.deepseek.com/v1
     AI_MODEL=deepseek-chat
     ```
   - 重启 `recommend-service` 后，推荐页会显示“AI 帮我填条件/解读本次结果”，方案评估页会显示“AI 体检”。
   - 未配置 Key 时前端自动隐藏 AI 入口；AI 只发送省份、分数、位次、科类与偏好，不发送姓名、手机号、账号。
   - 第一版不新增 AI 路由/导航页，全部嵌入现有推荐页和方案评估页。
8. 可选：配置 QQ 邮箱验证码
   - 在 `fyp-server/.env` 中填写：
     ```text
     MAIL_ENABLED=true
     MAIL_HOST=smtp.qq.com
     MAIL_PORT=465
     MAIL_USERNAME=你的QQ邮箱@qq.com
     MAIL_AUTH_CODE=QQ邮箱SMTP授权码
     MAIL_FROM=你的QQ邮箱@qq.com
     ```
   - `MAIL_AUTH_CODE` 是 QQ 邮箱设置中开启 SMTP 后生成的授权码，不是登录密码。
   - 重启 `user-service` 后，注册和找回密码会通过邮箱发送 6 位验证码；本地将 `MAIL_ENABLED=false` 时返回 mock 验证码，便于开发调试。
   - 注册邮箱会写入 `sys_user.email`，并受唯一索引保护；找回密码支持新邮箱账号和旧手机号账号两种方式。

## 演示账号

| 角色 | 账号 | 密码 |
|---|---|---|
| 考生 | `stu001` | `654321` |
| 家长 | `par001` / `par002` | `123456` |
| 管理员 | `admin` | `admin123` |

游客无需登录即可浏览院校/专业/录取/一分一段；推荐可体验，加入方案等写操作会提示登录。

## 数据说明

- 历史数据覆盖 2022–2025 年。
- 2026 年已补充广东省一分一段、控制线和本科批院校专业组投档线；并从深圳大学官方招生网补充 2026 广东分专业录取 145 行（物理 105 / 历史 40），其他学校 2026 专业级数据仍需逐校补充。
- 概率内核支持 `EASIEST/HARDEST/MEDIAN` 三种院校专业门槛聚合策略，可在 `sys_config.model.aggregate.strategy` 配置；默认 EASIEST。
- 分享码 30 天有效；登录/推荐/公共数据接口在网关限流。
- 大型原始数据集、数据库备份、`.env`、构建产物和本机临时文件不纳入 Git。
- 西藏暂无一分一段数据；2021 年及以前没有源数据。

## 测试

```text
python scripts/test_module4.py
python scripts/test_module5.py
python scripts/test_module6.py
python scripts/test_module7.py
python scripts/test_module8.py
python scripts/test_module9.py
python scripts/test_module10.py
python scripts/test_gd2026.py
python scripts/test_model_strategies.py
python scripts/test_ai.py
node scripts/ui_smoke.mjs
```

AI 功能验收（需要先配置 DeepSeek Key）：
- 推荐页：输入一句话 → 确认条件 → 生成推荐 → 生成 AI 解读；
- 方案评估页：点击“AI 体检”，检查问题/依据/建议是否来自当前方案数据；
- 未配置 Key 时：AI 入口隐藏，原表单、推荐和方案评估不受影响。

更多说明见 [docs/项目说明.md](docs/项目说明.md)。

## 个人文稿

论文、毕业设计相关文稿默认不纳入公开仓库；如需提交，需先确认内容和公开范围。

## License

见 [LICENSE](LICENSE)。
