param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
if (-not $env:JAVA_HOME -and (Test-Path -LiteralPath 'C:\Program Files\Android\Android Studio\jbr\bin\javac.exe')) {
    $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
}
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a Java 21 JDK before starting.' }
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.gradle-user'
if (-not $SkipBuild) {
    Push-Location frontend
    try {
        if (-not (Test-Path node_modules)) { & npm.cmd ci --no-fund --no-audit; if ($LASTEXITCODE) { throw 'npm install failed' } }
        & npm.cmd run build
        if ($LASTEXITCODE) { throw 'Frontend build failed' }
    } finally { Pop-Location }
    & .\gradlew.bat --no-daemon test bootJar
    if ($LASTEXITCODE) { throw 'Backend build or tests failed' }
}
Write-Host 'Open http://127.0.0.1:8080 after startup. Press Ctrl+C to stop.'
& "$env:JAVA_HOME\bin\java.exe" -jar build\libs\mutual-fund-analyzer.jar --spring.profiles.active=dev --server.address=127.0.0.1 --debug=false
