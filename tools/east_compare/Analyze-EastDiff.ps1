param(
  [Parameter(Mandatory = $true)][string]$Extract2021Dir,
  [Parameter(Mandatory = $true)][string]$Extract2026Dir,
  [Parameter(Mandatory = $true)][string]$OutDir
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)

if (-not (Test-Path -LiteralPath $OutDir)) {
  New-Item -ItemType Directory -Path $OutDir | Out-Null
}

function Read-JsonFile {
  param([Parameter(Mandatory = $true)][string]$Path)
  return Get-Content -Raw -Encoding UTF8 -LiteralPath $Path | ConvertFrom-Json
}

function Get-CellValue {
  param(
    [Parameter(Mandatory = $true)]$Row,
    [Parameter(Mandatory = $true)][int]$ColumnNumber
  )
  $cell = $Row.Cells | Where-Object { [int]$_.ColumnNumber -eq $ColumnNumber } | Select-Object -First 1
  if ($cell) { return ([string]$cell.Value).Trim() }
  return ""
}

function Normalize-Name {
  param([string]$Value)
  if (-not $Value) { return "" }
  $s = $Value -replace '\s+', ''
  $s = $s -replace '（.*?）', ''
  $s = $s -replace '\(.*?\)', ''
  $s = $s -replace '企业集团财务公司', ''
  $s = $s -replace '财务公司', ''
  $s = $s -replace '业务', ''
  while ($s.EndsWith("表")) { $s = $s.Substring(0, $s.Length - 1) }
  return $s
}

function To-CsvText {
  param([object[]]$Rows)
  return ($Rows | ConvertTo-Csv -NoTypeInformation)
}

function Parse-2021 {
  param([Parameter(Mandatory = $true)]$Workbook)

  $tables = New-Object System.Collections.Generic.List[object]
  $fieldRows = New-Object System.Collections.Generic.List[object]
  $catalog = @{}

  $catSheet = $Workbook.Sheets | Where-Object { $_.Name -eq "表格一览表" } | Select-Object -First 1
  foreach ($r in ($catSheet.Rows | Sort-Object RowNumber)) {
    $tableNo = Get-CellValue $r 2
    $code = Get-CellValue $r 3
    $name = Get-CellValue $r 4
    if ($code -and $name -and $code -ne "传输文件名称") {
      $catalog[$code] = [pscustomobject]@{
        Theme = (Get-CellValue $r 1)
        TableNo = $tableNo
        TableCode = $code
        TableName = $name
        Description = (Get-CellValue $r 5)
        TableType = (Get-CellValue $r 6)
        ReportMode = (Get-CellValue $r 7)
      }
    }
  }

  $sheet = $Workbook.Sheets | Where-Object { $_.Name -eq "表格数据结构" } | Select-Object -First 1
  $theme = ""
  $themeNo = ""
  $current = $null
  foreach ($r in ($sheet.Rows | Sort-Object RowNumber)) {
    if ([int]$r.RowNumber -eq 1) { continue }

    $c1 = Get-CellValue $r 1
    $c2 = Get-CellValue $r 2
    $tableCode = Get-CellValue $r 3
    $tableName = Get-CellValue $r 4
    $tableNo = Get-CellValue $r 5
    $tableDesc = Get-CellValue $r 6
    $fieldName = Get-CellValue $r 7
    $fieldCode = Get-CellValue $r 8

    if ($c1 -and -not $tableCode -and -not $fieldCode) {
      $theme = $c1
      $themeNo = $c2
      continue
    }

    if ($tableCode -and $tableName -and -not $fieldCode) {
      $cat = $catalog[$tableCode]
      $current = [pscustomobject]@{
        Year = "2021"
        Theme = $(if ($cat -and $cat.Theme) { $cat.Theme } else { $theme })
        ThemeNo = $themeNo
        TableCode = $tableCode
        TableName = $tableName
        NormalizedName = (Normalize-Name $tableName)
        TableNo = $tableNo
        Description = $tableDesc
        TableType = $(if ($cat) { $cat.TableType } else { "" })
        ReportMode = $(if ($cat) { $cat.ReportMode } else { "" })
        ChangeNote = ""
        Fields = New-Object System.Collections.Generic.List[object]
      }
      $tables.Add($current)
      continue
    }

    if ($fieldName -and $fieldCode -and $current) {
      $field = [pscustomobject]@{
        Year = "2021"
        TableCode = $current.TableCode
        TableName = $current.TableName
        FieldName = $fieldName
        FieldCode = $fieldCode
        Format = (Get-CellValue $r 9)
        Description = (Get-CellValue $r 10)
        DataElementName = ""
        DataElementCode = ""
        PrimaryKey = $(if ((Get-CellValue $r 11) -match "PK") { "Y" } else { "" })
        Nullable = ""
        Remark = (Get-CellValue $r 11)
        UpgradeType = ""
        UpgradeProperty = ""
        UpgradeDescription = (Get-CellValue $r 12)
      }
      $current.Fields.Add($field)
      $fieldRows.Add($field)
    }
  }

  return [pscustomobject]@{ Tables = $tables; Fields = $fieldRows }
}

function Parse-2026 {
  param([Parameter(Mandatory = $true)]$Workbook)

  $catalog = @{}
  $catSheet = $Workbook.Sheets | Where-Object { $_.Name -eq "数据结构目录" } | Select-Object -First 1
  $theme = ""
  foreach ($r in ($catSheet.Rows | Sort-Object RowNumber)) {
    if ([int]$r.RowNumber -eq 1) { continue }
    $c1 = Get-CellValue $r 1
    if ($c1) { $theme = $c1 }
    $code = Get-CellValue $r 2
    $name = Get-CellValue $r 3
    if ($code -and $name -and $code -ne "表名") {
      $catalog[$code] = [pscustomobject]@{
        Theme = $theme
        TableCode = $code
        TableName = $name
        TableNo = (Get-CellValue $r 4)
        ReportMode = (Get-CellValue $r 5)
        Description = (Get-CellValue $r 6)
        ChangeNote = (Get-CellValue $r 7)
      }
    }
  }

  $tables = New-Object System.Collections.Generic.List[object]
  $fieldRows = New-Object System.Collections.Generic.List[object]
  $sheet = $Workbook.Sheets | Where-Object { $_.Name -eq "数据结构" } | Select-Object -First 1
  $current = $null
  foreach ($r in ($sheet.Rows | Sort-Object RowNumber)) {
    if ([int]$r.RowNumber -eq 1) { continue }
    $tableCode = Get-CellValue $r 3
    $tableName = Get-CellValue $r 4
    $tableNo = Get-CellValue $r 5
    $fieldName = Get-CellValue $r 6
    $fieldCode = Get-CellValue $r 7
    $upgradeType = Get-CellValue $r 13

    if ($tableCode -and $tableName -and -not $fieldCode) {
      $cat = $catalog[$tableCode]
      $current = [pscustomobject]@{
        Year = "2026"
        Theme = $(if ($cat) { $cat.Theme } else { (Get-CellValue $r 1) })
        ThemeNo = (Get-CellValue $r 2)
        TableCode = $tableCode
        TableName = $tableName
        NormalizedName = (Normalize-Name $tableName)
        TableNo = $tableNo
        Description = (Get-CellValue $r 8)
        TableType = ""
        ReportMode = $(if ($cat) { $cat.ReportMode } else { "" })
        ChangeNote = $(if ($cat) { $cat.ChangeNote } else { $upgradeType })
        Fields = New-Object System.Collections.Generic.List[object]
      }
      $tables.Add($current)
      continue
    }

    if ($fieldName -and $fieldCode) {
      if (-not $current -or ($tableCode -and $current.TableCode -ne $tableCode)) {
        $cat = $catalog[$tableCode]
        $current = [pscustomobject]@{
          Year = "2026"
          Theme = $(if ($cat) { $cat.Theme } else { (Get-CellValue $r 1) })
          ThemeNo = (Get-CellValue $r 2)
          TableCode = $tableCode
          TableName = $tableName
          NormalizedName = (Normalize-Name $tableName)
          TableNo = $tableNo
          Description = ""
          TableType = ""
          ReportMode = $(if ($cat) { $cat.ReportMode } else { "" })
          ChangeNote = $(if ($cat) { $cat.ChangeNote } else { "" })
          Fields = New-Object System.Collections.Generic.List[object]
        }
        $tables.Add($current)
      }
      $field = [pscustomobject]@{
        Year = "2026"
        TableCode = $current.TableCode
        TableName = $current.TableName
        FieldName = $fieldName
        FieldCode = $fieldCode
        Format = ""
        Description = (Get-CellValue $r 8)
        DataElementName = (Get-CellValue $r 9)
        DataElementCode = (Get-CellValue $r 10)
        PrimaryKey = (Get-CellValue $r 11)
        Nullable = (Get-CellValue $r 12)
        Remark = ""
        UpgradeType = $upgradeType
        UpgradeProperty = (Get-CellValue $r 14)
        UpgradeDescription = (Get-CellValue $r 15)
      }
      $current.Fields.Add($field)
      $fieldRows.Add($field)
    }
  }

  return [pscustomobject]@{ Tables = $tables; Fields = $fieldRows; Catalog = $catalog.Values }
}

function Get-CodeSet {
  param($Table)
  $set = @{}
  foreach ($f in $Table.Fields) {
    if ($f.FieldCode) { $set[$f.FieldCode] = $true }
  }
  return $set
}

function Get-IntersectionCount {
  param($SetA, $SetB)
  $n = 0
  foreach ($k in $SetA.Keys) {
    if ($SetB.ContainsKey($k)) { $n++ }
  }
  return $n
}

function Get-UnionCount {
  param($SetA, $SetB)
  $keys = @{}
  foreach ($k in $SetA.Keys) { $keys[$k] = $true }
  foreach ($k in $SetB.Keys) { $keys[$k] = $true }
  return $keys.Count
}

$path2021 = (Get-ChildItem -LiteralPath $Extract2021Dir -Filter "*附件3*.json" | Select-Object -First 1).FullName
$path2026 = (Get-ChildItem -LiteralPath $Extract2026Dir -Filter "*附件3*.json" | Select-Object -First 1).FullName
$wb2021 = Read-JsonFile $path2021
$wb2026 = Read-JsonFile $path2026
$data2021 = Parse-2021 $wb2021
$data2026 = Parse-2026 $wb2026

$flatTables2021 = foreach ($t in $data2021.Tables) {
  [pscustomobject]@{
    Year = $t.Year; Theme = $t.Theme; TableCode = $t.TableCode; TableName = $t.TableName; TableNo = $t.TableNo
    TableType = $t.TableType; ReportMode = $t.ReportMode; FieldCount = $t.Fields.Count; Description = $t.Description
  }
}
$flatTables2026 = foreach ($t in $data2026.Tables) {
  [pscustomobject]@{
    Year = $t.Year; Theme = $t.Theme; TableCode = $t.TableCode; TableName = $t.TableName; TableNo = $t.TableNo
    TableType = $t.TableType; ReportMode = $t.ReportMode; FieldCount = $t.Fields.Count; ChangeNote = $t.ChangeNote; Description = $t.Description
  }
}

$candidates = New-Object System.Collections.Generic.List[object]
$sets2021 = @{}
$sets2026 = @{}
foreach ($t in $data2021.Tables) { $sets2021[$t.TableCode] = Get-CodeSet $t }
foreach ($t in $data2026.Tables) { $sets2026[$t.TableCode] = Get-CodeSet $t }

foreach ($a in $data2021.Tables) {
  foreach ($b in $data2026.Tables) {
    $inter = Get-IntersectionCount $sets2021[$a.TableCode] $sets2026[$b.TableCode]
    $union = Get-UnionCount $sets2021[$a.TableCode] $sets2026[$b.TableCode]
    $jaccard = $(if ($union -gt 0) { [math]::Round($inter / $union, 4) } else { 0 })
    $codeScore = 0
    if ($b.TableCode -eq ($a.TableCode + "B")) { $codeScore = 0.5 }
    elseif ($b.TableCode.StartsWith($a.TableCode) -or $a.TableCode.StartsWith($b.TableCode)) { $codeScore = 0.25 }
    $nameScore = 0
    if ($a.NormalizedName -and $a.NormalizedName -eq $b.NormalizedName) { $nameScore = 0.4 }
    elseif ($a.NormalizedName -and $b.NormalizedName -and ($a.NormalizedName.Contains($b.NormalizedName) -or $b.NormalizedName.Contains($a.NormalizedName))) { $nameScore = 0.2 }
    $score = [math]::Round($jaccard + $codeScore + $nameScore, 4)
    if ($score -gt 0.2 -or $inter -ge 3 -or $codeScore -gt 0 -or $nameScore -gt 0) {
      $candidates.Add([pscustomobject]@{
        TableCode2021 = $a.TableCode
        TableName2021 = $a.TableName
        FieldCount2021 = $a.Fields.Count
        TableCode2026 = $b.TableCode
        TableName2026 = $b.TableName
        FieldCount2026 = $b.Fields.Count
        CommonFields = $inter
        Jaccard = $jaccard
        Score = $score
        ChangeNote2026 = $b.ChangeNote
      })
    }
  }
}

$manualPairs = @(
  @{ Old = "JGXX"; New = "JGXXB"; Relation = "直接延续，表名增加表字，机构口径扩展至分支机构/境外专业子公司" },
  @{ Old = "YGXX"; New = "YGXXB"; Relation = "直接延续，员工范围和状态口径扩展" },
  @{ Old = "GDXX"; New = "GDJGLFXXB"; Relation = "扩展延续，由股东信息扩展为股东及关联方信息" },
  @{ Old = "ZHXX"; New = "ZHXXB"; Relation = "直接延续，账户范围扩展至银行业机构或票交所账户" },
  @{ Old = "GRKHGXXX"; New = "GRKHGLXXB"; Relation = "直接延续，表名由关系信息调整为关联信息" },
  @{ Old = "GRJCXX"; New = "GRKHJCXXB"; Relation = "直接延续，表名明确为个人客户基础信息" },
  @{ Old = "DGKHXX"; New = "DGKHXXB"; Relation = "直接延续，对公客户范围和属性明显扩展" },
  @{ Old = "ZZKJQKMB"; New = "ZZKJQKMB"; Relation = "直接延续" },
  @{ Old = "NBKMDZB"; New = "NBKMDZB"; Relation = "直接延续" },
  @{ Old = "DGHQCKFHZ"; New = "DGHQCKFHZB"; Relation = "直接延续" },
  @{ Old = "DGHQCKFHZMXJL"; New = "DGHQCKFHZMXJLB"; Relation = "直接延续" },
  @{ Old = "DGDQCKFHZ"; New = "DGDQCKFHZB"; Relation = "直接延续" },
  @{ Old = "DGDQCKFHZMXJL"; New = "DGDQCKFHZMXJLB"; Relation = "直接延续" },
  @{ Old = "DGXDFHZ"; New = "DGXDFHZB"; Relation = "直接延续，范围覆盖贷款、贴现、转贴现、融资租赁等信贷账户" },
  @{ Old = "DGXDFHZMXJL"; New = "DGXDFHZMXJLB"; Relation = "直接延续" },
  @{ Old = "GRXDFHZ"; New = "GRXDFHZB"; Relation = "直接延续" },
  @{ Old = "GRXDFHZMXJL"; New = "GRXDFHZMXJL"; Relation = "直接延续" },
  @{ Old = "NBFHZ"; New = "NBFHZB"; Relation = "直接延续" },
  @{ Old = "NBFHZMXJL"; New = "NBFHZMXJLB"; Relation = "直接延续" },
  @{ Old = "DGXDYWZXX"; New = "DGXDYWZTXX"; Relation = "直接延续，代码中的ZXX调整为ZTXX" },
  @{ Old = "GRXDYWZXX"; New = "GRXDYWZTXX"; Relation = "直接延续，代码中的ZXX调整为ZTXX" },
  @{ Old = "BWYWZTXX"; New = "BWYWZTXX"; Relation = "直接延续，表外口径进一步明确" },
  @{ Old = "XMDKYS"; New = "XMDKYS"; Relation = "直接延续" },
  @{ Old = "BGDKYS"; New = "BGDKYS"; Relation = "直接延续" },
  @{ Old = "PJPMYS"; New = "PJPMYS"; Relation = "部分延续，2026中该表聚焦承兑汇票，贴现/转贴现另拆为独立表" },
  @{ Old = "MYRZYS"; New = "MYRZYS"; Relation = "直接延续" },
  @{ Old = "YTDKYS"; New = "YTDKYS"; Relation = "直接延续" },
  @{ Old = "XDHT"; New = "XDHTB"; Relation = "直接延续" },
  @{ Old = "XDYWDBHT"; New = "DBHTXXB"; Relation = "拆分承接，担保合同主表延续，保证人和抵质押物拆为独立表" },
  @{ Old = "SXXX"; New = "SXXXB"; Relation = "直接延续" },
  @{ Old = "DKZQ"; New = "DKZQ"; Relation = "直接延续" },
  @{ Old = "WTDK"; New = "WTDKXXB"; Relation = "直接延续，主题域由委托代理业务调整为业务管理信息" },
  @{ Old = "DKWHJY"; New = "JQJYSPJYXXB"; Relation = "扩展延续，由代客外汇交易扩展为即期及衍生品交易信息" },
  @{ Old = "TYRZ"; New = "TYRZB"; Relation = "直接延续" },
  @{ Old = "MRFSMCHG"; New = "MRFSMCHGB"; Relation = "直接延续" },
  @{ Old = "TYPJ"; New = "TYPJWL"; Relation = "直接延续，票据转贴现要素另在合同信息中细化" },
  @{ Old = "TYCD"; New = "TYCDB"; Relation = "直接延续" },
  @{ Old = "ZQTZ"; New = "ZQTZB"; Relation = "直接延续" },
  @{ Old = "QYTZ"; New = "QYTZB"; Relation = "直接延续" },
  @{ Old = "GMJJTZ"; New = "GMZJTZB"; Relation = "直接延续，表名由公募基金投资调整为公募资金投资" },
  @{ Old = "FDCZCTZ"; New = "FDCZCTZB"; Relation = "直接延续" },
  @{ Old = "FDCZCCCXX"; New = "FDCZCCCTZB"; Relation = "直接延续，代码增加TZB后缀" }
)

$mapping = New-Object System.Collections.Generic.List[object]
foreach ($pair in $manualPairs) {
  $a = $data2021.Tables | Where-Object { $_.TableCode -eq $pair.Old } | Select-Object -First 1
  $b = $data2026.Tables | Where-Object { $_.TableCode -eq $pair.New } | Select-Object -First 1
  if ($a -and $b) {
    $inter = Get-IntersectionCount $sets2021[$a.TableCode] $sets2026[$b.TableCode]
    $union = Get-UnionCount $sets2021[$a.TableCode] $sets2026[$b.TableCode]
    $jaccard = $(if ($union -gt 0) { [math]::Round($inter / $union, 4) } else { 0 })
    $candidate = $candidates | Where-Object { $_.TableCode2021 -eq $a.TableCode -and $_.TableCode2026 -eq $b.TableCode } | Select-Object -First 1
    $mapping.Add([pscustomobject]@{
      TableCode2021 = $a.TableCode
      TableName2021 = $a.TableName
      FieldCount2021 = $a.Fields.Count
      TableCode2026 = $b.TableCode
      TableName2026 = $b.TableName
      FieldCount2026 = $b.Fields.Count
      CommonFields = $inter
      Jaccard = $jaccard
      Score = $(if ($candidate) { $candidate.Score } else { $jaccard })
      ChangeNote2026 = $b.ChangeNote
      Relation = $pair.Relation
    })
  }
}

$mapped2021 = @{}
$mapped2026 = @{}
foreach ($m in $mapping) { $mapped2021[$m.TableCode2021] = $true; $mapped2026[$m.TableCode2026] = $true }
$unmapped2021 = $data2021.Tables | Where-Object { -not $mapped2021.ContainsKey($_.TableCode) }
$unmapped2026 = $data2026.Tables | Where-Object { -not $mapped2026.ContainsKey($_.TableCode) }

$fieldDiffs = New-Object System.Collections.Generic.List[object]
foreach ($m in $mapping) {
  $a = $data2021.Tables | Where-Object { $_.TableCode -eq $m.TableCode2021 } | Select-Object -First 1
  $b = $data2026.Tables | Where-Object { $_.TableCode -eq $m.TableCode2026 } | Select-Object -First 1
  $fieldsA = @{}
  $fieldsB = @{}
  foreach ($f in $a.Fields) { $fieldsA[$f.FieldCode] = $f }
  foreach ($f in $b.Fields) { $fieldsB[$f.FieldCode] = $f }

  $allCodes = @{}
  foreach ($k in $fieldsA.Keys) { $allCodes[$k] = $true }
  foreach ($k in $fieldsB.Keys) { $allCodes[$k] = $true }
  foreach ($code in ($allCodes.Keys | Sort-Object)) {
    $fa = $fieldsA[$code]
    $fb = $fieldsB[$code]
    $change = ""
    if ($fa -and -not $fb) { $change = "字段删除/不再使用同一字段代码" }
    elseif (-not $fa -and $fb) { $change = "字段新增" }
    else {
      $changes = @()
      if ($fa.FieldName -ne $fb.FieldName) { $changes += "字段名调整" }
      if ($fa.Description -ne $fb.Description) { $changes += "说明/统计口径调整" }
      if (($fa.PrimaryKey -ne $fb.PrimaryKey) -and -not (($fa.PrimaryKey -eq "" -and $fb.PrimaryKey -eq " ") -or ($fa.PrimaryKey -eq " " -and $fb.PrimaryKey -eq ""))) { $changes += "主键标识调整" }
      if ($fb.Nullable) { $changes += "新增可空约束" }
      if ($fb.DataElementCode) { $changes += "纳入数据元编码" }
      $change = $(if ($changes.Count -gt 0) { $changes -join "；" } else { "沿用" })
    }
    $fieldDiffs.Add([pscustomobject]@{
      TableCode2021 = $a.TableCode
      TableName2021 = $a.TableName
      TableCode2026 = $b.TableCode
      TableName2026 = $b.TableName
      FieldCode = $code
      FieldName2021 = $(if ($fa) { $fa.FieldName } else { "" })
      FieldName2026 = $(if ($fb) { $fb.FieldName } else { "" })
      Format2021 = $(if ($fa) { $fa.Format } else { "" })
      DataElement2026 = $(if ($fb) { $fb.DataElementCode } else { "" })
      PK2021 = $(if ($fa) { $fa.PrimaryKey } else { "" })
      PK2026 = $(if ($fb) { $fb.PrimaryKey } else { "" })
      Nullable2026 = $(if ($fb) { $fb.Nullable } else { "" })
      UpgradeType2026 = $(if ($fb) { $fb.UpgradeType } else { "" })
      UpgradeProperty2026 = $(if ($fb) { $fb.UpgradeProperty } else { "" })
      UpgradeDescription2026 = $(if ($fb) { $fb.UpgradeDescription } else { "" })
      Change = $change
      Description2021 = $(if ($fa) { $fa.Description } else { "" })
      Description2026 = $(if ($fb) { $fb.Description } else { "" })
    })
  }
}

$fieldSummary = foreach ($m in $mapping | Sort-Object TableCode2026) {
  $rows = @($fieldDiffs | Where-Object { $_.TableCode2021 -eq $m.TableCode2021 -and $_.TableCode2026 -eq $m.TableCode2026 })
  [pscustomobject]@{
    TableCode2021 = $m.TableCode2021
    TableName2021 = $m.TableName2021
    TableCode2026 = $m.TableCode2026
    TableName2026 = $m.TableName2026
    FieldCount2021 = $m.FieldCount2021
    FieldCount2026 = $m.FieldCount2026
    CommonFields = $m.CommonFields
    AddedFields = @($rows | Where-Object Change -eq "字段新增").Count
    RemovedFields = @($rows | Where-Object Change -eq "字段删除/不再使用同一字段代码").Count
    RevisedOrConstrainedFields = @($rows | Where-Object { $_.Change -notin @("字段新增","字段删除/不再使用同一字段代码","沿用") }).Count
    UpgradeAddedBy2026 = @($rows | Where-Object { $_.UpgradeType2026 -eq "新增" }).Count
    UpgradeRevisedBy2026 = @($rows | Where-Object { $_.UpgradeType2026 -eq "修订" }).Count
    UpgradeContinuedBy2026 = @($rows | Where-Object { $_.UpgradeType2026 -eq "沿用" }).Count
    MappingScore = $m.Score
    ChangeNote2026 = $m.ChangeNote2026
  }
}

$upgradeCounts = $data2026.Fields | Group-Object UpgradeType | Sort-Object Count -Descending | ForEach-Object {
  [pscustomobject]@{ UpgradeType = $_.Name; Count = $_.Count }
}

$themeCounts2026 = $flatTables2026 | Group-Object Theme | Sort-Object Name | ForEach-Object {
  [pscustomobject]@{ Theme = $_.Name; TableCount = $_.Count; FieldCount = (($_.Group | Measure-Object FieldCount -Sum).Sum) }
}

$summary = [pscustomobject]@{
  TableCount2021 = $data2021.Tables.Count
  FieldCount2021 = $data2021.Fields.Count
  TableCount2026 = $data2026.Tables.Count
  FieldCount2026 = $data2026.Fields.Count
  MappedTables = $mapping.Count
  Unmapped2021 = @($unmapped2021 | Select-Object TableCode,TableName,Theme,@{Name="FieldCount";Expression={$_.Fields.Count}})
  Unmapped2026 = @($unmapped2026 | Select-Object TableCode,TableName,Theme,ChangeNote,@{Name="FieldCount";Expression={$_.Fields.Count}})
  UpgradeCounts2026 = $upgradeCounts
  ThemeCounts2026 = $themeCounts2026
}

$flatTables2021 | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "tables_2021.csv")
$flatTables2026 | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "tables_2026.csv")
$data2021.Fields | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "fields_2021.csv")
$data2026.Fields | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "fields_2026.csv")
$mapping | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "table_mapping.csv")
$fieldSummary | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "field_diff_summary.csv")
$fieldDiffs | Export-Csv -NoTypeInformation -Encoding UTF8 -LiteralPath (Join-Path $OutDir "field_diffs.csv")
$summary | ConvertTo-Json -Depth 10 | Set-Content -Encoding UTF8 -LiteralPath (Join-Path $OutDir "summary.json")

$summary | ConvertTo-Json -Depth 10




