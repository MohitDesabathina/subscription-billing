@echo off
cd /d "%~dp0"
if exist ".runtime\jdk\bin\java.exe" set "JAVA_HOME=%CD%\.runtime\jdk"
"%JAVA_HOME%\bin\java.exe" Setup.java offline
if errorlevel 1 exit /b 1
if "%1"=="fast" goto fast
if not "%1"=="full" exit /b 2
call mvnw.cmd -q -Dfull=true verify
exit /b %errorlevel%
:fast
call mvnw.cmd -q test
exit /b %errorlevel%
