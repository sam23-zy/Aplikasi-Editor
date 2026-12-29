# App device test media

Made for these tests with ffmpeg's own test sources; no one owns the content. The tests put
them in the phone's gallery (`Movies/FRAMEFLOW test`, `Pictures/FRAMEFLOW test`) before they run.

```
ffmpeg -hide_banner -loglevel error -f lavfi -i "mandelbrot=s=1280x720:r=30" -f lavfi -i "sine=f=440:sample_rate=48000" \
  -t 6 -c:v libx264 -preset veryfast -crf 30 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart clip-a.mp4
ffmpeg -hide_banner -loglevel error -f lavfi -i "gradients=s=1280x720:r=30:speed=0.05" -f lavfi -i "sine=f=660:sample_rate=48000" \
  -t 6 -c:v libx264 -preset veryfast -crf 30 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart clip-b.mp4
ffmpeg -hide_banner -loglevel error -f lavfi -i "mandelbrot=s=2000x1500" -frames:v 1 -q:v 4 photo.jpg
```
