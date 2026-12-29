#!/usr/bin/env bash
# Modu Modrinth'teki kurulu 26.4 dosyalarıyla derler, dener ve tesmp-fiyat-<sürüm>.jar üretir. Kullanım: bash derle.sh
# javac yoksa ECJ jar'ı ver:  ECJ=/yol/ecj.jar bash derle.sh
set -euo pipefail
cd "$(dirname "$0")"
M="${XDG_DATA_HOME:-$HOME/.local/share}/ModrinthApp"; V="$M/meta/versions/26.4-0.20.1/26.4-0.20.1"
JAVA="$(command -v java || ls "$M"/meta/java_versions/zulu25*/bin/java | tail -1)"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
FAPI="$(ls -t "$M"/profiles/*/mods/fabric-api-*+26.4*.jar | head -1)"
unzip -oqj "$FAPI" 'META-INF/jars/*' -d "$T/api"
CP="$(python3 -I - "$V.json" "$M/meta/libraries" <<'P'
import json,os,sys
def yol(l):
    a=l.get('downloads',{}).get('artifact',{}).get('path')
    if a: return a
    g,n,v,*c=l['name'].split(':'); return f"{g.replace('.','/')}/{n}/{v}/{n}-{v}{''.join('-'+x for x in c)}.jar"
print(':'.join(p for p in (sys.argv[2]+'/'+yol(l) for l in json.load(open(sys.argv[1],encoding='utf8'))['libraries']) if os.path.exists(p)))
P
):$V.jar:$(ls "$T"/api/*.jar | tr '\n' ':')"
derle() { if [ -n "${ECJ:-}" ]; then "$JAVA" -jar "$ECJ" --release 25 -encoding UTF-8 -proc:none -nowarn "$@"; else javac --release 25 -encoding UTF-8 -proc:none "$@"; fi; }
derle -d "$T/sinif" -cp "$CP" $(find src -name "*.java")
derle -d "$T/deneme" -cp "$T/sinif:$CP" test/Deneme.java
(cd "$T" && "$JAVA" -Xmx1g -cp "$T/sinif:$T/deneme:$CP" xyz.fadimrak.fiyat.Deneme) > "$T/cikti" 2>&1 || { tail -30 "$T/cikti"; exit 1; }
tail -2 "$T/cikti"
SURUM="$(python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["version"])' kaynak/fabric.mod.json)"
python3 -I - "tesmp-fiyat-$SURUM.jar" "$T/sinif" kaynak <<'P'
import os,sys,zipfile
with zipfile.ZipFile(sys.argv[1],'w',zipfile.ZIP_DEFLATED) as z:
    for kok in sys.argv[2:]:
        for d,_,fs in os.walk(kok):
            for f in sorted(fs): p=os.path.join(d,f); z.write(p,os.path.relpath(p,kok))
P
ls -l "tesmp-fiyat-$SURUM.jar"
