dump() { adb shell "uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml" | sed 's/<node/\n<node/g'; }
tap() { l="$(dump | grep -m1 "$1")"; [ -n "$l" ] || { echo "no '$1'"; dump | grep -o 'text="[^"]\+"\|content-desc="[^"]\+"' | head -40; return 1; }; b="$(echo "$l" | sed 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/')"; set -- $b; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 2; }
adb push test/heic/tiles.heic /sdcard/Download/scan-photo.heic; adb push test/heic/tiles.heic /sdcard/scan-photo.heic
for x in "" "--esa android.intent.extra.MIME_TYPES image/*,application/octet-stream"; do
  echo "== extras: $x"
  adb shell am force-stop com.android.documentsui
  adb shell am start -a android.intent.action.GET_CONTENT -c android.intent.category.OPENABLE -t 'image/*' --ez android.content.extra.SHOW_ADVANCED true $x -p com.android.documentsui; sleep 4
  tap 'content-desc="Show roots"' ; tap 'text="Android SDK built' ; sleep 2; adb shell input swipe 500 1500 500 500; sleep 2; dump | grep 'scan-photo' | cut -c1-330; tap 'text="Download"'; sleep 3; dump | grep 'text="Download"' | cut -c1-400; dump | grep -q 'text="Alarms"' && tap 'text="Download"' && sleep 3; dump | grep -q 'text="Alarms"' && { adb shell input keyevent KEYCODE_DPAD_DOWN; adb shell input keyevent KEYCODE_DPAD_DOWN; adb shell input keyevent KEYCODE_DPAD_DOWN; adb shell input keyevent KEYCODE_ENTER; sleep 3; }
  dump | grep -o 'text="[^"]\+"\|content-desc="[^"]\+"' | tr '\n' ' '; echo
  adb shell input swipe 500 1500 500 500; sleep 2
  dump | grep "scan-photo\|share.heic\|item_root\|:id/item" | cut -c1-330
done
exit 0
