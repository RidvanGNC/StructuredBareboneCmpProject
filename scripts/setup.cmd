@echo off
rem Creates products and adds or removes modules (tools/setup/README.md): scripts\setup.cmd <command> [options]
rem The tool is a small Gradle build of its own, so it starts without the Android SDK and works from any folder.
setlocal
for %%I in ("%~dp0..") do set "SETUP_ROOT=%%~fI"
if not exist "%SETUP_ROOT%\tools\setup\build\install" echo The first start builds the tool and takes a minute or two... 1>&2
call "%SETUP_ROOT%\gradlew.bat" -q --console=plain -p "%SETUP_ROOT%\tools\setup" installDist
if errorlevel 1 (
  set SETUP_RESULT=2
  goto end
)
call "%SETUP_ROOT%\tools\setup\build\install\setup\bin\setup.bat" %*
set SETUP_RESULT=%ERRORLEVEL%
:end
rem A window opened with a double click would close before anyone can read it.
rem The command line is never expanded with percent signs: an ampersand in it would run again.
setlocal EnableDelayedExpansion
set "SETUP_LINE=!CMDCMDLINE:"=#!"
if not "!SETUP_LINE:# #=!"=="!SETUP_LINE!" pause
exit /b %SETUP_RESULT%
