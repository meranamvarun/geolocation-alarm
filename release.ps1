param([switch]$CreateUploadKey)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
$oldJava = $env:JAVA_HOME
$oldGradle = $env:GRADLE_USER_HOME
try {
    $jdk = Get-ChildItem .local/jdk-17* -Directory -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName }
    if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 17.' }
    if (Test-Path .local/gradle/caches) {
        $env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.local\gradle'
    }
    $bin = Join-Path $env:JAVA_HOME 'bin'
    $dir = Join-Path $env:LOCALAPPDATA 'Waybell\Signing'
    $key = Join-Path $dir 'upload.p12'
    $secret = Join-Path $dir 'password.dpapi'
    if ($CreateUploadKey) {
        if ((Test-Path $key) -or (Test-Path $secret)) { throw 'Signing files already exist.' }
        New-Item -ItemType Directory -Force -Path $dir | Out-Null
        $bytes = New-Object byte[] 32
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        $rng.GetBytes($bytes)
        $rng.Dispose()
        ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force |
            ConvertFrom-SecureString | Set-Content $secret -Encoding ASCII
    }
    $password = Get-Content $secret | ConvertTo-SecureString
    $env:WAYBELL_KEY_PASSWORD = [System.Net.NetworkCredential]::new('', $password).Password
    if ($CreateUploadKey) {
        & "$bin\keytool.exe" -genkeypair -alias upload -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Waybell Upload' -storetype PKCS12 -keystore $key -storepass:env WAYBELL_KEY_PASSWORD
        if ($LASTEXITCODE) { throw 'Key creation failed.' }
    }
    if (!(Test-Path $key)) { throw 'Restore the upload keystore from backup.' }
    Remove-Item Env:WAYBELL_KEY_PASSWORD
    & .\gradlew.bat :app:bundleRelease --console=plain
    if ($LASTEXITCODE) { throw 'Release build failed.' }
    $output = 'app\build\outputs\bundle\release'
    $signed = Join-Path $output 'Waybell-signed.aab'
    $env:WAYBELL_KEY_PASSWORD = [System.Net.NetworkCredential]::new('', $password).Password
    & "$bin\jarsigner.exe" -keystore $key -storepass:env WAYBELL_KEY_PASSWORD -signedjar $signed "$output\app-release.aab" upload
    if ($LASTEXITCODE) { throw 'Signing failed.' }
    & "$bin\jarsigner.exe" -verify -keystore $key -storepass:env WAYBELL_KEY_PASSWORD $signed upload
    if ($LASTEXITCODE) { throw 'Signature verification failed.' }
    Get-FileHash $signed | Format-List
} finally {
    Remove-Item Env:WAYBELL_KEY_PASSWORD -ErrorAction SilentlyContinue
    $env:JAVA_HOME = $oldJava
    $env:GRADLE_USER_HOME = $oldGradle
    Pop-Location
}
