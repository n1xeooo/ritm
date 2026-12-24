#!/usr/bin/env bash
# Ставит версию в app/build.gradle.kts и печатает числовой тег (1.4.1a → 1.4.1.1).
# Правила те же, что в tools/release.ps1.
set -euo pipefail
V="$1"; F=app/build.gradle.kts
re='^([0-9]{1,2})\.([0-9]{1,2})\.([0-9]{1,2})([a-i]?)$'
code() {
  [[ "$1" =~ $re ]] || { echo "Версия должна быть вида 1.2.0 или 1.2.0a, а не «$1»" >&2; return 1; }
  local s=0; [ -z "${BASH_REMATCH[4]}" ] || s=$(( $(printf '%d' "'${BASH_REMATCH[4]}") - 96 ))
  echo $(( (10#${BASH_REMATCH[1]} * 10000 + 10#${BASH_REMATCH[2]} * 100 + 10#${BASH_REMATCH[3]}) * 10 + s ))
}
CUR=$(sed -nE 's/^val appVersionName = "([^"]+)".*/\1/p' "$F")
new=$(code "$V"); old=$(code "$CUR")
[ "$new" -gt "$old" ] || { echo "Версия $V не новее текущей $CUR" >&2; exit 1; }
sed -i -E "s/^val appVersionName = \"[^\"]+\"/val appVersionName = \"$V\"/" "$F"
s=$(( new % 10 )); base="${V%[a-i]}"
if [ "$s" -gt 0 ]; then echo "$base.$s"; else echo "$base"; fi
