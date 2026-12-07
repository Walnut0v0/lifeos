@echo off
cd /d "%~dp0"
python -m lifeos_win dry-run --home examples --plan examples/plan.json --at 2026-12-07T09:05:00+08:00
python -m lifeos_win dry-run --home examples --plan examples/plan.json --at 2026-12-07T10:05:00+08:00
pause
