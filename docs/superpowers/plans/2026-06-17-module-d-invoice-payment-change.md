# 模块 D：开票 / 回款变更 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 给开票/回款变更加"是否生成变更"二次开关、即时触发生成、三档审批状态、独立历史留痕、变更页导入，替换原每天定时全量生成。

**Architecture:** 复用现有 `crm_invoice_change`/`crm_payment_change` 表当历史表；生成去重在 Service 层用"未完结唯一"，导入去重用业务唯一键 `(customer_name, change_round, change_count)`；触发点从 `@Scheduled` 移到开票/回款保存流程。开票与回款两条线完全对称。

**Tech Stack:** 后端 RuoYi-Vue（Spring Boot 3 + MyBatis，JDK17，Maven）；前端 React18 + TS + Vite6 + Semi/Ant 兼容层；MySQL8（crm_db）。

## Global Constraints

- **验证模型（本项目专属，覆盖 plan 技能默认的 TDD/pytest 循环）**：无自动化测试套件。每个任务的"验证"= 静态自检（编译性/列对齐/SQL 语法）+ 列出构建重启命令给用户 + 端到端手测清单。**Claude 执行 SQL，绝不执行 `mvn`/`npm`/`java -jar`**（CLAUDE.md）。
- **迁移包 SQL 就地更新**：DDL 改 `02_crm_schema.sql` 的 `CREATE TABLE` 本体（不追加 ALTER）；菜单/权限改 `03_crm_init_data.sql`（`INSERT ... ON DUPLICATE KEY UPDATE`）。同时对在线 `crm_db` 跑 `information_schema` 包裹的幂等 ALTER。
- **Controller 物理路径** `ruoyi-admin/.../com/ruoyi/controller/`，但 `package com.ruoyi.system.controller`。
- **@Excel 必带 sort**，与 importTemplate headers 顺序一致（memory: feedback_excel_sort）。
- **前端禁用 Ant 静态 message/Modal**，用 `App.useApp()` 实例。
- **字段长度**：名称类 ≥VARCHAR(200)，编号类 ≥VARCHAR(100)。
- **导入空值保持空**，不强制默认（CLAUDE.md G-5）。
- **状态三档固定值**：`待提交` / `待审批` / `已完结`。
- **去重键**：生成 = `status != '已完结'`（Service 层）；导入 = `uk_change(customer_name, change_round, change_count)`（DB 唯一键 + ON DUPLICATE KEY UPDATE）。

**开票↔回款字段映射表**（凡"回款侧"实现，照此把开票名替换即可）：

| 开票侧 | 回款侧 |
|--------|--------|
| `crm_invoice` / `CrmInvoice` | `crm_payment` / `CrmPayment` |
| `crm_invoice_change` / `CrmInvoiceChange` | `crm_payment_change` / `CrmPaymentChange` |
| `invoice_id` / `invoiceId` | `payment_id` / `paymentId` |
| `first_invoice_time` / `firstInvoiceTime` | `first_payment_time` / `firstPaymentTime` |
| `第一次应开票时间` | `第一次应回款时间` |
| `selectChangeInvoices` / `invoiceChangeConditions` | `selectChangePayments` / `paymentChangeConditions` |
| `/crm/invoiceChange` / `system:invoiceChange:*` | `/crm/paymentChange` / `system:paymentChange:*` |
| `@Scheduled 0 20 1` | `@Scheduled 0 25 1` |

---

## File Structure

**SQL（迁移包 + 在线库）**
- `02_crm_schema.sql` — `crm_invoice`/`crm_payment` 加 `generate_change`；两张变更表加冗余列 + `uk_change` + 状态默认值
- `03_crm_init_data.sql` — `system:{invoice,payment}Change:import` 权限菜单按钮

**后端**
- `domain/CrmInvoice.java`, `CrmPayment.java` — `generateChange` 字段
- `domain/CrmInvoiceChange.java`, `CrmPaymentChange.java` — 冗余列可入库 + @Excel 对齐
- `mapper/CrmInvoiceChangeMapper.java`, `CrmPaymentChangeMapper.java` — 新方法签名
- `resources/mapper/system/CrmInvoiceMapper.xml`, `CrmPaymentMapper.xml` — `generate_change` 列
- `resources/mapper/system/CrmInvoiceChangeMapper.xml`, `CrmPaymentChangeMapper.xml` — 去实时过滤、冗余列、新查询、upsert、清理
- `service/impl/CrmInvoiceChangeServiceImpl.java`, `CrmPaymentChangeServiceImpl.java` — triggerChange/状态/导入/清理，删 @Scheduled
- `service/I*Service.java` ×4 — 新方法
- `service/impl/CrmInvoiceServiceImpl.java`, `CrmPaymentServiceImpl.java` — 保存后触发+复位+清理
- `controller/CrmInvoiceChangeController.java`, `CrmPaymentChangeController.java` — import/importTemplate

**前端**
- `api/invoiceChange.ts`, `paymentChange.ts` — import/importTemplate
- `pages/Invoice/Change.tsx`, `pages/Payment/Change.tsx` — 状态筛选/标签/导入按钮
- `pages/Invoice/List.tsx`, `pages/Payment/List.tsx` + `api/invoice.ts`/`payment.ts` — `generateChange` 隐藏列

---

## Task 1: 数据库地基（字段 + 冗余列 + 唯一键 + 状态默认）

**Files:**
- Modify: `02_crm_schema.sql`（`crm_invoice` ~L250、`crm_payment` ~L317、`crm_invoice_change` L284-302、`crm_payment_change` L352-370）
- 在线执行：`crm_db`（Claude 跑幂等 ALTER）

**Interfaces:**
- Produces: 列 `crm_invoice.generate_change`、`crm_payment.generate_change`（VARCHAR(5) 默认'否'）；`crm_{invoice,payment}_change` 加 `customer_name VARCHAR(200)`、`contract_name VARCHAR(200)`、`responsible VARCHAR(100)`、唯一键 `uk_change(customer_name, change_round, change_count)`、`status` 默认 `'待提交'`。

- [ ] **Step 1: 改 `02_crm_schema.sql` 的 CREATE TABLE 本体**

`crm_invoice` 在 `need_change` 行后加：
```sql
  `generate_change`        VARCHAR(5)    DEFAULT '否' COMMENT '是否生成变更(是/否)',
```
`crm_payment` 同样在其 `need_change` 行后加同一行。

`crm_invoice_change`：把 `status` 默认值改为 `'待提交'`，并加冗余列与唯一键：
```sql
  `customer_name`          VARCHAR(200)  DEFAULT '' COMMENT '客户名称(冗余,历史铺底用)',
  `contract_name`          VARCHAR(200)  DEFAULT '' COMMENT '合同名称(冗余)',
  `responsible`            VARCHAR(100)  DEFAULT '' COMMENT '责任人(冗余)',
  ...
  `status`                 VARCHAR(20)   DEFAULT '待提交' COMMENT '状态',
  ...
  PRIMARY KEY (`id`),
  KEY `idx_invoice_id` (`invoice_id`),
  UNIQUE KEY `uk_change` (`customer_name`, `change_round`, `change_count`)
```
`crm_payment_change` 同样（`idx_payment_id`、同 `uk_change`）。

- [ ] **Step 2: 对在线 `crm_db` 跑幂等 ALTER（Claude 执行）**

```sql
-- generate_change（开票/回款）
SET @s := (SELECT IF(COUNT(*)=0,
  'ALTER TABLE crm_invoice ADD COLUMN generate_change VARCHAR(5) DEFAULT ''否'' COMMENT ''是否生成变更(是/否)'' AFTER need_change',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_invoice' AND COLUMN_NAME='generate_change');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @s := (SELECT IF(COUNT(*)=0,
  'ALTER TABLE crm_payment ADD COLUMN generate_change VARCHAR(5) DEFAULT ''否'' COMMENT ''是否生成变更(是/否)'' AFTER need_change',
  'SELECT 1') FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_payment' AND COLUMN_NAME='generate_change');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
```
对 `crm_invoice_change` 与 `crm_payment_change` 各跑：加 `customer_name`/`contract_name`/`responsible` 三列（同 information_schema 包裹）；统一存量状态值 `UPDATE crm_invoice_change SET status='待提交' WHERE status='待审批' AND ...`（仅迁移默认值语义，不动业务行）；回填冗余列：
```sql
UPDATE crm_invoice_change c JOIN crm_invoice i ON c.invoice_id=i.id
  SET c.customer_name=i.customer_name, c.contract_name=i.contract_name, c.responsible=i.responsible
  WHERE c.customer_name='' OR c.customer_name IS NULL;
```
最后加唯一键（先查重再建，避免存量撞键报错）：
```sql
-- 若存量有 (customer_name,change_round,change_count) 重复，先人工并条；无重复则：
SET @s := (SELECT IF(COUNT(*)=0,
  'ALTER TABLE crm_invoice_change ADD UNIQUE KEY uk_change (customer_name, change_round, change_count)',
  'SELECT 1') FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='crm_invoice_change' AND INDEX_NAME='uk_change');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;
```
回款侧同。

- [ ] **Step 3: 验证（Claude 执行查询）**

```sql
SHOW COLUMNS FROM crm_invoice LIKE 'generate_change';
SHOW INDEX FROM crm_invoice_change WHERE Key_name='uk_change';
SHOW COLUMNS FROM crm_payment_change LIKE 'customer_name';
```
Expected: 三条均有结果；`generate_change` 默认 `否`，`uk_change` 含 3 列。

- [ ] **Step 4: Commit**
```bash
git add 02_crm_schema.sql
git commit -m "feat(D): 开票/回款加generate_change, 变更表加冗余列与uk_change唯一键"
```

---

## Task 2: 源单据 generate_change 落库（Domain + Mapper）

**Files:**
- Modify: `domain/CrmInvoice.java`, `CrmPayment.java`
- Modify: `resources/mapper/system/CrmInvoiceMapper.xml`, `CrmPaymentMapper.xml`

**Interfaces:**
- Produces: `CrmInvoice.getGenerateChange()/setGenerateChange(String)`（回款同）；Mapper 的 selectVo/insert/update 含 `generate_change`，可按 `needChange`/`generateChange` 查询。

- [ ] **Step 1: Domain 加字段**

`CrmInvoice.java`（紧挨 `needChange` 字段处）：
```java
    @Excel(name = "是否生成变更", sort = ...)  // sort 接在 needChange 之后；列默认隐藏由前端控制
    private String generateChange;
    public String getGenerateChange() { return generateChange; }
    public void setGenerateChange(String generateChange) { this.generateChange = generateChange; }
```
> 注意：`@Excel` 的 sort 要与该模块 importTemplate 顺序一致；若担心打乱开票主表导入模板，可暂不加 `@Excel`（仅 DB+前端用），避免影响 Task 范围外的开票导入。**默认不加 @Excel**，只加纯字段 + getter/setter。`CrmPayment.java` 同。

- [ ] **Step 2: Mapper.xml 加列**

`CrmInvoiceMapper.xml`：
- resultMap 加 `<result property="generateChange" column="generate_change"/>`
- `selectCrmInvoiceVo` 的字段列表加 `generate_change`
- 搜索 `<where>` 加 `<if test="generateChange != null and generateChange != ''"> and generate_change = #{generateChange}</if>`
- insert 的列与值各加 `<if test="generateChange != null">generate_change,</if>` / `<if test="generateChange != null">#{generateChange},</if>`
- update 加 `<if test="generateChange != null">generate_change = #{generateChange},</if>`

`CrmPaymentMapper.xml` 同。

- [ ] **Step 3: 静态自检**

确认 resultMap column 名、selectVo 列名、insert 列/值数量一一对应；xml 无标签未闭合。

- [ ] **Step 4: Commit**
```bash
git add RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/CrmInvoice.java RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/CrmPayment.java RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmInvoiceMapper.xml RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmPaymentMapper.xml
git commit -m "feat(D): CrmInvoice/CrmPayment 落库 generate_change"
```

---

## Task 3: 变更表 Mapper 改造（去实时过滤 + 冗余列 + 新查询 + upsert + 清理）

**Files:**
- Modify: `mapper/CrmInvoiceChangeMapper.java`, `CrmPaymentChangeMapper.java`
- Modify: `resources/mapper/system/CrmInvoiceChangeMapper.xml`, `CrmPaymentChangeMapper.xml`

**Interfaces:**
- Produces（Mapper 接口新方法，供 Task 4/5 调用）：
  - `CrmInvoiceChange selectOpenByInvoiceId(Long invoiceId)` — 返回 `status != '已完结'` 的一条（无则 null）
  - `Integer selectMaxChangeCount(Long invoiceId)` — 该笔已有最大 change_count（无则 null）
  - `CrmInvoiceChange selectLatestByInvoiceId(Long invoiceId)` — 最近一条（按 change_count desc, id desc），取 change_reason 继承
  - `int insertChange(CrmInvoiceChange c)` — 单条 insert（含冗余列），走 `ON DUPLICATE KEY UPDATE`（uk_change）
  - `int deleteAbandoned(Long invoiceId)` — 删该笔"待提交且 changed_time/change_reason 皆空"的未完结空记录
  - `selectChangeList` / 统计查询：**移除** need_change 实时过滤；customer/contract/responsible 改 COALESCE 冗余优先

- [ ] **Step 1: Mapper 接口加方法**

`CrmInvoiceChangeMapper.java` 增：
```java
    CrmInvoiceChange selectOpenByInvoiceId(Long invoiceId);
    Integer selectMaxChangeCount(Long invoiceId);
    CrmInvoiceChange selectLatestByInvoiceId(Long invoiceId);
    int insertChange(CrmInvoiceChange c);
    int deleteAbandoned(Long invoiceId);
```
（保留现有 `selectChangeList/selectChangeById/updateChange`；删除 `selectActiveByInvoiceId`/`batchInsert`/`deleteOrphaned` 的接口声明——见 Step 4 一并清 xml。`CrmPaymentChangeMapper.java` 同，参数名 paymentId。）

- [ ] **Step 2: resultMap + selectVo 改冗余优先**

`CrmInvoiceChangeMapper.xml` 的 `selectChangeVo` 改为：
```sql
    <sql id="selectChangeVo">
        select c.id, c.invoice_id, c.change_round, c.change_amount, c.change_count,
               c.first_invoice_time, c.`current_time`, c.changed_time,
               c.cumulative_change_time, c.change_reason,
               c.approval_time, c.approval_result, c.status,
               c.create_time, c.update_time,
               COALESCE(NULLIF(c.responsible,''), i.responsible)     as responsible,
               COALESCE(NULLIF(c.customer_name,''), i.customer_name) as customer_name,
               COALESCE(NULLIF(c.contract_name,''), i.contract_name) as contract_name
        from crm_invoice_change c
        left join crm_invoice i on c.invoice_id = i.id
    </sql>
```

- [ ] **Step 3: `selectChangeList` 去实时过滤 + 默认隐藏已完结 + 状态筛选**

```sql
    <select id="selectChangeList" parameterType="com.ruoyi.system.domain.CrmInvoiceChange" resultMap="InvoiceChangeResult">
        <include refid="selectChangeVo"/>
        <where>
            <if test="customerName != null and customerName != ''"> and COALESCE(NULLIF(c.customer_name,''), i.customer_name) like concat('%', #{customerName}, '%')</if>
            <if test="responsible != null and responsible != ''"> and COALESCE(NULLIF(c.responsible,''), i.responsible) like concat('%', #{responsible}, '%')</if>
            <choose>
                <when test="status != null and status != ''"> and c.status = #{status}</when>
                <otherwise> and c.status != '已完结'</otherwise>
            </choose>
            <if test="params != null and params.responsibleUserIdScope != null">
                and (
                    i.responsible_user_id in
                    <foreach collection="params.responsibleUserIdScope" item="_uid" open="(" separator="," close=")">#{_uid}</foreach>
                    <if test="params.responsibleScope != null">
                        or ( i.responsible_user_id is null and i.responsible in
                        <foreach collection="params.responsibleScope" item="_name" open="(" separator="," close=")">#{_name}</foreach> )
                    </if>
                )
            </if>
        </where>
        order by c.create_time desc
    </select>
```
> 说明：数据范围过滤仍依赖 JOIN 的 `i.responsible_user_id`；对 invoice_id 为空的纯历史导入行，该 scope 条件会过滤掉——可接受（历史铺底主要供模块 B 全量查询/导出，不强依赖列表数据范围）。

- [ ] **Step 4: 新查询 + insert(upsert) + 清理，删旧的 active/orphaned**

```sql
    <select id="selectOpenByInvoiceId" parameterType="Long" resultMap="InvoiceChangeResult">
        select id, invoice_id, status, changed_time, change_reason from crm_invoice_change
        where invoice_id = #{invoiceId} and status != '已完结'
        order by id desc limit 1
    </select>

    <select id="selectMaxChangeCount" parameterType="Long" resultType="java.lang.Integer">
        select max(change_count) from crm_invoice_change where invoice_id = #{invoiceId}
    </select>

    <select id="selectLatestByInvoiceId" parameterType="Long" resultMap="InvoiceChangeResult">
        select id, invoice_id, change_reason, change_count, status from crm_invoice_change
        where invoice_id = #{invoiceId}
        order by change_count desc, id desc limit 1
    </select>

    <insert id="insertChange" parameterType="com.ruoyi.system.domain.CrmInvoiceChange" useGeneratedKeys="true" keyProperty="id">
        insert into crm_invoice_change
          (invoice_id, customer_name, contract_name, responsible,
           change_round, change_amount, change_count, first_invoice_time, `current_time`,
           changed_time, cumulative_change_time, change_reason,
           approval_time, approval_result, status, create_time)
        values
          (#{invoiceId}, #{customerName}, #{contractName}, #{responsible},
           #{changeRound}, #{changeAmount}, #{changeCount}, #{firstInvoiceTime}, #{currentTime},
           #{changedTime}, #{cumulativeChangeTime}, #{changeReason},
           #{approvalTime}, #{approvalResult}, #{status}, NOW())
        on duplicate key update
           invoice_id = values(invoice_id),
           contract_name = values(contract_name),
           responsible = values(responsible),
           change_amount = values(change_amount),
           first_invoice_time = values(first_invoice_time),
           `current_time` = values(`current_time`),
           changed_time = values(changed_time),
           cumulative_change_time = values(cumulative_change_time),
           change_reason = values(change_reason),
           approval_time = values(approval_time),
           approval_result = values(approval_result),
           status = values(status),
           update_time = NOW()
    </insert>

    <delete id="deleteAbandoned" parameterType="Long">
        delete from crm_invoice_change
        where invoice_id = #{invoiceId}
          and status = '待提交'
          and (changed_time is null)
          and (change_reason is null or change_reason = '')
    </delete>
```
删除 `selectActiveByInvoiceId`、`batchInsert`、`deleteOrphaned` 三段 xml。统计查询 `selectChangeStatusCount`/`selectChangeMonthlyCount`：去掉 `and c.invoice_id in (select id from crm_invoice where <include invoiceChangeConditions/>)` 那行；CASE 映射改 `待提交→待处理、待审批→处理中、已完结→已完结`，月度统计可加 `and c.status != '已完结'`（按现状视情况，保持范围最小）。

- [ ] **Step 5: 回款侧同步**（按字段映射表替换）

- [ ] **Step 6: 静态自检**：column 名与 resultMap 对齐；`#{}` 参数名与 domain getter 对齐；insert 列/值个数一致；on duplicate 不含 customer_name/change_round/change_count（唯一键本身不更新）。

- [ ] **Step 7: Commit**
```bash
git add RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmInvoiceChangeMapper.java RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmPaymentChangeMapper.java RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmInvoiceChangeMapper.xml RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmPaymentChangeMapper.xml
git commit -m "feat(D): 变更Mapper去实时过滤, 加冗余列/未完结查询/upsert/清理"
```

---

## Task 4: 变更 ServiceImpl 重写（触发/状态/导入/清理，删 @Scheduled）

**Files:**
- Modify: `service/impl/CrmInvoiceChangeServiceImpl.java`, `CrmPaymentChangeServiceImpl.java`
- Modify: `service/ICrmInvoiceChangeService.java`, `ICrmPaymentChangeService.java`

**Interfaces:**
- Produces（供 Task 5 与 Controller 调用）：
  - `int triggerChange(Long invoiceId)` — 无未完结记录时新建一条（status='待提交', change_count=max+1, reason 继承），返回新建数（0=已有未完结，跳过）
  - `int cleanupAbandoned(Long invoiceId)` — 调 `deleteAbandoned`
  - `int importChanges(List<CrmInvoiceChange> rows)` — 逐条匹配 invoice_id 回填 + upsert，返回成功数
  - `submitChange` → status `待审批`；`approveAndDispatch` → status `已完结`
  - 删除 `@Scheduled generateChanges()`；`generate()` 改为遍历 `selectChangeInvoices()` 逐笔 `triggerChange`

- [ ] **Step 1: 接口加方法**

`ICrmInvoiceChangeService.java` 增：
```java
    int triggerChange(Long invoiceId);
    int cleanupAbandoned(Long invoiceId);
    int importChanges(java.util.List<CrmInvoiceChange> rows);
```
（回款同，paymentId 语义。）

- [ ] **Step 2: ServiceImpl 写触发/状态/清理**

`CrmInvoiceChangeServiceImpl.java` 关键方法：
```java
    @Override
    public int triggerChange(Long invoiceId) {
        if (invoiceId == null) return 0;
        if (changeMapper.selectOpenByInvoiceId(invoiceId) != null) return 0; // 已有未完结, 不新建
        CrmInvoice inv = invoiceMapper.selectCrmInvoiceById(invoiceId);
        if (inv == null) return 0;
        Integer maxCnt = changeMapper.selectMaxChangeCount(invoiceId);
        CrmInvoiceChange last = changeMapper.selectLatestByInvoiceId(invoiceId);
        CrmInvoiceChange c = new CrmInvoiceChange();
        c.setInvoiceId(invoiceId);
        c.setCustomerName(inv.getCustomerName());
        c.setContractName(inv.getContractName());
        c.setResponsible(inv.getResponsible());
        c.setChangeRound(inv.getPaymentRound());
        c.setChangeAmount(inv.getAmount());
        c.setChangeCount((maxCnt == null ? 0 : maxCnt) + 1);
        c.setFirstInvoiceTime(inv.getFirstInvoiceTime());
        c.setCurrentTime(inv.getInvoiceDueDate());
        c.setChangeReason(last == null ? "" : last.getChangeReason()); // 继承上一条
        c.setStatus("待提交");
        return changeMapper.insertChange(c);
    }

    @Override
    public int cleanupAbandoned(Long invoiceId) {
        return invoiceId == null ? 0 : changeMapper.deleteAbandoned(invoiceId);
    }
```
`submitChange`：把 `change.setStatus("已提交")` 改为 `change.setStatus("待审批")`。
`approveAndDispatch`：把 `upd.setStatus("待提交")` 改为 `upd.setStatus("已完结")`（其余追加式 approval_result、approval_time=now() 不变）。
删除 `@Scheduled(cron=...)` 注解与 `generateChanges()` 旧体；新 `generateChanges()`：
```java
    @Override
    public void generateChanges() {
        for (CrmInvoice inv : invoiceMapper.selectChangeInvoices()) {
            triggerChange(inv.getId());
        }
    }
```
（`selectChangeInvoices` 已存在，条件 = need_change='是'。手动"生成变更"按钮复用此法，去重由 triggerChange 保证。）保留 import 的 `import org.springframework.scheduling.annotation.Scheduled` 可删。

- [ ] **Step 3: ServiceImpl 写导入**

```java
    @Override
    public int importChanges(java.util.List<CrmInvoiceChange> rows) {
        int ok = 0;
        for (CrmInvoiceChange r : rows) {
            if (r.getCustomerName() == null || r.getCustomerName().isEmpty()) continue;
            // 按 客户+合同+笔次 回填 invoice_id（匹配不到留空）
            Long invId = invoiceMapper.selectIdByBusinessKey(r.getCustomerName(), r.getContractName(), r.getChangeRound());
            r.setInvoiceId(invId);
            if (r.getChangeCount() == null) r.setChangeCount(1);
            if (r.getStatus() == null || r.getStatus().isEmpty()) r.setStatus("待提交");
            ok += changeMapper.insertChange(r); // upsert by uk_change
        }
        return ok;
    }
```
> 依赖 `CrmInvoiceMapper.selectIdByBusinessKey(customerName, contractName, paymentRound)`：在 Task 4 内顺带给 `CrmInvoiceMapper.java` + xml 加该查询：
> ```sql
> <select id="selectIdByBusinessKey" resultType="java.lang.Long">
>   select id from crm_invoice
>   where customer_name=#{customerName} and contract_name=#{contractName} and payment_round=#{paymentRound}
>   limit 1
> </select>
> ```
> 回款侧 `selectIdByBusinessKey` 同理（match payment_round）。

- [ ] **Step 4: 回款侧同步 + 静态自检**（确认 `invoiceMapper.selectCrmInvoiceById` 方法名与现有一致；回款用 `paymentMapper.selectCrmPaymentById`）

- [ ] **Step 5: Commit**
```bash
git add RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/
git commit -m "feat(D): 变更Service即时触发/状态三档/导入/清理, 移除定时全量生成"
```

---

## Task 5: 源单据保存联动（触发 + 复位 + 清理）

**Files:**
- Modify: `service/impl/CrmInvoiceServiceImpl.java`, `CrmPaymentServiceImpl.java`

**Interfaces:**
- Consumes: `ICrmInvoiceChangeService.triggerChange/cleanupAbandoned`
- Produces: 开票 insert/update 成功后，按 generate_change/need_change 触发变更并把 generate_change 复位为 '否'

- [ ] **Step 1: 注入变更 Service 并加私有联动方法**

`CrmInvoiceServiceImpl.java`：
```java
    @Autowired
    private ICrmInvoiceChangeService invoiceChangeService;

    /** 保存后联动变更：两标识都为是→触发生成并复位；need_change=否→清理空记录 */
    private void syncChangeOnSave(CrmInvoice inv) {
        if (inv == null || inv.getId() == null) return;
        boolean need = "是".equals(inv.getNeedChange());
        boolean gen  = "是".equals(inv.getGenerateChange());
        if (need && gen) {
            invoiceChangeService.triggerChange(inv.getId());
            CrmInvoice reset = new CrmInvoice();
            reset.setId(inv.getId());
            reset.setGenerateChange("否");
            invoiceMapper.updateCrmInvoice(reset); // 复位, 避免重复触发
        } else if (!need) {
            invoiceChangeService.cleanupAbandoned(inv.getId());
        }
    }
```

- [ ] **Step 2: 在 insert/update 末尾调用**

在 `insertCrmInvoice` 成功（拿到自增 id）后、`updateCrmInvoice` 成功后各调 `syncChangeOnSave(inv)`。
> 注意循环：复位用的 `updateCrmInvoice(reset)` 只带 id+generate_change，其 `need_change` 为 null 不会再次进入 `need&&gen` 分支（reset.generateChange='否'）。若 update 流程会再次触发 syncChangeOnSave，需对 reset 路径加 guard（如复位走独立 `updateGenerateChange` 轻量 update，不触发联动）。**实现采用独立轻量更新**：给 `CrmInvoiceMapper` 加 `int updateGenerateChange(@Param("id")Long id,@Param("v")String v)`，复位走它，绕开 syncChangeOnSave。

- [ ] **Step 3: 回款侧同步 + 静态自检**（确认无 import 触发的二次联动；导入主表大批量时 syncChangeOnSave 每行一次 triggerChange，性能可接受——开票导入量级为客服二部当年数据）

- [ ] **Step 4: Commit**
```bash
git add RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmInvoiceServiceImpl.java RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmPaymentServiceImpl.java RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmInvoiceMapper.java RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmPaymentMapper.java RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmInvoiceMapper.xml RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/CrmPaymentMapper.xml
git commit -m "feat(D): 开票/回款保存联动触发变更并复位generate_change"
```

---

## Task 6: 变更 Controller 加导入（importData + importTemplate）

**Files:**
- Modify: `controller/CrmInvoiceChangeController.java`, `CrmPaymentChangeController.java`

**Interfaces:**
- Consumes: `changeService.importChanges`
- Produces: `POST /crm/{invoice,payment}Change/importData`、`GET /crm/{...}/importTemplate`；权限 `system:{...}Change:import`

- [ ] **Step 1: 加 importTemplate（表头与 @Excel/导入解析一致）**

表头数组（开票）：
```java
String[] HEADERS = {
  "客户名称","合同名称","变更笔次","变更金额","变更次数",
  "第一次应开票时间","变更后时间","累计变更时间","变更原因",
  "审批时间","审批结果","状态"
};
```
照 `CrmInvoiceController.importTemplate` 范式（POI 写表头 + 样式）输出。回款把"第一次应开票时间"→"第一次应回款时间"。

- [ ] **Step 2: 加 importData（校验表头 + 解析 + importChanges）**

照 `CrmInvoiceController.importData` 范式：读首行建 `hMap`；用同上 `HEADERS` 作 `requiredHeaders` 逐项校验，缺列返回 `AjaxResult.error("模板有误，请重新下载导入模板后重试")`；逐行 `getByHeaders`/`getDateByHeaders` 组装 `CrmInvoiceChange`（customerName/contractName/changeRound/changeAmount/changeCount/firstInvoiceTime/changedTime/cumulativeChangeTime/changeReason/approvalTime/approvalResult/status），空值保持空；收集成 List 调 `changeService.importChanges(list)`；返回成功条数。`@PreAuthorize("@ss.hasPermi('system:invoiceChange:import')")`。
> 复用 controller 内若无 `getByHeaders/getDateByHeaders/getCellStr` 私有方法，则从 `CrmInvoiceController` 拷同名 helper（保持私有）。

- [ ] **Step 3: 回款侧同步 + 静态自检**（解析字段名与 domain setter 对齐；日期格式 yyyy-MM-dd）

- [ ] **Step 4: Commit**
```bash
git add RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmInvoiceChangeController.java RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmPaymentChangeController.java
git commit -m "feat(D): 变更页导入接口importData/importTemplate(历史铺底)"
```

---

## Task 7: 权限菜单（03_crm_init_data.sql）

**Files:**
- Modify: `03_crm_init_data.sql`
- 在线执行：`crm_db`

**Interfaces:**
- Produces: 菜单按钮 `system:invoiceChange:import`、`system:paymentChange:import` 并授权对应角色

- [ ] **Step 1: 定位现有开票变更/回款变更菜单 menu_id**

```sql
SELECT menu_id, menu_name, perms FROM sys_menu WHERE perms LIKE 'system:invoiceChange:%' OR perms LIKE 'system:paymentChange:%';
```
取其父菜单 id 与按钮 menu_id 段，挑两个未占用 id 作 import 按钮。

- [ ] **Step 2: 在 03 写幂等 INSERT（按钮）+ 角色授权**

```sql
INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
VALUES (<新id1>, '开票变更导入', <开票变更父id>, 9, '', NULL, 1, 0, 'F', '0', '0', 'system:invoiceChange:import', '#', 'admin', NOW(), '')
ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name), perms=VALUES(perms), parent_id=VALUES(parent_id);
-- 回款变更导入 同上, system:paymentChange:import
-- 角色授权(把新按钮授给已有 invoiceChange:list 的角色)
INSERT IGNORE INTO sys_role_menu (role_id, menu_id)
SELECT DISTINCT rm.role_id, <新id1> FROM sys_role_menu rm
JOIN sys_menu m ON rm.menu_id=m.menu_id WHERE m.perms='system:invoiceChange:list';
```
回款侧同。同步在线 `crm_db` 执行（Claude）。

- [ ] **Step 3: 验证 + Commit**
```sql
SELECT menu_id, perms FROM sys_menu WHERE perms IN ('system:invoiceChange:import','system:paymentChange:import');
```
```bash
git add 03_crm_init_data.sql
git commit -m "feat(D): 03加变更导入权限菜单与角色授权"
```
> 提醒用户：已登录会话权限缓存在 Redis，需重登或清 login_tokens 才生效（memory: reference_ruoyi_perm_login_cache）。

---

## Task 8: 前端变更页（状态筛选 + 标签 + 导入）

**Files:**
- Modify: `api/invoiceChange.ts`, `paymentChange.ts`
- Modify: `pages/Invoice/Change.tsx`, `pages/Payment/Change.tsx`

**Interfaces:**
- Consumes: `/crm/invoiceChange/importData`、`/importTemplate`、list 的 `status` 参数

- [ ] **Step 1: api 加导入/模板**

`api/invoiceChange.ts` 增：
```typescript
export const importInvoiceChanges = (file: File) => {
  const fd = new FormData(); fd.append('file', file);
  return request.post('/crm/invoiceChange/importData', fd, { headers: { 'Content-Type': 'multipart/form-data' } });
};
export const downloadInvoiceChangeTemplate = () =>
  request.get('/crm/invoiceChange/importTemplate', { responseType: 'blob' });
```
回款侧同。

- [ ] **Step 2: 状态筛选 + 标签**

`Invoice/Change.tsx`：
- `statusTagMap` 补 `'待审批': { color:'warning', text:'待审批' }`、`'已完结': { color:'success', text:'已完结' }`；保留 `待提交`。
- filters 加 `status: ''`；筛选栏加一个下拉（全部/待提交/待审批/已完结），`fetchData` 的 params 带 `status: filters.status || undefined`。
- 操作列：审批按钮触发条件由 `record.status === '已提交'` 改为 `record.status === '待审批'`；提交按钮 `record.status === '待提交'` 不变。

- [ ] **Step 3: 导入按钮（复用列表页导入交互模式）**

工具栏 actions 增"导入"按钮 + 隐藏 `<input type=file>` 或 Upload；选文件→`importInvoiceChanges(file)`→`message.success('导入成功 N 条')`→`fetchData()`；旁边"下载模板"按钮调 `downloadInvoiceChangeTemplate` + `triggerDownload`。参照 memory `reference_page_interaction_patterns.md`。

- [ ] **Step 4: 回款侧同步 + 静态自检**（TS 类型、import 路径）

- [ ] **Step 5: Commit**
```bash
git add frontend/src/api/invoiceChange.ts frontend/src/api/paymentChange.ts frontend/src/pages/Invoice/Change.tsx frontend/src/pages/Payment/Change.tsx
git commit -m "feat(D): 变更页加审批状态筛选/标签/导入"
```

---

## Task 9: 前端源单据列表加 generate_change 隐藏列

**Files:**
- Modify: `pages/Invoice/List.tsx`, `pages/Payment/List.tsx`, `api/invoice.ts`, `api/payment.ts`（如类型需要）

**Interfaces:**
- Produces: 开票/回款列表新增"是否生成变更"列，默认隐藏，仅"是否需要变更=是"的行可编辑，编辑随行保存提交 generate_change

- [ ] **Step 1: 加列定义（默认隐藏）**

在 `Invoice/List.tsx` 列配置加 `generateChange` 列，纳入现有"列显隐"控制并默认不显示（与 C-1"特殊异常确认"做法一致：放进 hidden 默认集合）。编辑态渲染：仅当该行 `needChange === '是'` 时给"是/否"下拉，否则只读空白。保存编辑时把 `generateChange` 一并 PUT。

- [ ] **Step 2: 校验保存链路**

确认 List 的编辑保存调用的是开票更新接口（带 generateChange 字段进 `updateCrmInvoice`），后端 Task 5 的 `syncChangeOnSave` 会接住。

- [ ] **Step 3: 回款侧同步 + 静态自检**

- [ ] **Step 4: Commit**
```bash
git add frontend/src/pages/Invoice/List.tsx frontend/src/pages/Payment/List.tsx frontend/src/api/invoice.ts frontend/src/api/payment.ts
git commit -m "feat(D): 开票/回款列表加generate_change隐藏可编辑列"
```

---

## Task 10: 端到端验证（用户构建重启 + 手测）

**Files:** 无（验证任务）

- [ ] **Step 1: 列出构建重启命令给用户执行**
```bash
cd d:\CRM-aftersale\RuoYi-Vue-master && mvn clean package -DskipTests
cd d:\CRM-aftersale\RuoYi-Vue-master && java -jar ruoyi-admin/target/ruoyi-admin.jar
cd d:\CRM-aftersale\frontend && npm run build
```
（前端构建后由 Nginx 提供 dist；提醒重登清权限缓存。）

- [ ] **Step 2: 手测清单（逐条勾，对应 spec §9）**
  1. 开票列表 need_change=是 → 出现 generate_change → 都设是保存 → 生成一条"待提交"，generate_change 自动复位否
  2. 重复点生成/每天点 → 不新增第二条
  3. 生成后改 need_change=否（未填过）→ 空变更消失；已提交则保留
  4. 责任人填时间+原因提交 → 待审批；领导审批 → 已完结、自动记审批时间、默认隐藏
  5. 同一笔再设 generate_change=是 → 第 2 条，次数+1、原因继承上一条
  6. 审批状态筛选可筛"已完结"
  7. 导入历史变更模板（表头校验生效；重复导入同份不翻倍）→ 铺底入库，匹配不到源单据也不丢
  8. 导出正常；首页变更统计按新状态映射正确
  9. 回款变更全流程同样走通

- [ ] **Step 3: 收尾**：手测全过后，确认 02/03 迁移包与在线库一致；汇总改动给用户。

---

## Self-Review

- **Spec 覆盖**：D-1(Task1,9,5) / D-2(Task4 删@Scheduled) / D-3(Task3,4,8 状态三档+筛选+隐藏) / D-4(Task1,3,4 复用表+冗余列+触发留痕+次数/原因继承) / D-5(Task6,8 导入) / 唯一键去重(Task1,3,4) / 清理废弃(Task3,4,5) — 全覆盖。
- **占位符**：无 TBD/TODO；唯一"按范式照抄"处（importData helper、回款侧）均给出明确映射，非模糊占位。
- **类型一致**：`triggerChange/cleanupAbandoned/importChanges/insertChange/selectOpenByInvoiceId/selectMaxChangeCount/selectLatestByInvoiceId/deleteAbandoned/updateGenerateChange/selectIdByBusinessKey` 在接口定义处与调用处签名一致；状态字面量统一 `待提交/待审批/已完结`。
- **已知取舍**：纯历史导入行（invoice_id 空）在变更列表的数据范围(scope)过滤下不显示，主供模块 B 全量查询/导出——已在 Task3 Step3 标注，符合"历史铺底"用途。
