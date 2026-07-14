# CRM Incremental Patch Release Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a Windows one-click patch producer and a CentOS 7 one-command installer that normally transfers only the CRM business layer, full frontend, and cumulative 02/03 SQL while retaining exactly one previous-version backup.

**Architecture:** Spring Boot's built-in tools mode extracts the existing 86 MB executable JAR into a stable third-party `lib` layer and a small replaceable application layer. Every normal patch is self-contained relative to that dependency baseline: it carries the complete current application layer, complete Vite `dist`, and current 02/03 scripts, so intermediate business releases can be skipped. The CentOS installer validates hashes and dependency compatibility before stopping `crm-backend`, creates a temporary candidate backup, applies SQL only when its hash changed, health-checks `/captchaImage`, then promotes the candidate to the single retained `previous/` backup or rolls back.

**Tech Stack:** PowerShell 5.1, Windows batch, Maven, Spring Boot 4 tools jar mode, npm/Vite, Bash 4, Python 2.7/3 standard library, GNU coreutils, systemd, MySQL 8, Nginx.

---

## File Map

| Path | Responsibility |
|------|----------------|
| `.gitignore` | Exclude generated release archives and scratch directories |
| `tools/release/ReleaseCommon.ps1` | Version validation, SHA-256, canonical dependency fingerprint, checksum-file generation |
| `tools/release/tests/ReleaseCommon.Tests.ps1` | Dependency fingerprint and version-rule tests without requiring Pester |
| `tools/release/Build-CrmPatch.ps1` | Build backend/frontend, extract layers, create manifest and patch archive |
| `制作增量补丁.bat` | Double-click wrapper for the normal daily patch flow |
| `deploy/incremental/manifest_tool.py` | Python 2/3-safe JSON access, state writing, tar path validation, dependency fingerprint |
| `deploy/incremental/tests/test_manifest_tool.py` | Unit tests for JSON, archive safety, and fingerprint parity |
| `deploy/incremental/bootstrap-runtime.sh` | One-time CentOS conversion from fat JAR to extracted runtime and state initialization |
| `deploy/incremental/apply-patch.sh` | Validate, back up, apply, health-check, promote one backup, and roll back |
| `deploy/incremental/tests/test_apply_patch.sh` | Shell integration tests with mocked systemctl, curl, mysql, and mysqldump |
| `技术文档/CRM系统增量补丁操作手册.md` | Daily operator instructions for WinSCP, production update, and recovery |
| `技术文档/CRM系统服务器迁移部署指南.md` | Add the extracted-runtime layout and first-time bootstrap path |

## Task 1: PowerShell Release Primitives

**Files:**
- Create: `tools/release/tests/ReleaseCommon.Tests.ps1`
- Create: `tools/release/ReleaseCommon.ps1`
- Modify: `.gitignore`

- [ ] **Step 1: Write the failing PowerShell test harness**

Create `tools/release/tests/ReleaseCommon.Tests.ps1` with deterministic fingerprint and version assertions:

```powershell
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '..\ReleaseCommon.ps1')
function Assert-Equal([string]$Expected, [string]$Actual, [string]$Message) {
    if ($Expected -ne $Actual) { throw "$Message`nExpected: $Expected`nActual: $Actual" }
}
$temp = Join-Path ([IO.Path]::GetTempPath()) ("crm-release-test-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $temp | Out-Null
try {
    Set-Content (Join-Path $temp 'z.jar') 'z' -NoNewline -Encoding Ascii
    Set-Content (Join-Path $temp 'a.jar') 'a' -NoNewline -Encoding Ascii
    Set-Content (Join-Path $temp 'ruoyi-system-3.9.2.jar') 'business' -NoNewline -Encoding Ascii
    $first = Get-DependencyFingerprint $temp
    Assert-Equal $first (Get-DependencyFingerprint $temp) 'Fingerprint must be deterministic'
    if ($first -notmatch '^[0-9a-f]{64}$') { throw 'Fingerprint must be lowercase SHA-256' }
    Set-Content (Join-Path $temp 'ruoyi-system-3.9.2.jar') 'changed' -NoNewline -Encoding Ascii
    Assert-Equal $first (Get-DependencyFingerprint $temp) 'Internal JAR must be excluded'
    Set-Content (Join-Path $temp 'a.jar') 'changed-dependency' -NoNewline -Encoding Ascii
    if ($first -eq (Get-DependencyFingerprint $temp)) { throw 'Dependency change must alter fingerprint' }
    if (-not (Test-PatchVersion '20260715-01')) { throw 'Valid version rejected' }
    if (Test-PatchVersion '20260715-1') { throw 'Invalid version accepted' }
    Write-Host 'ReleaseCommon.Tests.ps1: PASS'
} finally { Remove-Item $temp -Recurse -Force }
```

- [ ] **Step 2: Run the test and verify the missing implementation failure**

Run:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/release/tests/ReleaseCommon.Tests.ps1
```

Expected: FAIL because `tools/release/ReleaseCommon.ps1` does not exist.

- [ ] **Step 3: Implement the canonical release helpers**

Create `tools/release/ReleaseCommon.ps1`:

```powershell
Set-StrictMode -Version Latest
function Test-PatchVersion([string]$Version) { return $Version -match '^\d{8}-\d{2}$' }
function Get-Sha256([string]$Path) {
    return (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant()
}
function Get-DependencyFingerprint([string]$LibDirectory) {
    $lines = Get-ChildItem -LiteralPath $LibDirectory -File -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*.jar' } | Sort-Object Name |
        ForEach-Object { "$(Get-Sha256 $_.FullName)  $($_.Name)`n" }
    $bytes = [Text.Encoding]::UTF8.GetBytes(($lines -join ''))
    $sha = [Security.Cryptography.SHA256]::Create()
    try { return (($sha.ComputeHash($bytes) | ForEach-Object { $_.ToString('x2') }) -join '') }
    finally { $sha.Dispose() }
}
function Write-ChecksumsFile([string]$Root, [string]$OutputFile) {
    $rows = Get-ChildItem -LiteralPath $Root -File -Recurse |
        Where-Object { $_.FullName -ne $OutputFile } | Sort-Object FullName |
        ForEach-Object {
            $relative = $_.FullName.Substring($Root.Length).TrimStart('\').Replace('\', '/')
            "$(Get-Sha256 $_.FullName)  $relative"
        }
    [IO.File]::WriteAllLines($OutputFile, $rows, [Text.UTF8Encoding]::new($false))
}
function Assert-Command([string]$Name) {
    if (-not (Get-Command $Name -ErrorAction SilentlyContinue)) { throw "缺少命令：$Name" }
}
```

Append to `.gitignore`:

```gitignore
# Incremental patch build output
release/patches/
release/work/
*.tar.gz
*.sha256
```

- [ ] **Step 4: Run tests and commit**

Expected: `ReleaseCommon.Tests.ps1: PASS`. Then:

```powershell
git add .gitignore tools/release/ReleaseCommon.ps1 tools/release/tests/ReleaseCommon.Tests.ps1
git commit -m "feat: add patch release checksum helpers"
```

## Task 2: Cross-Platform Manifest and Archive Tool

**Files:**
- Create: `deploy/incremental/tests/test_manifest_tool.py`
- Create: `deploy/incremental/manifest_tool.py`

- [ ] **Step 1: Write unit tests for JSON and archive safety**

Create `deploy/incremental/tests/test_manifest_tool.py`:

```python
from __future__ import print_function
import os, shutil, sys, tarfile, tempfile, unittest
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, ROOT)
import manifest_tool
class ManifestToolTest(unittest.TestCase):
    def setUp(self): self.tmp = tempfile.mkdtemp(prefix='crm-manifest-')
    def tearDown(self): shutil.rmtree(self.tmp)
    def test_nested_field(self):
        path = os.path.join(self.tmp, 'manifest.json')
        manifest_tool.write_json(path, {'database': {'schemaSha256': 'abc'}})
        self.assertEqual('abc', manifest_tool.get_field(path, 'database.schemaSha256'))
        manifest_tool.write_state(path, '20260715-01', 'f' * 64, 'a' * 64, 'b' * 64, '2026-07-15T18:30:00+08:00')
        self.assertEqual('20260715-01', manifest_tool.get_field(path, 'patchVersion'))
    def test_safe_archive(self):
        archive = os.path.join(self.tmp, 'safe.tar.gz'); payload = os.path.join(self.tmp, 'm')
        open(payload, 'wb').write(b'{}')
        with tarfile.open(archive, 'w:gz') as tar: tar.add(payload, arcname='manifest.json')
        manifest_tool.validate_archive(archive)
    def test_parent_traversal(self):
        archive = os.path.join(self.tmp, 'bad.tar.gz'); payload = os.path.join(self.tmp, 'm')
        open(payload, 'wb').write(b'{}')
        with tarfile.open(archive, 'w:gz') as tar: tar.add(payload, arcname='../manifest.json')
        with self.assertRaises(ValueError): manifest_tool.validate_archive(archive)
if __name__ == '__main__': unittest.main()
```

- [ ] **Step 2: Run tests and verify import failure**

Run `python deploy/incremental/tests/test_manifest_tool.py`. Expected: FAIL with `No module named manifest_tool`.

- [ ] **Step 3: Implement the Python 2.7/3 utility**

Create `deploy/incremental/manifest_tool.py`:

```python
from __future__ import print_function
import argparse, hashlib, json, os, posixpath, tarfile
def write_json(path, value):
    temp = path + '.tmp'
    with open(temp, 'w') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2, sort_keys=True); stream.write('\n')
    os.rename(temp, path)
def get_field(path, dotted):
    with open(path, 'r') as stream: value = json.load(stream)
    for part in dotted.split('.'): value = value[part]
    if isinstance(value, bool): return 'true' if value else 'false'
    return str(value)
def validate_archive(path):
    with tarfile.open(path, 'r:gz') as archive:
        for member in archive.getmembers():
            name = member.name.replace('\\', '/'); normalized = posixpath.normpath(name)
            if name.startswith('/') or normalized == '..' or normalized.startswith('../'):
                raise ValueError('unsafe archive member: ' + name)
            if member.issym() or member.islnk(): raise ValueError('archive links are not allowed: ' + name)
def dependency_fingerprint(lib_dir):
    rows = []
    for name in sorted(os.listdir(lib_dir)):
        if not name.endswith('.jar') or name.startswith('ruoyi-'): continue
        with open(os.path.join(lib_dir, name), 'rb') as stream:
            rows.append('%s  %s\n' % (hashlib.sha256(stream.read()).hexdigest(), name))
    return hashlib.sha256(''.join(rows).encode('utf-8')).hexdigest()
def write_state(path, version, fingerprint, schema_hash, init_hash, installed_at):
    write_json(path, {
        'formatVersion': 1, 'patchVersion': version,
        'dependencyFingerprint': fingerprint, 'installedAt': installed_at,
        'database': {'schemaSha256': schema_hash, 'initDataSha256': init_hash}
    })
def main():
    parser = argparse.ArgumentParser(); sub = parser.add_subparsers(dest='command')
    p = sub.add_parser('get'); p.add_argument('path'); p.add_argument('field')
    p = sub.add_parser('validate-archive'); p.add_argument('path')
    p = sub.add_parser('fingerprint'); p.add_argument('lib_dir')
    p = sub.add_parser('write-state')
    for name in ('path','version','fingerprint','schema_hash','init_hash','installed_at'): p.add_argument(name)
    args = parser.parse_args()
    if args.command == 'get': print(get_field(args.path, args.field))
    elif args.command == 'validate-archive': validate_archive(args.path)
    elif args.command == 'fingerprint': print(dependency_fingerprint(args.lib_dir))
    elif args.command == 'write-state':
        write_state(args.path, args.version, args.fingerprint, args.schema_hash, args.init_hash, args.installed_at)
    else: parser.error('command is required')
if __name__ == '__main__': main()
```

- [ ] **Step 4: Run unit and parity tests**

Run the Python tests; expected: 3 tests, `OK`. Create three sample JAR files, calculate the fingerprint with both PowerShell and Python, and require identical lowercase 64-character output.

- [ ] **Step 5: Commit**

```powershell
git add deploy/incremental/manifest_tool.py deploy/incremental/tests/test_manifest_tool.py
git commit -m "feat: add portable patch manifest utility"
```

## Task 3: Windows Daily Patch Builder

**Files:**
- Create: `tools/release/Build-CrmPatch.ps1`
- Create: `制作增量补丁.bat`
- Create during baseline initialization: `tools/release/dependency-baseline.sha256`

- [ ] **Step 1: Add parameter and preflight validation**

Create `tools/release/Build-CrmPatch.ps1` beginning with:

```powershell
[CmdletBinding()]
param(
    [Parameter(Mandatory=$true)][string]$Version,
    [Parameter(Mandatory=$true)][string]$Summary,
    [switch]$DependencyUpdate,
    [switch]$InitializeDependencyBaseline
)
$ErrorActionPreference = 'Stop'; Set-StrictMode -Version Latest
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
. (Join-Path $PSScriptRoot 'ReleaseCommon.ps1')
if (-not (Test-PatchVersion $Version)) { throw '版本号必须为 YYYYMMDD-NN' }
if ([string]::IsNullOrWhiteSpace($Summary)) { throw '更新说明不能为空' }
foreach ($tool in @('java','mvn','npm','git','tar')) { Assert-Command $tool }
$work = Join-Path $repo "release\work\$Version"; $payload = Join-Path $work 'payload'
$output = Join-Path $repo 'release\patches'
Remove-Item $work -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Path $payload,$output -Force | Out-Null
```

- [ ] **Step 2: Implement build, extraction, and dependency gating**

Add:

```powershell
Push-Location (Join-Path $repo 'RuoYi-Vue-master')
try { & mvn -pl ruoyi-admin -am clean package; if ($LASTEXITCODE) { throw '后端构建失败' } }
finally { Pop-Location }
Push-Location (Join-Path $repo 'frontend')
try { & npm run build; if ($LASTEXITCODE) { throw '前端构建失败' } }
finally { Pop-Location }
$fatJar = Join-Path $repo 'RuoYi-Vue-master\ruoyi-admin\target\ruoyi-admin.jar'
$extracted = Join-Path $work 'extracted'
& java '-Djarmode=tools' -jar $fatJar extract --destination $extracted
if ($LASTEXITCODE) { throw 'Spring Boot 业务层提取失败' }
$fingerprint = Get-DependencyFingerprint (Join-Path $extracted 'lib')
$baselineFile = Join-Path $PSScriptRoot 'dependency-baseline.sha256'
if ($InitializeDependencyBaseline) {
    [IO.File]::WriteAllText($baselineFile, $fingerprint + "`n", [Text.UTF8Encoding]::new($false))
}
$baseline = if (Test-Path $baselineFile) { (Get-Content $baselineFile -Raw).Trim() } else { '' }
if (-not $DependencyUpdate -and $fingerprint -ne $baseline) {
    throw '第三方依赖发生变化，请使用 -DependencyUpdate 制作依赖层更新包'
}
```

- [ ] **Step 3: Create the deterministic payload**

Copy `ruoyi-admin.jar`, every `lib/ruoyi-*.jar`, full `frontend/dist`, root 02/03, and release notes. When `-DependencyUpdate` is present, copy the complete extracted `lib` and set `patchType=dependency-update`; otherwise set `patchType=normal`. Generate `manifest.json` using this object shape:

```powershell
$manifest = [ordered]@{
    formatVersion = 1; patchVersion = $Version
    patchType = $(if ($DependencyUpdate) { 'dependency-update' } else { 'normal' })
    createdAt = [DateTimeOffset]::Now.ToString('o')
    gitCommit = (& git -C $repo rev-parse HEAD).Trim()
    gitDirty = [bool](& git -C $repo status --porcelain)
    dependencyFingerprint = $fingerprint
    database = [ordered]@{
        schemaSha256 = Get-Sha256 (Join-Path $repo '02_crm_schema.sql')
        initDataSha256 = Get-Sha256 (Join-Path $repo '03_crm_init_data.sql')
    }
    summary = $Summary
}
$manifestJson = $manifest | ConvertTo-Json -Depth 5
[IO.File]::WriteAllText((Join-Path $payload 'manifest.json'), $manifestJson + "`n", [Text.UTF8Encoding]::new($false))
Write-ChecksumsFile $payload (Join-Path $payload 'checksums.sha256')
```

If `-DependencyUpdate` is used, write the new fingerprint to `dependency-baseline.sha256` after the archive passes verification. Until that dependency-update package is successfully installed on the server, normal patches built from the new baseline will correctly be rejected there.

- [ ] **Step 4: Archive and re-verify**

Run `tar -czf`, create an external SHA-256 sidecar, validate archive paths with `manifest_tool.py`, extract into a fresh verification directory, and check every `checksums.sha256` row. A checksum mismatch must delete the archive and fail.

```powershell
$archive = Join-Path $output "patch-$Version.tar.gz"
Push-Location $payload
try { & tar -czf $archive *; if ($LASTEXITCODE) { throw '补丁压缩失败' } }
finally { Pop-Location }
$sidecar = Join-Path $output "patch-$Version.sha256"
[IO.File]::WriteAllText($sidecar, "$(Get-Sha256 $archive)  $(Split-Path $archive -Leaf)`n", [Text.UTF8Encoding]::new($false))
```

- [ ] **Step 5: Add the double-click wrapper**

Create `制作增量补丁.bat`:

```batch
@echo off
chcp 65001 >nul
set /p PATCH_VERSION=请输入版本号（例如 20260715-01）：
set /p PATCH_SUMMARY=请输入一行更新说明：
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\release\Build-CrmPatch.ps1" -Version "%PATCH_VERSION%" -Summary "%PATCH_SUMMARY%"
if errorlevel 1 (
  echo 补丁制作失败，请查看上方错误。
  pause
  exit /b 1
)
echo 补丁位于 release\patches\ 目录。
pause
```

- [ ] **Step 6: Initialize and test the current dependency baseline**

Run:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/release/Build-CrmPatch.ps1 -Version 20260714-00 -Summary "初始化增量发布依赖基线" -InitializeDependencyBaseline
```

Expected: baseline file has one 64-character hash; normal patch verification passes. Alter a third-party test JAR and confirm normal packaging fails while `-DependencyUpdate` produces a package containing complete `backend/lib`.

- [ ] **Step 7: Commit**

```powershell
git add tools/release/Build-CrmPatch.ps1 tools/release/dependency-baseline.sha256 制作增量补丁.bat
git commit -m "feat: add one-click incremental patch builder"
```

## Task 4: One-Time CentOS Runtime Bootstrap

**Files:**
- Create: `deploy/incremental/bootstrap-runtime.sh`
- Create: `deploy/incremental/tests/test_bootstrap_runtime.sh`

- [ ] **Step 1: Write a sandbox bootstrap test**

The test creates a temporary `CRM_HOME`, fake fat JAR, fake service unit containing `-jar /home/crm/backend/ruoyi-admin.jar`, and PATH mocks for `systemctl`, `java`, and `curl`. Invoke:

```bash
CRM_HOME="$tmp/home/crm" SERVICE_FILE="$tmp/crm-backend.service" \
CRM_BOOTSTRAP_TEST=1 bash deploy/incremental/bootstrap-runtime.sh 20260714-00
```

Assert:

```bash
test -f "$CRM_HOME/backend/runtime/ruoyi-admin.jar"
grep -q '/home/crm/backend/runtime/ruoyi-admin.jar' "$SERVICE_FILE"
test -f "$CRM_HOME/update/state/current.json"
test -d "$CRM_HOME/backups/previous"
```

- [ ] **Step 2: Run the test and verify missing-script failure**

Run `bash deploy/incremental/tests/test_bootstrap_runtime.sh`. Expected: FAIL because `bootstrap-runtime.sh` does not exist.

- [ ] **Step 3: Implement guarded extraction and startup conversion**

Create `deploy/incremental/bootstrap-runtime.sh` with this setup:

```bash
#!/usr/bin/env bash
set -euo pipefail
version="${1:?用法: bootstrap-runtime.sh YYYYMMDD-NN}"
[[ "$version" =~ ^[0-9]{8}-[0-9]{2}$ ]] || { echo '版本格式错误'; exit 1; }
CRM_HOME="${CRM_HOME:-/home/crm}"
FAT_JAR="${FAT_JAR:-$CRM_HOME/backend/ruoyi-admin.jar}"
SERVICE_FILE="${SERVICE_FILE:-/etc/systemd/system/crm-backend.service}"
SERVICE="${CRM_SERVICE:-crm-backend}"
TOOL="${MANIFEST_TOOL:-$CRM_HOME/update/manifest_tool.py}"
[[ "${CRM_BOOTSTRAP_TEST:-0}" = 1 || "$(id -u)" = 0 ]] || { echo '请使用 root 执行'; exit 1; }
```

The body must verify Java, Python, `sha256sum`, `curl`, `mysql`, `mysqldump`, disk space, fat JAR, service unit, and the exact old JAR path. If `/root/.my.cnf` does not exist, it securely prompts once for the production database password, writes the `[client]` configuration with mode `600`, and verifies `SELECT 1` before stopping the backend. It then:

1. Creates `update/{inbox,staging,logs,state}` and `backups`.
2. Stops only `crm-backend`.
3. Saves fat JAR, service unit, frontend, and current 02/03 in `.candidate-bootstrap`.
4. Runs `java -Djarmode=tools -jar "$FAT_JAR" extract --destination "$runtime_new"`.
5. Calculates the third-party fingerprint with `manifest_tool.py fingerprint`.
6. Changes only the JAR path in the existing systemd unit, calls `daemon-reload`, and starts the backend.
7. Polls `http://127.0.0.1:8080/captchaImage` for at most 60 seconds.
8. Writes `current.json` with `manifest_tool.py write-state`, passing version, dependency fingerprint, current 02/03 hashes, and installation time.
9. Moves `.candidate-bootstrap` to the single `backups/previous` directory.

- [ ] **Step 4: Implement bootstrap rollback**

Install an `ERR` trap before stopping the service. It restores the original service unit and fat-JAR startup, removes `runtime.new`, restarts the old backend, and deletes the candidate only if old-version health succeeds. It must not reboot CentOS or restart MySQL, Redis, or Nginx.

- [ ] **Step 5: Run success and failure tests**

Expected: normal sandbox conversion passes; forced `curl` failure restores the original unit, keeps recoverable files if old health fails, and exits nonzero.

- [ ] **Step 6: Commit**

```powershell
git add deploy/incremental/bootstrap-runtime.sh deploy/incremental/tests/test_bootstrap_runtime.sh
git commit -m "feat: add extracted runtime bootstrap"
```

## Task 5: CentOS Patch Validation and File Update

**Files:**
- Create: `deploy/incremental/apply-patch.sh`
- Create: `deploy/incremental/tests/test_apply_patch.sh`

- [ ] **Step 1: Write the no-SQL integration fixture**

The shell test builds a safe patch fixture with version `20260715-01`, matching dependency fingerprint, unchanged 02/03 hashes, replacement backend text, internal JARs, and frontend archive. PATH mocks record `systemctl`, `curl`, `mysql`, and `mysqldump`. After applying, assert:

```bash
grep -q 'new-backend' "$CRM_HOME/backend/runtime/ruoyi-admin.jar"
test "$(python "$MANIFEST_TOOL" get "$CRM_HOME/update/state/current.json" patchVersion)" = '20260715-01'
test -d "$CRM_HOME/backups/previous"
test ! -e "$CRM_HOME/backups/.candidate-20260715-01"
test ! -s "$tmp/mysql.calls"
```

- [ ] **Step 2: Run and verify missing-script failure**

Run `bash deploy/incremental/tests/test_apply_patch.sh no-sql`. Expected: FAIL because `apply-patch.sh` does not exist.

- [ ] **Step 3: Implement all pre-stop validation**

Create `deploy/incremental/apply-patch.sh` beginning with:

```bash
#!/usr/bin/env bash
set -euo pipefail
CRM_HOME="${CRM_HOME:-/home/crm}"
SERVICE="${CRM_SERVICE:-crm-backend}"
PYTHON="${PYTHON:-python}"
TOOL="${MANIFEST_TOOL:-$CRM_HOME/update/manifest_tool.py}"
LOCK="$CRM_HOME/update/update.lock"
ARCHIVE="${1:?用法: apply-patch.sh /path/to/patch.tar.gz}"
exec 9>"$LOCK"
flock -n 9 || { echo '已有更新正在执行'; exit 1; }
```

Before stopping service, the script must validate archive path safety, extract into a clean staging directory, run `sha256sum -c checksums.sha256`, validate `YYYYMMDD-NN`, reject target version `<= current`, reject unknown patch types, reject a normal patch whose dependency fingerprint differs from `current.json`, and verify enough disk for staging plus candidate backup. Pipe all console output through `tee` to `/home/crm/update/logs/<version>.log` without logging database credentials.

- [ ] **Step 4: Implement candidate backup and business replacement**

After one `y` confirmation:

1. Stop only `crm-backend`.
2. Copy current app JAR, `lib/ruoyi-*.jar`, frontend `dist`, and state into `.candidate-<version>`.
3. Remove current `lib/ruoyi-*.jar`, copy the patch app layer, and leave third-party JARs untouched for normal patches.
4. Extract frontend beside the current directory, then rename directories so Nginx never sees a partially copied `dist`.
5. Start backend and poll both `systemctl is-active` and `/captchaImage` for at most 60 seconds.

- [ ] **Step 5: Implement exactly-one-backup promotion**

On success:

```bash
old="$CRM_HOME/backups/.old"
rm -rf "$old"
if [[ -d "$CRM_HOME/backups/previous" ]]; then mv "$CRM_HOME/backups/previous" "$old"; fi
mv "$candidate" "$CRM_HOME/backups/previous"
rm -rf "$old"
```

Write new state before promotion using `manifest_tool.py write-state`. If promotion fails, restore `.old` to `previous`. A successful update must leave only `backups/previous` as a retained backup.

- [ ] **Step 6: Add validation and health-failure cases**

Run:

```bash
bash deploy/incremental/tests/test_apply_patch.sh bad-checksum
bash deploy/incremental/tests/test_apply_patch.sh downgrade
bash deploy/incremental/tests/test_apply_patch.sh dependency-mismatch
bash deploy/incremental/tests/test_apply_patch.sh health-failure
```

Expected: first three fail before `systemctl stop`; health failure restores old backend/frontend/state, retains original `previous`, removes candidate after successful recovery, and exits nonzero.

- [ ] **Step 7: Commit**

```powershell
git add deploy/incremental/apply-patch.sh deploy/incremental/tests/test_apply_patch.sh
git commit -m "feat: add validated incremental patch installer"
```

## Task 6: Automatic 02/03 SQL Backup, Apply, and Rollback

**Files:**
- Modify: `deploy/incremental/apply-patch.sh`
- Modify: `deploy/incremental/tests/test_apply_patch.sh`

- [ ] **Step 1: Add failing SQL selection tests**

Add `schema-only`, `init-only`, and `both-sql`. The mysql mock records stdin source names; require 02 only, 03 only, or both in 02→03 order. `both-sql` must call mysqldump exactly once.

```bash
grep -q '02_crm_schema.sql' "$tmp/mysql.calls"
! grep -q '03_crm_init_data.sql' "$tmp/mysql.calls"
test "$(grep -c '^mysqldump$' "$tmp/mysql.calls")" -eq 1
```

- [ ] **Step 2: Run and verify missing SQL behavior**

Expected: installer currently invokes no SQL mocks, so the new assertions fail.

- [ ] **Step 3: Implement hash-based SQL selection**

After stopping the backend and creating the candidate:

```bash
schema_changed=0; init_changed=0
[[ "$new_schema" != "$old_schema" ]] && schema_changed=1
[[ "$new_init" != "$old_init" ]] && init_changed=1
if (( schema_changed || init_changed )); then
  mysqldump --defaults-extra-file="${MYSQL_CNF:-/root/.my.cnf}" \
    --single-transaction --routines --triggers --events crm_db | gzip -c > "$candidate/database.sql.gz"
  gzip -t "$candidate/database.sql.gz"
fi
(( schema_changed )) && mysql --defaults-extra-file="${MYSQL_CNF:-/root/.my.cnf}" crm_db < "$stage/sql/02_crm_schema.sql"
(( init_changed )) && mysql --defaults-extra-file="${MYSQL_CNF:-/root/.my.cnf}" crm_db < "$stage/sql/03_crm_init_data.sql"
```

Do not invoke database tools when both hashes are unchanged. Never execute 01 or 04.

- [ ] **Step 4: Add SQL-failure rollback test**

Make the mysql mock fail on 03. Expected: one verified database backup, 02 attempted before 03, database restored, old backend/frontend/state restored, old health passes, candidate removed, original `previous` retained.

- [ ] **Step 5: Implement database rollback**

Set `sql_started=1` immediately before the first apply. Rollback runs:

```bash
if (( sql_started )) && [[ -s "$candidate/database.sql.gz" ]]; then
  gzip -dc "$candidate/database.sql.gz" | mysql --defaults-extra-file="${MYSQL_CNF:-/root/.my.cnf}" crm_db
fi
```

If restore or old health fails, retain the candidate and print its absolute path.

- [ ] **Step 6: Add dependency-update coverage**

Create a `patchType=dependency-update` fixture with complete `backend/lib`. Assert full runtime backup/replacement, new fingerprint state, and full old-runtime restoration on failed health.

- [ ] **Step 7: Run all installer tests and commit**

```bash
bash deploy/incremental/tests/test_apply_patch.sh all
```

Expected: all validation, normal, SQL, dependency-update, and rollback cases PASS. Then:

```powershell
git add deploy/incremental/apply-patch.sh deploy/incremental/tests/test_apply_patch.sh
git commit -m "feat: add SQL-aware patch rollback"
```

## Task 7: Operator Documentation

**Files:**
- Create: `技术文档/CRM系统增量补丁操作手册.md`
- Modify: `技术文档/CRM系统服务器迁移部署指南.md`

- [ ] **Step 1: Write the daily operator guide**

Document these copyable operations:

```text
日常制包：双击 制作增量补丁.bat → 输入 YYYYMMDD-NN 和说明
上传目录：/home/crm/update/inbox/
安装命令：sudo /home/crm/update/apply-patch.sh /home/crm/update/inbox/patch-YYYYMMDD-NN.tar.gz
查看状态：systemctl status crm-backend
查看日志：ls -lt /home/crm/update/logs/
唯一备份：/home/crm/backups/previous/
```

State explicitly: no server reboot; MySQL, Redis, and Nginx remain running; 01/04 never run during daily updates; SQL changes increase downtime because backend stops before database backup.

- [ ] **Step 2: Update the migration guide**

Add these exact rules to the current backend/frontend deployment sections:

1. Fresh servers still execute 01 → 02 → 03 → 04.
2. Incremental release setup runs `bootstrap-runtime.sh 20260714-00` once.
3. systemd then starts `/home/crm/backend/runtime/ruoyi-admin.jar`.
4. Daily changes use the patch guide instead of replacing the 86 MB fat JAR.
5. Dependency-update packages are exceptional and may remain around 85 MB.

- [ ] **Step 3: Check documentation and commit**

```powershell
rg -n "ruoyi-admin.jar|增量补丁|01.*02.*03.*04|previous" 技术文档/CRM系统服务器迁移部署指南.md 技术文档/CRM系统增量补丁操作手册.md
git diff --check -- 技术文档
git add 技术文档/CRM系统增量补丁操作手册.md 技术文档/CRM系统服务器迁移部署指南.md
git commit -m "docs: add incremental patch operations guide"
```

Expected: no daily instruction replaces the full fat JAR or executes 01/04.

## Task 8: End-to-End Rehearsal and Production Handoff

**Files:**
- Modify only if rehearsal reveals defects: files created in Tasks 1–7

- [ ] **Step 1: Run all local automated checks**

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/release/tests/ReleaseCommon.Tests.ps1
python deploy/incremental/tests/test_manifest_tool.py
bash deploy/incremental/tests/test_bootstrap_runtime.sh
bash deploy/incremental/tests/test_apply_patch.sh all
```

Expected: all suites PASS.

- [ ] **Step 2: Build a real rehearsal patch**

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/release/Build-CrmPatch.ps1 -Version 20260714-99 -Summary "增量发布链路演练"
```

Expected: archive verification passes; normal package contains app layer, full `dist`, 02, and 03; target size is 7–10 MB unless frontend compression varies.

- [ ] **Step 3: Verify extracted runtime locally**

```powershell
java -Djarmode=tools -jar RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar extract --destination release/work/runtime-smoke
java -Dserver.port=18080 -jar release/work/runtime-smoke/ruoyi-admin.jar
```

Expected: `GET http://127.0.0.1:18080/captchaImage` returns HTTP 200. Stop the smoke process afterward.

- [ ] **Step 4: Record the CentOS production baseline**

```bash
systemctl status crm-backend
sha256sum /home/crm/backend/ruoyi-admin.jar
du -sh /home/crm/backend /home/crm/frontend/dist /var/lib/mysql/crm_db
df -h /home/crm
```

Confirm `/root/.my.cnf` mode is `600`, `mysql --defaults-extra-file=/root/.my.cnf -e 'SELECT 1' crm_db` succeeds, and `/captchaImage` returns HTTP 200.

- [ ] **Step 5: Run bootstrap and a no-business-change patch**

Upload `deploy/incremental/` to `/home/crm/update/`, then run:

```bash
sudo bash /home/crm/update/bootstrap-runtime.sh 20260714-00
sudo /home/crm/update/apply-patch.sh /home/crm/update/inbox/patch-20260714-99.tar.gz
```

Expected: no server reboot; only `crm-backend` restarts; health passes; `/home/crm/backups/previous` is the only retained backup directory.

- [ ] **Step 6: Verify user-visible behavior**

Check login, homepage, one read-only CRM list, one Excel template download, and one task query. Confirm `journalctl -u crm-backend --since '-10 min'` has no startup exception and Nginx has no stale asset 404.

- [ ] **Step 7: Match dependency baselines**

Copy production `current.json` fingerprint back to Windows and require it to exactly equal `tools/release/dependency-baseline.sha256`. Do not begin daily patches when they differ.

- [ ] **Step 8: Commit rehearsal fixes only when tracked files changed**

Rerun all tests after any fix, stage only release/deploy/test/documentation files, then:

```powershell
git commit -m "fix: harden incremental patch rollout"
```

Do not create an empty commit.

## Final Verification Checklist

- [ ] Normal patches can skip intermediate business releases when dependency fingerprint matches.
- [ ] Daily package creation requires no manual file selection.
- [ ] Normal package excludes third-party dependencies and is approximately 7–10 MB.
- [ ] Dependency changes cannot silently create an incomplete normal patch.
- [ ] Archive traversal, checksum mismatch, downgrade, and dependency mismatch fail before service stop.
- [ ] Only `crm-backend` restarts; CentOS, MySQL, Redis, and Nginx remain running.
- [ ] 02/03 run only on hash changes and always in that order.
- [ ] 01/04 are never executed by the daily installer.
- [ ] SQL or health failure restores database, backend, frontend, and state.
- [ ] Exactly one retained backup remains at `/home/crm/backups/previous` after success.
- [ ] Latest 01–04 still support a fresh-server migration.
