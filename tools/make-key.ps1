# 產生「一鍵閃記」專用的簽章。只在自己的電腦上執行，內容不會傳出去。
$ErrorActionPreference = 'Stop'
$dir = Join-Path ([Environment]::GetFolderPath('MyDocuments')) '一鍵閃記簽章'
$ks = Join-Path $dir 'flashnote.p12'
$txt = Join-Path $dir 'SIGNING_BUNDLE.txt'
if (Test-Path $txt) {
  Write-Host '之前已經產生過，沿用同一份（換掉的話舊版就不能覆蓋更新）。' -ForegroundColor Yellow
  $bundle = (Get-Content $txt -Raw).Trim()
} else {
  New-Item -ItemType Directory -Force $dir | Out-Null
  $b = New-Object byte[] 24
  $rng = [Security.Cryptography.RandomNumberGenerator]::Create(); $rng.GetBytes($b)
  $pass = -join ($b | ForEach-Object { $_.ToString('x2') })
  $rsa = New-Object Security.Cryptography.RSACng 3072
  $req = New-Object Security.Cryptography.X509Certificates.CertificateRequest('CN=Flash Note', $rsa, [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
  $cert = $req.CreateSelfSigned([DateTimeOffset]::Now.AddDays(-1), [DateTimeOffset]::Now.AddYears(40))
  $cert.FriendlyName = 'flashnote'
  $bytes = $cert.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pkcs12, $pass)
  [IO.File]::WriteAllBytes($ks, $bytes)
  $bundle = 'flashnote:' + $pass + ':' + [Convert]::ToBase64String($bytes)
  [IO.File]::WriteAllText($txt, $bundle)
}
if ($env:FN_TEST -eq '1') { return }
Set-Clipboard -Value $bundle
Write-Host ''
Write-Host '簽章做好了，內容已經複製到剪貼簿。' -ForegroundColor Green
Write-Host '接著會打開 GitHub 的網頁：'
Write-Host '  1. Name 填：SIGNING_BUNDLE'
Write-Host '  2. Secret 那格按 Ctrl+V 貼上'
Write-Host '  3. 按綠色的 Add secret'
Write-Host ''
Write-Host "備份在：$dir"
Write-Host '請把這個資料夾複製一份到隨身碟。弄丟的話，以後就不能覆蓋更新。不要傳給任何人。' -ForegroundColor Yellow
Start-Process 'https://github.com/steve19860004/flash-note/settings/secrets/actions/new'
