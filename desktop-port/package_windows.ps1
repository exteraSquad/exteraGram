param(
    [Parameter(Mandatory = $true)][string]$BuildDirectory,
    [string]$OutputZip = "",
    [string]$PythonExecutable = ""
)

$ErrorActionPreference = "Stop"
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$buildPath = (Resolve-Path $BuildDirectory).Path
$telegramExe = Join-Path $buildPath "Telegram.exe"
if (-not (Test-Path $telegramExe -PathType Leaf)) {
    throw "Telegram.exe was not found in build output: $buildPath"
}

if ([string]::IsNullOrWhiteSpace($OutputZip)) {
    $OutputZip = Join-Path $repoRoot "desktop-port\out\unofficial-telegram-desktop-extera-plugin-preview-win-x64.zip"
}
$OutputZip = [System.IO.Path]::GetFullPath($OutputZip)
$staging = Join-Path $env:TEMP ("exteragram-desktop-package-" + [guid]::NewGuid().ToString("N"))
$client = Join-Path $staging "Telegram Desktop"
$source = Join-Path $staging "Source"

try {
    New-Item -ItemType Directory -Path $client, $source -Force | Out-Null
    # Preserve the complete upstream output folder: the executable may require sibling DLLs/assets.
    Copy-Item -Path (Join-Path $buildPath "*") -Destination $client -Recurse -Force

    if ([string]::IsNullOrWhiteSpace($PythonExecutable)) {
        throw "Pass the local Python 3.11 executable so the archive includes a plugin runtime."
    }
    $pythonExePath = (Resolve-Path $PythonExecutable).Path
    if ((Split-Path -Leaf $pythonExePath) -ne "python.exe") {
        throw "PythonExecutable must point to python.exe."
    }
    $runtimeVersion = (& $pythonExePath --version 2>&1 | Out-String).Trim()
    if ($runtimeVersion -notmatch '^Python 3\.11\.') {
        throw "The packaged plugin runtime must be Python 3.11; found $runtimeVersion."
    }
    $pythonRoot = Split-Path -Parent $pythonExePath
    $bundledPython = Join-Path $client "exteragram\python"
    New-Item -ItemType Directory -Path $bundledPython -Force | Out-Null
    Copy-Item -Path (Join-Path $pythonRoot "*") -Destination $bundledPython -Recurse -Force

    Copy-Item (Join-Path $repoRoot "LICENSE") $source
    Copy-Item (Join-Path $repoRoot "ADDITIONAL_TERMS.md") $source
    Copy-Item (Join-Path $PSScriptRoot "patches\0001-desktop-send-message-plugin-hook.patch") $source
    Copy-Item (Join-Path $PSScriptRoot "upstream.json") $source
    Copy-Item (Join-Path $PSScriptRoot "README.md") $source

    $upstreamLegal = Join-Path $PSScriptRoot ".work\tdesktop\LEGAL"
    $upstreamLicense = Join-Path $PSScriptRoot ".work\tdesktop\LICENSE"
    if (Test-Path $upstreamLegal) { Copy-Item $upstreamLegal $source }
    if (Test-Path $upstreamLicense) { Copy-Item $upstreamLicense $source }

    $exeHash = (Get-FileHash -Path $telegramExe -Algorithm SHA256).Hash.ToLowerInvariant()
    @"
Unofficial Telegram Desktop build with an exteraGram-derived plugin hook.
Not an official Telegram or exteraGram release and not endorsed by either project.

The executable and its companion files are in the 'Telegram Desktop' folder.
Source patch, upstream pin, and license notices are in the 'Source' folder.
A bundled Python 3.11 runtime powers the optional plugin host. Only install plugins you trust.
Telegram.exe SHA-256: $exeHash
"@ | Set-Content -Path (Join-Path $staging "README.txt") -Encoding UTF8

    $parent = Split-Path -Parent $OutputZip
    New-Item -ItemType Directory -Path $parent -Force | Out-Null
    if (Test-Path $OutputZip) { Remove-Item $OutputZip -Force }
    Compress-Archive -Path (Join-Path $staging "*") -DestinationPath $OutputZip -CompressionLevel Optimal
    $zipHash = (Get-FileHash -Path $OutputZip -Algorithm SHA256).Hash.ToLowerInvariant()
    Set-Content -Path "$OutputZip.sha256" -Value "$zipHash  $(Split-Path -Leaf $OutputZip)" -Encoding ASCII
    Write-Output "Created package: $OutputZip"
    Write-Output "SHA-256: $zipHash"
}
finally {
    if (Test-Path $staging) { Remove-Item $staging -Recurse -Force }
}
