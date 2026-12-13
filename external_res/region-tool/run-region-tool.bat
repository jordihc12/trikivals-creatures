@echo off
rem Starts the TrikiVals Region Tool. Build the jar first with: gradlew.bat jar
rem Optional: drag a world folder onto this file to open it.
cd /d "%~dp0"
if not exist "build\libs\region-tool.jar" (
  echo build\libs\region-tool.jar not found. Building it...
  call gradlew.bat jar || exit /b 1
)
start "" javaw -jar "build\libs\region-tool.jar" %*
