echo "=== create fly sandpaper recipe format"
url=$(curl -s 'https://api.modrinth.com/v2/project/create-fly/version?game_versions=%5B%2226.3%22%5D' | python3 -c 'import sys,json; v=json.load(sys.stdin); print(v[0]["files"][0]["url"] if v else "")')
[ -z "$url" ] && url=$(curl -s 'https://api.modrinth.com/v2/project/create-fly/version' | python3 -c 'import sys,json; v=json.load(sys.stdin); print(v[0]["files"][0]["url"]); print(v[0]["game_versions"], file=sys.stderr)')
echo "url: $url"
curl -sL "$url" -o /tmp/create.jar
mkdir -p /tmp/cr && cd /tmp/cr && jar xf /tmp/create.jar 2>/dev/null
find . -path '*recipe*' -name '*polished_rose_quartz*' | head -5
for f in $(find . -path '*recipe*' -name '*polished_rose_quartz*' | head -3); do echo "--- $f"; cat "$f"; echo; done
f=$(grep -rl 'sandpaper_polishing' --include=*.json . | head -3); for x in $f; do echo "--- $x"; cat $x; echo; done
