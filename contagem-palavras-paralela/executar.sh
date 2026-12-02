#!/bin/sh
# Compila e executa o projeto no Linux/macOS.
#   ./executar.sh                    -> bateria completa (CSV + graficos)
#   ./executar.sh rapido             -> teste rapido
#   ./executar.sh amostras/Dracula-165307.txt vampire   -> conta uma palavra em um arquivo
cd "$(dirname "$0")" || exit 1
mkdir -p out
javac -encoding UTF-8 -cp lib/jocl-2.0.4.jar -d out src/*.java || exit 1
java -Xmx2g -cp "out:lib/jocl-2.0.4.jar" Main "$@"
