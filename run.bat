@echo off
cd /d "%~dp0"
if exist ".runtime\jdk\bin\java.exe" set "JAVA_HOME=%CD%\.runtime\jdk"
set "BILLING_NATIVE_ROOT=%~sdp0"
"%JAVA_HOME%\bin\java.exe" -Djava.io.tmpdir="%CD%\.runtime" -jar target\billing-1.0.jar
exit /b %errorlevel%
