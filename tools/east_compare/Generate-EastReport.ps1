param(
  [Parameter(Mandatory = $true)][string]$AnalysisDir,
  [Parameter(Mandatory = $true)][string]$OutDir
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

if (-not (Test-Path -LiteralPath $OutDir)) {
  New-Item -ItemType Directory -Path $OutDir | Out-Null
}

$reportName = "EAST监管发文差异对比及业务解读报告（2021版vs2026征求意见稿）"
$mdPath = Join-Path $OutDir ($reportName + ".md")
$docxPath = Join-Path $OutDir ($reportName + ".docx")

$summary = Get-Content -Raw -Encoding UTF8 -LiteralPath (Join-Path $AnalysisDir "summary.json") | ConvertFrom-Json
$tables2026 = Import-Csv -LiteralPath (Join-Path $AnalysisDir "tables_2026.csv")
$mapping = Import-Csv -LiteralPath (Join-Path $AnalysisDir "table_mapping.csv")
$fieldSummary = Import-Csv -LiteralPath (Join-Path $AnalysisDir "field_diff_summary.csv")
$fields2026 = Import-Csv -LiteralPath (Join-Path $AnalysisDir "fields_2026.csv")

function XmlEscape {
  param([string]$Value)
  if ($null -eq $Value) { return "" }
  return [System.Security.SecurityElement]::Escape($Value)
}

function To-Plain {
  param([string]$Value)
  if ($null -eq $Value) { return "" }
  return (($Value -replace '\s+', ' ').Trim())
}

function WRun {
  param([string]$Text, [bool]$Bold = $false)
  $b = $(if ($Bold) { "<w:b/>" } else { "" })
  return "<w:r><w:rPr>$b<w:rFonts w:ascii=`"Calibri`" w:hAnsi=`"Calibri`" w:eastAsia=`"Microsoft YaHei`"/><w:sz w:val=`"21`"/></w:rPr><w:t xml:space=`"preserve`">$(XmlEscape $Text)</w:t></w:r>"
}

function WParagraph {
  param([string]$Text, [string]$Style = "Normal")
  $styleXml = $(if ($Style -ne "Normal") { "<w:pPr><w:pStyle w:val=`"$Style`"/></w:pPr>" } else { "<w:pPr><w:spacing w:after=`"120`" w:line=`"300`" w:lineRule=`"auto`"/></w:pPr>" })
  return "<w:p>$styleXml$(WRun $Text)</w:p>"
}

function WCell {
  param([string]$Text, [bool]$Header = $false)
  $fill = $(if ($Header) { "<w:shd w:fill=`"D9EAF7`"/>" } else { "" })
  $bold = $Header
  return "<w:tc><w:tcPr><w:tcW w:w=`"2400`" w:type=`"dxa`"/>$fill</w:tcPr><w:p><w:pPr><w:spacing w:after=`"60`"/></w:pPr>$(WRun (To-Plain $Text) $bold)</w:p></w:tc>"
}

function WTable {
  param([string[]]$Headers, [object[]]$Rows)
  $tbl = New-Object System.Collections.Generic.List[string]
  $tbl.Add("<w:tbl><w:tblPr><w:tblStyle w:val=`"TableGrid`"/><w:tblW w:w=`"0`" w:type=`"auto`"/><w:tblLook w:firstRow=`"1`" w:lastRow=`"0`" w:firstColumn=`"0`" w:lastColumn=`"0`" w:noHBand=`"0`" w:noVBand=`"1`"/></w:tblPr>")
  $tbl.Add("<w:tr>")
  foreach ($h in $Headers) { $tbl.Add((WCell $h $true)) }
  $tbl.Add("</w:tr>")
  foreach ($row in $Rows) {
    $tbl.Add("<w:tr>")
    foreach ($cell in $row) { $tbl.Add((WCell ([string]$cell) $false)) }
    $tbl.Add("</w:tr>")
  }
  $tbl.Add("</w:tbl>")
  $tbl.Add((WParagraph "" "Normal"))
  return ($tbl -join "")
}

$body = New-Object System.Collections.Generic.List[string]
$md = New-Object System.Collections.Generic.List[string]

function Add-Heading {
  param([string]$Text, [int]$Level = 1)
  $style = $(if ($Level -eq 1) { "Heading1" } elseif ($Level -eq 2) { "Heading2" } else { "Heading3" })
  $body.Add((WParagraph $Text $style))
  $md.Add(("`n" + ("#" * $Level) + " " + $Text))
}

function Add-Paragraph {
  param([string]$Text)
  $body.Add((WParagraph $Text))
  $md.Add($Text)
}

function Add-Bullets {
  param([string[]]$Items)
  foreach ($item in $Items) {
    $body.Add((WParagraph ("- " + $item)))
    $md.Add("- " + $item)
  }
}

function Add-Table {
  param([string[]]$Headers, [object[]]$Rows)
  $body.Add((WTable $Headers $Rows))
  $md.Add("")
  $md.Add(($Headers -join " | "))
  $md.Add((($Headers | ForEach-Object { "---" }) -join " | "))
  foreach ($r in $Rows) {
    $md.Add((($r | ForEach-Object { ([string]$_) -replace "\|", "/" }) -join " | "))
  }
  $md.Add("")
}

function Lookup-FieldSummary {
  param([string]$Code2026)
  return $fieldSummary | Where-Object { $_.TableCode2026 -eq $Code2026 } | Select-Object -First 1
}

$newBusinessAnalysis = @{
  "DGKHCWXXB" = "新采客户财务报表、资产负债、利润和现金流指标，需对接授信档案、客户财务报表或CRM财务信息模块。"
  "DBLYS" = "表外业务由状态信息延伸到合同层，保证金、手续费和贸易背景成为可追溯合同事实。"
  "PJTXYS" = "票据贴现从原票据票面信息中拆出，贴现金额、计息天数、贴现利率等成为独立口径。"
  "PJZTXYS" = "转贴现及回购类票据要素独立采集，强化交易方向、交易对手和转贴现收益口径。"
  "BZRXXB" = "保证人从担保合同中拆出，支持按担保人维度识别集中度和风险暴露。"
  "DZYWXXB" = "抵质押物独立建表，强化押品估值、抵质押率、处置权顺位和权证信息管理。"
  "CPXXB" = "产品主数据纳入采集，需建立统一产品编码、产品状态、产品类别和科目映射。"
  "WJFLBDB" = "新增五级分类迁移轨迹，贷后分类调整、准备计提和变动原因需可追溯。"
  "STZFXXB" = "受托支付对象单列采集，需从放款支付台账沉淀对象账号、户名、行名和支付金额。"
  "DLDXJYXXB" = "代理代销纳入明细采集，覆盖发行机构、融资人、交易金额、手续费和现转标志。"
  "QTYWXXB" = "财务顾问、信用鉴证、咨询代理等其他服务合同和收费信息纳入采集范围。"
}

$removedAnalysis = @{
  "JGGX" = "2026修订说明明确并入机构信息表，系统上应保留历史机构关系，按新版机构信息表和内部机构号口径转换。"
  "DJGLZXX" = "2026修订说明明确并入员工信息表，董监高/高管属性需在员工主数据中沉淀。"
  "DJGCFXX" = "2026修订说明明确并入员工信息表，处罚信息不再作为本次2026目录中的独立表列示。"
  "XDZCZR" = "2026目录未见同名独立表，信贷资产转让相关状态在信贷分户账明细等表内口径出现，落地时需按正式稿字段映射确认。"
  "DKHX" = "2026目录未见贷款核销独立表，核销相关信息更多体现为分户账明细、终态报送和五级分类变动管理。"
  "WTTZ" = "2026修订说明将委托投资、代客外汇交易扩展为受托支付、代理代销、即期及衍生品、其他业务等表，不再保留同名独立表。"
}

Add-Heading $reportName 1
Add-Paragraph "报告日期：2026年4月14日"
Add-Paragraph "资料范围：依据本地目录 C:\Users\zhouz\Desktop\1售前方案\发文 下 2021年EAST 与 2026年EAST 两个文件夹中的监管发文及附件重新比对生成。2026版文件标题标注为征求意见稿，后续执行仍应以监管正式印发稿及属地监管部署通知为准。"
Add-Paragraph "口径提示：本次提供的2021版报送说明和数据结构表显示为7个监管主题域、48张数据表、1021个数据项；2026修订说明文字中出现由47张扩展至53张的表述。本报告的结构化统计以本次提供的2021数据结构表实际清单48张为基准。"

Add-Heading "一、核心结论" 1
Add-Bullets @(
  "2026版不是简单字段增补，而是一次监管数据模型重构：仍为7个主题域，但主题域名称和归属重新组织，数据表由2021文件中的48张增至53张，数据项由1021项增至1172项。",
  "报送节奏明显前移：2021持续采集参考口径为每季度首月25日前报送上季度数据；2026征求稿调整为首次报送后每月20日前报送上一采集期数据，总账会计全科目表还需在月报基础上报送季报、半年报、年报。",
  "2026版强化数据治理属性：附件3新增数据结构说明、数据格式说明、数据结构目录、数据结构和数据元说明；数据项新增数据元名称、数据元编码、是否主键、是否可空、升级类型等列；附件6单独列示104个业务代码表。",
  "业务扩围集中在关联方、客户财务信息、担保押品、票据、受托支付、代理代销、即期及衍生品、五级分类变动等领域。系统侧不能只改表名，应同步补数据源、代码表、校验规则和月度调度。",
  "脱敏规则延续SM3思路，但2026版补充GB/T 32905-2016引用和示例，并把SM3算法说明作为独立附件，隐私处理需要具备可审计、可复算和留存未脱敏版本的能力。"
)

Add-Heading "二、附件与文件结构变化" 1
$fileRows = @(
  @("规范正文", "docx，2020年11月，中国银保监会集团财务公司监管数据标准化规范", "docx，2026年3月，国家金融监督管理总局企业集团财务公司监管数据标准化规范（征求意见稿）", "监管主体表述由银保监会调整为国家金融监督管理总局；内容同步纳入新版主题域、数据元、代码表等框架。"),
  @("附件1 报送说明", "docx", "docx", "适用机构、数据源、脱敏、必填/不适用处理、外文报送和标准引用均有修订。"),
  @("附件2 采集技术接口说明", "doc", "docx", "持续采集频率、默认值、文件命名示例、移动介质存放等口径更新。"),
  @("附件3 数据结构表", "xlsx，表格说明/表格一览表/表格数据结构", "xlsx，数据结构说明/数据格式说明/数据结构目录/数据结构/数据元说明", "从表字段清单升级为数据元驱动的结构化标准。"),
  @("ER图", "附件4 jpg", "附件5 pdf", "ER图仍保留，但编号后移；2026新增附件4。"),
  @("脱敏规则", "散见于报送说明和技术接口", "新增附件4：脱敏规则-sm3密码杂凑算法.pdf", "SM3算法单独成附件，便于隐私处理规则审计。"),
  @("业务代码表", "未见独立附件", "新增附件6：业务代码表.xlsx，含104个代码表sheet", "枚举值统一管理，系统需支持代码表版本化和校验。")
)
Add-Table @("对应内容", "2021版", "2026版", "业务解读") $fileRows

Add-Heading "三、报送与技术接口差异" 1
$interfaceRows = @(
  @("适用机构", "境内依法设立的集团财务公司", "境内依法设立的企业集团财务公司及其分支机构和境外专业子公司", "组织范围扩大，机构主数据需覆盖境内外标志、内部机构许可证和统一社会信用代码。"),
  @("数据结构规模", "7个监管主题域、48张数据表、1021个数据项", "7个主题域、53张数据表、1172个数据项", "监管覆盖从交易流水扩展到客户、担保、产品、分类变动等治理对象。"),
  @("持续报送时间", "首次报送后，每季度首月25日前报送截至上季度底数据", "首次报送后，每月20日前报送上一采集期数据", "从季度报送转为月度运转，系统需支持月度任务编排、差错重报和批次留痕。"),
  @("集中采集", "示例时间段为2019-01-01至2019-12-31", "征求稿示例为2026-01-01至2026-05-31，后续持续采集示例为2026年6月数据于2026-07-20前报送", "正式实施时需要关注属地监管最终通知中的首批采集区间和截止日。"),
  @("状态类表", "集中采集不追溯采集时间段前已结清状态；持续采集强调即使无变化也要报送", "明确包含报送期内结清、失效、终结等终态数据，下一报送期可不再报送", "终态事件识别成为关键校验点，不能只取期末有效记录。"),
  @("明细类表", "按集中采集通知或持续频率报送增量数据", "持续采集采用增量报送；总账会计全科目表除月度增量外，还需季报、半年报、年报", "总账表需按会计日期和会计周期区分频度，避免月报/季报混报。"),
  @("未开办业务处理", "未开办此类业务则报送空表", "未开办此类业务则无须报送", "报送包生成逻辑变化，需按业务开办状态动态生成文件清单。"),
  @("空值与默认值", "字符默认空；日期99991231；年月999912；时间000000；数字0", "未采集字符为未记录；不适用字符为不适用；日期/年月未采集为99991231/999912，不适用或未来时间为99990101/999901；时间000000", "默认值从技术空值变成业务语义空值，数据质量规则需区分未采集和不适用。"),
  @("文件命名", "金融许可证编码-表名对应字符串-YYYYMMDD.txt", "企业集团财务公司金融许可证编码-新版表名对应字符串-YYYYMMDD.txt，例如JGXXB", "表代码变化会直接影响传输文件名，系统文件生成规则需整体重配。"),
  @("脱敏", "个人证件号、包含证件号的客户统一编号、个人客户姓名按SM3和有限暴露处理", "延续SM3并补充GB/T 32905-2016、变形示例、账户名称处理和部分人员姓名不变形规则", "需建立统一脱敏服务，支持SM3、UTF-8字节规则、大小写处理和未脱敏副本隔离留存。")
)
Add-Table @("事项", "2021版口径", "2026版口径", "系统/业务影响") $interfaceRows

Add-Heading "四、表单总体变化" 1
Add-Paragraph "结构化比对结果：2021版实际清单48张表、1021项；2026版清单53张表、1172项。按业务含义映射后，42张表可直接或扩展承接，6张2021旧表在2026目录中未见同名同义独立表，11张2026表属于新增、拆分新增或无直接旧表承接。"
Add-Paragraph "2026附件3自身标注的数据项升级类型为：修订680项、新增267项、沿用225项。字段变更主因集中在数据项说明、数据表说明、数据元名称/编码、是否可空和枚举值口径的标准化。"

$themeRows = @()
foreach ($t in $summary.ThemeCounts2026) {
  $themeRows += ,@($t.Theme, [string]$t.TableCount, [string]$t.FieldCount, "对应2026新版主题域")
}
Add-Table @("2026主题域", "表数", "数据项数", "解读") $themeRows

Add-Heading "五、无直接对应旧表与新增/拆分表" 1
$removedRows = @()
foreach ($t in $summary.Unmapped2021) {
  $removedRows += ,@($t.TableCode, $t.TableName, [string]$t.FieldCount, $removedAnalysis[$t.TableCode])
}
Add-Table @("2021旧表代码", "旧表名称", "旧字段数", "2026业务判断") $removedRows

$newRows = @()
foreach ($t in $summary.Unmapped2026) {
  $newRows += ,@($t.TableCode, $t.TableName, $t.ChangeNote, [string]$t.FieldCount, $newBusinessAnalysis[$t.TableCode])
}
Add-Table @("2026表代码", "表名称", "2026标注", "字段数", "业务解读") $newRows

Add-Heading "六、逐表字段变化统计" 1
Add-Paragraph "说明：新增/减少字段按字段代码口径统计。若表名或字段名相近但字段代码改变，本报告归为新增或不再使用同一字段代码，不等同于业务数据必然取消；实施时应按字段说明和数据元编码完成映射确认。"
$mapRows = @()
foreach ($m in ($mapping | Sort-Object TableCode2026)) {
  $fs = Lookup-FieldSummary $m.TableCode2026
  $stat = "$($m.FieldCount2021)->$($m.FieldCount2026)；共用$($m.CommonFields)，新增/改码$($fs.AddedFields)，减少/改码$($fs.RemovedFields)，说明/约束变化$($fs.RevisedOrConstrainedFields)"
  $mapRows += ,@("$($m.TableCode2021) $($m.TableName2021)", "$($m.TableCode2026) $($m.TableName2026)", $stat, $m.Relation)
}
Add-Table @("2021表", "2026表", "字段统计", "映射/业务解读") $mapRows

Add-Heading "七、重点业务解读" 1
Add-Bullets @(
  "公共信息：机构关系并入机构信息，董监高履职/处罚并入员工信息，股东信息扩展为股东及关联方信息。客户需从单一股东口径升级为关联方、成员单位、实际控制人、股权质押、财务指标和资金来源的综合主数据管理。",
  "客户信息：对公客户信息表由14项扩至37项，并新增对公客户财务信息表24项。客户主数据不再仅是证照和基本信息，还要覆盖企业规模、行业、上市情况、实控人、资本、财务报表及现金流指标。",
  "财务信息：12张会计/账户表整体延续，但字段说明和数据元编码普遍修订。重点在于月度报送、终态数据保留、会计周期区分、账户和分户账明细的来源一致性。",
  "合同与业务管理：信贷合同、项目贷款、并购贷款、银团贷款、贸易融资等延续，但对公/个人信贷业务状态信息迁移到业务管理信息主题域。票据由票面要素进一步拆分为承兑、贴现、转贴现，表外业务新增合同层信息。",
  "担保信息：原信贷业务担保合同拆分为担保合同信息表、保证人信息表和抵质押物信息表，押品估值、抵质押率、处置权顺位、保证人净资产等将成为监管可穿透字段。",
  "资金业务：资金类9张表总体延续，公募基金投资更名为公募资金投资且范围说明收窄至债券基金、货币市场基金；即期及衍生品交易从代客外汇交易扩展而来，覆盖估值、期权、合约、基础资产和交割方式。",
  "数据标准化：2026将数据项统一挂接到数据元编码，另设104个业务代码表。系统应避免硬编码枚举值，采用代码表版本管理、字段级校验和监管规则灰度切换。"
)

Add-Heading "八、系统落地建议" 1
Add-Bullets @(
  "建立新旧表映射层：先保留2021历史模型，再新增2026主题域和表结构，支持字段代码变更、拆分表和合并表的可追溯映射。",
  "改造报送调度：按每月20日前报送上一采集期设计批次管理，同时支持集中采集、持续采集、补报、重报和终态数据识别。",
  "建设代码表与数据元中心：附件6的104个业务代码表应作为可版本化基础参数，字段校验引用数据元编码和是否可空规则。",
  "补齐数据源：重点对接CRM/客户管理、财务报表、担保押品、票据系统、信贷支付台账、代理代销和资金交易系统。",
  "升级数据质量规则：区分未记录、不适用、99991231、99990101、空表免报等语义，校验字段间关联数据项、主键唯一性和跨表一致性。",
  "固化脱敏服务：个人证件号码、客户统一编号、姓名、账户名称等需统一走SM3与有限暴露规则，并隔离留存未脱敏版本备查。",
  "准备征求稿到正式稿的变更管理：2026文件仍为征求意见稿，系统应支持表结构和代码表快速差异升级，避免正式稿发布后大面积返工。"
)

Add-Heading "附录：新增/拆分表字段清单" 1
$fieldListRows = @()
foreach ($t in $summary.Unmapped2026) {
  $names = ($fields2026 | Where-Object { $_.TableCode -eq $t.TableCode } | Select-Object -ExpandProperty FieldName) -join "、"
  $fieldListRows += ,@($t.TableCode, $t.TableName, [string]$t.FieldCount, $names)
}
Add-Table @("表代码", "表名称", "字段数", "字段清单") $fieldListRows

$md | Set-Content -Encoding UTF8 -LiteralPath $mdPath

$documentXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<w:body>
$($body -join "`n")
<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="850" w:bottom="1134" w:left="850" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr>
</w:body>
</w:document>
"@

$stylesXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:sz w:val="21"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:before="360" w:after="160"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:b/><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:sz w:val="32"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:before="260" w:after="120"/><w:outlineLvl w:val="1"/></w:pPr><w:rPr><w:b/><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:sz w:val="26"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:pPr><w:spacing w:before="200" w:after="100"/><w:outlineLvl w:val="2"/></w:pPr><w:rPr><w:b/><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:sz w:val="23"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:rPr><w:b/><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:eastAsia="Microsoft YaHei"/><w:sz w:val="36"/></w:rPr></w:style>
<w:style w:type="table" w:styleId="TableGrid"><w:name w:val="Table Grid"/><w:tblPr><w:tblBorders><w:top w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/><w:left w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/><w:bottom w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/><w:right w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/><w:insideH w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/><w:insideV w:val="single" w:sz="4" w:space="0" w:color="BFBFBF"/></w:tblBorders></w:tblPr></w:style>
</w:styles>
"@

$contentTypesXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>
</Types>
"@

$relsXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
</Relationships>
"@

$wordRelsXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>
"@

$coreXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>$reportName</dc:title><dc:creator>Codex</dc:creator><cp:lastModifiedBy>Codex</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">2026-04-14T00:00:00Z</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">2026-04-14T00:00:00Z</dcterms:modified></cp:coreProperties>
"@

$appXml = @"
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Codex</Application></Properties>
"@

if (Test-Path -LiteralPath $docxPath) { Remove-Item -LiteralPath $docxPath -Force }
$fs = [System.IO.File]::Open($docxPath, [System.IO.FileMode]::CreateNew)
$zip = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Create)
try {
  function Add-Entry {
    param($Zip, [string]$Name, [string]$Content)
    $entry = $Zip.CreateEntry($Name)
    $writer = New-Object System.IO.StreamWriter($entry.Open(), (New-Object System.Text.UTF8Encoding($false)))
    try { $writer.Write($Content) } finally { $writer.Close() }
  }
  Add-Entry $zip "[Content_Types].xml" $contentTypesXml
  Add-Entry $zip "_rels/.rels" $relsXml
  Add-Entry $zip "word/_rels/document.xml.rels" $wordRelsXml
  Add-Entry $zip "word/document.xml" $documentXml
  Add-Entry $zip "word/styles.xml" $stylesXml
  Add-Entry $zip "docProps/core.xml" $coreXml
  Add-Entry $zip "docProps/app.xml" $appXml
} finally {
  $zip.Dispose()
  $fs.Dispose()
}

[pscustomobject]@{ Markdown = $mdPath; Docx = $docxPath } | ConvertTo-Json -Depth 3

