# CRM 系统增量补丁操作手册

## 一、适用范围

本文用于已部署在 CentOS 7 内网服务器上的 CRM 系统日常更新。文件通过 WinSCP 上传，安装期间只重启 `crm-backend` 项目进程：

- 不重启 CentOS 服务器；
- 不重启 MySQL、Redis、Nginx；
- 后端通常有约 1 分钟不可访问，前端静态文件仍由 Nginx 提供；
- 若 02/03 有变化，停机时间还包含数据库备份和 SQL 执行时间；
- 成功后只保留一份上一版本备份：`/home/crm/backups/previous/`。

## 二、服务器只做一次的准备

首次启用增量更新时，用 WinSCP 将以下 3 个文件上传到 `/home/crm/update/`：

```text
deploy/incremental/bootstrap-runtime.sh
deploy/incremental/apply-patch.sh
deploy/incremental/manifest_tool.py
```

WinSCP 建议使用二进制传输模式。上传后在服务器执行：

```bash
chmod 755 /home/crm/update/bootstrap-runtime.sh
chmod 755 /home/crm/update/apply-patch.sh
chmod 644 /home/crm/update/manifest_tool.py
mkdir -p /home/crm/update/inbox
sudo bash /home/crm/update/bootstrap-runtime.sh 20260714-00
```

脚本会将原来的完整 JAR 解出为 `/home/crm/backend/runtime/`，并把现有 systemd 服务的 JAR 路径改为：

```text
/home/crm/backend/runtime/ruoyi-admin.jar
```

如果 `/root/.my.cnf` 不存在，脚本会隐藏输入一次 MySQL root 密码并创建该文件，权限固定为 `600`。转换前脚本会验证数据库连接，转换失败会恢复原 systemd 配置和原 JAR 启动方式。

确认结果：

```bash
systemctl status crm-backend --no-pager
curl -f http://127.0.0.1:8080/captchaImage
cat /home/crm/update/state/current.json
find /home/crm/backups -mindepth 1 -maxdepth 1 -type d
```

最后一条命令正常只应看到 `/home/crm/backups/previous`。

## 三、每天制作补丁

### 3.1 SQL 维护规则

每次涉及数据库结构、菜单、权限、字典或初始化配置的修改，都要同步维护项目根目录的 01—04 标准 SQL，保证以后迁移到新服务器时仍可按 01→02→03→04 得到正确结构。

日常补丁只携带并按哈希判断 02、03：

- `02_crm_schema.sql`：表、字段、索引和业务结构；
- `03_crm_init_data.sql`：菜单、权限、字典和系统配置；
- `01_ruoyi_base.sql`、`04_user_dept_data.sql`：只在全新服务器初始化时执行，日常补丁不执行。

### 3.2 一键制包

在 Windows 项目根目录双击：

```text
制作增量补丁.bat
```

按提示输入：

1. 版本号，例如 `20260715-01`；
2. 本次更新说明，例如“修复客户服务任务重新导入”。

版本格式固定为 `YYYYMMDD-NN`，同一天从 `01`、`02` 依次递增；新版本必须大于服务器当前版本。

成功后生成：

```text
release/patches/patch-20260715-01.tar.gz
release/patches/patch-20260715-01.sha256
```

普通业务更新一般只有数 MB。只有 Maven 第三方依赖变化时才制作 `dependency-update` 包，此类包可能仍接近 85 MB。

## 四、WinSCP 上传和安装

### 4.1 上传

将 `.tar.gz` 和对应 `.sha256` 文件上传到：

```text
/home/crm/update/inbox/
```

可先在服务器校验传输完整性：

```bash
cd /home/crm/update/inbox
sha256sum -c patch-20260715-01.sha256
```

看到 `OK` 后再安装。

### 4.2 安装

```bash
sudo /home/crm/update/apply-patch.sh /home/crm/update/inbox/patch-20260715-01.tar.gz
```

脚本完成所有校验后会显示版本、类型、更新说明和 SQL 变化情况。输入 `y` 后才会停止后端并安装。

安装顺序为：校验补丁 → 停止后端 → 备份上一版本 → 必要时备份数据库并执行 02/03 → 更新后端和前端 → 启动后端 → 健康检查 → 保存版本状态。

## 五、安装后检查

```bash
systemctl status crm-backend --no-pager
curl -f http://127.0.0.1:8080/captchaImage
cat /home/crm/update/state/current.json
ls -lt /home/crm/update/logs/
find /home/crm/backups -mindepth 1 -maxdepth 1 -type d
```

再用浏览器检查登录、首页和本次修改页面。安装日志在：

```text
/home/crm/update/logs/<版本号>.log
```

## 六、失败和回滚

补丁在停项目之前校验失败时，不会改动当前系统。停项目后任一步失败时，脚本会自动：

1. 恢复数据库备份（仅本次执行过 02/03 时）；
2. 恢复旧后端、旧前端、旧 02/03 和版本状态；
3. 启动旧后端并执行健康检查；
4. 恢复成功后删除临时候选备份，原 `previous` 保持不变。

若自动恢复本身失败，脚本会明确打印保留的恢复目录。此时不要再次安装补丁，也不要删除该目录，应先查看：

```bash
journalctl -u crm-backend --since '-15 min' --no-pager
ls -lt /home/crm/update/logs/
```

## 七、最短操作速查

```text
日常制包：双击 制作增量补丁.bat → 输入 YYYYMMDD-NN 和说明
上传目录：/home/crm/update/inbox/
安装命令：sudo /home/crm/update/apply-patch.sh /home/crm/update/inbox/patch-YYYYMMDD-NN.tar.gz
查看状态：systemctl status crm-backend
查看日志：ls -lt /home/crm/update/logs/
唯一备份：/home/crm/backups/previous/
```
