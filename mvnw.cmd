@echo off
cd /d "%~dp0"
if exist ".runtime\jdk\bin\java.exe" set "JAVA_HOME=%CD%\.runtime\jdk"
set "BILLING_NATIVE_ROOT=%~sdp0"
set "TEMP=%CD%\.runtime"
set "TMP=%TEMP%"
set MAVEN_OPTS=-Duser.home="%CD%\.runtime\home" -Djava.io.tmpdir="%CD%\.runtime"
call .runtime\apache-maven-3.9.11\bin\mvn.cmd -o -B "-Dmaven.repo.local=%CD%\.runtime\repo" %*
exit /b %errorlevel%
