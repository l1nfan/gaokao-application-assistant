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
- 游客浏览：未登录可查公共数据、体验智能推荐；加入方案/保存等操作提示登录
- 管理后台：数据总览、趋势图、用户管理、参数配置、数据导入状态
- 方案分享：8 位只读分享码，公开 `/share/{code}` 页面，不含账号隐私

## 技术栈

- 后端：Spring Boot 3.4、Spring Cloud Gateway、MyBatis-Plus、MySQL 8、Redis、JWT、PDFBox
- 前端：Vue 3、Vite 6、Element Plus、ECharts、Pinia、Vue Router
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
4. 启动后端（Windows）：
   ```text
   cd fyp-server
   .\restart-service.ps1 -Module user-service -Port 8081 -HealthPath /api/user/ping
   .\restart-service.ps1 -Module data-service -Port 8082 -HealthPath /api/data/ping
   .\restart-service.ps1 -Module recommend-service -Port 8083 -HealthPath /api/recommend/ping
   .\restart-service.ps1 -Module gaokao-gateway -Port 8080 -HealthPath /actuator/health
   ```
5. 启动前端：
   ```text
   cd fyp-web
   npm install
   npm run dev
   ```
6. 访问 `http://127.0.0.1:5173/`。

## 演示账号

| 角色 | 账号 | 密码 |
|---|---|---|
| 考生 | `stu001` | `654321` |
| 家长 | `par001` / `par002` | `123456` |
| 管理员 | `admin` | `admin123` |

游客无需登录即可浏览院校/专业/录取/一分一段；推荐可体验，加入方案等写操作会提示登录。

## 数据说明

- 历史数据覆盖 2022–2025 年。
- 2026 年已补充广东省一分一段、控制线和本科批院校专业组投档线；2026 专业级录取明细尚未统一公开。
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
node scripts/ui_smoke.mjs
```

更多说明见 [docs/项目说明.md](docs/项目说明.md)。

## 个人文稿

论文、毕业设计相关文稿默认不纳入公开仓库；如需提交，需先确认内容和公开范围。

## License

见 [LICENSE](LICENSE)。
