#!/usr/bin/env bash
# Runs inside the CI emulator. Plays the game with real touch events, then checks
# score, game over, persistence, audio rendering and crashes.
set -x
PKG=com.moaz.pianotiles
mkdir -p screens

adb wait-for-device
adb install -r out/piano-tiles.apk

adb shell am force-stop $PKG
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 4

SIZE=$(adb shell wm size | tr -d '\r' | sed 's/.*: //')
W=${SIZE%x*}
H=${SIZE#*x}
echo "SCREEN ${W}x${H}"

adb exec-out screencap -p > screens/01-menu.png

adb shell input tap $((W/2)) $((H*355/1000))
sleep 1
adb exec-out screencap -p > screens/02-classic-start.png

logs() { adb logcat -d -s PianoTiles:I | tr -d '\r'; }
hits() { logs | grep -c 'HIT ' || true; }

tap_target() {
  local h col
  h=$(hits)
  col=$(logs | grep 'ROW ' | sed -n "$((h+1))p" | sed 's/.*col=//')
  if [ -z "$col" ]; then return 1; fi
  adb shell input tap $(( W/8 + col*W/4 )) $(( H*80/100 ))
  echo "TAP row=$h col=$col"
  return 0
}

for i in $(seq 1 25); do
  if logs | grep -q 'END '; then echo "run ended early at $i"; break; fi
  tap_target || true
  sleep 0.35
done
sleep 0.5
adb exec-out screencap -p > screens/03-playing.png
echo "HITS_AFTER_PLAY=$(hits)"

h=$(hits)
col=$(logs | grep 'ROW ' | sed -n "$((h+1))p" | sed 's/.*col=//')
if [ -n "$col" ]; then
  wrong=$(( (col+1) % 4 ))
  echo "WRONG TAP col=$wrong"
  adb shell input tap $(( W/8 + wrong*W/4 )) $(( H*80/100 ))
  sleep 2
fi
adb exec-out screencap -p > screens/04-gameover.png
echo "END_LINES:"; logs | grep 'END ' || true

adb shell am force-stop $PKG
sleep 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 3
adb exec-out screencap -p > screens/05-reopened.png
MENU=$(logs | grep 'MENU ' | head -1)
echo "MENU_AFTER_RESTART: $MENU"

adb shell input tap $(( W/2 - 3*W/13 )) $(( H*695/1000 ))
sleep 1
adb exec-out screencap -p > screens/06-theme.png

CRASH=$(adb logcat -d | grep -c 'FATAL EXCEPTION' || true)
echo "CRASHES=$CRASH"
AUDIO=$(logs | grep 'END ' | sed 's/.*audio_played=//' | sed 's/ .*//' | head -1)
NOTES=$(logs | grep 'END ' | sed 's/.*notes=//' | sed 's/ .*//' | head -1)
echo "AUDIO_FRAMES=${AUDIO:-none} NOTES=${NOTES:-none}"
echo "AUDIO_INIT: $(logs | grep 'AUDIO_INIT' | tail -1)"
BEST=$(echo "$MENU" | sed 's/.*best_classic=//' | sed 's/ .*//')
echo "BEST_CLASSIC=${BEST:-none}"

if [ "$CRASH" != "0" ]; then echo "FAIL: crash in logcat"; exit 1; fi
if [ "${NOTES:-0}" = "0" ]; then echo "FAIL: no notes were played"; exit 1; fi
if ! logs | grep -q 'AUDIO_FIRST_WRITE'; then echo "FAIL: audio track never rendered a frame"; exit 1; fi
if [ "${BEST:-0}" = "0" ]; then echo "FAIL: best score did not persist"; exit 1; fi
echo "VERIFY OK"
