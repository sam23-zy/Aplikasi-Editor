# FRAMEFLOW Studio — product brief

The owner's original brief, verbatim. Every phase design argues from it.

```text
PROJECT: FRAMEFLOW STUDIO

Build a Premium All-in-One Video & Photo Editing Android Application

You are a senior Android engineer, professional UI/UX designer, multimedia processing engineer, and software architect.

Your task is to build a fully functional, premium-quality Android editing application called FRAMEFLOW Studio.

Package Name: "com.frameflow.studio"

App Type: Video Editor, Photo Editor, AI Editing Studio, Media Creator.

Platform: Android.

The goal is to create an advanced editing application comparable to major editing applications available on Google Play Store.

IMPORTANT:

- This must be a real, working application, not just a UI prototype.
- Do not create buttons that do nothing.
- Do not use fake editing progress or simulated export results.
- Every implemented feature must have functional logic.
- Maintain clean, modular, scalable architecture.
- Prioritize performance, stability, and smooth editing.
- Do not copy another application's interface. Create an original professional design.
- If a feature requires an external API or AI model, implement the integration architecture and clearly handle unavailable services.
- Never pretend an AI feature works when its model or API is not connected.

1. APPLICATION DESIGN & EXPERIENCE

Create a premium, modern, professional editing interface.

Design direction:

- Dark professional interface.
- Elegant charcoal and near-black backgrounds.
- Subtle accent colors.
- Clean typography.
- Modern icons.
- Smooth animations and transitions.
- Rounded panels and professional controls.
- Minimal clutter.
- Responsive layouts for different Android screen sizes.

The application must feel like a real professional editing product.

Main bottom navigation:

1. Home
2. Projects
3. AI Studio
4. Templates
5. Settings

2. HOME DASHBOARD

Create a professional home screen containing:

- New Video Project.
- New Photo Project.
- Auto Edit.
- AI Video Tools.
- AI Photo Tools.
- Templates.
- Recent Projects.
- Drafts.
- Quick Tools.
- Import Media.

Allow users to select videos and images directly from their device.

Support multiple media selections.

Display recent projects with thumbnails, project names, and editing dates.

3. PROFESSIONAL VIDEO EDITOR

Build a complete multitrack video editing workspace.

Timeline System

- Multi-layer timeline.
- Multiple video tracks.
- Multiple audio tracks.
- Image and overlay tracks.
- Text tracks.
- Drag and drop clips.
- Trim clips.
- Split clips.
- Crop clips.
- Duplicate clips.
- Delete clips.
- Reorder clips.
- Move clips.
- Adjust clip duration.
- Timeline zoom.
- Frame-by-frame navigation.
- Undo and redo.
- Snap and magnetic timeline.
- Precise time positioning.

Video Editing

- Video trimming.
- Video splitting.
- Speed adjustment.
- Slow motion.
- Fast motion.
- Reverse playback.
- Freeze frame.
- Video stabilization where supported.
- Video cropping.
- Rotation.
- Flip horizontal and vertical.
- Aspect ratio adjustment.
- Picture-in-picture.
- Chroma key / green screen.
- Masking.
- Opacity.
- Blend modes.
- Keyframe animation.
- Position and scale animation.
- Custom transitions.
- Video overlays.

Audio Editing

- Import music.
- Extract audio from video.
- Voice recording.
- Audio trimming.
- Audio splitting.
- Volume adjustment.
- Fade in and fade out.
- Audio synchronization.
- Voice enhancement where supported.
- Noise reduction where supported.
- Audio waveform visualization.
- Multiple audio layers.
- Sound effects library.

Text & Subtitles

- Add text.
- Custom fonts.
- Text colors.
- Text outlines.
- Shadows.
- Backgrounds.
- Text animation.
- Subtitle editor.
- Automatic subtitle generation through speech recognition.
- Manual subtitle synchronization.
- Import SRT files.
- Export subtitles.

Effects & Transitions

- Professional transitions.
- Blur effects.
- Motion blur.
- Glow.
- Glitch.
- VHS.
- Film effects.
- Retro effects.
- Cinematic effects.
- Light leaks.
- Color effects.
- Distortion effects.
- Animated overlays.

Color Grading

- Brightness.
- Contrast.
- Saturation.
- Exposure.
- Temperature.
- Tint.
- Highlights.
- Shadows.
- Whites.
- Blacks.
- Sharpness.
- Vignette.
- HSL adjustments.
- Curves where supported.
- LUT import and application.
- Save custom presets.

4. AUTOMATIC VIDEO EDITING

This is one of the application's most important features.

Users should be able to simply select multiple videos and photos, then let the application automatically create an edited video.

Auto Edit workflow:

1. User selects media.
2. Application analyzes media metadata and available content.
3. User chooses an editing style.
4. Application creates an automatic editing sequence.
5. Application applies transitions, timing, music, and basic visual adjustments.
6. User previews the result.
7. User can manually modify everything.
8. User exports the finished video.

Auto Edit styles:

- Cinematic.
- Travel.
- Gaming.
- Lifestyle.
- Birthday.
- Memories.
- Social Media.
- Professional.
- Fast Montage.
- Minimal.
- Music Sync.

Include adjustable video duration, music selection, aspect ratio, transition style, and editing intensity.

The automatic editor must generate an actual editable project timeline.

5. PROFESSIONAL PHOTO EDITOR

Create a dedicated photo editing workspace.

Features:

- Crop and rotate.
- Resize.
- Perspective correction.
- Brightness.
- Contrast.
- Exposure.
- Saturation.
- Temperature.
- Tint.
- Highlights and shadows.
- HSL.
- Curves.
- Sharpening.
- Blur.
- Vignette.
- Noise reduction where supported.
- Background blur.
- Filters.
- LUT support.
- Healing and object removal where AI support is available.
- Background removal.
- Background replacement.
- Image layers.
- Text and stickers.
- Frames and borders.
- Collage maker.
- Before and after comparison.
- Non-destructive editing.

Support high-resolution images and preserve original files.

6. AI STUDIO

Create a dedicated AI workspace.

AI features:

- AI Background Remover.
- AI Image Enhancement.
- AI Upscaling.
- AI Object Removal.
- AI Background Replacement.
- AI Portrait Enhancement.
- AI Image Generation.
- AI Photo to Video.
- AI Video Generation.
- AI Captions.
- AI Speech to Text.
- AI Voiceover.
- AI Music Generation.
- AI Smart Crop.
- AI Scene Detection.
- AI Auto Edit.

Important technical requirements:

AI tools must use real connected AI models or APIs.

Provide a clean service architecture for AI providers, API configuration, loading states, errors, and usage limits.

Do not implement fake AI processing.

Features without a connected model should be clearly marked as unavailable or requiring API configuration.

7. TEMPLATES & CREATIVE ASSETS

Create a template library with categories:

- Trending.
- Cinematic.
- Gaming.
- Travel.
- Social Media.
- Business.
- Photography.
- Birthday.
- Slideshow.
- Intro and Outro.

Provide:

- Preview templates.
- Apply templates.
- Replace media.
- Edit text.
- Change music.
- Adjust duration.
- Save customized templates.

Also provide:

- Stickers.
- Shapes.
- Backgrounds.
- Fonts.
- Music.
- Sound effects.
- Overlays.
- Transitions.
- Filters.
- LUT presets.

Design the asset system to support downloadable content packs.

8. EXPORT CENTER

Create a professional export interface.

Video export:

- 480p.
- 720p.
- 1080p.
- 1440p.
- 4K where device and encoder support it.

Frame rates:

- 24 FPS.
- 25 FPS.
- 30 FPS.
- 50 FPS.
- 60 FPS.
- Higher frame rates only when supported.

Additional settings:

- Bitrate adjustment.
- Codec selection.
- H.264.
- H.265/HEVC where supported.
- MP4 export.
- MOV export where supported.
- Audio quality.
- Resolution selection.
- Frame rate selection.
- Estimated file size.
- Export progress.
- Cancel export.
- Background export where supported.

Photo export:

- JPEG.
- PNG.
- WebP.
- Quality adjustment.
- Resolution selection.

Save exported files to the device gallery and provide sharing functionality.

9. PROJECT MANAGEMENT

Implement:

- Automatic project saving.
- Draft management.
- Rename projects.
- Duplicate projects.
- Delete projects.
- Project thumbnails.
- Project recovery.
- Editing history.
- Autosave.
- Project backup and restore.
- Import and export project files where supported.

Prevent accidental project data loss.

10. SETTINGS

Include:

- Theme settings.
- Language selection.
- Export preferences.
- Default video resolution.
- Default frame rate.
- Storage management.
- Cache management.
- Clear temporary files.
- Hardware acceleration settings where supported.
- Notification preferences.
- Privacy settings.
- About application.
- Help and support.

11. TECHNICAL ARCHITECTURE

Build the application using a modern Android architecture.

Preferred technologies:

- Kotlin.
- Jetpack Compose.
- Material 3.
- MVVM or Clean Architecture.
- Coroutines and Flow.
- Room Database.
- DataStore.
- Android Media3.
- MediaCodec.
- MediaExtractor.
- MediaMuxer.
- OpenGL ES or Vulkan where appropriate.
- GPU-based image processing where supported.
- WorkManager for suitable background tasks.

Use appropriate multimedia processing libraries when necessary.

Design the media engine as a modular component that can be extended.

Important:

- Avoid decoding entire videos into memory.
- Use proxy media or optimized previews for large projects where appropriate.
- Optimize rendering performance.
- Handle low-memory devices.
- Handle different Android versions.
- Use Android Storage Access Framework and modern media permissions.
- Preserve media quality.
- Implement proper resource cleanup.
- Handle export failures gracefully.
- Support hardware and software encoding fallbacks.

12. PERFORMANCE & STABILITY

The application must:

- Open quickly.
- Have smooth navigation.
- Handle large video files.
- Handle multiple images and videos.
- Avoid memory leaks.
- Avoid unnecessary background processing.
- Recover from interrupted editing sessions.
- Display meaningful error messages.
- Support different device capabilities.

Do not promise 4K, high FPS, or advanced GPU features on hardware that does not support them.

13. UI/UX DETAILS

Every editing tool must have:

- A clear icon.
- A proper label.
- A functional interaction.
- Appropriate adjustment controls.
- Preview updates.
- Reset functionality where applicable.

The video editor should have:

- Large central preview.
- Timeline underneath.
- Editing toolbar.
- Properties panel.
- Play/pause controls.
- Undo/redo buttons.
- Full-screen preview.

The photo editor should have:

- Large image preview.
- Bottom editing toolbar.
- Adjustment sliders.
- Filter previews.
- Before/after comparison.

Keep the interface professional, clean, and easy to understand.

14. DEVELOPMENT RULES

Develop this project systematically.

PHASE 1:
Create the complete application architecture, navigation, design system, home screen, media picker, and project management.

PHASE 2:
Implement the core video editing engine, timeline, trimming, splitting, playback, and basic editing tools.

PHASE 3:
Implement photo editing, filters, image adjustments, layers, and export.

PHASE 4:
Implement audio editing, text, subtitles, transitions, and advanced editing tools.

PHASE 5:
Implement Auto Edit and the template system.

PHASE 6:
Integrate real AI services and advanced AI editing features.

PHASE 7:
Optimize performance, test compatibility, fix bugs, and prepare the application for Google Play Store release.

Do not attempt to implement everything as fake placeholder functionality in one pass.

Build each feature properly, test it, and integrate it into the existing architecture.

Before finishing each phase:

- Check compilation.
- Fix build errors.
- Test navigation.
- Test actual media processing.
- Verify that existing features continue working.
- Check memory and performance.

FINAL OBJECTIVE

Deliver a polished, professional Android application that can compete with established video and photo editing applications.

The application should be useful for beginners, content creators, photographers, gamers, and professional editors.

Focus on three priorities:

1. Professional user experience.
2. Powerful and genuinely functional editing tools.
3. High performance and reliable media processing.

Do not sacrifice functionality for visual appearance.

Build FRAMEFLOW Studio as a real, scalable editing product, not a demonstration application.
```
