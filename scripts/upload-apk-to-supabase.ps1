param(
  [string]$ApkPath = "apps\android\app\build\outputs\apk\debug\app-debug.apk",
  [string]$Bucket = "goscrap-uploads",
  [string]$ObjectPath = "releases/GoScrap-online.apk"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path $ApkPath)) {
  throw "APK not found at $ApkPath. Build the APK first."
}

# Load SUPABASE_URL / SUPABASE_SERVICE_ROLE_KEY from environment or apps/api/.env if missing
if (-not $env:SUPABASE_URL -or -not $env:SUPABASE_SERVICE_ROLE_KEY) {
  $envFile = "apps\api\.env"
  if (Test-Path $envFile) {
    Get-Content $envFile | ForEach-Object {
      if ($_ -match '^\s*(SUPABASE_URL|SUPABASE_SERVICE_ROLE_KEY)\s*=\s*(.+)\s*$') {
        $k = $Matches[1]
        $v = $Matches[2].Trim().Trim('"').Trim("'")
        Set-Item -Path "Env:$k" -Value $v
      }
    }
  }
}

if (-not $env:SUPABASE_URL -or -not $env:SUPABASE_SERVICE_ROLE_KEY) {
  throw "Set SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY environment variables (or add them to apps/api/.env)."
}

$baseUrl = $env:SUPABASE_URL.TrimEnd('/')
$uploadUrl = "$baseUrl/storage/v1/object/$Bucket/$ObjectPath"
$publicUrl = "$baseUrl/storage/v1/object/public/$Bucket/$ObjectPath"

$hash = (Get-FileHash -Path $ApkPath -Algorithm SHA256).Hash.ToLower()
$size = (Get-Item $ApkPath).Length

Write-Host "Uploading $ApkPath ($size bytes) to $uploadUrl ..."
Invoke-RestMethod -Uri $uploadUrl -Method Post `
  -Headers @{
    Authorization = "Bearer $($env:SUPABASE_SERVICE_ROLE_KEY)"
    apikey        = "$($env:SUPABASE_SERVICE_ROLE_KEY)"
    "x-upsert"    = "true"
  } `
  -ContentType "application/vnd.android.package-archive" `
  -InFile $ApkPath | Out-Null

Write-Host ""
Write-Host "Upload complete!"
Write-Host "Public APK URL: $publicUrl"
Write-Host "SHA-256:        $hash"
Write-Host ""
Write-Host "Next step on Render (no rebuild needed):"
Write-Host "  Set ANDROID_LATEST_VERSION_CODE to the APK's versionCode"
Write-Host "  Set ANDROID_LATEST_VERSION_NAME to the APK's versionName"
Write-Host "  Set ANDROID_APK_SHA256=$hash"
