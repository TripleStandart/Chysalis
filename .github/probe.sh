echo "=== animated doors"
url=$(curl -s 'https://api.modrinth.com/v2/project/EuloLapn/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D' | python3 -c 'import sys,json; v=json.load(sys.stdin); print(v[0]["files"][0]["url"]); print(v[0]["version_number"], file=sys.stderr)')
echo "url: $url"
curl -sL "$url" -o /tmp/ad.jar
mkdir -p /tmp/ad && cd /tmp/ad && jar xf /tmp/ad.jar
find . -name '*.json' -maxdepth 2 | head -20
cat fabric.mod.json; echo
for f in $(find . -maxdepth 1 -name '*mixins*.json'); do echo "--- $f"; cat $f; echo; done
find . -name '*.class' | grep -v '\$' | sed 's#^\./##' | head -120
for c in $(find . -name '*.class' | grep -v '\$' | sed 's#^\./##; s#\.class$##; s#/#.#g'); do echo "=== $c"; javap -p -cp "/tmp/ad.jar:$CP" "$c" 2>&1 | head -40; done 2>&1 | head -1500
