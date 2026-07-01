# 模块 D：开票 / 回款变更（字段 + 存储 + 页面）设计文档

> 来源需求：`20260615需求文档.md` 模块 D（D-1 ~ D-5）
> 定稿日期：2026-06-17
> 适用范围：开票变更（`crm_invoice_change`）与回款变更（`crm_payment_change`），两者逻辑完全对称。

---

## 1. 背景与现状

### 1.1 现状
- 一笔开票/回款，只要列表里 `need_change='是'`，由每天凌晨的 `@Scheduled` 全量任务（开票 01:20 / 回款 01:25）给它生成**一条**变更记录；`selectActiveByInvoiceId ... limit 1` 保证一笔只有一条，反复编辑即改这一条，**不留历史**。
- 变更列表通过 `invoice_id in (select id from crm_invoice where need_change='是')` **实时过滤**：源单据改回"否"，变更记录就从列表消失。
- 状态只有两档：`待提交` ↔ `已提交`，领导审批后又转回 `待提交`（循环），没有真正的终态。
- 变更页只有：查询、导出、生成变更；**无导入、无按状态筛选**。

### 1.2 目标
1. 加"是否生成变更"二次开关，避免误生成（D-1）。
2. 去掉定时全量生成，改"满足条件即时触发"（D-2）。
3. 状态分三档（待提交 / 待审批 / 已完结），已完结默认隐藏，页面加审批状态筛选（D-3）。
4. 变更记录留历史：每次生成落一条独立记录，次数自增、原因继承上次（D-4）。
5. 变更页加导入功能，用于历史变更铺底（D-5）。

---

## 2. 核心模型：变更记录的生命周期

```
开票/回款列表：need_change=是 ➜ 显示"是否生成变更"开关(generate_change)
                  两者都=是 + 保存
                        │ 触发生成（见 2.1 触发与去重规则）
                        ▼
   ┌──────────┐ 责任人填变更后  ┌──────────┐ 领导填审批结果 ┌──────────┐
   │  待提交   │ 时间+原因,提交 │  待审批   │ 审批时间自动记 │  已完结   │ ← 默认隐藏
   └──────────┘ ─────────────▶└──────────┘ ─────────────▶└──────────┘
        下次同一笔再变更（须上一条已完结）→ 新一条：次数+1、原因继承上一条、老记录永久保留
```

### 2.1 触发与去重规则（关键决策，取代"日期主键"方案）

**触发条件**：保存开票/回款时，若 `need_change='是'` 且 `generate_change='是'`。

**去重规则**：一笔单据**同一时刻只允许存在一条"未完结"变更**（`status != '已完结'`）。
- 触发时先查该笔单据是否已有未完结变更：
  - **已有** → 不新建，直接把源单据 `generate_change` 复位为 `否`（用户重复点击 / 每天乱点，不产生垃圾数据）。
  - **没有**（从未变更过，或上一条已"已完结"）→ 新建一条变更，随后把源单据 `generate_change` 复位为 `否`。
- 新建变更字段取值：
  - `status = '待提交'`
  - `change_count = MAX(该笔单据已有变更记录的 change_count) + 1`（用 MAX 而非 COUNT，避免历史导入次数有跳号时撞键）
  - `change_reason = 上一条（最近一条）变更的 change_reason`（继承；首条为空）
  - `change_round / change_amount / first_invoice_time(或 first_payment_time) / current_time` 取自源单据当前值（沿用现有 generate 逻辑的取数）
  - 冗余写入 `customer_name / contract_name / responsible`（见 3.2）

> 设计理由：用户真实意图是"领导审批过后再次生成才 +1"。这天然由"未完结唯一"表达——审批完结（已完结）后，下次触发查不到未完结记录，才会新建第 2 条。无需 `change_date` 字段与日期唯一键。

### 2.2 废弃变更的清理规则

源单据保存时若 `need_change` 改为 `否`：
- 若该笔存在一条未完结变更，且**仍停在 `待提交` 且 `changed_time` 与 `change_reason` 均为空**（无人填过）→ **自动删除**该条（避免空记录滞留）。
- 若该未完结变更已是 `待审批`（责任人已提交）或已是 `已完结` → **保留**为真实历史，不删。

### 2.3 状态流转

| 状态 | 含义 | 进入动作 |
|------|------|---------|
| 待提交 | 已生成，待责任人填写 | 触发生成时写入 |
| 待审批 | 责任人已填变更后时间+原因并提交 | `submitChange`：状态 `待提交` → `待审批`，自动算累计变更时间 |
| 已完结 | 领导已审批（终态） | `approveAndDispatch`：状态 `待审批` → `已完结`，`approval_time=now()` 自动记，`approval_result` 领导填（追加式保留历史） |

- 审批不再转回"待提交"（现状的循环逻辑废弃）。
- 列表默认仅显示 `status != '已完结'`；筛选栏新增"审批状态"下拉（全部 / 待提交 / 待审批 / 已完结），选具体值时按值过滤，选"全部"时不加默认隐藏。

---

## 3. 数据库改动（落到 `02_crm_schema.sql`）

### 3.1 源单据表加"是否生成变更"
- `crm_invoice`、`crm_payment` 各新增：
  `generate_change VARCHAR(5) DEFAULT '否' COMMENT '是否生成变更(是/否)'`（默认否，列表默认隐藏列）。

### 3.2 变更表改造（复用现有表当历史表 —— 决策 A）
对 `crm_invoice_change` / `crm_payment_change`：
- 新增冗余列（历史铺底导入时源单据可能不存在，靠冗余列独立存活，也利于模块 B 查询）：
  - `customer_name VARCHAR(200) DEFAULT ''`
  - `contract_name VARCHAR(200) DEFAULT ''`
  - `responsible VARCHAR(100) DEFAULT ''`
- 状态默认值由 `'待审批'` 统一改为 `'待提交'`。
- **新增业务唯一键**（导入去重用）：`uk_change (customer_name, change_round, change_count)`。
  - 理由：`change_round`（源单据 payment_round）非全局唯一，跨客户可能撞号；补 `customer_name` 兜底避免串号。
  - 此键同时给生成的记录兜底；导入用 `INSERT ... ON DUPLICATE KEY UPDATE` 走此键去重，重复导入同一份 Excel 不翻倍。
- **不新增** `change_date`、**不加日期唯一键**。生成去重仍在 Service 层用 `status != '已完结'` 表达（与导入去重是两套机制，并存）。
- 保留 `idx_invoice_id` / `idx_payment_id`。

> 决策 A：复用现有变更表即满足需求"独立变更存储表"（它本就与源单据表分离、且 schema 已允许多行），省一次数据迁移，风险最低。需求文档明确允许"扩展现有变更表为历史表"。

### 3.3 列表查询去掉实时过滤
- 变更列表/统计查询**移除** `invoice_id in (select id from crm_invoice where need_change='是')` 这层实时过滤——历史记录由变更表自身权威保存，不再因源单据改回"否"而消失。
- 受影响 SQL：`CrmInvoiceChangeMapper.selectChangeList`、`selectChangeStatusCount`、`selectChangeMonthlyCount`（回款侧同名）。

### 3.4 列表字段读取改为优先取冗余列
- `selectChangeVo` 的 `customer_name / contract_name / responsible` 改为 `COALESCE(c.customer_name, i.customer_name)` 形式：优先变更表冗余列，回退到 JOIN（兼容历史数据未回填冗余列的情况）。

---

## 4. 后端改动

### 4.1 触发逻辑（替代 `@Scheduled`）—— D-2
- **删除** `CrmInvoiceChangeServiceImpl.generateChanges()` 上的 `@Scheduled(cron="0 20 1 * * ?")`、`CrmPaymentChangeServiceImpl` 上的 `0 25 1`。
- 在 `ICrmInvoiceChangeService` / `ICrmPaymentChangeService` 增 `triggerChange(Long invoiceId/paymentId)`：
  - 查该笔是否有未完结变更（新 mapper `selectOpenByInvoiceId`：`where invoice_id=#{id} and status!='已完结' limit 1`）。
  - 有 → 返回 0（不建）。无 → 计算 change_count（`countByInvoiceId`）、继承 reason（`selectLatestByInvoiceId`）、写冗余列，insert 一条。
- 在 `CrmInvoiceServiceImpl` 的 insert/update 成功后：若 `need_change='是' && generate_change='是'` → 调 `triggerChange` → 然后把该单据 `generate_change` 置回 `否`（一次 update 收口）。若 `need_change='否'` → 调废弃清理（删未触动的待提交空变更，见 2.2）。回款侧对称。
- `generate()` 控制器端点（手动"生成变更"按钮）改为对当前查询范围内符合条件的单据逐笔调用 `triggerChange`（保留按钮，行为符合新去重规则）。`deleteOrphaned` 调用移除。

### 4.2 状态流转 —— D-3
- `submitChange`：`setStatus("待审批")`（原为"已提交"）。
- `approveAndDispatch`：`setStatus("已完结")`（原为转回"待提交"），`approval_time` 自动、`approval_result` 追加式写入。
- `selectChangeList`/统计：默认 `status != '已完结'`；当 query.status 非空时按值精确过滤（含可显式查"已完结"）。
- 前端状态标签映射补 `待审批`、`已完结`。

### 4.3 导入 —— D-5（历史变更铺底，决策 C）
- 两个变更控制器加 `importData` + `importTemplate`，遵循 CLAUDE.md：先校验表头与模板一致，不一致返回"模板有误，请重新下载导入模板后重试"。
- 模板表头（与 `@Excel sort` 顺序一致）：客户名称 / 合同名称 / 变更笔次 / 变更金额 / 变更次数 / 第一次应开票时间(回款:第一次应回款时间) / 变更后时间 / 累计变更时间 / 变更原因 / 审批时间 / 审批结果 / 状态。
- 导入去重键 = `客户名称 + 变更笔次 + 变更次数`（= §3.2 的 `uk_change`），用 `INSERT ... ON DUPLICATE KEY UPDATE`：同一份 Excel 重复导入不翻倍，同键再导入则更新该条。
- 导入时另按 `客户名称 + 合同名称 + 变更笔次` 匹配源单据，命中则写 `invoice_id/payment_id`；**匹配不到也允许入库**（invoice_id 留空，靠冗余列存活），不报错丢数据。冗余列 customer_name/contract_name/responsible 一并写入。
- 导入 BUG 防护：空值字段保持空（不强制默认），与 CLAUDE.md "源数据没有/为空的字段保持空"一致。

### 4.4 Domain / Mapper
- `CrmInvoice` / `CrmPayment` 加 `generateChange` 字段 + getter/setter；Mapper.xml 的 select/insert/update 增 `generate_change` 列。
- `CrmInvoiceChange` / `CrmPaymentChange`：`customerName/contractName/responsible` 已有（JOIN 来的），改为可入库列；resultMap、insert 增冗余列；新增 `@Excel` 注解保证导入导出列对齐（sort 与模板一致）。

---

## 5. 前端改动（`Invoice/Change.tsx`、`Payment/Change.tsx` 及对应 api）

- 筛选栏新增"审批状态"下拉（全部/待提交/待审批/已完结），传 `status` 参数。
- 状态标签映射补 `待审批`(processing)、`已完结`(success/default)。
- 工具栏新增"导入"按钮 + 上传组件 + 下载模板（复用现有列表页导入交互模式，见 `reference_page_interaction_patterns.md`）。
- api 文件（`api/invoiceChange.ts` / `paymentChange.ts`）增 import / importTemplate 调用。
- 源单据列表页（`Invoice/List.tsx` / `Payment/List.tsx`）：新增"是否生成变更"列（默认隐藏列，仅在"是否需要变更"=是 的行可编辑/填写），编辑保存随源单据一起提交。

---

## 6. 权限与菜单（落到 `03_crm_init_data.sql`）

- 新增权限码：`system:invoiceChange:import`、`system:paymentChange:import`。
- 在开票变更 / 回款变更菜单下各加"导入"按钮菜单项（menu_id 取 03 现有变更菜单的子项段，幂等 `INSERT ... ON DUPLICATE KEY UPDATE`），并授权给相应角色。

---

## 7. 受影响文件清单

**后端**
- `service/impl/CrmInvoiceChangeServiceImpl.java`、`CrmPaymentChangeServiceImpl.java`
- `service/ICrmInvoiceChangeService.java`、`ICrmPaymentChangeService.java`
- `controller/CrmInvoiceChangeController.java`、`CrmPaymentChangeController.java`
- `service/impl/CrmInvoiceServiceImpl.java`、`CrmPaymentServiceImpl.java`（触发 + 复位 + 清理）
- `domain/CrmInvoice.java`、`CrmPayment.java`、`CrmInvoiceChange.java`、`CrmPaymentChange.java`
- `mapper/CrmInvoiceChangeMapper.java`、`CrmPaymentChangeMapper.java`（新增 selectOpenByInvoiceId / countByInvoiceId / selectLatestByInvoiceId / insertOne / 清理删除）
- `resources/mapper/system/CrmInvoiceChangeMapper.xml`、`CrmPaymentChangeMapper.xml`、`CrmInvoiceMapper.xml`、`CrmPaymentMapper.xml`

**前端**
- `pages/Invoice/Change.tsx`、`pages/Payment/Change.tsx`
- `pages/Invoice/List.tsx`、`pages/Payment/List.tsx`（generate_change 列）
- `api/invoiceChange.ts`、`api/paymentChange.ts`、`api/invoice.ts`、`api/payment.ts`

**SQL（迁移包）**
- `02_crm_schema.sql`（generate_change 字段、变更表冗余列、状态默认值）
- `03_crm_init_data.sql`（import 权限码 + 菜单按钮）

---

## 8. 锁定的假设

- **A 复用旧表当历史表**，不另建新表（旧表已支持多行，省迁移、风险最低）。
- **B（修订）一笔单据同时只有一条未完结变更**；审批完结后再生成才 +1；未提交的空变更在源单据改为不需要变更时自动清除。**不用日期主键**。
- **C 导入历史变更**：去重唯一键 = 客户名称+变更笔次+变更次数（`uk_change`，ON DUPLICATE KEY UPDATE）；另按 客户名称+合同名称+变更笔次 匹配源单据回填 invoice_id；匹配不到也允许入库（靠冗余列存活），不报错丢数据。开票变更、回款变更各一套对称。

---

## 9. 验证方式（实现后，由用户执行构建重启）

端到端走通：
1. 开票列表设 need_change=是 → 出现 generate_change 开关 → 都设是保存 → 生成一条"待提交"变更，generate_change 自动复位否。
2. 重复点生成 / 每天点 → 不新增第二条（未完结唯一）。
3. 生成后把 need_change 改否（未填过）→ 该空变更自动消失；若已提交则保留。
4. 责任人填时间+原因提交 → 待审批；领导审批 → 已完结、自动记审批时间、默认从列表隐藏。
5. 同一笔再设 generate_change=是 → 生成第 2 条，次数+1、原因继承上一条。
6. 审批状态筛选可正常筛"已完结"。
7. 导入历史变更模板（表头校验生效）→ 铺底入库，匹配不到源单据也不丢。
8. 导出正常；首页变更统计按新状态映射正确。
