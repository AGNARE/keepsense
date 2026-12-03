# Обновление оглавления в DOCX и сборка PDF через LibreOffice Kit.
# Запуск: powershell -File docs\report\tools\finalize_report.ps1
param([string]$Docx = '', [string]$Pdf = '')
$ErrorActionPreference = 'Stop'
$dir = 'C:\Users\Tima\Projects\keepsense\docs\report'
if (-not $Docx) { $docx = Join-Path $dir 'KeepSense_Пояснительная_записка.docx' } else { $docx = $Docx }
if (-not $Pdf) { $pdf = Join-Path $dir 'KeepSense_Пояснительная_записка.pdf' } else { $pdf = $Pdf }

$word = New-Object -ComObject Word.Application
$word.Visible = $false
$word.DisplayAlerts = 0
$word.Options.UpdateFieldsAtPrint = $false
$document = $word.Documents.Open($docx, $false, $false)
$document.Fields.Update() | Out-Null
foreach ($toc in $document.TablesOfContents) { $toc.Update() }

$fixed = 0
foreach ($paragraph in $document.Paragraphs) {
    if ($paragraph.Style.NameLocal -like 'Оглавление*') {
        $level = if ($paragraph.Style.NameLocal -match '2') { 2 } else { 1 }
        $paragraph.Format.Alignment = 0
        $paragraph.Format.RightIndent = 0
        $paragraph.Format.LeftIndent = $word.CentimetersToPoints(0.75 * ($level - 1))
        $paragraph.Format.FirstLineIndent = 0
        $paragraph.Range.Font.Name = 'Times New Roman'
        $paragraph.Range.Font.Size = 12
        $paragraph.Format.TabStops.ClearAll()
        $paragraph.Format.TabStops.Add($word.CentimetersToPoints(16.3), 2, 1) | Out-Null
        $fixed++
    }
}
Write-Host "TOC paragraphs updated: $fixed"
$document.Save()
$document.Close($false)
$word.Quit()

Start-Sleep -Seconds 2
if (Test-Path $pdf) { Remove-Item $pdf -Force }
$node = 'C:\Users\Tima\AppData\Local\Programs\DeepSeek Harness\resources\runtime\primary-runtime\dependencies\node\bin\node.exe'
$cli = 'C:\Users\Tima\AppData\Local\Programs\DeepSeek Harness\resources\app.asar.unpacked\dsh\node_modules\@deepseek-ai\libreoffice-kit\lib\cli.js'
& $node $cli convert --input $docx --output $pdf
$text = [System.Text.Encoding]::ASCII.GetString([System.IO.File]::ReadAllBytes($pdf))
$pages = [regex]::Matches($text, '/Type\s*/Pages[^>]*?/Count\s+(\d+)') | ForEach-Object { $_.Groups[1].Value }
Write-Host "PDF pages: $($pages -join ', ')"
