#!/bin/bash
# bump.sh <version>: writes volmLibVersion here and in every repository beside this one that names it.
set -euo pipefail
shopt -s nullglob
export LC_ALL=C

root=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)
property=volmLibVersion
version=${1-}
number='(0|[1-9][0-9]*)'
pattern="^$number\.$number\.$number\.$number$"
siblings=${root%/*}
warnings=

fail() {
  echo "$1" >&2
  exit 1
}

higher() {
  local IFS=. field
  local new=($1) old=($2)
  for field in 0 1 2 3; do
    if (( ${new[field]} != ${old[field]} )); then
      (( ${new[field]} > ${old[field]} ))
      return
    fi
  done
  return 1
}

# Prints the version line of a file, without the carriage return of a CRLF file.
line_in() {
  tr -d '\r' < "$1" | sed -n "/^$property=/p"
}

rewrite() {
  sed "$2" "$1" > "$work" && [[ -s $work ]] || fail "$1 could not be rewritten and keeps its content"
  cat "$work" > "$1"
  echo "$1"
}

# Call it as a plain command: in a condition, bash would ignore its errors.
bump() {
  local line value
  [[ -f $1 ]] || return 0
  line=$(line_in "$1")
  [[ -n $line ]] || return 0
  named=1
  value=${line#*=}
  if [[ ! $value =~ $pattern ]]; then
    warnings+="warning: $1 is left alone, its $property is not four numbers: '$value'"$'\n'
  elif higher "$value" "$version"; then
    warnings+="warning: $1 is left alone, its $property is higher: $value"$'\n'
  elif higher "$version" "$value"; then
    rewrite "$1" "s/^$property=[0-9.]*/$property=$version/"
  fi
}

is_volmlib() {
  grep -Eqs "^rootProject\.name *= *['\"]VolmLib['\"]" "$1/settings.gradle"
}

# The repository and the folders in it, without links, build output and nested checkouts.
build_roots() {
  local folder
  echo "$1"
  for folder in "$1"/*/; do
    folder=${folder%/}
    [[ ${folder##*/} != build && ${folder##*/} != node_modules && ! -L $folder && ! -e $folder/.git ]] || continue
    is_volmlib "$folder" || echo "$folder"
  done
}

[[ $# -eq 1 && $version =~ $pattern ]] || fail "Usage: ./bump.sh <version>, four numbers such as 1.0.0.1"
current=$(line_in "$root/gradle.properties")
current=${current#*=}
[[ $current =~ $pattern ]] || fail "$root/gradle.properties: $property is not four numbers: '$current'"
higher "$version" "$current" || fail "$version is not higher than $current"

work=$(mktemp)
trap 'rm -f "$work"' EXIT

if [[ ${siblings##*/} == .worktrees ]]; then
  echo "note: $siblings holds worktrees, the others in it are left alone" >&2
else
  for repository in "$siblings"/*/; do
    repository=${repository%/}
    [[ ${repository##*/} != build && ${repository##*/} != node_modules && ! -L $repository ]] || continue
    ! is_volmlib "$repository" || continue
    named= used=
    while IFS= read -r folder; do
      bump "$folder/gradle.properties"
      if grep -qis volmlib "$folder/settings.gradle"; then
        used=1
      fi
    done < <(build_roots "$repository")
    if [[ -n $used && -z $named ]]; then
      warnings+="warning: ${repository##*/} uses VolmLib, but no gradle.properties there has a volmLibVersion line"$'\n'
    fi
  done
fi
# Last, so that a run that failed halfway can be repeated.
bump "$root/gradle.properties"

printf '%s' "$warnings" >&2
echo
echo "Commit and push VolmLib, then:"
echo "git tag $version"
echo "git push origin $version"
