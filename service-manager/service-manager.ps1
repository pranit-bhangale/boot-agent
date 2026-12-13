param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Args
)

try {
    $null = & chcp 65001
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    [Console]::InputEncoding  = [System.Text.Encoding]::UTF8
    $OutputEncoding           = [System.Text.Encoding]::UTF8
} catch {}

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Definition

# Determine root project directory
$ProjectRoot = $ScriptDir
if (Test-Path "$ScriptDir\src\cli.py" -ErrorAction SilentlyContinue) {
    $ProjectRoot = $ScriptDir
} elseif (Test-Path "$ScriptDir\..\src\cli.py" -ErrorAction SilentlyContinue) {
    $ProjectRoot = (Resolve-Path "$ScriptDir\..").Path
}

$VenvDir = Join-Path $ProjectRoot ".venv"
$PythonExe = Join-Path $VenvDir "Scripts\python.exe"

# If dedicated venv does not exist, auto-create and bootstrap it
if (-not (Test-Path $PythonExe)) {
    Write-Host "[service-manager] Initializing dedicated virtual environment at $VenvDir..." -ForegroundColor Cyan
    $BasePython = $null
    $candidates = @(
        "$env:LOCALAPPDATA\Python\bin\python.exe",
        "$env:LOCALAPPDATA\Python\pythoncore-3.14-64\python.exe",
        "python",
        "py"
    )
    foreach ($cand in $candidates) {
        if ($cand -eq "python" -or $cand -eq "py") {
            $cmd = Get-Command $cand -ErrorAction SilentlyContinue
            if ($cmd) { $BasePython = $cmd.Source; break }
        } elseif (Test-Path $cand -ErrorAction SilentlyContinue) {
            $BasePython = $cand
            break
        }
    }
    if (-not $BasePython) {
        Write-Error "Python 3 is required to initialize service-manager virtual environment."
        exit 1
    }
    & $BasePython -m venv $VenvDir
    if (-not (Test-Path $PythonExe)) {
        Write-Error "Failed to create virtual environment at $VenvDir."
        exit 1
    }
    Write-Host "[service-manager] Installing dependencies (rich, pyyaml)..." -ForegroundColor Cyan
    & $PythonExe -m pip install --quiet --upgrade pip
    & $PythonExe -m pip install --quiet rich pyyaml
}

$env:PYTHONPATH = "$ProjectRoot\src;$VenvDir\Lib\site-packages"
$env:PYTHONIOENCODING = "utf-8"

& $PythonExe "$ProjectRoot\src\__main__.py" @Args
exit $LASTEXITCODE
