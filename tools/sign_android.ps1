# Decrypt only in this process under the Windows account that created the DPAPI file.
param([string]$Signer, [string]$Apk, [string]$OutputApk)
$ErrorActionPreference = 'Stop'
$base = Join-Path $env:USERPROFILE '.android/MetroMax-Release'
$protected = (Get-Content -LiteralPath "$base.dpapi" -Raw).Trim()
$secret = ConvertTo-SecureString $protected
try {
    $env:METROMAX_SIGN_PASS = [Net.NetworkCredential]::new('', $secret).Password
    & "$env:JAVA_HOME/bin/java.exe" -jar $Signer sign --ks "$base.jks" --ks-key-alias metromax-release --ks-pass env:METROMAX_SIGN_PASS --key-pass env:METROMAX_SIGN_PASS --v4-signing-enabled false --out $OutputApk $Apk
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
} finally {
    Remove-Item Env:METROMAX_SIGN_PASS -ErrorAction SilentlyContinue
    $secret.Dispose()
}
