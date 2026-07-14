# CRM 企业售后服务管理系统 — 服务器迁移部署指南

> **适用场景**：将本项目从零部署到一台全新的 CentOS 7.9 内网服务器（无外网）
> **文档版本**：2026-06-29
> **难度**：照着做即可，每一步都给出了完整命令

---

## 目录

- [一、部署概览](#一部署概览)
- [二、准备工作（在有网络的电脑上操作）](#二准备工作在有网络的电脑上操作)
- [三、传输文件到服务器](#三传输文件到服务器)
- [四、安装 JDK 17](#四安装-jdk-17)
- [五、安装 MySQL 8](#五安装-mysql-8)
- [六、安装 Redis](#六安装-redis)
- [七、安装 Nginx](#七安装-nginx)
- [八、防火墙配置](#八防火墙配置)
- [九、创建目录结构](#九创建目录结构)
- [十、初始化数据库](#十初始化数据库)
- [十一、部署后端](#十一部署后端)
- [十二、部署前端](#十二部署前端)
- [十三、配置 Nginx](#十三配置-nginx)
- [十四、启动与验证](#十四启动与验证)
- [十五、日常运维命令速查](#十五日常运维命令速查)
- [十六、常见问题排查（踩坑记录）](#十六常见问题排查踩坑记录)
- [附录 A：配置文件模板汇总](#附录-a配置文件模板汇总)
- [附录 B：迁移包文件清单](#附录-b迁移包文件清单)

---

## 一、部署概览

### 1.1 系统架构

```
用户浏览器
    │
    ▼
┌─────────────────────────────────────┐
│  Nginx（监听 8083 端口）             │
│  ├── 静态文件：React 前端 (dist/)    │
│  └── 反向代理：/api/* → 后端 8080    │
├─────────────────────────────────────┤
│  Spring Boot 后端（监听 8080 端口）   │
│  └── JDK 17 运行 ruoyi-admin.jar    │
├─────────────────────────────────────┤
│  MySQL 8（监听 3306 端口）           │
│  └── 数据库：crm_db                 │
├─────────────────────────────────────┤
│  Redis（监听 6379 端口）             │
│  └── Session 缓存 + Token 管理       │
└─────────────────────────────────────┘
         CentOS 7.9 服务器
```

### 1.2 服务器要求

| 项目 | 要求 |
|------|------|
| 操作系统 | **CentOS 7.9** x86_64（其他 7.x 也可以） |
| CPU | ≥ 2 核 |
| 内存 | ≥ 4 GB（推荐 8 GB） |
| 磁盘 | ≥ 50 GB 可用空间 |
| 网络 | 可无外网（所有依赖离线安装） |

### 1.3 端口规划

| 服务 | 端口 | 说明 |
|------|------|------|
| Nginx | **8083** | 对外访问入口，团队通过此端口访问系统 |
| Spring Boot | 8080 | 后端 API，仅 Nginx 反向代理访问，不对外开放 |
| MySQL | 3306 | 数据库，仅本机访问 |
| Redis | 6379 | 缓存，仅本机访问 |

### 1.4 约定变量

本文中用以下占位符表示需要你替换为实际值的变量：

| 变量 | 含义 | 示例 |
|------|------|------|
| `<服务器IP>` | 新服务器的内网 IP 地址 | `10.168.188.200` |
| `<MySQL密码>` | MySQL root 用户的密码 | `CrmRoot@2026` |
| `<SSH密码>` | 服务器 root 用户的 SSH 密码 | `your_password` |

> **⚠️ 注意**：文档中命令如果包含这些变量，请替换为你的实际值后再执行。

---

## 二、准备工作（在有网络的电脑上操作）

新服务器无外网，所有安装包必须在有网络的电脑上提前下载，再传到服务器。

### 2.1 下载安装包

在有网络的 Windows 电脑上，下载以下所有文件到一个文件夹（如 `D:\crm-deploy\`）：

#### ① JDK 17（tar.gz 格式）

- **下载页面**：[Adoptium Temurin JDK 17](https://adoptium.net/temurin/releases/?arch=x64&version=17)
- **选择**：Operating System = **Linux**，Architecture = **x64**，Package Type = **tar.gz**
- **文件名类似**：`OpenJDK17U-jdk_x64_linux_hotspot_17.0.x.x.tar.gz`（约 193 MB）
- **直链示例**：`https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.13%2B11/OpenJDK17U-jdk_x64_linux_hotspot_17.0.13_11.tar.gz`

> 💡 如果 GitHub 下载慢，可用镜像站：https://mirrors.tuna.tsinghua.edu.cn/Adoptium/17/jdk/x64/linux/

#### ② MySQL 8.0（RPM Bundle 格式）

- **下载页面**：[MySQL Community Server 8.0](https://dev.mysql.com/downloads/mysql/8.0.html)
- **选择**：Operating System = **Red Hat Enterprise Linux / Oracle Linux**，OS Version = **Red Hat Enterprise Linux 7 / Oracle Linux 7 (x86, 64-bit)**
- **下载**：**RPM Bundle**（约 594 MB），文件名类似 `mysql-8.0.xx-1.el7.x86_64.rpm-bundle.tar`
- **直链示例**：`https://dev.mysql.com/get/Downloads/MySQL-8.0/mysql-8.0.42-1.el7.x86_64.rpm-bundle.tar`

> ⚠️ 不要下载 RPM Packages（单个 RPM），要下载 **Bundle**（包含所有依赖的打包版）。

#### ③ Redis（源码 tar.gz 格式）

- **下载页面**：[Redis 官方下载](https://redis.io/downloads/)
- **稳定版直链**：`https://download.redis.io/redis-stable.tar.gz`（约 2.6 MB）
- **指定版本**：`https://download.redis.io/releases/redis-7.2.7.tar.gz`
- **文件名**：`redis-stable.tar.gz` 或 `redis-7.2.7.tar.gz`

> Redis 需要编译安装，因此还需要下载编译依赖（见下一步）。

#### ④ Redis 编译依赖（GCC 工具链 RPM 包）

CentOS 7 最小化安装默认没有 GCC，需要离线安装编译工具。在有网络的 CentOS 7 机器上（或用 Docker 拉一个 CentOS 7 容器）执行：

```bash
# 创建目录存放 RPM
mkdir -p /tmp/gcc-rpms

# 下载 GCC 及其所有依赖（不安装，只下载）
yumdownloader --resolve --destdir=/tmp/gcc-rpms gcc gcc-c++ make

# 打包
tar czf gcc-rpms.tar.gz -C /tmp gcc-rpms
```

> 💡 **没有 CentOS 7 机器怎么办？** 在 Windows 上用 Docker Desktop：
> ```powershell
> docker run --rm -v D:\crm-deploy\gcc-rpms:/out centos:7 bash -c "yum install -y yum-utils && yumdownloader --resolve --destdir=/out gcc gcc-c++ make"
> ```
> 下载完成后在 `D:\crm-deploy\gcc-rpms\` 里会有所有 RPM 文件。

#### ⑤ Nginx（RPM 格式）

- **下载页面**：[Nginx CentOS 7 RPM 包](https://nginx.org/packages/centos/7/x86_64/RPMS/)
- **选择最新版本**，文件名类似 `nginx-1.26.x-1.el7.ngx.x86_64.rpm`（约 800 KB）
- **直链示例**：`https://nginx.org/packages/centos/7/x86_64/RPMS/nginx-1.26.3-1.el7.ngx.x86_64.rpm`

> Nginx 的 RPM 包依赖 `openssl`、`pcre`、`zlib`，CentOS 7 默认已自带，通常无需额外下载。如果安装时报缺少依赖，在有网的 CentOS 7 上同样用 `yumdownloader` 下载。

#### ⑥ 前端构建产物（在 Windows 开发机上构建）

```powershell
cd D:\CRM-aftersale\frontend
npm run build
```

构建完成后，`frontend/dist/` 目录就是要部署的前端文件。

#### ⑦ 后端构建产物（在 Windows 开发机上构建）

```powershell
cd D:\CRM-aftersale\RuoYi-Vue-master
mvn clean package -DskipTests
```

构建完成后，`ruoyi-admin/target/ruoyi-admin.jar` 就是要部署的后端文件。

#### ⑧ 数据库 SQL 文件

从项目根目录获取以下 4 个 SQL 文件：

| 文件 | 位置 | 说明 |
|------|------|------|
| `01_ruoyi_base.sql` | `D:\CRM-aftersale\01_ruoyi_base.sql` | 若依框架基础表结构 |
| `02_crm_schema.sql` | `D:\CRM-aftersale\02_crm_schema.sql` | CRM 业务表结构 + 补丁 |
| `03_crm_init_data.sql` | `D:\CRM-aftersale\03_crm_init_data.sql` | 菜单、角色、权限、字典 |
| `04_user_dept_data.sql` | `D:\CRM-aftersale\04_user_dept_data.sql` | 用户、部门、岗位数据 |

> ⚠️ **04 文件包含真实用户数据**（账号密码、部门结构、角色绑定），部署后用户可用原密码登录。

#### ⑨ 节假日日历文件（可选）

如果后端有"周报提交矩阵"等定时任务依赖节假日日历，需要准备 `holidays.txt` 文件（每年按国务院安排更新）。

### 2.2 最终文件清单

下载完成后，你的 `D:\crm-deploy\` 目录应包含：

```
D:\crm-deploy\
├── OpenJDK17U-jdk_x64_linux_hotspot_17.0.x.x.tar.gz   ← JDK 17
├── mysql-8.0.xx-1.el7.x86_64.rpm-bundle.tar            ← MySQL 8
├── redis-stable.tar.gz                                  ← Redis 源码
├── gcc-rpms.tar.gz                                      ← GCC 编译工具链
├── nginx-1.26.x-1.el7.ngx.x86_64.rpm                   ← Nginx
├── 01_ruoyi_base.sql                                    ← SQL 1
├── 02_crm_schema.sql                                    ← SQL 2
├── 03_crm_init_data.sql                                 ← SQL 3
├── 04_user_dept_data.sql                                ← SQL 4
├── ruoyi-admin.jar                                      ← 后端 JAR
├── dist/                                                ← 前端构建产物
└── holidays.txt                                         ← 节假日文件（可选）
```

---

## 三、传输文件到服务器

### 3.1 用 SCP/SFTP 传输

推荐使用 **WinSCP**（图形化）或 **scp 命令**：

```powershell
# PowerShell 中用 scp 传输整个目录（替换 <服务器IP> 和 <SSH密码>）
scp -r D:\crm-deploy\* root@<服务器IP>:/opt/crm-deploy/
```

或用 WinSCP：
1. 打开 WinSCP，连接到新服务器（IP、root 用户名、SSH 密码）
2. 将 `D:\crm-deploy\` 下所有文件拖到服务器的 `/opt/crm-deploy/`

### 3.2 在服务器上确认

```bash
ssh root@<服务器IP>
ls -lh /opt/crm-deploy/
```

确认所有文件都在，大小正常。

---

## 四、安装 JDK 17

```bash
# 1. 创建安装目录
mkdir -p /usr/local/java

# 2. 解压 JDK（替换实际文件名）
cd /opt/crm-deploy
tar -xzf OpenJDK17U-jdk_x64_linux_hotspot_17.0.*.tar.gz -C /usr/local/java/

# 3. 查看解压后的目录名（类似 jdk-17.0.13+11）
ls /usr/local/java/

# 4. 创建符号链接（方便后续引用，替换实际版本号）
ln -sf /usr/local/java/jdk-17.0.*+* /usr/local/java/jdk17

# 5. 配置环境变量
cat >> /etc/profile.d/java.sh << 'EOF'
export JAVA_HOME=/usr/local/java/jdk17
export PATH=$JAVA_HOME/bin:$PATH
EOF

# 6. 使环境变量生效
source /etc/profile.d/java.sh

# 7. 验证
java -version
```

预期输出：
```
openjdk version "17.0.x" ...
```

---

## 五、安装 MySQL 8

### 5.1 卸载 MariaDB（CentOS 7 默认自带，与 MySQL 冲突）

```bash
# 查看是否安装了 MariaDB
rpm -qa | grep mariadb

# 如果有，卸载（替换实际名称）
rpm -e --nodeps mariadb-libs-5.5.*
```

### 5.2 安装 MySQL RPM Bundle

```bash
cd /opt/crm-deploy

# 1. 解压 Bundle
tar xf mysql-8.0.*-1.el7.x86_64.rpm-bundle.tar

# 2. 按顺序安装（顺序不能乱，有依赖关系）
rpm -ivh mysql-community-common-8.0.*.rpm
rpm -ivh mysql-community-client-plugins-8.0.*.rpm
rpm -ivh mysql-community-libs-8.0.*.rpm
rpm -ivh mysql-community-libs-compat-8.0.*.rpm
rpm -ivh mysql-community-client-8.0.*.rpm
rpm -ivh mysql-community-icu-data-files-8.0.*.rpm
rpm -ivh mysql-community-server-8.0.*.rpm

# 如果报缺少 libaio，先安装：
# yum install -y libaio  （或离线 RPM：从 vault.centos.org 下载）
```

> 💡 **安装顺序说明**：MySQL RPM 之间有依赖关系，必须按上述顺序安装。如果某一步报 `is needed by` 错误，检查是否跳过了前面的包。

### 5.3 启动 MySQL 并设置开机自启

```bash
systemctl start mysqld
systemctl enable mysqld
```

### 5.4 获取临时密码并修改

```bash
# 获取 MySQL 安装时生成的临时 root 密码
grep 'temporary password' /var/log/mysqld.log
```

输出类似：
```
A temporary password is generated for root@localhost: aBcDeFgH1234
```

```bash
# 用临时密码登录
mysql -uroot -p'aBcDeFgH1234'

# 在 MySQL 命令行中修改密码（替换 <MySQL密码>）
ALTER USER 'root'@'localhost' IDENTIFIED BY '<MySQL密码>';

# 允许 root 从本机登录（默认只允许 localhost，够用）
FLUSH PRIVILEGES;

# 退出
exit
```

> ⚠️ MySQL 8 默认密码策略要求包含大小写字母+数字+特殊字符，至少 8 位。如果想设置简单密码：
> ```sql
> SET GLOBAL validate_password.policy=LOW;
> SET GLOBAL validate_password.length=6;
> ALTER USER 'root'@'localhost' IDENTIFIED BY '简单密码';
> ```

### 5.5 配置 MySQL（推荐优化）

```bash
# 编辑 MySQL 配置
cat >> /etc/my.cnf << 'EOF'

# === CRM 系统优化配置 ===
[mysqld]
# 字符集（必须 UTF-8，否则中文乱码）
character-set-server=utf8mb4
collation-server=utf8mb4_general_ci

# 最大连接数
max_connections=500

# 表名大小写不敏感（重要！若依默认不区分大小写）
lower_case_table_names=1

# InnoDB 缓冲池（建议设为物理内存的 50-70%）
innodb_buffer_pool_size=2G

# 慢查询日志
slow_query_log=1
slow_query_log_file=/var/log/mysql-slow.log
long_query_time=2
EOF

# 重启 MySQL 使配置生效
systemctl restart mysqld
```

### 5.6 创建 CRM 数据库

```bash
mysql -uroot -p'<MySQL密码>'
```

```sql
CREATE DATABASE crm_db DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
exit
```

---

## 六、安装 Redis

### 6.1 安装编译工具链（GCC）

```bash
cd /opt/crm-deploy

# 解压 GCC RPM 包
tar xzf gcc-rpms.tar.gz -C /tmp/

# 安装所有 RPM（--nodeps --force 忽略可能的重复安装提示）
cd /tmp/gcc-rpms
rpm -Uvh *.rpm --nodeps --force

# 验证
gcc --version
make --version
```

### 6.2 编译安装 Redis

```bash
cd /opt/crm-deploy

# 1. 解压 Redis 源码
tar xzf redis-stable.tar.gz
cd redis-stable

# 2. 编译（约 1-3 分钟）
make

# 3. 安装到系统目录
make install PREFIX=/usr/local/redis

# 4. 验证
/usr/local/redis/bin/redis-server --version
```

预期输出：
```
Redis server v=7.2.x ...
```

### 6.3 配置 Redis

```bash
# 创建配置目录
mkdir -p /etc/redis

# 复制默认配置
cp /opt/crm-deploy/redis-stable/redis.conf /etc/redis/redis.conf
```

编辑 `/etc/redis/redis.conf`，修改以下关键项：

```bash
# 用 sed 批量修改（也可以 vi 手动改）

# 绑定本机（安全，只允许本机访问）
sed -i 's/^bind 127.0.0.1.*/bind 127.0.0.1/' /etc/redis/redis.conf

# 守护进程模式设为 no（关键！配合 systemd Type=simple 使用）
# ⚠️ 这里必须设为 no，不能设为 yes，否则 systemd 管理会出问题
sed -i 's/^daemonize yes/daemonize no/' /etc/redis/redis.conf

# 如果上面 sed 没匹配到（默认是 no），确认一下
grep '^daemonize' /etc/redis/redis.conf
# 应输出：daemonize no

# 设置日志文件
sed -i 's|^logfile ""|logfile /var/log/redis/redis.log|' /etc/redis/redis.conf
mkdir -p /var/log/redis

# 关闭保护模式（仅绑定本机已足够安全）
sed -i 's/^protected-mode yes/protected-mode no/' /etc/redis/redis.conf
```

> ⚠️ **踩坑警告**：`daemonize` 必须设为 `no`！如果设为 `yes` 并配合 `systemd Type=forking`，在 CentOS 7 的老版 systemd (219) 上会出现孤儿进程、端口占用、start-limit 等连环故障。这是历史部署中反复验证过的正确配置。

### 6.4 创建 Redis systemd 服务

```bash
cat > /etc/systemd/system/redis.service << 'EOF'
[Unit]
Description=Redis In-Memory Data Store
After=network.target

[Service]
Type=simple
ExecStart=/usr/local/redis/bin/redis-server /etc/redis/redis.conf
ExecStop=/usr/local/redis/bin/redis-cli shutdown
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF
```

> ⚠️ **关键**：`Type=simple`，不是 `Type=forking`。这与 `daemonize no` 配套。

```bash
# 重载 systemd 配置
systemctl daemon-reload

# 启动 Redis 并设置开机自启
systemctl start redis
systemctl enable redis

# 验证
systemctl status redis
redis-cli ping
# 应输出：PONG
```

---

## 七、安装 Nginx

```bash
cd /opt/crm-deploy

# 安装 Nginx RPM
rpm -ivh nginx-1.26.*.el7.ngx.x86_64.rpm

# 验证
nginx -v

# 启动并设置开机自启
systemctl start nginx
systemctl enable nginx

# 验证（应看到 Nginx 欢迎页或默认页）
curl -I http://localhost
```

> 💡 如果报缺少依赖（`openssl`、`pcre`、`zlib`），在有网的 CentOS 7 上下载对应 RPM 再传过来安装：
> ```bash
> yumdownloader --resolve --destdir=/tmp/nginx-deps openssl pcre zlib
> ```

---

## 八、防火墙配置

```bash
# 查看防火墙状态
systemctl status firewalld

# 如果防火墙在运行，开放 8083 端口（Nginx 对外端口）
firewall-cmd --permanent --add-port=8083/tcp
firewall-cmd --reload

# 验证
firewall-cmd --list-ports
```

> 💡 如果防火墙未运行（`not running`），跳过此步。有些内网环境防火墙是关闭的。
> 
> ⚠️ **不要开放 8080、3306、6379 端口**。后端、数据库、Redis 都只在本机内部通信，由 Nginx 统一对外暴露 8083。

---

## 九、创建目录结构

```bash
# 创建 CRM 系统目录
mkdir -p /home/crm/backend          # 后端 JAR 存放
mkdir -p /home/crm/frontend          # 前端 dist 存放
mkdir -p /home/crm/sql               # SQL 文件存放
mkdir -p /home/ruoyi/uploadPath      # 文件上传目录（若依默认路径）
mkdir -p /home/ruoyi/logs            # 后端日志目录
mkdir -p /home/crm/config            # 配置文件（节假日等）

# 复制文件到对应目录
cp /opt/crm-deploy/ruoyi-admin.jar /home/crm/backend/
cp -r /opt/crm-deploy/dist /home/crm/frontend/
cp /opt/crm-deploy/*.sql /home/crm/sql/

# 复制节假日文件（如果有）
cp /opt/crm-deploy/holidays.txt /home/crm/config/ 2>/dev/null || true

# 设置权限
chmod +x /home/crm/backend/ruoyi-admin.jar
```

---

## 十、初始化数据库

### 10.1 导入 SQL（顺序执行）

```bash
cd /home/crm/sql

# 按顺序导入 4 个 SQL 文件（顺序不能乱！）
mysql -uroot -p'<MySQL密码>' --default-character-set=utf8mb4 crm_db < 01_ruoyi_base.sql
mysql -uroot -p'<MySQL密码>' --default-character-set=utf8mb4 crm_db < 02_crm_schema.sql
mysql -uroot -p'<MySQL密码>' --default-character-set=utf8mb4 crm_db < 03_crm_init_data.sql
mysql -uroot -p'<MySQL密码>' --default-character-set=utf8mb4 crm_db < 04_user_dept_data.sql
```

> 💡 **执行过程说明**：
> - 每个 SQL 文件都是**幂等**的（可重复执行不报错），使用 `CREATE TABLE IF NOT EXISTS`、`REPLACE INTO`、`ON DUPLICATE KEY UPDATE` 等写法
> - `01` 创建若依框架基础表（sys_user、sys_menu 等）
> - `02` 创建 CRM 业务表（crm_contract、crm_invoice 等）+ 对若依表的补丁列
> - `03` 插入菜单、角色、权限、字典等系统配置数据
> - `04` 插入真实用户、部门、岗位数据（会覆盖 01 中的默认 admin 用户）
> - **01→02→03→04 仅用于全新服务器初始化。** 已运行系统的日常更新使用增量补丁，只根据内容哈希执行有变化的 02/03，绝不执行 01/04

### 10.2 关闭登录验证码

> ⚠️ **重要踩坑**：`application.yml` 中的 `captchaEnabled: false` **不控制登录验证码**！真正控制验证码的是数据库 `sys_config` 表。不执行此步，登录时会报 `验证码已失效 code:500`。
> 
> 注：`02_crm_schema.sql` 中已包含此 UPDATE 语句，正常导入后验证码已关闭。以下步骤作为**双重保险**，确保万无一失。

```bash
# 确保验证码关闭
mysql -uroot -p'<MySQL密码>' crm_db -e "UPDATE sys_config SET config_value='false' WHERE config_key='sys.account.captchaEnabled';"

# 清除 Redis 缓存使配置立即生效
redis-cli FLUSHDB
```

### 10.3 验证数据库

```bash
# 检查表数量（应有 50+ 张表）
mysql -uroot -p'<MySQL密码>' crm_db -e "SHOW TABLES;" | wc -l

# 检查用户数据
mysql -uroot -p'<MySQL密码>' crm_db -e "SELECT user_id, user_name, nick_name FROM sys_user LIMIT 5;"

# 检查菜单数据（应有 100+ 条）
mysql -uroot -p'<MySQL密码>' crm_db -e "SELECT COUNT(*) AS menu_count FROM sys_menu;"
```

---

## 十一、部署后端

### 11.1 修改后端配置

后端配置在打包时已嵌入 JAR。如果数据库密码与开发环境不同，需要通过**环境变量**覆盖。

创建后端启动脚本（同时作为 systemd 服务的参考）：

```bash
# 确认后端 JAR 存在
ls -lh /home/crm/backend/ruoyi-admin.jar
```

### 11.2 创建后端 systemd 服务

```bash
cat > /etc/systemd/system/crm-backend.service << 'EOF'
[Unit]
Description=CRM Backend (Spring Boot)
After=network.target mysqld.service redis.service
Wants=mysqld.service redis.service

[Service]
Type=simple
User=root
WorkingDirectory=/home/crm/backend

# 环境变量：数据库密码、Token 密钥（按实际修改）
Environment=CRM_DB_USERNAME=root
Environment=CRM_DB_PASSWORD=<MySQL密码>
Environment=CRM_TOKEN_SECRET=crm-production-secret-key-2026

# 启动命令（注意 JDK 路径，如果版本不同需修改）
ExecStart=/usr/local/java/jdk17/bin/java \
  -Dname=ruoyi-admin.jar \
  -Duser.timezone=Asia/Shanghai \
  -Dlog.path=/home/ruoyi/logs \
  -Dcrm.holiday-file=/home/crm/config/holidays.txt \
  -Dserver.port=8080 \
  -Xms512m -Xmx1024m \
  -XX:MetaspaceSize=128m -XX:MaxMetaspaceSize=512m \
  -XX:+HeapDumpOnOutOfMemoryError \
  -XX:+UseParallelGC -XX:+UseParallelOldGC \
  -jar /home/crm/backend/ruoyi-admin.jar

# 停止命令
ExecStop=/bin/kill -TERM $MAINPID

Restart=on-failure
RestartSec=10

[Install]
WantedBy=multi-user.target
EOF
```

> ⚠️ **注意事项**：
> 1. **`ExecStart` 中的 JDK 路径**：如果你安装的 JDK 版本号与 `jdk-17.0.x+xx` 不同，需要修改符号链接或直接用完整路径
> 2. **`CRM_DB_PASSWORD`**：替换为你在第五步设置的 MySQL 密码
> 3. **CentOS 7 的 systemd (v219) 不支持 `StandardOutput=append:`**，所以不要在 Service 段加这个。日志通过 logback.xml 写到 `/home/ruoyi/logs/` 目录，或 `journalctl -u crm-backend` 查看
> 4. **`-Dcrm.holiday-file`**：指向节假日文件路径，如果没准备该文件，去掉此行即可
> 5. 首次部署先按本节使用 `/home/crm/backend/ruoyi-admin.jar` 启动并验证。完成 §14.5 的一次性增量运行目录转换后，脚本会自动把该路径改为 `/home/crm/backend/runtime/ruoyi-admin.jar`

```bash
# 重载 systemd
systemctl daemon-reload

# 先不启动，等前端和 Nginx 都配好后再一起启动
```

---

## 十二、部署前端

前端是纯静态文件（React 构建产物），直接放到 Nginx 服务的目录即可。

### 12.1 确认前端文件

```bash
# 确认 dist 目录已就位
ls /home/crm/frontend/dist/

# 应该看到 index.html、assets/ 等文件
```

### 12.2 后续更新前端

日常前端、后端和 SQL 统一使用增量补丁更新，不再手工覆盖 `dist`，避免浏览器在复制过程中读取到不完整文件。详见《CRM系统增量补丁操作手册》。安装脚本先解压到临时目录，再通过目录重命名一次性切换，Nginx 无需重启。

---

## 十三、配置 Nginx

### 13.1 编写 Nginx 配置

```bash
# 备份默认配置
mv /etc/nginx/conf.d/default.conf /etc/nginx/conf.d/default.conf.bak 2>/dev/null

# 删除默认配置（避免 80 端口暴露默认页，绕过 8083 入口）
rm -f /etc/nginx/conf.d/default.conf

# 写入 CRM 系统配置
cat > /etc/nginx/conf.d/crm.conf << 'NGINXEOF'
server {
    listen       8083;
    server_name  _;

    client_max_body_size 50m;

    # ===== 前端静态文件 =====
    location / {
        root   /home/crm/frontend/dist;
        index  index.html;
        try_files $uri $uri/ /index.html;
    }

    # ===== index.html 永不缓存（关键！防止部署后用户浏览器加载旧版 JS）=====
    location = /index.html {
        root /home/crm/frontend/dist;
        add_header Cache-Control "no-cache, no-store, must-revalidate";
        add_header Pragma "no-cache";
        add_header Expires "-1";
    }

    # ===== 带 hash 的静态资源长缓存 =====
    location ~* \.(js|css|png|jpg|jpeg|gif|ico|svg|woff|woff2|ttf|eot|map)$ {
        root /home/crm/frontend/dist;
        expires 1y;
        add_header Cache-Control "public, immutable";
        # 文件不存在时返回 404，不要回退到 index.html（防止旧 hash 分片加载卡死浏览器）
        try_files $uri =404;
    }

    # ===== 后端 API 反向代理 =====
    location /api/ {
        proxy_pass http://127.0.0.1:8080/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_connect_timeout 60s;
        proxy_send_timeout    300s;
        proxy_read_timeout    300s;
        proxy_buffering off;
    }

    # ===== 文件上传下载 =====
    location /profile/ {
        alias /home/ruoyi/uploadPath/;
    }
}
NGINXEOF
```

### 13.2 验证 Nginx 配置

```bash
nginx -t
```

预期输出：
```
nginx: the configuration file /etc/nginx/nginx.conf syntax is ok
nginx: configuration file /etc/nginx/nginx.conf test is successful
```

```bash
# 重载 Nginx
systemctl reload nginx
```

> ⚠️ **index.html 缓存配置说明**（历史踩坑）：
> 
> 如果不配置 `index.html` 的 no-cache，重新部署前端后，部分同事的浏览器会缓存旧 `index.html`，旧文件引用的 JS 分片（带 hash）已被新构建替换 → 加载旧分片失败 → 浏览器主线程卡死 → "浏览器无响应"。
> 
> 配上 no-cache 后，每次访问都获取最新 `index.html`，彻底解决此问题。部署后如仍有同事页面异常，让其 `Ctrl+Shift+R` 强刷一次即可。

---

## 十四、启动与验证

### 14.1 按顺序启动所有服务

```bash
# 1. 确保 MySQL 和 Redis 已启动
systemctl start mysqld
systemctl start redis

# 2. 确保 Nginx 已启动
systemctl start nginx

# 3. 设置后端开机自启并启动
systemctl enable crm-backend
systemctl start crm-backend

# 4. 等待后端启动（约 30-60 秒）
sleep 30
```

### 14.2 验证各服务状态

```bash
# 全部服务状态一览
systemctl status mysqld redis crm-backend nginx --no-pager

# 检查端口监听
ss -tlnp | grep -E '8083|8080|3306|6379'
```

预期输出（4 个端口都在监听）：
```
LISTEN  0  128  *:8083  *:*  users:(("nginx",...))
LISTEN  0  200  *:8080  *:*  users:(("java",...))
LISTEN  0  128  *:3306  *:*  users:(("mysqld",...))
LISTEN  0  128  *:6379  *:*  users:(("redis-server",...))
```

### 14.3 验证系统访问

在浏览器中打开：
```
http://<服务器IP>:8083/login
```

- ✅ 应看到 CRM 系统登录页面
- ✅ 用 `04_user_dept_data.sql` 中的用户账号登录（admin 或你之前的账号密码）
- ✅ 登录后应能看到首页看板、各业务模块菜单

### 14.4 验证清单

| 检查项 | 命令/操作 | 预期 |
|--------|---------|------|
| MySQL 运行 | `systemctl status mysqld` | active (running) |
| Redis 运行 | `redis-cli ping` | PONG |
| 后端运行 | `systemctl status crm-backend` | active (running) |
| Nginx 运行 | `systemctl status nginx` | active (running) |
| 8083 端口 | `curl -I http://localhost:8083` | HTTP 200 |
| 后端 API | `curl http://localhost:8080/` | 有响应（HTML 或 JSON） |
| 登录页面 | 浏览器打开 `http://<IP>:8083/login` | 显示登录表单 |
| 登录成功 | 输入账号密码登录 | 进入系统主页 |
| 验证码关闭 | 登录时不需要输入验证码 | 无验证码输入框 |

### 14.5 一次性启用增量更新

全新服务器完成上述启动和验证后，只执行一次运行目录转换。用 WinSCP 将 `deploy/incremental/` 中的 `bootstrap-runtime.sh`、`apply-patch.sh`、`manifest_tool.py` 上传到 `/home/crm/update/`，然后执行：

```bash
chmod 755 /home/crm/update/bootstrap-runtime.sh /home/crm/update/apply-patch.sh
chmod 644 /home/crm/update/manifest_tool.py
sudo bash /home/crm/update/bootstrap-runtime.sh 20260714-00
```

转换完成后，systemd 启动路径自动变为：

```text
/home/crm/backend/runtime/ruoyi-admin.jar
```

该操作不重启服务器，只短暂停止并启动 `crm-backend`；MySQL、Redis、Nginx 保持运行。之后的日常更新一律按《CRM系统增量补丁操作手册》操作，不再上传并覆盖约 86 MB 的完整 JAR。

---

## 十五、日常运维命令速查

### 15.1 服务管理

```bash
# ===== 后端 =====
systemctl start crm-backend      # 启动
systemctl stop crm-backend       # 停止
systemctl restart crm-backend    # 重启
systemctl status crm-backend     # 查看状态

# ===== 其他服务 =====
systemctl restart mysqld         # 重启 MySQL
systemctl restart redis          # 重启 Redis
systemctl reload nginx           # 重载 Nginx 配置（不中断服务）
systemctl restart nginx          # 重启 Nginx
```

### 15.2 查看日志

```bash
# 后端实时日志（systemd journal）
journalctl -u crm-backend -f

# 后端应用日志（logback 文件）
tail -f /home/ruoyi/logs/sys-info.log
tail -f /home/ruoyi/logs/sys-error.log

# Redis 日志
tail -f /var/log/redis/redis.log

# MySQL 慢查询日志
tail -f /var/log/mysql-slow.log

# Nginx 错误日志
tail -f /var/log/nginx/error.log
```

### 15.3 更新部署

```bash
# Windows：双击“制作增量补丁.bat”生成补丁
# WinSCP：上传到 /home/crm/update/inbox/
# CentOS：执行一条安装命令
sudo /home/crm/update/apply-patch.sh /home/crm/update/inbox/patch-YYYYMMDD-NN.tar.gz

# 查看安装状态和日志
systemctl status crm-backend --no-pager
ls -lt /home/crm/update/logs/

# 唯一保留的上一版本备份
ls -la /home/crm/backups/previous/
```

> 日常补丁只按哈希执行有变化的 02/03，不执行 01/04。普通业务补丁通常只有数 MB；仅第三方依赖变化时使用 `dependency-update` 包，此类包可能仍接近 85 MB。详细步骤和失败回滚规则见《CRM系统增量补丁操作手册》。

### 15.4 全量状态检查（一行命令）

```bash
systemctl status mysqld redis crm-backend nginx --no-pager && echo "---" && ss -tlnp | grep -E '8083|8080|3306|6379'
```

### 15.5 Redis 故障恢复

```bash
# Redis 卡死/无法重启时的强制恢复
pkill -9 redis-server
systemctl reset-failed redis
systemctl start redis
```

### 15.6 推荐 Bash 别名（提升运维效率）

将以下别名写入 `~/.bashrc`，之后直接输入短命令即可：

```bash
cat >> ~/.bashrc << 'EOF'

# === CRM 运维别名 ===
alias clog='journalctl -u crm-backend -f'
alias cerr='journalctl -u crm-backend -f | grep -iE "error|exception|unknown column" --color=auto --line-buffered'
alias cstatus='systemctl status mysqld redis crm-backend nginx --no-pager'
alias crestart='systemctl restart crm-backend && echo "重启中..." && sleep 12 && systemctl status crm-backend --no-pager'
EOF

# 使别名生效
source ~/.bashrc
```

| 别名 | 作用 |
|------|------|
| `clog` | 实时查看后端日志（最常用） |
| `cerr` | 实时过滤只看错误/异常 |
| `cstatus` | 一行看全部服务状态 |
| `crestart` | 重启后端并等待启动完成后显示状态 |

---

## 十六、常见问题排查（踩坑记录）

### ❌ 问题 1：登录报「验证码已失效 code:500」

**原因**：数据库 `sys_config` 表的验证码开关未关闭。`application.yml` 里的 `captchaEnabled: false` 控制的是另一个验证码，不影响登录。

**解决**：
```bash
mysql -uroot -p'<MySQL密码>' crm_db -e "UPDATE sys_config SET config_value='false' WHERE config_key='sys.account.captchaEnabled';"
# 清 Redis 缓存使配置立即生效
redis-cli FLUSHDB
```

### ❌ 问题 2：登录后部分页面列表为空，但待办/异常有数据

**原因**：`02_crm_schema.sql` 中某些新增列未成功导入，导致列表查询报 `Unknown column`。

**排查**：
```bash
# 查看后端日志中的 Unknown column 错误
journalctl -u crm-backend --since "1 hour ago" | grep "Unknown column"

# 或直接在数据库中检查
mysql -uroot -p'<MySQL密码>' crm_db -e "SHOW COLUMNS FROM crm_contract;" | grep data_scope
```

**解决**：
```bash
# 用 --force 重新执行 02（已存在的列跳过，缺的列补上）
mysql -uroot -p'<MySQL密码>' --default-character-set=utf8mb4 --force crm_db < /home/crm/sql/02_crm_schema.sql
# 不必重启后端，刷新页面即可
```

### ❌ 问题 3：部署前端后同事浏览器卡死/切模块无响应

**原因**：浏览器缓存了旧 `index.html`，引用的旧 JS 分片已被新构建替换。

**即时解决**：让该同事按 `Ctrl+Shift+R` 强制刷新。

**永久解决**：确认 Nginx 配置中 `location = /index.html` 已设置 `Cache-Control no-cache`（本文档第十三章已包含此配置）。

### ❌ 问题 4：Redis 启动失败/反复重启

**原因**：`redis.conf` 中 `daemonize` 设为了 `yes`，与 systemd `Type=forking` 配合在 CentOS 7 systemd 219 上有兼容性问题。

**解决**：
```bash
# 确认配置正确
grep '^daemonize' /etc/redis/redis.conf
# 应为：daemonize no

grep '^Type=' /etc/systemd/system/redis.service
# 应为：Type=simple

# 强制恢复
pkill -9 redis-server
systemctl reset-failed redis
systemctl start redis
```

### ❌ 问题 5：后端启动报 `Unknown column 'u.data_scope'`

**原因**：`sys_user` 表缺少项目自定义的 `data_scope` 列。此列在 `02_crm_schema.sql` 中以幂等 ALTER 方式添加。

**解决**：确保 `02_crm_schema.sql` 已成功执行（见问题 2 的解决方法）。

### ❌ 问题 6：后端 systemd 启动失败，报 `StandardOutput=append` 错误

**原因**：CentOS 7 的 systemd 版本 (219) 不支持 `StandardOutput=append:/path` 语法。

**解决**：确保 `crm-backend.service` 文件中**没有** `StandardOutput=append:` 这一行。后端日志通过 logback.xml 写入 `/home/ruoyi/logs/` 目录，或通过 `journalctl -u crm-backend` 查看。

### ❌ 问题 7：访问 `http://<IP>:8083` 显示 Nginx 默认欢迎页

**原因**：`/etc/nginx/conf.d/default.conf` 还存在，80 端口的默认 server 块未删除。

**解决**：
```bash
rm -f /etc/nginx/conf.d/default.conf
systemctl reload nginx
```

### ❌ 问题 8：Excel 导入/导出超时或报错

**原因**：Nginx 反向代理超时设置过短，大文件上传/下载被中断。

**解决**：确认 Nginx 配置中 `proxy_send_timeout` 和 `proxy_read_timeout` 设为 `300s`（本文档第十三章已包含此配置）。

### ❌ 问题 9：上传文件后无法下载/查看

**原因**：上传目录 `/home/ruoyi/uploadPath` 不存在或权限不对。

**解决**：
```bash
mkdir -p /home/ruoyi/uploadPath
chmod 755 /home/ruoyi/uploadPath
```

同时确认 Nginx 配置中有：
```nginx
location /profile/ {
    alias /home/ruoyi/uploadPath/;
}
```

### ❌ 问题 10：后端启动正常但 8080 端口无法访问

**排查**：
```bash
# 看后端日志有无报错
journalctl -u crm-backend -n 100 --no-pager

# 检查 JDK 路径是否正确
ls -l /usr/local/java/jdk17/bin/java

# 检查 JAR 文件是否存在
ls -lh /home/crm/backend/ruoyi-admin.jar

# 检查环境变量是否正确
cat /etc/systemd/system/crm-backend.service | grep Environment
```

---

## 附录 A：配置文件模板汇总

### A.1 `/etc/systemd/system/crm-backend.service`

```ini
[Unit]
Description=CRM Backend (Spring Boot)
After=network.target mysqld.service redis.service
Wants=mysqld.service redis.service

[Service]
Type=simple
User=root
WorkingDirectory=/home/crm/backend

Environment=CRM_DB_USERNAME=root
Environment=CRM_DB_PASSWORD=<MySQL密码>
Environment=CRM_TOKEN_SECRET=crm-production-secret-key-2026

ExecStart=/usr/local/java/jdk17/bin/java \
  -Dname=ruoyi-admin.jar \
  -Duser.timezone=Asia/Shanghai \
  -Dlog.path=/home/ruoyi/logs \
  -Dcrm.holiday-file=/home/crm/config/holidays.txt \
  -Dserver.port=8080 \
  -Xms512m -Xmx1024m \
  -XX:MetaspaceSize=128m -XX:MaxMetaspaceSize=512m \
  -XX:+HeapDumpOnOutOfMemoryError \
  -XX:+UseParallelGC -XX:+UseParallelOldGC \
  -jar /home/crm/backend/ruoyi-admin.jar

ExecStop=/bin/kill -TERM $MAINPID
Restart=on-failure
RestartSec=10

[Install]
WantedBy=multi-user.target
```

### A.2 `/etc/systemd/system/redis.service`

```ini
[Unit]
Description=Redis In-Memory Data Store
After=network.target

[Service]
Type=simple
ExecStart=/usr/local/redis/bin/redis-server /etc/redis/redis.conf
ExecStop=/usr/local/redis/bin/redis-cli shutdown
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
```

### A.3 `/etc/redis/redis.conf` 关键配置项

```conf
bind 127.0.0.1
port 6379
daemonize no
protected-mode no
logfile /var/log/redis/redis.log
dir /var/lib/redis
```

### A.4 `/etc/nginx/conf.d/crm.conf`

```nginx
server {
    listen       8083;
    server_name  _;
    client_max_body_size 50m;

    location / {
        root   /home/crm/frontend/dist;
        index  index.html;
        try_files $uri $uri/ /index.html;
    }

    location = /index.html {
        root /home/crm/frontend/dist;
        add_header Cache-Control "no-cache, no-store, must-revalidate";
        add_header Pragma "no-cache";
        add_header Expires "-1";
    }

    location ~* \.(js|css|png|jpg|jpeg|gif|ico|svg|woff|woff2|ttf|eot|map)$ {
        root /home/crm/frontend/dist;
        expires 1y;
        add_header Cache-Control "public, immutable";
        try_files $uri =404;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_connect_timeout 60s;
        proxy_send_timeout    300s;
        proxy_read_timeout    300s;
        proxy_buffering off;
    }

    location /profile/ {
        alias /home/ruoyi/uploadPath/;
    }
}
```

### A.5 MySQL 配置追加项 (`/etc/my.cnf`)

```ini
[mysqld]
character-set-server=utf8mb4
collation-server=utf8mb4_general_ci
max_connections=500
lower_case_table_names=1
innodb_buffer_pool_size=2G
slow_query_log=1
slow_query_log_file=/var/log/mysql-slow.log
long_query_time=2
```

### A.6 JDK 环境变量 (`/etc/profile.d/java.sh`)

```bash
export JAVA_HOME=/usr/local/java/jdk17
export PATH=$JAVA_HOME/bin:$PATH
```

---

## 附录 B：迁移包文件清单

项目根目录的以下文件共同构成**完整迁移包**：

| 类别 | 文件 | 说明 |
|------|------|------|
| 数据库 | `01_ruoyi_base.sql` | 若依框架基础表 |
| 数据库 | `02_crm_schema.sql` | CRM 业务表 + 补丁 |
| 数据库 | `03_crm_init_data.sql` | 系统配置（菜单/权限/字典） |
| 数据库 | `04_user_dept_data.sql` | 用户/部门/岗位 |
| 前端 | `frontend/dist/` | React 构建产物 |
| 后端 | `ruoyi-admin/target/ruoyi-admin.jar` | Spring Boot 打包产物 |

> **部署保证**：将这 4 个 SQL 按顺序执行到空库 + 部署前后端产物，即可得到一个"用户/部门/角色/菜单/权限/字典完全一致"的可用系统。

---

## 附录 C：快速部署检查清单

部署完成后，逐项打勾确认：

- [ ] JDK 17 已安装，`java -version` 输出正确
- [ ] MySQL 8 已启动，`crm_db` 数据库已创建
- [ ] 4 个 SQL 文件已按顺序导入
- [ ] 验证码已关闭（`sys_config` 表已更新）
- [ ] Redis 已启动，`redis-cli ping` 返回 PONG
- [ ] Nginx 已启动，配置文件正确（`nginx -t` 通过）
- [ ] 后端 JAR 已部署到 `/home/crm/backend/`
- [ ] 前端 dist 已部署到 `/home/crm/frontend/dist/`
- [ ] `crm-backend.service` 已创建并启动
- [ ] 浏览器访问 `http://<IP>:8083/login` 能看到登录页
- [ ] 登录成功，各功能模块可正常访问
- [ ] 文件上传/下载功能正常（`/home/ruoyi/uploadPath` 存在）
- [ ] 所有服务已设置开机自启（`systemctl enable`）
- [ ] 防火墙已开放 8083 端口

---

> 📝 **文档维护说明**：本文档基于历史部署踩坑经验编写，如遇到新问题请补充到「常见问题排查」章节。
