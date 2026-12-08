@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.
@echo off
@setlocal

set MAVEN_PROJECTBASEDIR=%MAVEN_BASEDIR%
IF NOT "%MAVEN_PROJECTBASEDIR%"=="" goto endDetectBaseDir

SET "EXEC_DIR=%CD%"
SET "WDIR=%EXEC_DIR%"
:findBaseDir
IF EXIST "%WDIR%\.mvn" goto baseDirFound
cd ..
IF "%WDIR%"=="%CD%" goto baseDirNotFound
SET "WDIR=%CD%"
goto findBaseDir

:baseDirFound
SET "MAVEN_PROJECTBASEDIR=%WDIR%"
cd "%EXEC_DIR%"
goto endDetectBaseDir

:baseDirNotFound
SET "MAVEN_PROJECTBASEDIR=%EXEC_DIR%"
cd "%EXEC_DIR%"

:endDetectBaseDir

IF NOT EXIST "%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.properties" (
  echo Cannot locate .mvn\wrapper\maven-wrapper.properties
  exit /b 1
)

for /F "usebackq tokens=1,2 delims==" %%A in ("%MAVEN_PROJECTBASEDIR%\.mvn\wrapper\maven-wrapper.properties") do (
  if "%%A"=="distributionUrl" set distributionUrl=%%B
)

set "WRAPPER_JAR=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9\maven-wrapper.jar"
set "MVN_HOME=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9\apache-maven-3.9.9"

if exist "%MVN_HOME%\bin\mvn.cmd" goto runMvn

echo Downloading Apache Maven 3.9.9...
powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; New-Item -ItemType Directory -Force -Path '%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9' | Out-Null; Invoke-WebRequest -Uri '%distributionUrl%' -OutFile '%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9\maven.zip'; Expand-Archive -Path '%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9\maven.zip' -DestinationPath '%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9' -Force; Remove-Item '%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.9\maven.zip'"
if errorlevel 1 (
  echo Failed to download Maven. Ensure PowerShell and internet access are available or install Maven globally.
  exit /b 1
)

:runMvn
call "%MVN_HOME%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
