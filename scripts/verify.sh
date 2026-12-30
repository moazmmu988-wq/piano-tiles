#!/usr/bin/env bash
# Runs inside the CI emulator. Plays the game with real touch events, then checks
# score, game over, persistence, audio rendering and crashes.
set -x
PKG=com.moaz.pianotiles
mkdir -p screens

adb wait-for-device
adb install -r out/piano-tiles.apk

adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb shell am force-stop $PKG
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 5

SIZE=$(adb shell wm size | tr -d '\r' | sed 's/.*: //')
W=${SIZE%x*}
H=${SIZE#*x}
echo "SCREEN ${W}x${H}"

adb exec-out screencap -p > screens/01-menu.png

adb shell input tap $((W/2)) $((H*355/1000))
sleep 2
adb exec-out screencap -p > screens/02-classic-start.png

# Autoplay on the device: read the current target column from the game's own log
# and tap that column, so every tap is a real touch event.
cat > /tmp/autoplay.sh <<EOS
#!/system/bin/sh
W=\$1
H=\$2
N=\$3
i=0
while [ \$i -lt \$N ]; do
  L=\$(logcat -d -s PianoTiles:I)
  if echo "\$L" | grep -q 'END '; then echo "ENDED at \$i"; exit 0; fi
  c=\$(echo "\$L" | grep 'TARGET ' | tail -1 | sed 's/.*col=//' | tr -d '\r')
  if [ -z "\$c" ] || [ "\$c" = "-1" ]; then sleep 0.15; i=\$((i+1)); continue; fi
  input tap \$(( W/8 + c*W/4 )) \$(( H*80/100 ))
  sleep 0.08
  i=\$((i+1))
done
EOS
adb push /tmp/autoplay.sh /data/local/tmp/autoplay.sh > /dev/null
adb shell sh /data/local/tmp/autoplay.sh "$W" "$H" 60

sleep 1
adb exec-out screencap -p > screens/03-playing.png
echo "RECENT_EVENTS:"; adb logcat -d -s PianoTiles:I | grep -E 'HIT |MISS |END ' | tail -3

if ! adb logcat -d -s PianoTiles:I | grep -q 'END '; then
  c=$(adb logcat -d -s PianoTiles:I | grep 'TARGET ' | tail -1 | sed 's/.*col=//' | tr -d '\r')
  case "$c" in ''|-1) c=0 ;; esac
  wrong=$(( (c+1) % 4 ))
  echo "FORCED WRONG TAP col=$wrong"
  adb shell input tap $(( W/8 + wrong*W/4 )) $(( H*80/100 ))
  sleep 2
fi
adb exec-out screencap -p > screens/04-gameover.png
END_LINE=$(adb logcat -d -s PianoTiles:I | grep 'END ' | tail -1)
echo "END_LINE: $END_LINE"

adb shell am force-stop $PKG
sleep 1
adb logcat -c
adb shell am start -n $PKG/.MainActivity
sleep 4
adb exec-out screencap -p > screens/05-reopened.png
MENU=$(adb logcat -d -s PianoTiles:I | grep 'MENU ' | tail -1)
echo "MENU_AFTER_RESTART: $MENU"

adb shell input tap $(( W/2 - 3*W/13 )) $(( H*695/1000 ))
sleep 1
adb exec-out screencap -p > screens/06-theme.png
THEME=$(adb logcat -d -s PianoTiles:I | grep 'THEME ' | tail -1)
echo "THEME_LINE: $THEME"

CRASH=$(adb logcat -d | grep -c 'FATAL EXCEPTION' || true)
echo "CRASHES=$CRASH"

SCORE=$(echo "$END_LINE" | sed 's/.*score=//' | sed 's/ .*//')
AUDIO=$(echo "$END_LINE" | sed 's/.*audio_played=//' | sed 's/ .*//')
NOTES=$(echo "$END_LINE" | sed 's/.*notes=//' | sed 's/ .*//')
BEST=$(echo "$MENU" | sed 's/.*best_classic=//' | sed 's/ .*//')
echo "SCORE=${SCORE:-none} AUDIO_FRAMES=${AUDIO:-none} NOTES=${NOTES:-none} BEST_CLASSIC=${BEST:-none}"

if [ "$CRASH" != "0" ]; then echo "FAIL: crash in logcat"; exit 1; fi
if [ -z "$END_LINE" ]; then echo "FAIL: no game-over event"; exit 1; fi
if [ "${SCORE:-0}" -lt 3 ]; then echo "FAIL: score too low ($SCORE)"; exit 1; fi
if [ "${NOTES:-0}" -lt 1 ]; then echo "FAIL: no notes were played"; exit 1; fi
if [ "${AUDIO:-0}" -lt 1000 ]; then echo "FAIL: audio track rendered almost nothing"; exit 1; fi
if [ "${BEST:-0}" -lt 1 ]; then echo "FAIL: best score did not persist"; exit 1; fi
if ! echo "$THEME" | grep -q 'THEME 1'; then echo "FAIL: theme switch did not register"; exit 1; fi
echo "VERIFY OK"
