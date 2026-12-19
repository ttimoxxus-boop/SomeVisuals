@echo off
setlocal
cd /d "%~dp0"

title Some Visuals - Minecraft 1.21.11
call gradlew.bat runClient

if errorlevel 1 (
    echo.
    echo Some Visuals завершился с ошибкой.
    pause
)

endlocal
