param(
  [Parameter(Mandatory = $true)][string]$BasePath,
  [Parameter(Mandatory = $true)][string]$OutDir
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

if (-not (Test-Path -LiteralPath $OutDir)) {
  New-Item -ItemType Directory -Path $OutDir | Out-Null
}

function Get-ZipEntryText {
  param(
    [Parameter(Mandatory = $true)][string]$ZipPath,
    [Parameter(Mandatory = $true)][string]$EntryName
  )
  $fs = [System.IO.File]::Open($ZipPath, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, [System.IO.FileShare]::ReadWrite -bor [System.IO.FileShare]::Delete)
  $zip = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Read, $false)
  try {
    $entry = $zip.Entries | Where-Object { $_.FullName -eq $EntryName } | Select-Object -First 1
    if (-not $entry) { return $null }
    $reader = New-Object System.IO.StreamReader($entry.Open(), [System.Text.Encoding]::UTF8)
    try { return $reader.ReadToEnd() } finally { $reader.Close() }
  } finally {
    $zip.Dispose()
    $fs.Dispose()
  }
}

function Get-ZipEntries {
  param([Parameter(Mandatory = $true)][string]$ZipPath)
  $fs = [System.IO.File]::Open($ZipPath, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, [System.IO.FileShare]::ReadWrite -bor [System.IO.FileShare]::Delete)
  $zip = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Read, $false)
  try {
    return @($zip.Entries | ForEach-Object { $_.FullName })
  } finally {
    $zip.Dispose()
    $fs.Dispose()
  }
}

function Get-OpenXmlInnerText {
  param([Parameter(Mandatory = $true)]$Node)
  $texts = New-Object System.Collections.Generic.List[string]
  foreach ($n in $Node.SelectNodes(".//*[local-name()='t' or local-name()='tab' or local-name()='br']")) {
    if ($n.LocalName -eq "tab") {
      $texts.Add("`t")
    } elseif ($n.LocalName -eq "br") {
      $texts.Add("`n")
    } else {
      $texts.Add($n.InnerText)
    }
  }
  return ($texts -join "")
}

function Convert-Docx {
  param([Parameter(Mandatory = $true)][string]$Path)
  $xmlText = Get-ZipEntryText -ZipPath $Path -EntryName "word/document.xml"
  if (-not $xmlText) { return $null }
  [xml]$doc = $xmlText

  $blocks = New-Object System.Collections.Generic.List[object]
  $seq = 0
  foreach ($bodyChild in $doc.DocumentElement.SelectSingleNode("//*[local-name()='body']").ChildNodes) {
    if ($bodyChild.LocalName -eq "p") {
      $txt = (Get-OpenXmlInnerText -Node $bodyChild).Trim()
      if ($txt.Length -gt 0) {
        $seq++
        $blocks.Add([pscustomobject]@{ Type = "paragraph"; Seq = $seq; Text = $txt })
      }
    } elseif ($bodyChild.LocalName -eq "tbl") {
      $rows = New-Object System.Collections.Generic.List[object]
      foreach ($tr in $bodyChild.SelectNodes("./*[local-name()='tr']")) {
        $cells = @()
        foreach ($tc in $tr.SelectNodes("./*[local-name()='tc']")) {
          $cells += (Get-OpenXmlInnerText -Node $tc).Trim()
        }
        if (($cells -join "").Trim().Length -gt 0) {
          $rows.Add([pscustomobject]@{ Cells = $cells })
        }
      }
      if ($rows.Count -gt 0) {
        $seq++
        $blocks.Add([pscustomobject]@{ Type = "table"; Seq = $seq; Rows = $rows })
      }
    }
  }

  $plainParts = New-Object System.Collections.Generic.List[string]
  foreach ($b in $blocks) {
    if ($b.Type -eq "paragraph") {
      $plainParts.Add($b.Text)
    } elseif ($b.Type -eq "table") {
      foreach ($r in $b.Rows) {
        $plainParts.Add(($r.Cells -join "`t"))
      }
    }
  }

  return [pscustomobject]@{
    Type = "docx"
    Path = $Path
    Blocks = $blocks
    Text = ($plainParts -join "`n")
  }
}

function Get-ExcelColumnNumber {
  param([Parameter(Mandatory = $true)][string]$Column)
  $n = 0
  foreach ($ch in $Column.ToUpperInvariant().ToCharArray()) {
    $n = $n * 26 + ([int][char]$ch - [int][char]'A' + 1)
  }
  return $n
}

function Get-CellParts {
  param([Parameter(Mandatory = $true)][string]$Ref)
  if ($Ref -match '^([A-Z]+)([0-9]+)$') {
    return [pscustomobject]@{ Column = $matches[1]; ColumnNumber = (Get-ExcelColumnNumber $matches[1]); Row = [int]$matches[2] }
  }
  return $null
}

function Convert-Xlsx {
  param([Parameter(Mandatory = $true)][string]$Path)

  $shared = @()
  $sharedXml = Get-ZipEntryText -ZipPath $Path -EntryName "xl/sharedStrings.xml"
  if ($sharedXml) {
    [xml]$ss = $sharedXml
    foreach ($si in $ss.DocumentElement.SelectNodes("*[local-name()='si']")) {
      $shared += (Get-OpenXmlInnerText -Node $si)
    }
  }

  [xml]$workbook = (Get-ZipEntryText -ZipPath $Path -EntryName "xl/workbook.xml")
  [xml]$rels = (Get-ZipEntryText -ZipPath $Path -EntryName "xl/_rels/workbook.xml.rels")
  $relMap = @{}
  foreach ($rel in $rels.DocumentElement.ChildNodes) {
    $target = $rel.Target
    if (-not $target.StartsWith("/")) { $target = "xl/$target" }
    $relMap[$rel.Id] = $target.Replace("\", "/")
  }

  $sheets = New-Object System.Collections.Generic.List[object]
  foreach ($sheet in $workbook.DocumentElement.SelectNodes("//*[local-name()='sheet']")) {
    $rid = $sheet.GetAttribute("id", "http://schemas.openxmlformats.org/officeDocument/2006/relationships")
    $entry = $relMap[$rid]
    $sheetXmlText = Get-ZipEntryText -ZipPath $Path -EntryName $entry
    if (-not $sheetXmlText) { continue }
    [xml]$sx = $sheetXmlText

    $rows = New-Object System.Collections.Generic.List[object]
    $maxCol = 0
    $maxRow = 0
    foreach ($row in $sx.DocumentElement.SelectNodes("//*[local-name()='sheetData']/*[local-name()='row']")) {
      $cells = @{}
      foreach ($c in $row.SelectNodes("*[local-name()='c']")) {
        $r = $c.GetAttribute("r")
        $parts = Get-CellParts -Ref $r
        if (-not $parts) { continue }
        if ($parts.ColumnNumber -gt $maxCol) { $maxCol = $parts.ColumnNumber }
        if ($parts.Row -gt $maxRow) { $maxRow = $parts.Row }

        $t = $c.GetAttribute("t")
        $vNode = $c.SelectSingleNode("*[local-name()='v']")
        $isNode = $c.SelectSingleNode("*[local-name()='is']")
        $value = ""
        if ($t -eq "s" -and $vNode) {
          $idx = [int]$vNode.InnerText
          if ($idx -ge 0 -and $idx -lt $shared.Count) { $value = $shared[$idx] }
        } elseif ($t -eq "inlineStr" -and $isNode) {
          $value = Get-OpenXmlInnerText -Node $isNode
        } elseif ($vNode) {
          $value = $vNode.InnerText
        }
        $cells[$r] = [pscustomobject]@{
          Ref = $r
          Row = $parts.Row
          Column = $parts.Column
          ColumnNumber = $parts.ColumnNumber
          Value = $value
        }
      }
      if ($cells.Count -gt 0) {
        $rows.Add([pscustomobject]@{ RowNumber = [int]$row.GetAttribute("r"); Cells = $cells.Values })
      }
    }

    $sheets.Add([pscustomobject]@{
      Name = $sheet.name
      SheetId = $sheet.sheetId
      Entry = $entry
      MaxRow = $maxRow
      MaxColumn = $maxCol
      Rows = $rows
    })
  }

  return [pscustomobject]@{
    Type = "xlsx"
    Path = $Path
    Sheets = $sheets
  }
}

function Convert-BinaryDocText {
  param([Parameter(Mandatory = $true)][string]$Path)
  $bytes = [System.IO.File]::ReadAllBytes($Path)
  $utf16 = [System.Text.Encoding]::Unicode.GetString($bytes)
  $gb = [System.Text.Encoding]::GetEncoding("GB18030").GetString($bytes)
  $regex = '[\u4e00-\u9fa5A-Za-z0-9（）()：:，,。.；;、/\-_]{3,}'
  $items = New-Object System.Collections.Generic.List[string]
  foreach ($source in @($utf16, $gb)) {
    foreach ($m in [regex]::Matches($source, $regex)) {
      $s = $m.Value.Trim()
      if ($s.Length -ge 3 -and -not $items.Contains($s)) { $items.Add($s) }
    }
  }
  return [pscustomobject]@{
    Type = "doc-binary-strings"
    Path = $Path
    Text = ($items -join "`n")
    ExtractionNote = "Binary .doc parsed with Unicode/GB18030 string extraction because Office/LibreOffice converters are unavailable in the current session."
  }
}

function Convert-PdfStrings {
  param([Parameter(Mandatory = $true)][string]$Path)
  $bytes = [System.IO.File]::ReadAllBytes($Path)
  $latin = [System.Text.Encoding]::GetEncoding(28591).GetString($bytes)
  $utf8 = [System.Text.Encoding]::UTF8.GetString($bytes)
  $regex = '[\u4e00-\u9fa5A-Za-z0-9（）()：:，,。.；;、/\-_]{3,}'
  $items = New-Object System.Collections.Generic.List[string]
  foreach ($source in @($utf8, $latin)) {
    foreach ($m in [regex]::Matches($source, $regex)) {
      $s = $m.Value.Trim()
      if ($s.Length -ge 3 -and -not $items.Contains($s)) { $items.Add($s) }
    }
  }
  return [pscustomobject]@{
    Type = "pdf-strings"
    Path = $Path
    Text = ($items -join "`n")
    ExtractionNote = "PDF parsed with raw string extraction because a PDF text/rendering tool is unavailable in the current session."
  }
}

$files = Get-ChildItem -LiteralPath $BasePath -Recurse -File -Force |
  Where-Object { $_.Name -notlike "~$*" -and $_.Length -gt 0 }

$inventory = @()
$outputs = @()
foreach ($f in $files) {
  $rel = Resolve-Path -LiteralPath $f.FullName -Relative
  $inventory += [pscustomobject]@{
    FullName = $f.FullName
    RelativeName = $rel
    DirectoryName = $f.Directory.Name
    Name = $f.Name
    Extension = $f.Extension
    Length = $f.Length
    LastWriteTime = $f.LastWriteTime.ToString("yyyy-MM-dd HH:mm:ss")
  }

  try {
    $converted = $null
    switch ($f.Extension.ToLowerInvariant()) {
      ".docx" { $converted = Convert-Docx -Path $f.FullName }
      ".xlsx" { $converted = Convert-Xlsx -Path $f.FullName }
      ".doc" { $converted = Convert-BinaryDocText -Path $f.FullName }
      ".pdf" { $converted = Convert-PdfStrings -Path $f.FullName }
      default { $converted = [pscustomobject]@{ Type = $f.Extension.TrimStart("."); Path = $f.FullName; Text = "" } }
    }
    $safe = ($f.Directory.Name + "__" + $f.BaseName) -replace '[\\/:*?"<>|]', '_'
    $jsonPath = Join-Path $OutDir ($safe + ".json")
    $converted | ConvertTo-Json -Depth 30 | Set-Content -LiteralPath $jsonPath -Encoding UTF8
    if ($converted.PSObject.Properties.Name -contains "Text") {
      $txtPath = Join-Path $OutDir ($safe + ".txt")
      $converted.Text | Set-Content -LiteralPath $txtPath -Encoding UTF8
    }
    $outputs += [pscustomobject]@{ Source = $f.FullName; Output = $jsonPath; Type = $converted.Type }
  } catch {
    $outputs += [pscustomobject]@{ Source = $f.FullName; Output = ""; Type = "error"; Error = $_.Exception.Message }
  }
}

$inventory | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $OutDir "inventory.json") -Encoding UTF8
$outputs | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $OutDir "outputs.json") -Encoding UTF8
$outputs | ConvertTo-Json -Depth 5
