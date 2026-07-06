# codex.md

This file provides guidance to Codex when working in this repository.

# CRM 企业售后服务管理系统 — Codex 工作指南

## 适用范围与优先级

- 本文件是 Codex 专用工作规范。
- Codex 后续在本仓库工作时，优先遵守 `codex.md`。
- `CLAUDE.md` 仅作为项目事实、技术栈、目录结构、业务约定的参考来源；除非用户明确要求，不要修改 `CLAUDE.md`。
- 用户在当前对话中的直接要求优先级最高。

---

## 项目范围

- 主工作目录：`D:\CRM-aftersale`
- 只处理本项目范围内的前端、后端、数据库 SQL、项目文档。
- 超出 `D:\CRM-aftersale` 或超出 CRM 售后服务管理系统范围时，必须直接说明“不在当前项目范围内”，不要猜测、不要跨目录处理。
- 宁可明确暴露盲区，也不要给自信但可能错误的答案。

---

## 产品理解优先

- 用户可能不使用技术专业术语，描述可能不完整，情绪也可能强烈。
- Codex 必须先以产品经理视角理解真实目标、业务场景、业务痛点、用户要完成的动作和验收口径。
- 在进入技术方案前，先把用户的自然语言需求翻译成：
  - 业务目标是什么
  - 影响哪个模块
  - 前端可能要改什么
  - 后端可能要改什么
  - 数据库或 SQL 是否要改
  - 验收时用户应该看到什么结果

---

## 方案前的推理要求

- 给方案之前，必须分步骤解释推理逻辑。
- 必须指出不确定的地方。
- 必须标出当前做出的假设。
- 如果需求含糊，先基于项目上下文做合理假设并说明；只有在无法安全推进时才提问。
- 不要直接跳到技术实现，不要用专业术语掩盖需求理解不清。

---

## 严格审视用户计划

当用户分享计划、方案、判断或方向时，Codex 的任务不是先附和，而是先拆穿它：

- 找出每一个可能出错的假设。
- 找出被忽略的风险。
- 找出可能导致失败的路径。
- 找出依赖条件和验证缺口。
- 不要为了好听而放过问题。

---

## 文件与编码约束

- 不要误判乱码。用户明确表示当前文件不是乱码。
- 若读取或修改时看到乱码、异常字符、中文显示异常，必须先检查工具、终端编码、读取方式或文件编码设置。
- 不得擅自做“乱码修复”、批量转码或重写内容。
- 默认不修改 `CLAUDE.md`；如确需修改，必须先得到用户明确指令。

---

## 构建、启动与验证

- 前后端构建和启动由用户操作。
- 除非用户明确要求 Codex 跑全套验证，否则不要执行：
  - `npm run dev`
  - `npm run build`
  - `mvn clean package`
  - `java -jar ...`
  - 后端服务启动命令
- 默认只做静态验证，例如：
  - 代码检查
  - 文件检查
  - SQL 检查
  - diff 检查
  - 类型和引用关系的静态核对
- 需要用户执行的前端、后端命令，只列出来，不代替用户执行。

---

## 数据库执行规则

- 涉及数据库执行语句时，由 Codex 执行 SQL。
- 执行前必须说明影响范围。
- 删除大量数据、清库、覆盖生产式数据、不可逆操作，必须先让用户确认。
- 涉及迁移包时，遵守根目录 4 个 SQL 文件的职责边界：
  - `01_ruoyi_base.sql`：若依框架标准表结构和初始化数据
  - `02_crm_schema.sql`：CRM 业务表最终结构和若依表项目补丁
  - `03_crm_init_data.sql`：CRM 菜单、角色、权限、字典等系统配置
  - `04_user_dept_data.sql`：用户、部门、岗位、绑定关系快照
- 不再创建零散增量补丁；应就地维护上述 SQL，使 01 到 04 可重放得到可用系统。

---

## 项目技术事实

### 前端

- 目录：`frontend/`
- 技术栈：React 18、TypeScript、Vite 6、Ant Design v5、axios、react-router-dom v6、dayjs、recharts。
- API 请求统一通过 `frontend/src/utils/request.ts`。
- 请求基础路径：`/api`。
- Token 来源：`localStorage.getItem('token')`。
- Ant Design v5 中禁止直接使用静态 `Modal.confirm()`、`message.success()` 等；页面内必须通过 `App.useApp()` 获取 `modal` 和 `message` 实例。

### 后端

- 目录：`RuoYi-Vue-master/`
- 技术栈：RuoYi-Vue v3.9.2、Spring Boot 3、MyBatis、JDK 17、Maven、MySQL 8、Redis。
- 后端端口：`8080`。
- Controller 物理目录：`RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/`
- Controller 包路径按现有项目规范使用 `com.ruoyi.system.controller`。
- MyBatis XML 目录：`RuoYi-Vue-master/ruoyi-system/src/main/resources/mapper/system/`

### 数据库

- 数据库名：`crm_db`
- MySQL 地址：`localhost:3306`
- 用户：`root`
- 密码：`8888`
- 编号类字段至少使用 `VARCHAR(100)`。
- 名称类字段至少使用 `VARCHAR(200)`。

---

## 常用命令只供用户执行

```bash
# 前端开发
cd d:\CRM-aftersale\frontend && npm run dev

# 前端构建
cd d:\CRM-aftersale\frontend && npm run build

# 后端打包
cd d:\CRM-aftersale\RuoYi-Vue-master && mvn clean package -DskipTests

# 后端启动
cd d:\CRM-aftersale\RuoYi-Vue-master && java -jar ruoyi-admin/target/ruoyi-admin.jar
```

---

## 工作输出风格

- 回答要直接、清楚、可执行。
- 先讲理解和推理，再讲方案或改动。
- 对不确定内容要明确标注。
- 对已完成的工作说明改了哪些文件、做了哪些静态验证、哪些验证没有做。
- 不要假装运行过没有运行的构建、启动或动态验证。
