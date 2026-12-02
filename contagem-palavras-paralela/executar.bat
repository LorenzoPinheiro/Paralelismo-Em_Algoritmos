@echo off
REM Compila e executa o projeto no Windows.
REM   executar.bat                      -> bateria completa (CSV + graficos)
REM   executar.bat rapido               -> teste rapido
REM   executar.bat amostras\Dracula-165307.txt vampire   -> conta uma palavra em um arquivo
cd /d "%~dp0"
if not exist out mkdir out
javac -encoding UTF-8 -cp lib\jocl-2.0.4.jar -d out src\*.java
if errorlevel 1 (
    echo Erro ao compilar. Confira se o JDK 11+ esta instalado e se lib\jocl-2.0.4.jar existe.
    pause
    exit /b 1
)
java -Xmx2g -cp "out;lib\jocl-2.0.4.jar" Main %*
pause
