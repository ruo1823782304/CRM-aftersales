# 模块 E：问题清单自动化 — 设计文档

- 日期：2026-06-21
- 需求来源：`20260615需求文档.md` 模块 E（E-1 / E-2）
- 范围：仅「售后问题」模块（`pages/Issue`、`CrmIssue*` 后端），不涉及其他业务模块。

## 1. 背景与目标

售后问题清单目前由用户用 Excel 导入。其中两列「跟进责任」「问题留存时间/留存性质」希望由系统自动产出，减少人工填写和不一致。

- **E-1（本次主要工作）**：「跟进责任」不再人工填，**由系统按「问题状态」自动判定**。
- **E-2（已基本实现，仅确认口径）**：「问题留存时间/留存性质」自动算，本次不改代码。

> 注：CLAUDE.md 中「售后问题仍为 Mock」的描述已过时——该模块后端（Controller/Service/Mapper/Domain）均已落地并接通前端。本设计基于现有后端代码。

## 2. 已确认的产品口径（用户拍板）

1. **覆盖方式**：跟进责任**一律以问题状态为准**。导入表里这一列即使填了值也忽略，按状态重算。
2. **修改联动**：在系统里手动改「问题状态」后，跟进责任**跟着自动变**；前端「跟进责任」改为只读，不可手填。
3. **留存时间计时**：**保持现状**——不论问题是否已解决，留存时间始终 = 今天 − 提出时间（一直涨）。
4. **状态 → 跟进责任 映射表**（已确认）：

   | 问题状态 | 跟进责任 |
   |---|---|
   | 已解决 | 技术支持 |
   | 技术支持处理中 | 技术支持 |
   | 研发处理中 | 产品 |
   | 客户验证中 | 客服 |
   | 客服沟通中 | 客服 |
   | 挂起 | 客服 |

   - 需求文档原文写「客服验证中」，经确认为笔误，实际系统状态为「**客户验证中**」，按「客户验证中 → 客服」实现。
   - **兜底**：若问题状态为空或不在上表 6 个值之内 → 跟进责任置空（`null`），不臆造。

## 3. 现状（代码事实）

- `follow_responsibility` 是 `crm_issue` 的**真实数据库列**（`CrmIssueMapper.xml` 有该列的增删改查），会随导入/修改入库。
- `retain_days` / `retain_nature` **不是数据库列**，是后端计算字段：
  - `CrmIssue.getRetainDays()`：`今天 − submitTime`（天）。
  - `CrmIssueServiceImpl.fillRetainNature()`：`>7 天 = 历史问题`，`≤7 天 = 新增问题`，在 list/getById/anomaly 查询时填充。
- 当前「跟进责任」三条写入路径：
  1. 导入：`CrmIssueController.importData` 第 244 行 `c.setFollowResponsibility(getByHeaders(... "跟进责任"))`，直接取 Excel 列值。
  2. 修改：`CrmIssueServiceImpl.updateIssue` 直接写入前端传来的 `followResponsibility`。
  3. 提交进度：`CrmIssueServiceImpl.submitProgress` 用 `issue.getFollowResponsibility()`（前端传值）写入。
- 前端 `Issue/List.tsx`：修改弹窗里「跟进责任」是可选 `Select`（第 473-477 行）。

## 4. 方案设计

核心是把「跟进责任」从「人工录入字段」改为「由问题状态派生的只读字段」，并在所有写入路径统一调用同一个派生函数。

### 4.1 后端：新增派生函数（单一事实来源）

在 `CrmIssueServiceImpl` 新增私有方法，作为映射的**唯一实现**：

```java
/** 按问题状态派生跟进责任；状态为空或未知 → 返回 null（一律以状态为准） */
private String deriveFollowResponsibility(String issueStatus) {
    if (issueStatus == null) return null;
    switch (issueStatus.trim()) {
        case "已解决":
        case "技术支持处理中": return "技术支持";
        case "研发处理中":     return "产品";
        case "客户验证中":
        case "客服沟通中":
        case "挂起":           return "客服";
        default:               return null;
    }
}
```

应用到三条写入路径，统一覆盖：

- **导入** `importIssues`：在循环里，对每条 `issue` 设
  `issue.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()))`，覆盖 Excel 列值。
  （对应 Controller 第 244 行的取值可保留也可删除——会被服务层覆盖；为避免误导，**删除 Controller 中对「跟进责任」列的读取**，由服务层统一负责。）
- **修改** `updateIssue`：当 `issue.getIssueStatus() != null` 时，
  `issue.setFollowResponsibility(deriveFollowResponsibility(issue.getIssueStatus()))`，再入库。
- **提交进度** `submitProgress`：构造 `upd` 时，用
  `deriveFollowResponsibility(issue.getIssueStatus())` 替代直接取前端传值。

> 设计要点：映射只在 `deriveFollowResponsibility` 一处实现，前端不再重复一份映射逻辑（避免两边漂移）。前端只负责「展示只读」。

### 4.2 前端：跟进责任改为只读派生展示

`Issue/List.tsx` 修改弹窗：

- 「跟进责任」由可编辑 `Select` 改为**只读展示**（disabled 输入框或纯文本），值跟随表单里「问题状态」的选择实时联动。
- 为即时反馈，前端可放一份**仅用于显示**的同名映射（与后端表一致）：选了状态即时显示对应责任；但**保存时不把跟进责任发给后端**（或发了也无妨，后端会以状态重算覆盖）。
- 列表页「跟进责任」列展示后端返回的 `followResponsibility`，无需改动。

> 说明：之所以前端也放一份映射，仅为「改状态时即时看到责任变化」的体验；真正落库以后端为准。若想绝对单一来源，亦可保存后重新拉取该行——本设计采用「前端只读即时显示 + 后端权威落库」。

### 4.3 导入模板

- 模板可保留「跟进责任」列（导入时被忽略），也可移除以减少困惑。**建议在模板该列表头追加说明或移除下拉**，提示用户「此列系统自动生成、无需填写」。具体取舍在实现计划中明确，不影响主逻辑。

### 4.4 E-2 留存时间/留存性质

- **不改代码**。确认口径：留存时间 = 今天 − 提出时间；`>7 天 = 历史问题`，`≤7 天 = 新增问题`（即正好第 7 天算「新增」，第 8 天起算「历史」）；已解决问题继续计时。
- 设计文档在此明确记录该口径，供验收对照。

## 5. 数据 / 迁移包影响

- **无 DDL 变更**：不新增字段，`follow_responsibility` 已存在，`retain_*` 为计算字段。
- **02 / 03 / 04 SQL 均不改动**。

## 6. 影响面与风险

- 存量数据：本改动只影响**新导入/新修改/新提交**的数据。历史库里已有的「跟进责任」值不会被自动重刷。若需要回刷存量，可在实现计划里加一个一次性更新（按现有 `issue_status` 重算）——**默认不做**，除非用户要求。
- 未知状态兜底为 `null`：若用户导入了不在 6 个枚举内的状态文本，跟进责任会变空白。这是预期行为（一律以状态为准）。
- 前端/后端两份映射的漂移风险：通过「后端权威落库、前端仅即时显示」缓解；后端是唯一真相。

## 7. 验证方式（实现后）

1. 导入一张「跟进责任」列乱填的问题表 → 导入后每行跟进责任与其状态严格匹配映射表。
2. 导入状态为空/未知的行 → 跟进责任为空。
3. 在修改弹窗把状态从「研发处理中」改成「客服沟通中」→ 跟进责任由「产品」变「客服」，且该字段只读不可手填。
4. 异常流程提交进度时改了状态 → 跟进责任随之更新。
5. E-2：构造提出时间为 6 天前/8 天前的两条 → 留存性质分别为「新增问题」「历史问题」。
6. 按 CLAUDE.md：前端 `npm run build`、后端 `mvn clean package`（由用户执行）；本模块无 SQL 变更。
