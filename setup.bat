@echo off
cd /d "%~dp0"
if exist ".runtime\jdk\bin\java.exe" set "JAVA_HOME=%CD%\.runtime\jdk"
"%JAVA_HOME%\bin\java.exe" Setup.java %1
if errorlevel 1 exit /b 1
call mvnw.cmd -q package -DskipTests
exit /b %errorlevel%
