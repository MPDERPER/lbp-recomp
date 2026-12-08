#!/usr/bin/env bash
# Refuse game data (rule 1: no game data in git). The repo is text only, so this refuses any file
# that is binary, over 1 MB, has a PS3 file extension, or starts with a PS3 file's magic.
#   scripts/check_game_data.sh          staged files (the pre-commit hook runs this)
#   scripts/check_game_data.sh --all    every file in every commit (CI runs this on each push and PR)
set -eu
shopt -s nocasematch
limit=$((1024 * 1024))
if [ "${1:-}" = --all ]; then
    list() { git rev-list --objects --all | git cat-file --batch-check='%(objecttype) %(objectname) %(objectsize) %(rest)' | sed -n 's/^blob //p'; }
else
    list() { git diff --cached --name-only --diff-filter=ACMR | while IFS= read -r p; do echo "$(git rev-parse ":$p") $(git cat-file -s ":$p") $p"; done; }
fi
bad=0
while read -r blob size path; do
    why=
    case "$path" in
        *.elf|*.self|*.sprx|*.prx|*.bin|*.sdat|*.edat|*.farc|*.fsb|*.bik|*.pam|*.sfo|*.pup|*.pkg|*.rap|*.rif|*.dkey|*.key|*.iso|*.dat|*.keystore|*.jks)
            why='a game, system or key file extension' ;;
    esac
    [ "$size" -gt "$limit" ] && why="$size bytes, over 1 MB"
    if [ -z "$why" ]; then
        case "$(git cat-file blob "$blob" | head -c 4 | od -An -tx1 | tr -d ' \n')" in
            7f454c46|53434500|50534152|7f504b47|00505346|4e504400) why='a PS3 file magic (ELF, SCE, PSAR, PKG, SFO or NPD)' ;;
        esac
    fi
    [ -z "$why" ] && [ "$(git cat-file blob "$blob" | tr -d '\000' | wc -c)" -ne "$size" ] && why='binary (NUL bytes)'
    [ -n "$why" ] && { echo "refused '$path': $why" >&2; bad=1; }
done < <(list)
exit "$bad"
