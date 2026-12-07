#!/usr/bin/env bash

set -euo pipefail
[ -f pom.xml ] || cd "$(dirname "$0")"

OUT=target/linux

rm -rf "$OUT"
mkdir -p "$OUT/libs" "$OUT/in"

echo "Compiling"
mvn -q -B compile

echo "Copying libraries"
mvn -q -B dependency:copy-dependencies -DoutputDirectory="$OUT/libs" -DincludeScope=runtime

for f in "$OUT"/libs/*.jar; do
    case "$(basename "$f")" in
        javafx-*-linux.jar) cp "$f" "$OUT/in/" ;;
        javafx-*) ;;
        *) cp "$f" "$OUT/in/" ;;
    esac
done

echo "Packaging strim.jar"
jar --create --file "$OUT/in/strim.jar" -C target/classes .

echo "Building portable Strim folder"
jpackage --type app-image --name Strim \
    --module-path "$OUT/in" --module ircclient/ua.kpi.ircclient.app.IrcClientApp --dest "$OUT/dist"

echo "Creating Strim-linux.tar.gz"
tar -czf target/Strim-linux.tar.gz -C "$OUT/dist" Strim

echo
echo "Done!"