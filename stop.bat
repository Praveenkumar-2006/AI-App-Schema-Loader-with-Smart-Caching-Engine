@echo off
setlocal enabledelayedexpansion

echo Stopping AI App Schema Loader services...

REM Kill processes listening on port 8080 (Backend) and port 5173 (Frontend)
for %%P in (8080 5173) do (
    for /f "tokens=5" %%A in ('netstat -ano ^| findstr /R ":%%P .*LISTENING"') do (
        if not "%%A"=="0" (
            echo Stopping process PID %%A on port %%P...
            taskkill /PID %%A /T /F >nul 2>&1
        )
    )
)

REM Close launcher command windows if still open
taskkill /FI "WINDOWTITLE eq SchemaLoader-Backend*" /T /F >nul 2>&1
taskkill /FI "WINDOWTITLE eq SchemaLoader-Frontend*" /T /F >nul 2>&1

echo Stopped Backend (8080) and Frontend (5173).
echo PostgreSQL keeps running in Docker ^(run "docker compose stop postgres" to stop it^).
endlocal
