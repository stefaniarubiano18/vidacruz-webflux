@echo off
setlocal
set "WORK=%~dp0..\..\work"
set "JAVA_HOME=%WORK%\jdk21.0.13_1"
call "%WORK%\apache-maven-3.9.9\bin\mvn.cmd" -o "-Dmaven.repo.local=%WORK%\repo" -f "%~dp0pom.xml" test
exit /b %errorlevel%
