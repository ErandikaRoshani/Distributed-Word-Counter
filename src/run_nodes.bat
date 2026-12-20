@echo off
setlocal enabledelayedexpansion

:: Define the ports for the nodes
set ports=8001 8002 8003 8004 8005

:: Start nodes
for %%p in (%ports%) do (
    start cmd /k java -cp out Node %%p
    echo Started Node on port %%p
)
