# Device test media

Made for these tests with ffmpeg's own test sources; no one owns the content.

`twice-frame-2160x3840.mp4`: a 2 s, 30 fps portrait clip at twice the size of a 1080 × 1920
frame, for timing exports of clips larger than their frame.

```
ffmpeg -hide_banner -loglevel error -f lavfi -i "gradients=s=2160x3840:r=30:speed=0.02:d=2" \
  -c:v libx264 -preset veryfast -crf 30 -profile:v high -level 5.1 -pix_fmt yuv420p \
  -movflags +faststart twice-frame-2160x3840.mp4
```

`ac3-sound.mp4`: a 3 s, 440 Hz tone in AC-3, a sound format most phones have no decoder for, for
the probe's refusal of sounds it cannot play.

```
ffmpeg -hide_banner -loglevel error -f lavfi -i "sine=f=440:sample_rate=48000:d=3" -c:a ac3 -b:a 192k \
  ac3-sound.mp4
```
