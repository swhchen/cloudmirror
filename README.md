# 云镜推演（CloudMirror Deduction）

> 面向云原生系统的**故障传播分析与恢复决策平台**。
> 在无限画布上装配一套云系统（机器 / 容器 / 服务 / 端口 / 型号），先判「能不能运行」，
> 再算「故障会波及谁、多久到」，最后给「怎么救最划算、救完会不会更糟」。

**当前版本：v0.11.0**（2026-12）｜校赛版　·　后端 91 个测试全绿　·　前端 15 个单测全绿

> v0.11 新增：规则阈值表（`asm_rule_config`，权重/级别/阈值可在线调，界面「⚙ 规则」可编辑）、批量推演实验接口（加权模型 vs 朴素跳数，出 CSV 矩阵）、一键分析报告（HTML → 打印即 PDF），外加 33 个拓扑的对比实验、真实注入对照与 k6 压测。详见 [`docs/升级说明-v0.11.md`](docs/升级说明-v0.11.md)、[`experiments/README.md`](experiments/README.md)、[`perf/README.md`](perf/README.md)。
>
> v0.10 升级要点见 [`docs/升级说明-v0.10.md`](docs/升级说明-v0.10.md)：故障传播补上重试/超时/熔断/降级语义、连线参数可在界面上改（PUT）、导入导出不丢链路参数、恢复方案 Pareto 前沿（散点图 + 明细表）、AI 诊断可追溯、工程归属隔离、前端可撤销操作与统一提示。

![装配画布](docs/screenshots/scenario-26.png)

---

## 一、这是什么

云原生系统服务多、依赖深，一次故障会沿调用链扩散。现有工具各管一段：Kubernetes 负责编排自愈，Prometheus 负责监控告警，Chaos Mesh 负责故障注入，链路追踪负责事后定位——但没人回答「这套系统**现在能不能跑**」「故障会**传到哪、多严重**」「**先救谁**最划算」。

云镜推演把这三件事串成一条可复现的证据链：

1. **装配预检**：13 条规则（R01–R13）检查端口冲突、资源超配、依赖缺失、网络不可达、入口不可达、环路、主备不完整、重试风暴……
2. **故障推演**：多源反向 BFS + 容量感知 + 依赖冗余度 + 时间窗 + **重试放大 / 超时等待 / 熔断截断 / 可降级吸收**，输出受影响节点、传播路径、「必崩/可能」分级与到达时刻。
3. **恢复决策**：重启 / 切备 / 隔离三策略五维评分，多动作恢复序列先做 **Pareto 非支配排序**（耗时/成本/风险互不支配），再给推荐项，并做级联失效分析。
4. **复盘**：校验、推演、恢复、AI 诊断全部落库，支持历史回看、拓扑 JSON 导入导出，同一输入永远同一结论。

> 边界：本作品是**演练沙盘**，不接入生产监控；恢复时间/成本/风险为模型估算值。仓库里的 `experiments/injection/` 是论文用的对照实验，用 Docker 真注入一次、验证模型方向，不属于产品运行时能力。

---

## 二、怎么跑起来

### 给普通用户（不装开发环境）

在 [Releases](https://github.com/swhchen/cloudmirror/releases) 下载 `云镜推演-校赛版-可运行.zip`，解压后按包里的 `启动说明.txt`：

1. 装 JDK 17+
2. `cd backend && java -jar cloudmirror.jar --spring.profiles.active=h2`
3. 用任意静态服务器指向 `frontend/dist`（`npx serve` 或 `python -m http.server 4173`）
4. 浏览器打开 `http://127.0.0.1:4173`

### 给开发者（从源码）

**环境**：JDK 17+、Node 18+、Maven（或 IDEA 自带）

```bash
# 0. 数据库口令不再写在代码里：复制一份本机配置（已被 .gitignore 忽略）
cd backend/src/main/resources
copy application-local.yml.example application-local.yml   # Windows
# cp application-local.yml.example application-local.yml  # Linux/macOS
# 然后在 application-local.yml 里填自己的 MySQL 口令

# 1. 后端（MySQL，local profile）
cd backend
mvn -DskipTests package
java -jar target/cloudmirror.jar --spring.profiles.active=local

# 也可以用环境变量，不建配置文件：
# MYSQL_PASSWORD=你的口令 java -jar target/cloudmirror.jar

# 不想装 MySQL 就用 H2：
# java -jar target/cloudmirror.jar --spring.profiles.active=h2

# 2. 前端
cd ../frontend
npm install
npm run dev        # http://127.0.0.1:5173
npm test           # 前端单测（vitest）
```

- 健康检查 <http://127.0.0.1:8080/api/health>（会返回版本号与数据库延迟）
- 接口文档 <http://127.0.0.1:8080/swagger-ui.html>
- 数据文件在 `backend/data/`（H2）或 MySQL 库 `cloudmirror`，删掉即清库

### AI 服务（可选）

```bash
cd ai-service
pip install -r requirements.txt
python -m uvicorn app.main:app --port 8010
```

不启动也能用：后端会自动降级到本地规则（页面会标注来源）。

### 一键脚本

| 脚本 | 作用 |
| --- | --- |
| `scripts/一键启动.bat` | 后端（H2）+ 前端演示服（4173） |
| `scripts/启动后端-H2.bat` | 不装 MySQL 也能跑 |
| `scripts/启动前端-演示.bat` | 构建 + 演示模式（4173） |
| `scripts/启动AI服务.bat` | Python AI 服务（8010，可选） |

---

## 三、五分钟看效果

1. 打开页面，右上角切到工程 **「测试-电商全量26节点」**（26 节点 / 48 连线 / 2 冗余组）
2. 点 **「校验可运行性」** → 可运行 · 100 分
3. 右键 **MySQL-主** → 注入故障 `node_down / critical`
4. 点 **「推演分析」** → 看直接/间接影响、传播路径、`+0.5s` 到达时间
5. 点 **「恢复方案」** → 三策略对比；注意级联提示：`MySQL-备 接管后 4.8/4.0，超 20% 被拖垮`
6. 点 **「增强分析」** → 关键单点（割点）、隔离切口、多动作序列、级联风险
7. 点 **「AI 诊断」** → 大模型或降级规则版说明

想从零搭这套拓扑：运行 `scripts/seed_full_scenario.ps1`（通过接口一键创建 26 节点工程）。

---

## 四、技术栈

| 层 | 选型 | 端口 |
| --- | --- | --- |
| 前端 | Vue 3 + Vite，**自绘 SVG 无限画布**（不依赖 Vue Flow / AntV G6） | 5173 / 4173 |
| 后端 | Spring Boot 3.3.5 + MyBatis-Plus + Java 17（不用 Lombok） | 8080 |
| 数据库 | MySQL 8（本地可切 H2） | 3306 / 内置 |
| AI 服务 | Python 3.11 + FastAPI，OpenAI 兼容接口，三层降级 | 8010 |
| 部署 | Docker Compose（mysql / ai / backend / frontend） | 见下 |

---

## 五、工程与测试

| 项 | 数量 |
| --- | --- |
| 数据表 | 19 张（装配 / 故障 / 校验快照 / 推演快照 / 恢复快照 / 冗余组 / AI 诊断 / 规则配置） |
| 接口 | 15 个控制器、40 个接口（连线支持 PUT 改参数） |
| 节点类型 | 11 类（宿主机 / 虚拟机 / K8s / Pod / 容器 / 服务 / 中间件 / 对象存储 / 网关 / Ingress / 外部系统） |
| 校验规则 | 13 条（R01–R13，开关/权重/级别/阈值可在线配置） |
| 后端测试 | **91 个**（规则、传播、恢复与 Pareto、级联、实验、数据一致性、接口集成、性能） |
| 前端测试 | **15 个**（撤销重做栈、格式化纯函数，vitest） |
| UI 端到端 | **23 步**（CDP 真实点击：主链路 14 步 + 进阶交互 9 步） |
| 对比实验 | **33 个拓扑**（5–200 节点），模型 vs 朴素基线，最慢 45 ms |
| 真实注入 | 3 层 Docker 链路，200 ms 延迟 / 宕机两场景实测 |
| 压测 | k6：20 节点 15,785 req/s（P95 1.17 ms），200 节点 985 req/s（P95 18.89 ms） |
| 性能 | 500 节点 / 1000 边全量校验约 1.6 ms（13 条规则） |
| CI | GitHub Actions：后端 `mvn test` + 前端 `vitest`/`build` + AI 服务自检 |

### 对比实验与压测怎么跑

```bash
python experiments/gen_topologies.py   # 33 个拓扑
python experiments/run_batch.py        # 调接口 → results/matrix.csv
python experiments/report.py           # → results/dashboard.html + 实验结论.md
pwsh -File experiments/injection/run_injection.ps1   # 真实注入对照（Docker）
k6 run perf/experiments.js             # 压测 /api/experiments/propagate
```

---

## 六、文档

| 文档 | 说明 |
| --- | --- |
| [`docs/工程设计说明.md`](docs/工程设计说明.md) | 架构、数据模型、算法、接口 |
| [`docs/开发计划.md`](docs/开发计划.md) | 阶段计划与完成情况 |
| [`docs/演示脚本.md`](docs/演示脚本.md) | 现场演示步骤 |
| `云镜推演-算法与功能详解.docx` | 算法公式、规则逐条、级联模型（参赛材料） |
| `云镜推演-答辩与PPT演示说明.docx` | 8 分钟讲稿、逐页脚本、25 问答（参赛材料） |

---

## 七、Docker 部署

```bash
copy .env.example .env      # 先填 MYSQL_ROOT_PASSWORD（可选填 LLM_API_KEY）
docker compose up -d --build
```

| 服务 | 地址 |
| --- | --- |
| 前端（nginx） | <http://localhost:8088> |
| 后端 | <http://localhost:8080/api/health> |
| AI 服务 | <http://localhost:8010/ai/health> |
| MySQL | 宿主机 `3307` → 容器 `3306` |

> 编排已补上 mysql / ai / backend 三级 healthcheck、`restart: unless-stopped`，口令改为从 `.env` 注入。
> 但开发机未装 Docker，**仍未实测**，只做了语法与镜像版本核对；上线前请在有 Docker 的机器上跑一次。

---

## 八、已知限制

- 未接入真实监控（Prometheus）与真实故障注入，时间/成本/风险为估算；
- 重试/超时/熔断/降级已建模，但仍是**静态图上的确定性推演**，没有做网络分区、队列积压的动态仿真；
- 级联分析的「平时负载占比」是假设值（默认 0.6，可配置），不是真实采集；
- 身份识别只解析调用方声明的用户（`X-User-Id` / `Bearer local-<id>`），**没有密码校验**，定位是单机与演示场景的工程归属隔离；
- Docker 编排未在本机实测。

## 九、目录结构

```
backend/    Spring Boot 后端（controller / service / mapper / entity / dto / sql）
frontend/   Vue 3 前端（views/ 主画布 · components/ 通用组件 · composables/ 状态逻辑 · utils/ 纯函数）
ai-service/ Python FastAPI AI 服务（证据绑定 prompt + 一次退避重试）
experiments/ 批量对比实验（拓扑生成 / 批量跑 / 看板）与真实注入对照
perf/       k6 压测脚本与结果、Actuator 指标说明
docs/       设计文档、演示脚本、升级说明、截图
scripts/    启动脚本、测试工程生成脚本
tools/      UI 端到端测试（CDP，零依赖）
.github/    CI 工作流（后端测试 / 前端测试与构建 / AI 服务自检）
```

## 十、约定

- 统一返回 `{ "code": 0, "message": "ok", "data": ... }`，错误码见 `common/ErrorCode.java`（含 403 越权）
- 每个请求带 `traceId`（响应头 `X-Trace-Id`），日志可搜
- Java 17 语言级别，不用 Lombok
- 口令/密钥一律走环境变量或 `application-local.yml`（已忽略），**不写进仓库**
- 不提交 `target/`、`node_modules/`、`data/`、`logs/`、`.env`
