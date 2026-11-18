echo "=== modrinth jade"
curl -s 'https://api.modrinth.com/v2/project/jade/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.3%22%5D' | python3 -c "import sys,json; [print(v['version_number'], v['id'], [f['filename'] for f in v['files']]) for v in json.load(sys.stdin)[:5]]"
echo "=== fabric special renderer registry?"
for j in $(echo $CP | tr ':' ' '); do jar tf "$j" 2>/dev/null | grep -iE 'fabricmc.*(SpecialModel|ItemModel|TintSource).*\.class$' ; done | sort -u | head -40
