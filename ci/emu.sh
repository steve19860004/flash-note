#!/bin/bash
# 一鍵閃記實測。結果寫進 emu-out/result.txt
mkdir -p emu-out; R=emu-out/result.txt; : > $R; E=tw.local.flashnote; P=0; F=0
sh_() { adb shell "$@" 2>/dev/null | tr -d '\r'; }
say() { echo "$1" | tee -a $R; }
ok_() { if [ "$2" -gt 0 ] 2>/dev/null; then P=$((P+1)); say "OK   $1"; else F=$((F+1)); say "FAIL $1"; fi; }
no_() { if [ "$2" = 0 ]; then P=$((P+1)); say "OK   $1"; else F=$((F+1)); say "FAIL $1（$2）"; fi; }
shot() { adb exec-out screencap -p > emu-out/$1.png; }
dump() { for k in 1 2 3; do adb shell uiautomator dump /sdcard/u.xml 2>&1 | grep -q dumped && break; sleep 1; done; sh_ cat /sdcard/u.xml > u.xml; }
has() { grep -c -- "$1" u.xml; }
tap() { local b=$(grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]+\"" u.xml | head -1 | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"$' | grep -oE '[0-9]+' | tr '\n' ' '); [ -z "$b" ] && { say "找不到按鈕 $1"; return 1; }; set -- $b; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
adb root >/dev/null; sleep 3; adb wait-for-device
say "Android $(sh_ getprop ro.build.version.release)"
adb install -r -g flash.apk | tail -1
adb shell appops set $E ACCESS_RESTRICTED_SETTINGS allow
adb shell am start -n $E/.MainActivity >/dev/null; sleep 5; shot main0; dump; ok_ "沒開無障礙時有引導" $(has "打開無障礙服務")
adb shell settings put secure enabled_accessibility_services $E/$E.FlashService; adb shell settings put secure accessibility_enabled 1; sleep 3
ok_ "「閃」按鈕有出現" "$(sh_ dumpsys window windows | grep -c '一鍵閃記按鈕')"
size=$(sh_ wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${size%x*}; H=${size#*x}; D=$(sh_ wm density | grep -oE '[0-9]+' | tail -1)
flash() { adb shell input tap $((W - 24*D/160)) $((H*55/100 + 24*D/160)); sleep ${1:-5}; }

say "== 1. 聊天畫面，讀文字"
adb shell am start -n $E/.DemoActivity >/dev/null; sleep 4; shot demo; flash; shot panel; dump
ok_ "面板跳出來，抓到 3 個" $(has "抓到 3 個重點"); ok_ "地址正確" $(has 'text="台中市西屯區文心路三段100號5樓"'); ok_ "電話正確" $(has 'text="0912-345-678"'); ok_ "時間是下午兩點" $(has "14:00"); no_ "沒把 14:15 發送時間當重點" $(has "14:15")
sleep 3; tap "加行事曆"; sleep 5; say "   行事曆畫面：$(sh_ dumpsys activity activities | grep -m1 topResumedActivity)"
adb shell input keyevent 4; sleep 2; adb shell input keyevent 4; sleep 2; dump
[ $(has "存起來") = 0 ] && { adb shell am start -n $E/.DemoActivity >/dev/null; sleep 4; flash; dump; }
tap "存起來"; sleep 3
say "   存檔內容：$(sh_ cat /data/data/$E/files/notes.json | head -c 600)"
ok_ "記得來自哪個 App" "$(sh_ cat /data/data/$E/files/notes.json | grep -c '"src":"\(聊天\|一鍵閃記\)"')"
ok_ "有存進去" "$(sh_ cat /data/data/$E/files/notes.json | grep -c '台中市西屯區文心路三段100號5樓')"

say "== 2. 圖片畫面，截圖辨識"
sleep 2; adb shell am force-stop com.android.calendar; adb shell am start -S -n $E/.DemoActivity --ez image true >/dev/null; sleep 5
adb shell settings put secure enabled_accessibility_services $E/$E.FlashService; sleep 4; shot demoimg; flash 9; shot panelimg; dump
ok_ "圖片裡的取件碼" $(has "7K29-4418"); ok_ "圖片裡的地址（允許錯一個字）" $(has "台中市西屯區.*路88號"); no_ "沒把手機時鐘當重點" $(has "先當"); ok_ "圖片裡的電話" $(has "04-2345-6789"); ok_ "圖片裡的期限" $(has "23:59")
tap "釘在通知列"; sleep 2; ok_ "取件碼釘在通知列" "$(sh_ dumpsys notification --noredact | grep -c '7K29-4418')"
adb shell cmd statusbar expand-notifications; sleep 2; shot pin; adb shell cmd statusbar collapse; sleep 1; dump; tap "存起來"; sleep 2

say "== 3. 選取文字、分享、下拉磁貼"
adb shell "am start -a android.intent.action.PROCESS_TEXT -t text/plain -n $E/.PanelActivity --es android.intent.extra.PROCESS_TEXT '下週五 10-12點 高雄市左營區博愛二路777號'" >/dev/null; sleep 4; shot select; dump
ok_ "選取文字抓到地址" $(has "高雄市左營區博愛二路777號"); ok_ "一段時間有提醒" $(has "先用開始的時間"); ok_ "有整段文字的任意門" $(has "整段文字")
adb shell input keyevent 4; sleep 1
adb shell cmd statusbar add-tile $E/.FlashTile; adb shell am start -n $E/.DemoActivity >/dev/null; sleep 4; adb shell cmd statusbar click-tile $E/.FlashTile; sleep 6; dump; ok_ "下拉磁貼也能抓" $(has "個重點")
adb shell input keyevent 4; sleep 2
adb shell am start -n $E/.MainActivity >/dev/null; sleep 4; shot main; dump; ok_ "清單看得到紀錄" $(has "台中市西屯區文心路三段100號5樓")
adb shell cmd uimode night yes; sleep 4; shot dark; adb shell am start -n $E/.DemoActivity >/dev/null; sleep 4; flash; shot paneldark; adb shell cmd uimode night no

say "== 4. 隱私與穩定"
no_ "沒有網路權限" "$(sh_ dumpsys package $E | grep -c 'android.permission.INTERNET')"
sleep 40; no_ "沒有當掉" "$(sh_ logcat -d -b crash | grep -c "Process: $E")"
sh_ logcat -d -b crash | head -20 >> $R
say "黑盒子："; sh_ cat /data/data/$E/files/blackbox.log | cut -f3 | tail -8 | tee -a $R
say "結果：$P 過、$F 沒過"; [ $F = 0 ]
