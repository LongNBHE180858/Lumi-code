Add-Type -AssemblyName System.IO.Compression
$candidate = 'D:\9\DA\code\.codex-tmp\report3_without_student_notes_feature.docx'
function Inspect-Docx([string]$file) {
  $zip = [System.IO.Compression.ZipFile]::OpenRead($file)
  try {
    $entry = $zip.GetEntry('word/document.xml')
    if ($null -eq $entry) { throw 'Missing document.xml' }
    $stream = $entry.Open()
    try { $reader = [System.IO.StreamReader]::new($stream); try { $xmlText = $reader.ReadToEnd() } finally { $reader.Dispose() } } finally { $stream.Dispose() }
    [xml]$xml = $xmlText
    $ns = [System.Xml.XmlNamespaceManager]::new($xml.NameTable)
    $ns.AddNamespace('w','http://schemas.openxmlformats.org/wordprocessingml/2006/main')
    $ns.AddNamespace('wp','http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing')
    $paragraphs = $xml.SelectNodes('//w:p',$ns) | ForEach-Object { (($_.SelectNodes('.//w:t',$ns) | ForEach-Object { $_.InnerText }) -join '') }
    return [pscustomobject]@{ Text=($paragraphs -join "`n"); Tables=$xml.SelectNodes('/w:document/w:body/w:tbl',$ns).Count; Drawings=$xml.SelectNodes('//wp:inline',$ns).Count; Entries=$zip.Entries.Count }
  } finally { $zip.Dispose() }
}
$b = Inspect-Docx $candidate
$forbidden = @('DBR-28','GB-40','GB-41','MSG53','MSG54','MSG55','Student Notes','Notes Screen','video_timestamp','Private Student notes','private notes')
foreach ($token in $forbidden) { if ($b.Text.Contains($token)) { throw "Still contains $token" } }
$required = @('4.2.2 Discussion Screen','4.2.3 Course Review Screen','Allows students to watch lessons, read files, ask questions, and download files.','No Student data outside the authorized monitoring scope is displayed.','Student personal data, including grades, is private and never used as public knowledge data.','System checks the active link and consent scope before returning monitoring data.')
foreach ($token in $required) { if (-not $b.Text.Contains($token)) { throw "Missing $token" } }
if ($b.Tables -ne 113 -or $b.Drawings -ne 81) { throw "Unexpected structure: $($b.Tables) tables, $($b.Drawings) drawings" }
Write-Output "Verified: $($b.Tables) tables; $($b.Drawings) drawings; $($b.Entries) ZIP entries."
