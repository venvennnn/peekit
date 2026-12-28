#!/usr/bin/env bash
# Pictures and videos for the phone test. The newest ones hold the words that the test looks for.
set -euo pipefail
mkdir -p testfiles; cd testfiles
Y=$(date +%Y)
for i in $(seq 1 270); do
  m=$(printf %02d $(( (i - 1) * 12 / 270 + 1 ))); d=$(printf %02d $(( i % 27 + 1 ))); h=$(printf %02d $(( 8 + i % 13 )))
  name="IMG_${Y}${m}${d}_${h}1500_$(printf %03d "$i").jpg"
  [ $(( i % 9 )) = 0 ] && name="Screenshot_${Y}${m}${d}-${h}1500_$(printf %03d "$i").jpg"
  text="Photo $i"; [ "$i" = 200 ] && text="INVOICE total 4200"
  convert -size 1600x1200 "xc:hsl($(( i * 37 % 360 )),70%,55%)" -fill white -pointsize 130 -gravity center -annotate 0 "$text" -quality 80 "$name"
  exiftool -q -overwrite_original "-DateTimeOriginal=${Y}:${m}:${d} ${h}:15:$(printf %02d $(( i % 60 )))" "$name"
  touch -d "$Y-$m-$d $h:15" "$name"
done
for i in $(seq 1 55); do
  text="Clip $i"; [ "$i" = 40 ] && text="VOLCANO"
  ffmpeg -loglevel error -y -f lavfi -i "color=c=0x204080:s=640x360:d=3:r=15" -vf "drawtext=text='$text':fontcolor=white:fontsize=72:x=(w-tw)/2:y=(h-th)/2" -pix_fmt yuv420p "VID_$(printf %03d "$i").mp4"
done
ffmpeg -loglevel error -y -f lavfi -i "color=c=0x803020:s=640x360:r=15" -i ../testdata/jfk.wav -shortest -pix_fmt yuv420p -c:a aac jfk_speech.mp4
ls | wc -l
