$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $gradle = '.\.gradle\eln.cmd'
    if (!(Test-Path -LiteralPath $gradle)) {
        $gradle = '.\gradlew.bat'
    }
    $options = @('--offline', '--no-daemon', '--no-configuration-cache')
    & $gradle runObfClient @options
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
} finally {
    Pop-Location
}
