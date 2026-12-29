# Device test media

Made for these tests with ffmpeg's own test sources; no one owns the content.

`twice-frame-2160x3840.mp4`: a 2 s, 30 fps portrait clip at twice the size of a 1080 × 1920
frame, for timing exports of clips larger than their frame.

```
ffmpeg -hide_banner -loglevel error -f lavfi -i "gradients=s=2160x3840:r=30:speed=0.02:d=2" \
  -c:v libx264 -preset veryfast -crf 30 -profile:v high -level 5.1 -pix_fmt yuv420p \
  -movflags +faststart twice-frame-2160x3840.mp4
```
