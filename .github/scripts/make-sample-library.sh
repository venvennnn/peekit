#!/usr/bin/env bash
# A friendly library from our own drawings: 300 pictures and 56 videos. Nobody's private files.
set -euo pipefail
cd "$(dirname "$0")/../.."
S=.github/store; O=samplelibrary; mkdir -p $O; Y=$(date +%Y); T=$(mktemp -d)
bases=($S/base/*.jpg); n=${#bases[@]}
stamp() { exiftool -q -overwrite_original "-DateTimeOriginal=$2" "$1"; touch -d "$(echo "$2" | sed 's/:/-/;s/:/-/')" "$1"; }
days=$(( $(date +%-j) - 3 ))
for i in $(seq 1 288); do
  if [ $i -le 14 ]; then at="$Y:$(date -d "$Y-01-01 +$((days/2)) days" +%m:%d) 19:$(printf %02d $((i%40+5))):10"; b=$S/base/cake-0.jpg
  elif [ $i -le 24 ]; then at="$Y:$(date -d "$Y-01-01 +$((days/3)) days" +%m:%d) 17:42:$(printf %02d $((i*2)))"; b=$S/base/dog-0.jpg
  else at="$Y:$(date -d "$Y-01-01 +$(( (i*71) % days )) days" +%m:%d) $(printf %02d $((8 + i*7%14))):$(printf %02d $((i*13%60))):05"; b=${bases[$((i*17 % n))]}; fi
  f="$O/IMG_$(echo "$at" | tr -d ': ' )_$i.jpg"
  crop=$([ $((i%3)) = 0 ] && echo 750x1000 || echo 1000x750); [ $i -le 24 ] && crop=1000x900
  convert "$b" -gravity center -crop "$crop+$(( i%5*8 ))+0" +repage $([ $((i%4)) = 1 ] && echo -flop) -modulate "$((96 + i%9)),$((92 + i%17)),$((97 + i%7))" -resize 1200x1200 -quality 86 "$f"
  stamp "$f" "$at"
done
k=0
for p in "lease:Lease agreement" "costs:Screenshot move-in costs" "bank:Screenshot fixed deposit" "pasta:Tomato pasta" "paint:Painting day" "router:New router" "reel:Screenshot before you rent" "call:Flat on the third floor" "lease:Lease page 1" "costs:Costs to check" "pasta:Dinner" "paint:Living room"; do
  k=$((k+1)); at=$(date -d "-$((k*9+20)) hours" "+%Y:%m:%d %H:%M:%S"); f="$O/${p#*:}.jpg"
  if [ "${p%%:*}" = reel ]; then convert $S/video/reel.jpg -gravity center -crop 405x720+0+0 +repage -quality 92 "$f"; else cp "$S/video/${p%%:*}.jpg" "$f"; fi
  stamp "$f" "$at"
done
say() { if command -v pico2wave > /dev/null; then pico2wave -l "$1" -w "$2" "$3"; else espeak-ng -s 150 -w "$2" "$3"; fi; }
talk() { # name, voice, pictures, words
  say "$2" $T/v.wav "$4"; d=$(ffprobe -v error -show_entries format=duration -of csv=p=0 $T/v.wav); c=$(echo "$3" | wc -w)
  : > $T/list; for p in $3; do printf "file '%s'\nduration %s\n" "$PWD/$S/video/$p.jpg" "$(python3 -c "print($d/$c)")" >> $T/list; done
  printf "file '%s'\n" "$PWD/$S/video/$p.jpg" >> $T/list # The last length only counts when the picture is named again.
  ffmpeg -loglevel error -y -f concat -safe 0 -i $T/list -i $T/v.wav -vf "fps=24,scale=1280:720" -c:v libx264 -preset veryfast -crf 20 -pix_fmt yuv420p -g 24 -c:a aac -shortest "$O/$1.mp4"
}
talk "Flat visit call" en-GB "call costs call" "Hello, and thank you for showing us the flat. The living room gets the evening sun. Before we decide, can we talk about the costs? The security deposit is ninety thousand rupees, and you get it back when you move out. The monthly rent includes the parking space. That sounds good to us."
talk "Rent checklist" en-US "reel" "Three things to do before you rent. Take a photo of every room. Test every tap. And read the lease, especially the part about the deposit."
talk "Fixed deposit explained" en-GB "bank" "A fixed deposit keeps your money safe for a set time. If you open one for two lakh rupees, the interest is added every three months."
talk "Tomato pasta" en-US "pasta" "First, boil the water and add some salt. Then add garlic and fresh tomatoes to the pan. Mix the pasta with the sauce and add basil at the end."
talk "Router setup" en-US "router" "Turn off the router and wait ten seconds. Then plug it in again. When the light turns green, connect with the password on the back."
talk "Weekly standup" en-GB "standup" "Good morning everyone. The new design is ready, and the launch is planned for Friday. Please send me your notes today."
talk "Painting the wall" en-US "paint" "Cover the floor before you start. Paint the edges first, and then use the roller. Let the first coat dry for four hours."
for i in $(seq 1 49); do
  b=${bases[$((i*11 % n))]}
  ffmpeg -loglevel error -y -loop 1 -framerate 15 -t 3 -i "$b" -vf "scale=1200:1200,crop=960:540:(iw-ow)/2:(ih-oh)/2+n,format=yuv420p" -c:v libx264 -preset ultrafast -crf 24 "$O/VID_$(printf %03d $i).mp4"
  touch -d "-$((i+12)) days" "$O/VID_$(printf %03d $i).mp4"
done
h=2; for f in "Flat visit call" "Rent checklist" "Fixed deposit explained" "Tomato pasta" "Router setup" "Weekly standup" "Painting the wall"; do touch -d "-$h hours" "$O/$f.mp4"; h=$((h+7)); done
echo "$(ls $O/*.jpg | wc -l) pictures, $(ls $O/*.mp4 | wc -l) videos"
