@echo off
rem Creates products and adds or removes modules (tools/setup/README.md): scripts\setup.cmd <command> [options]
rem The tool is a small Gradle build of its own, so it starts without the Android SDK and works from any folder.
setlocal
for %%I in ("%~dp0..") do set "SETUP_ROOT=%%~fI"
call "%SETUP_ROOT%\gradlew.bat" -q --console=plain -p "%SETUP_ROOT%\tools\setup" installDist
if errorlevel 1 exit /b 2
call "%SETUP_ROOT%\tools\setup\build\install\setup\bin\setup.bat" %*
exit /b %ERRORLEVEL%
