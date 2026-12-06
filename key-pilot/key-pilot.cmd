@echo off
@chcp 65001 >nul
setlocal
set "SCRIPT_DIR=%~dp0"
set "SCRIPT_DIR=%SCRIPT_DIR:~0,-1%"

set "PROJECT_ROOT=%SCRIPT_DIR%"
if exist "%SCRIPT_DIR%\src\cli.py" (
    set "PROJECT_ROOT=%SCRIPT_DIR%"
) else if exist "%SCRIPT_DIR%\..\..\src\cli.py" (
    set "PROJECT_ROOT=%SCRIPT_DIR%\..\.."
)

set "VENV_DIR=%PROJECT_ROOT%\.venv"
set "PYTHON_EXE=%VENV_DIR%\Scripts\python.exe"

if not exist "%PYTHON_EXE%" (
    echo [key-pilot] Initializing dedicated virtual environment...
    python -m venv "%VENV_DIR%"
    if errorlevel 1 (
        py -3 -m venv "%VENV_DIR%"
    )
    "%PYTHON_EXE%" -m pip install --quiet rich
) else (
    "%PYTHON_EXE%" -c "import rich" >nul 2>&1
    if errorlevel 1 (
        echo [key-pilot] Installing dependencies ^(rich^)...
        "%PYTHON_EXE%" -m pip install --quiet rich
    )
)

set "PYTHONPATH=%PROJECT_ROOT%\src;%VENV_DIR%\Lib\site-packages"
set "PYTHONIOENCODING=utf-8"

"%PYTHON_EXE%" "%PROJECT_ROOT%\src\__main__.py" %*
exit /b %ERRORLEVEL%
