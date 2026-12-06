$ErrorActionPreference = "Stop"

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$worktree = Join-Path $PSScriptRoot ".work\tdesktop"
$prepareScript = Join-Path $PSScriptRoot "prepare_upstream.sh"
$packageScript = Join-Path $PSScriptRoot "package_windows.ps1"

# Upstream dependency scripts invoke the Windows PowerShell 5.1 executable by name.
$legacyPowerShellDirectory = Join-Path $env:SystemRoot "System32\WindowsPowerShell\v1.0"
$env:PATH = "$legacyPowerShellDirectory;$env:PATH"

if (-not $env:VSCMD_VER) {
    throw "Open an x64 Native Tools / Developer PowerShell for Visual Studio 2022 or later before running this script."
}
if (-not (Get-Command bash -ErrorAction SilentlyContinue)) {
    throw "Git Bash is required to prepare the pinned source checkout."
}
if (-not (Get-Command python -ErrorAction SilentlyContinue)) {
    throw "Python 3.10 is required by Telegram Desktop's Windows dependency preparation."
}
$pythonCommand = Get-Command python -CommandType Application | Select-Object -First 1
$pythonExecutable = $pythonCommand.Source
$pythonVersion = (& $pythonExecutable --version 2>&1 | Out-String).Trim()
if ($pythonVersion -notmatch '^Python 3\.10\.') {
    throw "Telegram Desktop's Windows dependency preparation requires Python 3.10; found $pythonVersion."
}
$pluginPythonExecutable = $env:EXTERAGRAM_PLUGIN_PYTHON
if ([string]::IsNullOrWhiteSpace($pluginPythonExecutable) -or
    -not (Test-Path $pluginPythonExecutable -PathType Leaf)) {
    $pythonLauncher = Get-Command py -CommandType Application -ErrorAction SilentlyContinue
    if ($pythonLauncher) {
        $pluginPythonExecutable = (& $pythonLauncher.Source -3.11 -c "import sys; print(sys.executable)" 2>$null | Out-String).Trim()
    }
}
if ([string]::IsNullOrWhiteSpace($pluginPythonExecutable) -or
    -not (Test-Path $pluginPythonExecutable -PathType Leaf)) {
    throw "A Python 3.11 x64 executable is required for the plugin runtime. EXTERAGRAM_PLUGIN_PYTHON was not a valid file path and the Python launcher did not locate Python 3.11."
}
$pluginPythonExecutable = (Resolve-Path $pluginPythonExecutable).Path
$pluginPythonVersion = (& $pluginPythonExecutable --version 2>&1 | Out-String).Trim()
if ($pluginPythonVersion -notmatch '^Python 3\.11\.') {
    throw "Expected Python 3.11 for the plugin runtime; found $pluginPythonVersion."
}

$apiId = $env:TDESKTOP_API_ID
if ([string]::IsNullOrWhiteSpace($apiId)) {
    $apiId = Read-Host "Telegram API ID"
}
$apiHash = $env:TDESKTOP_API_HASH
$apiHashSecure = $null
if ([string]::IsNullOrWhiteSpace($apiHash)) {
    $apiHashSecure = Read-Host "Telegram API hash (input hidden)" -AsSecureString
    $apiHashPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($apiHashSecure)
    try {
        $apiHash = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($apiHashPtr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($apiHashPtr)
    }
}
if ($apiId -notmatch '^[0-9]+$' -or $apiHash -notmatch '^[A-Fa-f0-9]{32}$') {
    $apiHash = $null
    throw "API ID must be numeric and API hash must be 32 hexadecimal characters."
}

try {
    $env:TDESKTOP_WORKTREE = $worktree
    $env:TDESKTOP_WINDOWS_BUILD = "1"
    & bash $prepareScript
    if ($LASTEXITCODE -ne 0) { throw "Pinned Telegram Desktop source preparation failed." }

    # The pinned opus stage invokes Get-FileHash through a command shell that may resolve a
    # restricted PowerShell host. Preserve the pinned SHA-256 check using Python's hashlib.
    $preparePython = Join-Path $worktree "Telegram\build\prepare\prepare.py"
    $prepareSource = [System.IO.File]::ReadAllText($preparePython)
    $upstreamHashCommand = 'powershell -Command "if ((Get-FileHash opus.tar.gz -Algorithm SHA256).Hash -ne ''6ffcb593207be92584df15b32466ed64bbec99109f007c82205f0194572411a1'') { exit 1 }"'
    $pythonHashCommand = 'python -c "import hashlib,sys;sys.exit(hashlib.sha256(open(''opus.tar.gz'',''rb'').read()).hexdigest() != ''6ffcb593207be92584df15b32466ed64bbec99109f007c82205f0194572411a1'')"'
    if (-not $prepareSource.Contains($upstreamHashCommand)) {
        throw "Pinned upstream opus checksum command was not found; review the Windows build preparation patch."
    }
    $prepareSource = $prepareSource.Replace($upstreamHashCommand, $pythonHashCommand)

    # dav1d 1.5.4's MSVC compatibility header combines a short-circuit condition with an
    # unsupported preprocessor operator. The Windows target uses cl, not clang-cl.
    $dav1dApplyCommand = '    git apply ../patches/dav1d.patch'
    $dav1dMsvcFix = @'
    git apply ../patches/dav1d.patch
win:
    python -c "from pathlib import Path;p=Path('include/compat/msvc/stdatomic.h');s=p.read_text();old='#if defined(__clang__) && __has_include_next(<stdatomic.h>)';assert old in s;p.write_text(s.replace(old,'#if defined(__clang__)'))"
'@
    if (-not $prepareSource.Contains($dav1dApplyCommand)) {
        throw "Pinned upstream dav1d stage command was not found; review the Windows compiler compatibility fix."
    }
    $prepareSource = $prepareSource.Replace($dav1dApplyCommand, $dav1dMsvcFix.TrimEnd())

    # The pinned upstream prepare script clones dav1d from Videolan's GitLab host.
    # Use Videolan's read-only GitHub mirror instead; it carries the same 1.5.4 tag and
    # avoids an unbounded wait on that external Git host during the dependency stage.
    $dav1dCloneCommand = '    git clone -b 1.5.4 https://code.videolan.org/videolan/dav1d.git'
    $dav1dMirrorCloneCommand = '    git clone --depth 1 --single-branch -b 1.5.4 https://github.com/videolan/dav1d.git'
    if (-not $prepareSource.Contains($dav1dCloneCommand)) {
        throw "Pinned upstream dav1d clone command was not found; review the Windows build source mirror override."
    }
    $prepareSource = $prepareSource.Replace($dav1dCloneCommand, $dav1dMirrorCloneCommand)

    [System.IO.File]::WriteAllText(
        $preparePython,
        $prepareSource,
        [System.Text.UTF8Encoding]::new($false))

    Push-Location $worktree
    try {
        $jomShimDirectory = Join-Path (Split-Path -Parent $worktree) "jom-shim"
        New-Item -ItemType Directory -Path $jomShimDirectory -Force | Out-Null
        $jomArchive = Join-Path $jomShimDirectory "jom_1_1_3.zip"
        Invoke-WebRequest -UseBasicParsing `
            -Uri "https://master.qt.io/official_releases/jom/jom_1_1_3.zip" `
            -OutFile $jomArchive
        Expand-Archive -Path $jomArchive -DestinationPath $jomShimDirectory -Force
        Remove-Item $jomArchive -Force
        $jomExecutable = Get-ChildItem $jomShimDirectory -Filter "jom.exe" -File -Recurse |
            Select-Object -First 1
        if (-not $jomExecutable) {
            throw "Qt Jom download did not contain jom.exe."
        }
        $jomExecutableDirectory = Split-Path -Parent $jomExecutable.FullName

        $jomShim = @'
@echo off
setlocal EnableDelayedExpansion
for /f "delims=" %%J in ('where jom.exe 2^>nul') do (
  "%%J" %*
  exit /b !errorlevel!
)
set "jom_args="
:next
if "%~1"=="" goto run
set "jom_arg=%~1"
if /I "!jom_arg!"=="-j" shift
if /I not "!jom_arg:~0,2!"=="-j" set "jom_args=!jom_args! %~1"
shift
goto next
:run
nmake !jom_args!
exit /b !errorlevel!
'@
        Set-Content -Path (Join-Path $jomShimDirectory "jom.cmd") -Value $jomShim -Encoding ASCII
        $env:PATH = "$jomExecutableDirectory;$jomShimDirectory;$env:PATH"

        $dependencyLog = Join-Path $worktree "windows-dependency-preparation.log"
        & .\Telegram\build\prepare\win.bat 2>&1 | Tee-Object -FilePath $dependencyLog
        $dependencyExitCode = $LASTEXITCODE
        if ($dependencyExitCode -ne 0) {
            # Some pinned prepare.py builds unpack jom.exe one directory deeper than PATH_PREFIX.
            # The first pass installs it; add the discovered executable directory and resume cached stages.
            $jomRoot = Join-Path (Split-Path -Parent $worktree) "ThirdParty\jom"
            $jomExecutable = Get-ChildItem $jomRoot -Filter "jom.exe" -File -Recurse -ErrorAction SilentlyContinue |
                Select-Object -First 1
            if ($jomExecutable) {
                $jomDirectory = Split-Path -Parent $jomExecutable.FullName
                if ($env:PATH -notlike "*$jomDirectory*") {
                    $env:PATH = "$jomDirectory;$env:PATH"
                }
                & .\Telegram\build\prepare\win.bat 2>&1 | Tee-Object -FilePath $dependencyLog -Append
                $dependencyExitCode = $LASTEXITCODE
            }
        }
        if ($dependencyExitCode -ne 0) {
            $tail = (Get-Content $dependencyLog -Tail 50 -ErrorAction SilentlyContinue) -join "`n"
            $encodedTail = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($tail))
            Write-Host "::error title=Dependency preparation log (base64)::$encodedTail"
            throw "Telegram Desktop dependency preparation failed with exit code $dependencyExitCode."
        }

        Push-Location .\Telegram
        try {
            & .\configure.bat x64 -D "TDESKTOP_API_ID=$apiId" -D "TDESKTOP_API_HASH=$apiHash" -D DESKTOP_APP_DISABLE_AUTOUPDATE=ON
            if ($LASTEXITCODE -ne 0) { throw "CMake configuration failed." }
            $buildParallelism = [Math]::Max(2, [Environment]::ProcessorCount)
            & cmake --build ..\out --config Release --target Telegram --parallel $buildParallelism
            if ($LASTEXITCODE -ne 0) { throw "Telegram Desktop build failed." }
        } finally {
            Pop-Location
        }
    } finally {
        Pop-Location
    }

    & $packageScript -BuildDirectory (Join-Path $worktree "out\Release") -PythonExecutable $pluginPythonExecutable
    if ($LASTEXITCODE -ne 0) { throw "Windows package step failed." }
} finally {
    Remove-Item Env:\TDESKTOP_WORKTREE -ErrorAction SilentlyContinue
    Remove-Item Env:\TDESKTOP_WINDOWS_BUILD -ErrorAction SilentlyContinue
    Remove-Item Env:\TDESKTOP_API_ID -ErrorAction SilentlyContinue
    Remove-Item Env:\TDESKTOP_API_HASH -ErrorAction SilentlyContinue
    Remove-Item Env:\EXTERAGRAM_PLUGIN_PYTHON -ErrorAction SilentlyContinue
    $apiHash = $null
    if ($apiHashSecure) { $apiHashSecure.Dispose() }
}
