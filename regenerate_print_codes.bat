@echo off
cd /d "%~dp0"
where py >nul 2>nul
if %errorlevel%==0 (py -3 python\regenerate_print_codes.py) else (python python\regenerate_print_codes.py)
echo.
pause
