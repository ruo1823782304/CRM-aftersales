# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# CRM 企业售后服务管理系统 — Claude Code 工作指南

## 项目概述

企业内部局域网 CRM 系统，管理合同新签→开票→回款→售后服务全流程。
供团队内部使用，前后端分离，通过 Nginx 反向代理局域网访问。

---

## 目录结构

```
d:\CRM-aftersale\                           ← 主工作目录
├── frontend/                               ← React 前端
│   ├── src/
│   │   ├── api/          ← 各模块 axios API 封装（contract.ts 等）
│   │   ├── pages/        ← 页面组件（按模块分文件夹）
│   │   ├── utils/request.ts  ← axios 实例，含统一错误拦截
│   │   ├── mock/data.ts  ← Mock 数据（部分页面仍在使用）
│   │   └── router/       ← 路由配置
│   ├── dist/             ← 构建产物，部署到 Nginx
│   └── vite.config.ts    ← 开发代理：/api → localhost:8080
│
├── RuoYi-Vue-master/                       ← 若依 Spring Boot 后端
│   ├── ruoyi-admin/src/main/java/com/ruoyi/controller/  ← 所有 CRM Controller
│   ├── ruoyi-system/src/main/java/com/ruoyi/system/
│   │   ├── domain/     ← 实体类（CrmContract.java 等）
│   │   ├── mapper/     ← Mapper 接口
│   │   ├── service/    ← Service 接口
│   │   ├── service/impl/  ← Service 实现
│   │   └── config/     ← 配置类（如 CrmScheduleConfig.java）
│   └── ruoyi-system/src/main/resources/mapper/system/  ← MyBatis XML
│
├── PRD_企业售后服务管理系统_V2.0.md        ← 产品需求文档
├── 新签信息页面_操作逻辑说明书.html        ← 新签页面操作说明
└── crm_tables.sql                          ← 数据库建表 SQL
```

---

## 技术栈

### 前端
- **React 18 + TypeScript**，构建工具 Vite 6
- **Ant Design v5**（组件库）
- **axios**（HTTP 客户端，封装在 `src/utils/request.ts`）
- **react-router-dom v6**（路由）
- **dayjs**（日期处理）
- **recharts**（图表）
- **react-resizable**（表格列宽拖拽）

### 后端
- **若依 RuoYi-Vue v3.9.2**（Spring Boot 3 + MyBatis）
- **JDK 17**，Maven 构建
- **MySQL 8**，数据库 `crm_db`，连接地址 `localhost:3306`，用户 `root`，密码 `8888`
- **Redis**（Session/缓存）
- 后端运行端口：**8080**

### 部署
- Nginx 托管 `frontend/dist/`，监听 **80** 端口
- `/api/*` 反向代理到后端 `localhost:8080`（去掉 `/api` 前缀）

---

## 常用命令

```bash
# 前端开发（代理到 localhost:8080）
cd d:\CRM-aftersale\frontend && npm run dev

# 前端构建（产物输出到 frontend/dist/）
cd d:\CRM-aftersale\frontend && npm run build

# 后端打包
cd d:\CRM-aftersale\RuoYi-Vue-master && mvn clean package -DskipTests

# 后端启动
cd d:\CRM-aftersale\RuoYi-Vue-master && java -jar ruoyi-admin/target/ruoyi-admin.jar
```

---

## 业务模块与文件对应关系

每个业务模块前端通常由两个页面组成：`List.tsx`（数据列表）和 `Anomaly.tsx`（异常视图）。

| 业务模块 | 前端页面 | 前端 API | 后端 Controller | 后端 Domain/Mapper |
|---------|---------|---------|----------------|-------------------|
| 首页看板 | `pages/Dashboard/index.tsx` | — | — | — |
| 我的待办 | `pages/Todo/index.tsx` | — | — | — |
| 任务汇总 | `pages/TaskSummary/` | — | — | — |
| 任务下发 | `pages/TaskDispatch/` | — | — | — |
| 合同新签 | `pages/Contract/List.tsx` | `api/contract.ts` | `CrmContractController.java` | `CrmContract.java` / `CrmContractMapper.xml` |
| 开票管理 | `pages/Invoice/` | `api/invoice.ts` | `CrmInvoiceController.java` | `CrmInvoice.java` |
| 回款管理 | `pages/Payment/` | `api/payment.ts` | `CrmPaymentController.java` | `CrmPayment.java` |
| 售后问题 | `pages/Issue/` | — (Mock) | — | — |
| 补丁推送 | `pages/Patch/` | `api/patch.ts` | `CrmPatchController.java` | `CrmPatch.java` |
| 客户回访 | `pages/Visit/` | `api/visit.ts` | `CrmVisitController.java` | `CrmVisit.java` |
| 走访巡检 | `pages/Inspection/` | `api/inspection.ts` | `CrmInspectionController.java` | `CrmInspection.java` |
| 其他服务 | `pages/OtherService/` | `api/otherService.ts` | `CrmOtherServiceController.java` | `CrmOtherService.java` |
| 客户管理 | `pages/Settings/` | `api/customer.ts` | `CrmCustomerController.java` | `CrmCustomer.java` |

> **Mock 状态**：售后问题、我的待办、任务汇总、任务下发模块当前仍使用 `mock/data.ts` 中的数据，尚未对接后端接口。

---

## 关键设计规范

### 前端

**API 请求规范**
- 所有请求通过 `src/utils/request.ts` 的 axios 实例，`baseURL: '/api'`
- 响应拦截器：`code !== 200` 时自动 `message.error` 并 `Promise.reject`
- Token 存储在 `localStorage.getItem('token')`，请求头 `Authorization: Bearer <token>`
- DELETE 请求用 query param 传 IDs：`request.delete('/crm/contract', { params: { ids: '1,2,3' } })`

**表格页面模式（Contract/List.tsx 为范例）**
- 搜索栏：`position: sticky; top: 0; zIndex: 20` 固定在顶部
- 表头：Ant Design Table `sticky={{ offsetHeader: searchBarH + 14 }}`
- 顶部横向滚动条：与表格内部滚动双向同步（通过 `useEffect` + DOM querySelector）
- 行选择：`rowSelection={{ selectedRowKeys, onChange: setSelectedRowKeys }}`
- 列宽拖拽：`react-resizable` + `localStorage` 持久化
- 分页：默认 20 条，可切换 50/100

**Modal.confirm / message 必须使用 App.useApp() 实例**

Ant Design v5 的 `Modal.confirm()`、`message.success()` 等静态方法在 React 18 + `ConfigProvider` 下会创建独立 React 根节点，导致弹窗/提示不显示。**禁止使用静态方法，必须通过 hook 获取实例：**

```typescript
// main.tsx 已用 <AntdApp> 包裹整个应用
import { App as AntdApp } from 'antd';
// <ConfigProvider><AntdApp><BrowserRouter>...</BrowserRouter></AntdApp></ConfigProvider>

// 页面组件中：
import { App } from 'antd';  // 不要 import message、不要用 Modal.confirm
export default function XxxList() {
  const { modal, message } = App.useApp();  // 通过 hook 获取

  // 删除确认弹窗
  modal.confirm({
    onOk() {
      return deleteXxx(selectedRowKeys as number[]).then(() => {
        message.success('已删除 N 条记录');
        setSelectedRowKeys([]);
        fetchData();
      });
      // 不要加 .catch(()=>{})，让拦截器显示错误，Modal 保持 loading 状态告知失败
    },
  });
}
```

**导出选中行模式**
```typescript
const ids = selectedRowKeys.length ? (selectedRowKeys as number[]) : undefined;
exportXxx(searchParams, ids);
// 后端：ids 有值时按 IDs 导出，无值时按 searchParams 过滤导出
```

### 后端

**Controller 规范**
- 包路径：`com.ruoyi.system.controller`（注意：物理文件位于 `ruoyi-admin/src/main/java/com/ruoyi/controller/`，但 `package` 声明为 `com.ruoyi.system.controller`）
- 删除端点：`@DeleteMapping("/{ids}")` + `@PathVariable Long[] ids`（路径变量，逗号分隔）
- 导出端点：接受可选 `@RequestParam(required = false) String ids`，有 ids 时按 ID 导出

**导入接口必须校验表头**

所有 `importData` 接口在读取 Excel 后，必须先校验表头是否与该模块的导入模板一致。表头不匹配时直接返回错误，不继续解析数据行。此规范适用于所有业务模块。

```java
// 定义该模块的必需表头（与 importTemplate 中 headers 数组保持一致）
String[] requiredHeaders = { "款项类型", "是否需要变更", "客户名称", "合同编号", ... };
Set<String> actualHeaders = hMap.keySet();
for (String rh : requiredHeaders) {
    if (!actualHeaders.contains(rh)) {
        wb.close();
        return AjaxResult.error("模板有误，请重新下载导入模板后重试");
    }
}
```

**MyBatis Mapper XML 规范**
- 模糊搜索：`LIKE concat('%', #{field}, '%')`（客户名称、产品模块、合同编号、负责人）
- 枚举精确匹配：关注标识、是否签署、各节点完成状态、办结状态
- 办结过滤：默认隐藏已办结（`is_concluded != '已办结'`），支持 全部/已办结/未办结

**关注标识（focus）自动计算**
- 字段类型：`VARCHAR(20)`（不是 INT）
- 计算方法：`CrmContractServiceImpl.calcFocus(Date maintainEnd, String isConcluded)`
- 触发时机：insert、update、每天凌晨 1:00 定时任务（`@Scheduled`，需 `CrmScheduleConfig.java` 的 `@EnableScheduling`）
- 值域：已超期 / 2周 / 4周 / 6周 / 60天内 / 90天内 / 大于90天 / 无需关注

**复合业务主键（合同新签）**
- 逻辑主键：`客户名称 + 产品模块 + 合同编号`
- 导入时 upsert：`selectByCustomerAndProduct(customerName, productMode, contractNo)`

---

## 数据库

- 数据库名：`crm_db`
- 若依初始化 SQL：`d:\CRM-aftersale\RuoYi-Vue-master\sql\ry_20231130.sql`
- CRM 业务表 SQL：`d:\CRM-aftersale\crm_tables.sql`

**重要 DDL 变更（已执行）**
```sql
-- focus 字段从 INT 改为 VARCHAR
ALTER TABLE crm_contract MODIFY COLUMN focus VARCHAR(20) DEFAULT NULL COMMENT '关注标识';

-- payment_round 字段从 VARCHAR(10) 扩大（实际回款笔次如 WH-20250815-16-1 超过10字符）
ALTER TABLE crm_invoice MODIFY COLUMN payment_round VARCHAR(100) DEFAULT '' COMMENT '回款笔次';
```

**字段长度注意事项**
- 新建表或新增字段时，编号类字段（合同编号、回款笔次等）至少用 `VARCHAR(100)`，不要用 `VARCHAR(10)` 等过短长度
- 名称类字段（客户名称、合同名称等）至少用 `VARCHAR(200)`

---

## 迁移包维护规范（强制）

项目根目录的 4 个 SQL 文件 + 前后端打包产物（`frontend/dist/`、`ruoyi-admin/target/ruoyi-admin.jar`）共同构成**完整迁移包**。任何时刻把这 4 个 SQL 顺序执行到空库 + 部署打包产物，必须能得到一个"用户/部门/角色/菜单/权限/字典完全一致、仅业务数据为空"的可用系统。

**4 个 SQL 文件的职责边界**

| 文件 | 内容 | 改动场景 |
|------|------|---------|
| `01_ruoyi_base.sql` | 若依框架的标准表结构 + 框架自带初始化数据（来源：`RuoYi-Vue-master/sql/ry_20260320.sql`） | 升级若依版本时才动；日常不改 |
| `02_crm_schema.sql` | CRM 业务表的**最终结构** + 对若依标准表的项目补丁（如 `sys_user.data_scope`） | 新建/修改 CRM 业务表、给若依表加字段 |
| `03_crm_init_data.sql` | CRM 菜单、角色、权限、字典等**系统配置**数据 | 新增/修改菜单、权限码、字典项、角色定义 |
| `04_user_dept_data.sql` | 真实**用户、部门、岗位、用户-角色、用户-岗位**绑定的快照 | 新增/修改用户、部门、用户角色绑定、密码 |

**改动 → SQL 文件的映射规则**

每当代码改动涉及以下场景，Claude 必须在同一次会话内就地更新对应 SQL，不再创建零散补丁：

- **新建/修改 CRM 业务表（DDL）** → 改 [02_crm_schema.sql](02_crm_schema.sql)，直接修改原 `CREATE TABLE` 语句，**不要**追加 `ALTER TABLE` 段
- **给若依标准表打补丁**（如新增 `sys_user.xxx` 字段） → 改 [02_crm_schema.sql](02_crm_schema.sql) 开头的"项目定制补丁"段，用 `information_schema` 判断后再 `ALTER`
- **新增/修改菜单、权限码、角色、字典** → 改 [03_crm_init_data.sql](03_crm_init_data.sql)，用 `INSERT ... ON DUPLICATE KEY UPDATE` 或先 `DELETE` 再 `INSERT`
- **新增/修改用户、部门、岗位、用户-角色绑定、密码** → 改 [04_user_dept_data.sql](04_user_dept_data.sql)，用 `REPLACE INTO`
- **后端 Java / 前端 React 代码** → 改完后由用户重新 `mvn clean package` + `npm run build`，产物自然进入迁移包

**幂等性约束**（4 个 SQL 必须可重复执行不报错）

- DDL：`CREATE TABLE IF NOT EXISTS`；`ALTER TABLE` 必须用 `information_schema` 包裹判断（参考 [02_crm_schema.sql:15-20](02_crm_schema.sql#L15-L20) `sys_user.data_scope` 的写法）
- 配置数据（菜单、字典、角色）：用 `INSERT ... ON DUPLICATE KEY UPDATE` 或 `REPLACE INTO`，禁用裸 `INSERT`
- 用户/部门数据（04）：统一用 `REPLACE INTO`
- 删除菜单/权限/字典：显式写 `DELETE FROM sys_menu WHERE menu_id = xxx`，不要靠主键冲突回避

**禁止事项**

- ❌ 不再在 `RuoYi-Vue-master/sql/` 下创建新的 `20260XXX_xxx.sql` 增量补丁（历史的不动，仅作归档）
- ❌ 不创建任何会破坏"重放 01→02→03→04 即得到完整可用系统"的 SQL
- ❌ 不在 04 中放业务数据（合同、客户、开票、回款等），04 只放系统配置型数据

**已合并的历史补丁记录**（仅供溯源，已全部合并入主 SQL）

- `20260413_remove_customer_service_training.sql` → 已并入 02（去 `training_freq`）
- `20260415_customer_business_key.sql` → 已并入 02（`uk_crm_customer_name_module` 唯一键）
- `20260415_customer_service_done_extra_fields.sql` → 已并入 02（`visit_email_feedback_time` + `remaining_issues`）
- `20260415_restore_crm_role_permissions.sql` → 已并入 03（菜单 3103-3110/3756/3765 + 权限授权）
- `20260416_backfill_responsible_user_ids.sql` → 一次性数据回填，结构已在 02，无需保留

---

## 工作方式约定

- **构建重启由用户操作**：代码改完后，SQL 由 Claude 自行执行；前后端构建和重启（`mvn clean package`、`npm run build`、`java -jar`）**不要执行**，列出操作步骤让用户自己来。仅删除大量数据等不可逆操作才需确认。
- **不要多余请求确认**：已有工具权限就直接执行，不要说"让我执行"或等用户 allow。
- **上下文压缩**：希望 Claude Code 控制上下文压缩连续失败次数阈值 `MAX_CONSECUTIVE_AUTOCOMPACT_FAILURES = 3`（该值为 Claude Code 内部常量，当前不可由用户配置，记录此偏好以备将来支持）。
- **方案前先解释推理**：给出方案之前，分步骤解释推理逻辑，指出不确定的地方，标出所做的假设。
- **严格审视计划**：当用户分享计划时，找出每一个可能出错的假设、被忽略的风险、以及导致失败的理由，不留情面。
- **严格保持在项目范围内**：仅在 CRM 售后服务管理系统（前端与后端）范围内工作。超出范围直接说明，不猜测。宁可暴露盲区，不给自信的错误答案。

---

## 已知规则与约定

- 若依权限注解：`@PreAuthorize("@ss.hasPermi('system:contract:list')")` 等，需要在系统菜单中配置对应权限才能访问
- 验证码已关闭（`captchaEnabled: false`）
- 前端 Mock 数据仍残留在部分页面（非 Contract 模块），后续接口对接时逐步替换
- 构建前端时忽略 chunk size 警告（> 500KB），不影响运行
- `destroyOnHidden`（Ant Design v5 Modal）：弹窗关闭时销毁表单状态，防止数据残留
