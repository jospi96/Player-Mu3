#!/bin/bash
# Screenshot dall'app vera su emulatore, con una lista di prova (film open source Blender e flussi di test).
mkdir -p shots
B=https://commondatastorage.googleapis.com/gtv-videos-bucket/sample
LIST="#EXTM3U\n"
LIST+="#EXTINF:-1 group-title=\"Test\",Flusso di prova HLS\nhttps://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8\n"
LIST+="#EXTINF:-1 group-title=\"Film VOD\",Big Buck Bunny\n$B/BigBuckBunny.mp4\n"
LIST+="#EXTINF:-1 group-title=\"Film VOD\",Sintel\n$B/Sintel.mp4\n"
LIST+="#EXTINF:-1 group-title=\"Film VOD\",Tears of Steel\n$B/TearsOfSteel.mp4\n"
LIST+="#EXTINF:-1 group-title=\"Serie TV\",Corti Blender S01E01 Elephants Dream\n$B/ElephantsDream.mp4\n"
LIST+="#EXTINF:-1 group-title=\"Serie TV\",Corti Blender S01E02 Bunny\n$B/BigBuckBunny.mp4\n"
LIST+="#EXTINF:-1 group-title=\"Serie TV\",Corti Blender S02E01 Sintel\n$B/Sintel.mp4\n"
shot(){ adb exec-out screencap -p > "shots/$1.png"; }
set -x
adb install -r apk/app-debug.apk
adb shell am start -n app.m3uvod/.MainActivity --es import_name Demo --es import_text "'$LIST'"
sleep 8; shot 1_canali
python3 scripts/tap.py "Film" ; sleep 2; shot 2_film
python3 scripts/tap.py "Serie" ; sleep 2; shot 3_serie
python3 scripts/tap.py "Corti Blender" ; sleep 2; shot 4_stagioni
python3 scripts/tap.py "Elephants" ; sleep 15; shot 5_player
adb shell input keyevent KEYCODE_BACK; sleep 1
python3 scripts/tap.py "Film" ; sleep 1; python3 scripts/tap.py "Sintel"; sleep 15; shot 6_player_film
