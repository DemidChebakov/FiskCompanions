#!/bin/bash
# Runs every self-test suite, several game clients side by side, and prints one summary. Exit code 1 if anything failed.
#
#   tools/run-tests.sh                      all suites (5 clients; groups only on request, it measures time)
#   tools/run-tests.sh dimensions roster    one client per argument
#   tools/run-tests.sh menus,air arena:1/2  suites joined by commas share a client, each in its own world
#
# Suites: menus dimensions[:part/3] arena[:part/parts] roster settings air web duels groups senses scenes airlong
# FC_PACKS=<folder>: play with the heropacks of that folder instead of run/client's.
# Each client works in its own folder, run/test-<n>, with a copy of run/client's heropacks and settings.
set -u
cd "$(dirname "$0")/.." || exit 1
[ $# -eq 0 ] && set -- dimensions:3/3,menus,senses arena:1/3,dimensions:1/3 arena:2/3,dimensions:2/3 arena:3/3,duels air,web,roster,settings
LIMIT=${FC_TIMEOUT:-600} # seconds before a stuck client is stopped
OUT=build/test-results
COMMAND=build/test-command.txt
started=$(date +%s)

./gradlew runClient -q -PfcSelftest -PfcSuites=@SUITES@ -PfcCommandFile="$COMMAND" ${FC_ARGS:-} || exit 1
[ "$(wc -l < "$COMMAND")" -gt 10 ] || { echo "no client command line in $COMMAND"; exit 1; }
rm -rf "$OUT" && mkdir -p "$OUT"

pids=()
unjoined=()
trap 'kill "${pids[@]}" 2>/dev/null' INT TERM
n=0
for suites in "$@"; do
    n=$((n + 1))
    dir=$PWD/run/test-$n
    mkdir -p "$dir"
    rm -rf "$dir/fiskheroes" "$dir/config" "$dir/saves" "$dir/logs" "$dir"/fiskcompanions-*
    cp -R run/client/fiskheroes run/client/config "$dir/"
    [ -n "${FC_PACKS:-}" ] && rm -rf "$dir/fiskheroes" && cp -R "$FC_PACKS" "$dir/fiskheroes"
    # Fisk downloads the packs' sounds on the first start (7 s); share the ones run/client already has.
    [ -d run/client/sounds ] && [ ! -d "$dir/sounds" ] && cp -R run/client/sounds "$dir/"
    # Only one window can have the focus, so none may pause without it; 40 fps is plenty for tests.
    sed -e 's/^pauseOnLostFocus:.*/pauseOnLostFocus:false/' -e 's/^maxFps:.*/maxFps:40/' \
        -e 's/^soundCategory_master:.*/soundCategory_master:0.0/' run/client/options.txt > "$dir/options.txt"
    args=()
    while IFS= read -r arg || [ -n "$arg" ]; do
        case $arg in
            -Dfiskcompanions.suites=*) arg="-Dfiskcompanions.suites=$suites" ;;
            -Xmx*) arg=-Xmx3G ;;
            "$PWD/run/client") arg=$dir ;;
        esac
        args+=("$arg")
    done < "$COMMAND"
    (cd "$dir" && exec "${args[@]}") > "$OUT/client-$n.log" 2>&1 < /dev/null &
    pids+=($!)
    echo "client $n: $suites"
done

while :; do
    alive=0
    for pid in "${pids[@]}"; do kill -0 "$pid" 2>/dev/null && alive=1; done
    [ $alive -eq 0 ] && break
    # Now and then a client never joins its own world: stop it at once instead of waiting for the limit.
    for i in "${!pids[@]}"; do
        log=$OUT/client-$((i + 1)).log
        if kill -0 "${pids[$i]}" 2>/dev/null && grep -q '\[suite\] .* starting' "$log" && ! grep -q 'logged in with entity id' "$log"; then
            unjoined[i]=$((${unjoined[i]:-0} + 1))
            [ "${unjoined[i]}" -ge 30 ] && { echo "client $((i + 1)) never joined its world, stopped"; kill "${pids[$i]}"; }
        fi
    done
    if [ $(($(date +%s) - started)) -gt "$LIMIT" ]; then
        echo "FAIL: stopped after $LIMIT s"
        kill "${pids[@]}" 2>/dev/null
        sleep 3
        break
    fi
    sleep 1
done

n=0 bad=0
for suites in "$@"; do
    n=$((n + 1))
    log=$OUT/client-$n.log
    mkdir -p "$OUT/client-$n"
    cp run/test-$n/fiskcompanions-*.txt "$OUT/client-$n/" 2>/dev/null
    rm -rf "run/test-$n/saves" # only this script's own test worlds
    for suite in ${suites//,/ }; do
        line=$(grep -F "[suite] $suite done in" "$log" | sed 's/.*\[suite\] //')
        if [ -n "$line" ]; then echo "$line"; else echo "FAIL: $suite never finished, see $log"; bad=1; fi
    done
    # A server that can't hold 20 ticks a second makes timing-based results worthless.
    late=$(grep -c "Can't keep up" "$log")
    [ "$late" -gt 0 ] && echo "note: client $n fell behind $late time(s): $(grep "Can't keep up" "$log" | grep -oE '[0-9]+ms' | paste -sd' ' -)"
done
results=$(cat "$OUT"/client-*.log | grep -E '\[(gallery|selftest|rostertest|settingstest|airtest|webtest|dueltest|grouptest|sensetest|scenetest)\]')
failed=$(echo "$results" | grep -E ': FAIL|crashed' | sed 's/.*INFO\] \[fiskcompanions\]: //')
[ -n "$failed" ] && { echo "$failed"; bad=1; }
echo "$(echo "$results" | grep -c ': PASS') passed, $(echo "$results" | grep -c ': FAIL') failed in $(($(date +%s) - started)) s (reports: $OUT)"
exit $bad
