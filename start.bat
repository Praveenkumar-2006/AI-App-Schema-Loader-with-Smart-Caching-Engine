@echo off
setlocal enabledelayedexpansion

set "ROOT_DIR=%~dp0"
if "%ROOT_DIR:~-1%"=="\" set "ROOT_DIR=%ROOT_DIR:~0,-1%"

REM Ensure JAVA_HOME points to a valid JDK
if not exist "%JAVA_HOME%\bin\java.exe" (
    if exist "C:\Program Files\Java\jdk-27.0.1.1\bin\java.exe" (
        set "JAVA_HOME=C:\Program Files\Java\jdk-27.0.1.1"
    )
)
if defined JAVA_HOME (
    set "PATH=%JAVA_HOME%\bin;%PATH%"
)

REM Ensure Node.js is on PATH
where node >nul 2>&1
if errorlevel 1 (
    if exist "C:\Program Files\nodejs\node.exe" (
        set "PATH=C:\Program Files\nodejs;%PATH%"
    )
)

if not defined GEMINI_MODEL (
    set "GEMINI_MODEL=gemini-3.5-flash-lite"
)

if not defined GEMINI_API_KEY (
    echo [WARNING] GEMINI_API_KEY is not set. Blueprint generation will fail until you set it.
    echo           Example: set GEMINI_API_KEY=your_api_key_here
)

echo Starting AI App Schema Loader Backend (port 8080)...
start "SchemaLoader-Backend" cmd /k "cd /d "%ROOT_DIR%\backend" && set "JAVA_HOME=%JAVA_HOME%" && set "PATH=%PATH%" && mvnw.cmd spring-boot:run"

echo Starting AI App Schema Loader Frontend (port 5173)...
if not exist "%ROOT_DIR%\frontend\node_modules" (
    echo Installing frontend dependencies...
    pushd "%ROOT_DIR%\frontend"
    call npm install
    popd
)
start "SchemaLoader-Frontend" cmd /k "cd /d "%ROOT_DIR%\frontend" && set "PATH=%PATH%" && npm run dev"

echo.
echo Both services are starting in separate windows:
echo   Backend:  http://localhost:8080
echo   Frontend: http://localhost:5173
echo.
echo Run stop.bat to stop both services.
endlocal
