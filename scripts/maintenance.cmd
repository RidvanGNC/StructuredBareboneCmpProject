@echo off
rem Weekly maintenance (tools/ci/README.md): maintenance.cmd [run|scan|send|register] [options]
rem The tool is installed first and then started directly: "gradlew run" would turn every exit code into 1, and the reminder
rem needs 1 (red) and 2 (could not run) apart.
setlocal
cd /d "%~dp0.."
call .\gradlew.bat -q --console=plain :tools:ci:installDist
if errorlevel 1 exit /b 2
call .\tools\ci\build\install\ci\bin\ci.bat maintenance %*
exit /b %ERRORLEVEL%
