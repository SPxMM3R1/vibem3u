#requires -Version 5.1
<#
.SYNOPSIS
  Reconstruye TinyASR + el puente JNI de VibeM3U para Android y copia los modelos.

.DESCRIPTION
  Pasos:
    1. Obtiene el codigo de https://github.com/dkaraush/tinyasr en la revision fijada
       (clon disperso si no existe; reaprovecha -SourceDir si ya esta en ese commit limpio).
    2. Compila libtinyasr.a (Rust, features "c-api") para arm64-v8a, armeabi-v7a y x86_64.
    3. Compila app/src/main/cpp/tinyasr_jni.c y enlaza app/src/main/jniLibs/<abi>/libtinyasr_jni.so
       con el NDK r27c (API 29 = minSdk de la app). Solo libc/libm/libdl/liblog; 16 KB de pagina
       en las dos ABIs de 64 bits.
    4. Copia models/en-es-it-pt.tzf.gz y models/silero_vad.onnx.gz, tal cual, a
       app/src/main/assets/models/.
    5. Verifica cabeceras ELF, dependencias NEEDED, simbolos JNI exportados, alineacion de
       segmentos LOAD, tamanos y SHA-256 de .so y modelos.

.PARAMETER Ndk
  Ruta al NDK (por defecto ANDROID_NDK_HOME / ANDROID_NDK_ROOT, o
  %LOCALAPPDATA%\Android\Sdk\ndk\android-ndk-r27c). Se necesita la r27c:
    curl.exe -L -o android-ndk-r27c-windows.zip https://dl.google.com/android/repository/android-ndk-r27c-windows.zip
    tar.exe -xf android-ndk-r27c-windows.zip -C %LOCALAPPDATA%\Android\Sdk\ndk

.PARAMETER Api
  Nivel de API de Android para el clang wrapper (29 por defecto; debe ser <= minSdk).

.PARAMETER SourceDir
  Cache del checkout de TinyASR (por defecto %TEMP%\vibem3u-tinyasr\tinyasr).

.PARAMETER NoModels
  No copia ni verifica los modelos .gz (solo compila y verifica los .so).

.PARAMETER AllowOtherRust
  Permite compilar con un rustc distinto de 1.100.1 (los hashes de referencia pueden cambiar).

.PARAMETER SkipVerify
  Omite la verificacion ELF/hashes (no recomendado).

.EXAMPLE
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File third_party/tinyasr/build-android.ps1

.EXAMPLE
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File third_party/tinyasr/build-android.ps1 -Ndk 'C:\Android\Sdk\ndk\android-ndk-r27c' -SourceDir 'C:\cache\tinyasr'
#>
param(
    [string]$Ndk = '',
    [int]$Api = 29,
    [string]$SourceDir = '',
    [switch]$NoModels,
    [switch]$AllowOtherRust,
    [switch]$SkipVerify
)

$ErrorActionPreference = 'Stop'
$UpstreamUrl = 'https://github.com/dkaraush/tinyasr.git'
$UpstreamCommit = 'c2e03f26442ab2e4b9e14c3919a85eede2f86d84'
$RustVersion = '1.100.1'

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$JniSource = Join-Path $RepoRoot 'app\src\main\cpp\tinyasr_jni.c'
$JniLibsRoot = Join-Path $RepoRoot 'app\src\main\jniLibs'
$ModelsDest = Join-Path $RepoRoot 'app\src\main\assets\models'
$WorkRoot = Join-Path ([IO.Path]::GetTempPath()) 'vibem3u-tinyasr'
$LogDir = Join-Path $WorkRoot 'logs'

$ModelFiles = @(
    @{ Name = 'en-es-it-pt.tzf.gz'; Bytes = 32201841; Sha256 = '7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20' },
    @{ Name = 'silero_vad.onnx.gz'; Bytes = 1936861; Sha256 = '4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13' }
)

$Targets = @(
    @{
        Abi = 'arm64-v8a'
        Triple = 'aarch64-linux-android'
        Clang = "aarch64-linux-android$Api-clang.cmd"
        ElfClass = 'ELF64'
        Machine = 'AArch64'
        PageSize = 0x4000
        RustFlags = ''
    },
    @{
        Abi = 'armeabi-v7a'
        Triple = 'armv7-linux-androideabi'
        Clang = "armv7a-linux-androideabi$Api-clang.cmd"
        ElfClass = 'ELF32'
        Machine = 'ARM'
        PageSize = 0x1000
        # El kernel ARMv7 de TinyASR usa asm NEON sin condicionarlo a la feature.
        # rustc 1.100.1 avisa que +neon es inestable en el target, pero sin el flag
        # el ensamblador rechaza las instrucciones.
        RustFlags = '-C target-feature=+neon'
    },
    @{
        Abi = 'x86_64'
        Triple = 'x86_64-linux-android'
        Clang = "x86_64-linux-android$Api-clang.cmd"
        ElfClass = 'ELF64'
        Machine = 'Advanced Micro Devices X86-64'
        PageSize = 0x4000
        RustFlags = ''
    }
)

$ExpectedExports = @(
    'JNI_OnLoad',
    'Java_cl_streambox_tv_voice_TinyAsrNative_version',
    'Java_cl_streambox_tv_voice_TinyAsrNative_load',
    'Java_cl_streambox_tv_voice_TinyAsrNative_lastError',
    'Java_cl_streambox_tv_voice_TinyAsrNative_languages',
    'Java_cl_streambox_tv_voice_TinyAsrNative_transcribe',
    'Java_cl_streambox_tv_voice_TinyAsrNative_transcribeWithContext',
    'Java_cl_streambox_tv_voice_TinyAsrNative_free'
)
$AllowedNeeded = @('liblog.so', 'libdl.so', 'libm.so', 'libc.so')

function Write-Step {
    param([string]$Text)
    Write-Host ''
    Write-Host "== $Text =="
}

function Invoke-Native {
    param(
        [Parameter(Mandatory)][string]$File,
        [string[]]$ArgumentList = @(),
        [string]$What = $File,
        [string]$LogPath = ''
    )
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        if ($LogPath) {
            & $File @ArgumentList *> $LogPath
        } else {
            # A Write-Host para que la salida no se cuele en el valor de retorno
            # de las funciones que llaman a este helper.
            & $File @ArgumentList 2>&1 | ForEach-Object { Write-Host $_ }
        }
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($code -ne 0) {
        if ($LogPath -and (Test-Path -LiteralPath $LogPath)) {
            Write-Host "--- ultimas lineas de $LogPath ---"
            Get-Content -LiteralPath $LogPath -Tail 40 | ForEach-Object { Write-Host $_ }
        }
        throw "$What termino con codigo $code"
    }
}

function Invoke-Capture {
    param(
        [Parameter(Mandatory)][string]$File,
        [string[]]$ArgumentList = @(),
        [string]$What = $File
    )
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $File @ArgumentList 2>$null
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($code -ne 0) {
        throw "$What termino con codigo $code"
    }
    return (($output | ForEach-Object { "$_" }) -join "`n")
}

function Resolve-Ndk {
    param([string]$Requested)
    $candidates = @(
        $Requested,
        $env:ANDROID_NDK_HOME,
        $env:ANDROID_NDK_ROOT,
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\ndk\android-ndk-r27c'),
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk\ndk\27.2.12479018'),
        'C:\Android\Sdk\ndk\android-ndk-r27c'
    ) | Where-Object { $_ }
    foreach ($candidate in $candidates) {
        $bin = Join-Path $candidate 'toolchains\llvm\prebuilt\windows-x86_64\bin'
        if (Test-Path -LiteralPath (Join-Path $bin 'llvm-readelf.exe')) {
            return (Resolve-Path -LiteralPath $candidate).Path
        }
    }
    throw @"
No se encontro el NDK r27c. Descargalo fuera del repo:
  curl.exe -L -o android-ndk-r27c-windows.zip https://dl.google.com/android/repository/android-ndk-r27c-windows.zip
  New-Item -ItemType Directory -Force -Path `"$env:LOCALAPPDATA\Android\Sdk\ndk`" | Out-Null
  tar.exe -xf android-ndk-r27c-windows.zip -C `"$env:LOCALAPPDATA\Android\Sdk\ndk`"
o pasa -Ndk <ruta>.
"@
}

function Get-RequiredCommand {
    param([string]$Name)
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if (-not $cmd) {
        throw "Falta '$Name' en PATH."
    }
    return $cmd.Source
}

function Initialize-Source {
    param([string]$Dir)
    $gitDir = Join-Path $Dir '.git'
    $freshClone = $false
    if (-not (Test-Path -LiteralPath $gitDir)) {
        if ((Test-Path -LiteralPath $Dir) -and (Get-ChildItem -LiteralPath $Dir -Force -ErrorAction SilentlyContinue | Select-Object -First 1)) {
            throw "'$Dir' existe y no es un checkout git de TinyASR."
        }
        Write-Host "Clonando $UpstreamUrl en $Dir (disperso)..."
        $parent = Split-Path -Parent $Dir
        if ($parent) {
            New-Item -ItemType Directory -Force -Path $parent | Out-Null
        }
        Invoke-Native -File 'git' -ArgumentList @('clone', '--filter=blob:none', '--no-checkout', '--quiet', $UpstreamUrl, $Dir) -What 'git clone'
        $patterns = @(
            '/Cargo.toml', '/LICENSE', '/README.md', '/include/', '/src/',
            '/models/en-es-it-pt.tzf.gz', '/models/silero_vad.onnx.gz'
        )
        Invoke-Native -File 'git' -ArgumentList (@('-C', $Dir, 'sparse-checkout', 'set', '--no-cone') + $patterns) -What 'git sparse-checkout'
        $freshClone = $true
    }
    $head = Invoke-Capture -File 'git' -ArgumentList @('-C', $Dir, 'rev-parse', 'HEAD') -What 'git rev-parse'
    $hasWorkingTree = (Test-Path -LiteralPath (Join-Path $Dir 'Cargo.toml')) -and (Test-Path -LiteralPath (Join-Path $Dir 'src\lib.rs'))
    if ($freshClone -or $head -ne $UpstreamCommit -or -not $hasWorkingTree) {
        if (-not $freshClone) {
            Write-Host "Cambiando $Dir a la revision fijada $UpstreamCommit (estaba en $head)..."
        }
        # Un clon --no-checkout deja HEAD en el commit pero el arbol vacio: hay que hacer checkout.
        Invoke-Native -File 'git' -ArgumentList @('-C', $Dir, 'checkout', '--detach', '--quiet', $UpstreamCommit) -What 'git checkout'
        $head = Invoke-Capture -File 'git' -ArgumentList @('-C', $Dir, 'rev-parse', 'HEAD') -What 'git rev-parse'
    }
    if ($head -ne $UpstreamCommit) {
        throw "El checkout quedo en $head en vez de $UpstreamCommit."
    }
    $dirty = Invoke-Capture -File 'git' -ArgumentList @('-C', $Dir, 'status', '--porcelain', '--untracked-files=no') -What 'git status'
    if ($dirty) {
        throw "El checkout de TinyASR tiene cambios locales; usa una cache limpia:`n$dirty"
    }
    $required = @('Cargo.toml', 'include\tinyasr.h', 'src\lib.rs', 'src\ffi.rs', 'models\en-es-it-pt.tzf.gz', 'models\silero_vad.onnx.gz')
    foreach ($rel in $required) {
        if (-not (Test-Path -LiteralPath (Join-Path $Dir $rel))) {
            throw "Falta $rel en el checkout de TinyASR ($Dir). Borra la cache y vuelve a ejecutar."
        }
    }
    return $head
}

# ---------------------------------------------------------------------------
# Prerequisites
# ---------------------------------------------------------------------------
Write-Step 'Entorno'
$ndk = Resolve-Ndk -Requested $Ndk
$ndkBin = Join-Path $ndk 'toolchains\llvm\prebuilt\windows-x86_64\bin'
$readelf = Join-Path $ndkBin 'llvm-readelf.exe'
$strip = Join-Path $ndkBin 'llvm-strip.exe'
$sourceProps = Join-Path $ndk 'source.properties'
if (Test-Path -LiteralPath $sourceProps) {
    $release = ((Select-String -LiteralPath $sourceProps -Pattern '^Pkg\.ReleaseName\s*=\s*(.+)$').Matches[0].Groups[1].Value).Trim()
    $revision = ((Select-String -LiteralPath $sourceProps -Pattern '^Pkg\.Revision\s*=\s*(.+)$').Matches[0].Groups[1].Value).Trim()
    Write-Host "NDK: $ndk ($release, $revision)"
} else {
    Write-Host "NDK: $ndk"
}
if ($Api -lt 21 -or $Api -gt 36) {
    throw "Api=$Api fuera del rango esperado (21..36). La app usa minSdk 29."
}

$cargo = Get-RequiredCommand 'cargo'
$rustc = Get-RequiredCommand 'rustc'
$rustup = Get-RequiredCommand 'rustup'
$git = Get-RequiredCommand 'git'
$rustcVersion = (Invoke-Capture -File $rustc -ArgumentList @('--version') -What 'rustc --version')
if ($rustcVersion -notmatch [regex]::Escape($RustVersion)) {
    $message = "rustc instalado: $rustcVersion (se fijo $RustVersion para los hashes de referencia)."
    if ($AllowOtherRust) {
        Write-Warning "$message Se continua por -AllowOtherRust."
    } else {
        throw "$message Usa rustup toolchain/rustc $RustVersion o pasa -AllowOtherRust."
    }
} else {
    Write-Host "Rust: $rustcVersion"
}
$installedTargets = (Invoke-Capture -File $rustup -ArgumentList @('target', 'list', '--installed') -What 'rustup target list') -split "`n" | ForEach-Object { $_.Trim() }
$neededTargets = @($Targets | ForEach-Object { $_.Triple })
$missingTargets = @($neededTargets | Where-Object { $_ -notin $installedTargets })
if ($missingTargets.Count -gt 0) {
    Write-Host "Agregando targets de Rust: $($missingTargets -join ', ')"
    Invoke-Native -File $rustup -ArgumentList (@('target', 'add') + $missingTargets) -What 'rustup target add'
}
foreach ($target in $Targets) {
    if (-not (Test-Path -LiteralPath (Join-Path $ndkBin $target.Clang))) {
        throw "No existe el wrapper $($target.Clang) en $ndkBin; revisa -Api."
    }
}

if (-not $SourceDir) {
    $SourceDir = Join-Path $WorkRoot 'tinyasr'
}
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
if (-not (Test-Path -LiteralPath $JniSource)) {
    throw "Falta el fuente JNI: $JniSource"
}

# ---------------------------------------------------------------------------
# Pinned upstream checkout
# ---------------------------------------------------------------------------
Write-Step 'Fuente TinyASR fijada'
$sourceDir = $SourceDir
$head = Initialize-Source -Dir $sourceDir
Write-Host "TinyASR: $UpstreamUrl @ $head ($sourceDir)"

# ---------------------------------------------------------------------------
# Build Rust staticlibs + JNI .so
# ---------------------------------------------------------------------------
$buildResults = @()
foreach ($target in $Targets) {
    $abi = $target.Abi
    $triple = $target.Triple
    Write-Step "Compilando $abi ($triple)"
    $stopwatch = [Diagnostics.Stopwatch]::StartNew()

    $envKey = $triple.ToUpperInvariant().Replace('-', '_')
    $ccKey = 'CC_' + $triple.Replace('-', '_')
    $arKey = 'AR_' + $triple.Replace('-', '_')
    $linkerKey = "CARGO_TARGET_${envKey}_LINKER"
    $previousRustFlags = $env:RUSTFLAGS
    Set-Item -Path "Env:$ccKey" -Value (Join-Path $ndkBin $target.Clang)
    Set-Item -Path "Env:$arKey" -Value (Join-Path $ndkBin 'llvm-ar.exe')
    Set-Item -Path "Env:$linkerKey" -Value (Join-Path $ndkBin $target.Clang)
    Set-Item -Path 'Env:RUSTFLAGS' -Value $target.RustFlags
    try {
        $cargoLog = Join-Path $LogDir "cargo-$triple.log"
        $cargoArgs = @(
            'build', '--release', '--features', 'c-api', '--target', $triple,
            '--manifest-path', (Join-Path $sourceDir 'Cargo.toml'),
            '--target-dir', (Join-Path $sourceDir 'target'), '--color', 'never'
        )
        Invoke-Native -File $cargo -ArgumentList $cargoArgs -What "cargo build ($triple)" -LogPath $cargoLog
    } finally {
        if ($null -eq $previousRustFlags) {
            Remove-Item -Path 'Env:RUSTFLAGS' -ErrorAction SilentlyContinue
        } else {
            Set-Item -Path 'Env:RUSTFLAGS' -Value $previousRustFlags
        }
    }
    $staticlib = Join-Path $sourceDir "target\$triple\release\libtinyasr.a"
    if (-not (Test-Path -LiteralPath $staticlib)) {
        throw "No se genero $staticlib"
    }
    $cargoTail = Get-Content -LiteralPath $cargoLog -Tail 2 | ForEach-Object { $_.Trim() } | Where-Object { $_ }
    Write-Host "cargo ok en $([math]::Round($stopwatch.Elapsed.TotalSeconds, 1)) s -> $staticlib"
    if ($abi -eq 'armeabi-v7a') {
        # El warning de rustc sobre +neon es esperado; se registra en el log.
        $neonWarning = Select-String -LiteralPath $cargoLog -Pattern 'neon' -ErrorAction SilentlyContinue
        if ($neonWarning) {
            Write-Host 'Nota: rustc avisa que +neon es inestable en armv7; el ensamblador lo exige (log en cargo log).'
        }
    }

    $abiDir = Join-Path $JniLibsRoot $abi
    New-Item -ItemType Directory -Force -Path $abiDir | Out-Null
    $soPath = Join-Path $abiDir 'libtinyasr_jni.so'
    $clangPath = Join-Path $ndkBin $target.Clang
    $clangArgs = @(
        '-shared', '-fPIC', '-O2', '-std=c11', '-fvisibility=hidden', '-Wall', '-Wextra', '-Werror',
        "-I$(Join-Path $sourceDir 'include')", $JniSource, $staticlib,
        '-o', $soPath,
        '-Wl,--exclude-libs,ALL', '-Wl,--gc-sections', '-Wl,--no-undefined'
    )
    if ($target.PageSize -eq 0x4000) {
        $clangArgs += '-Wl,-z,max-page-size=16384'
    }
    $clangArgs += @('-llog', '-ldl', '-lm')
    $linkLog = Join-Path $LogDir "link-$abi.log"
    Invoke-Native -File $clangPath -ArgumentList $clangArgs -What "enlazando $abi" -LogPath $linkLog
    Invoke-Native -File $strip -ArgumentList @('--strip-unneeded', $soPath) -What "strip $abi"
    Write-Host "enlazado -> $soPath ($((Get-Item -LiteralPath $soPath).Length) bytes)"

    $buildResults += [pscustomobject]@{
        Target = $target
        Path = $soPath
        Bytes = (Get-Item -LiteralPath $soPath).Length
        Sha256 = (Get-FileHash -LiteralPath $soPath -Algorithm SHA256).Hash.ToLowerInvariant()
    }
}

# ---------------------------------------------------------------------------
# Models (.gz byte-for-byte from the pinned commit)
# ---------------------------------------------------------------------------
if (-not $NoModels) {
    Write-Step 'Modelos (.gz)'
    New-Item -ItemType Directory -Force -Path $ModelsDest | Out-Null
    foreach ($model in $ModelFiles) {
        $sourceModel = Join-Path $sourceDir "models\$($model.Name)"
        $destModel = Join-Path $ModelsDest $model.Name
        Copy-Item -LiteralPath $sourceModel -Destination $destModel -Force
        $bytes = (Get-Item -LiteralPath $destModel).Length
        $hash = (Get-FileHash -LiteralPath $destModel -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($bytes -ne $model.Bytes -or $hash -ne $model.Sha256) {
            throw "Modelo $($model.Name) no coincide con el hash fijado: $bytes bytes, $hash"
        }
        Write-Host "$($model.Name): $bytes bytes, SHA-256 $hash"
    }
}

# ---------------------------------------------------------------------------
# Verification
# ---------------------------------------------------------------------------
if (-not $SkipVerify) {
    Write-Step 'Verificacion ELF y simbolos'
    foreach ($result in $buildResults) {
        $target = $result.Target
        $soPath = $result.Path
        $header = Invoke-Capture -File $readelf -ArgumentList @('-h', $soPath) -What "readelf -h $($target.Abi)"
        if ($header -notmatch "Class:\s+$([regex]::Escape($target.ElfClass))\b") {
            throw "$($target.Abi): clase ELF incorrecta (se esperaba $($target.ElfClass))"
        }
        if ($header -notmatch "Machine:\s+$([regex]::Escape($target.Machine))\b") {
            throw "$($target.Abi): maquina ELF incorrecta (se esperaba $($target.Machine))"
        }
        if ($header -notmatch 'Type:\s+DYN\b') {
            throw "$($target.Abi): no es una biblioteca compartida (DYN)"
        }
        $dynamic = Invoke-Capture -File $readelf -ArgumentList @('-d', $soPath) -What "readelf -d $($target.Abi)"
        $needed = @([regex]::Matches($dynamic, 'Shared library: \[([^\]]+)\]') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
        $unexpected = @($needed | Where-Object { $_ -notin $AllowedNeeded })
        if ($unexpected.Count -gt 0) {
            throw "$($target.Abi): dependencias no permitidas: $($unexpected -join ', ')"
        }
        if ('libc.so' -notin $needed) {
            throw "$($target.Abi): no declara libc.so"
        }
        $dynsyms = Invoke-Capture -File $readelf -ArgumentList @('--dyn-syms', '--wide', $soPath) -What "readelf --dyn-syms $($target.Abi)"
        $exports = @(
            $dynsyms -split "`n" |
                Where-Object { $_ -match '\bGLOBAL\b' -and $_ -match '\bDEFAULT\b' -and $_ -notmatch '\bUND\b' } |
                ForEach-Object { (($_ -split '\s+') | Where-Object { $_ })[-1] } |
                Sort-Object -Unique
        )
        $missingExports = @($ExpectedExports | Where-Object { $_ -notin $exports })
        $extraExports = @($exports | Where-Object { $_ -notin $ExpectedExports })
        if ($missingExports.Count -gt 0) {
            throw "$($target.Abi): faltan simbolos JNI: $($missingExports -join ', ')"
        }
        if ($extraExports.Count -gt 0) {
            throw "$($target.Abi): exporta simbolos no esperados: $($extraExports -join ', ')"
        }
        $program = Invoke-Capture -File $readelf -ArgumentList @('-l', '--wide', $soPath) -What "readelf -l $($target.Abi)"
        $aligns = @(
            $program -split "`n" |
                Where-Object { $_ -match '^\s*LOAD\s' } |
                ForEach-Object { [Convert]::ToInt64((((($_ -split '\s+') | Where-Object { $_ })[-1]) -replace '^0x', ''), 16) }
        )
        if ($aligns.Count -eq 0) {
            throw "$($target.Abi): no se encontraron segmentos LOAD"
        }
        $badAligns = @($aligns | Where-Object { $_ -ne $target.PageSize })
        if ($badAligns.Count -gt 0) {
            throw "$($target.Abi): alineacion de LOAD inesperada: $((($aligns | ForEach-Object { '0x{0:x}' -f $_ }) -join ', ')); se esperaba 0x$('{0:x}' -f $target.PageSize)"
        }
        Write-Host ("{0,-12} {1,-8} {2,-30} NEEDED={3} LOAD_align=0x{4:x} exports={5}" -f $target.Abi, $target.ElfClass, $target.Machine, ($needed -join ','), $target.PageSize, $exports.Count)
    }
}

Write-Step 'Resultado'
Write-Host ("{0,-12} {1,10}  {2}" -f 'ABI', 'Bytes', 'SHA-256')
foreach ($result in $buildResults) {
    Write-Host ("{0,-12} {1,10}  {2}" -f $result.Target.Abi, $result.Bytes, $result.Sha256)
}
if (-not $NoModels) {
    Write-Host ''
    Write-Host ("{0,-24} {1,10}  {2}" -f 'Modelo', 'Bytes', 'SHA-256')
    foreach ($model in $ModelFiles) {
        Write-Host ("{0,-24} {1,10}  {2}" -f $model.Name, $model.Bytes, $model.Sha256)
    }
}
Write-Host ''
Write-Host 'OK: TinyASR + JNI reconstruido y verificado.'
