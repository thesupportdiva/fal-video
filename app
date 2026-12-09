#!/bin/zsh
cd "$(dirname "$0")" || exit 1
exec mvn -q compile javafx:run
