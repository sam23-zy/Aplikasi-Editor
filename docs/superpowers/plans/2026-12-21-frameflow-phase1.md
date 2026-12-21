# FRAMEFLOW Studio Phase 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship the Phase 1 foundation of FRAMEFLOW Studio: multi-module Android app with design
system, five-tab navigation, Home, custom gallery, crash-proof project management, honest AI
Studio/Templates, Settings, and CI that publishes a preview APK per push.

**Architecture:** Kotlin + Jetpack Compose, MVVM/UDF, Hilt. Pure-Kotlin `core:model` holds the
project document; `core:data` persists it (Room index + atomic JSON files + snapshots) and runs
autosave sessions; `core:media` wraps MediaStore, probing, thumbnails and Media3 preview;
`feature:*` modules hold screens; `app` wires navigation.

**Tech Stack:** AGP 9.5.3 (built-in Kotlin), Gradle 9.9.4, Kotlin 2.5.0, KSP 2.3.16, Hilt 2.61,
Compose BOM 2026.12.00, Material3 1.5.0, Navigation 2.10.2, Lifecycle 2.11.1, Activity 1.13.1,
Core 1.20.0, AppCompat 1.8.0, Room 2.8.5, DataStore 1.3.0, Media3 1.11.1, Coil 3.7.0,
kotlinx-serialization 1.13.0, coroutines 1.11.0, JUnit 4.13.2, Robolectric 4.18.1, Turbine 1.2.1.

**Spec:** `docs/superpowers/specs/2026-12-21-frameflow-phase1-design.md`

## Global Constraints

- Package / applicationId `com.frameflow.studio`; preview builds add suffix `.preview`.
- minSdk 26, targetSdk 36, compileSdk 37; Java/Kotlin target 17.
- No control may do nothing: unbuilt features are dimmed, tagged "Soon", and say which phase brings them.
- Original media is never written, moved or copied; projects store URIs + metadata only.
- All times are `Long` microseconds (`…Us`); UI formats them.
- Every project change is persisted automatically (300 ms debounce; editor state 1 s); flush on `ON_STOP` and on close.
- Colours: near-black canvas, neutral surfaces, hairlines, one accent for state only; light theme available, dark default.
- UI languages: English (default), Bahasa Melayu (`ms`), Bahasa Indonesia (`in`).
- Gallery: tabs Video · Photo · Album; ordered multi-select (max 100); durations; partial-access aware; Photo Picker fallback.
- AI status rule: not built → In development; built + provider missing → Requires API; else Available.
- CI publishes the preview APK as a GitHub pre-release asset (no zip); keeps newest 30.

## Review Focus

- A crash mid-save leaves a truncated `project.json` → project still opens from backup/snapshot and the user is told it was recovered (Task 5).
- One selected item cannot be probed (corrupt, cloud-only, permission lost) → the project is created from the rest and the user sees how many were skipped; if none succeed, no project is created (Task 9).
- Portrait phone video stored as 1920×1080 with rotation 90 → AUTO canvas becomes 9:16 and thumbnails/preview are upright (Task 3).
- A referenced file is deleted or its permission revoked → the project opens, the clip is flagged offline, preview skips it instead of failing (Tasks 8, 12).
- The user removes every clip → workspace shows an empty state and the player is not given an empty composition (Tasks 8, 12).

---

### Task 1: Build foundation and empty app

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle wrapper (9.9.4), `.gitignore`
- Create: `build-logic/settings.gradle.kts`, `build-logic/convention/build.gradle.kts`, convention plugins `AndroidApplicationConventionPlugin`, `AndroidLibraryConventionPlugin`, `AndroidComposeConventionPlugin`, `AndroidFeatureConventionPlugin`, `HiltConventionPlugin`, `AndroidRoomConventionPlugin`, `JvmLibraryConventionPlugin`, shared `KotlinAndroid.kt`
- Create: every module directory with a `build.gradle.kts` (`core/{model,common,designsystem,ui,database,datastore,data,media}`, `feature/{home,gallery,projects,editor,aistudio,templates,settings}`)
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `FrameflowApplication`, `MainActivity`, `app/preview.keystore`, `app/proguard-rules.pro`

**Interfaces:**
- Produces plugin ids: `frameflow.android.application`, `frameflow.android.library`, `frameflow.android.compose`, `frameflow.android.feature`, `frameflow.hilt`, `frameflow.android.room`, `frameflow.jvm.library`.
- Produces build types `debug`, `release`, `preview` (initWith release, `.preview` suffix, app label "FRAMEFLOW Preview", signed with `app/preview.keystore`, alias `preview`, passwords `frameflow-preview`).
- `versionCode` from Gradle property `frameflow.versionCode` (default 1); `versionName` `0.1.0`.

- [ ] **Step 1:** Write the build files and an `ExampleTest` in `core/model` asserting `1 + 1 == 2` (proves the JVM test pipeline).
- [ ] **Step 2:** Run `./gradlew :core:model:test :app:assembleDebug :app:assemblePreview` — expect BUILD SUCCESSFUL and `app/build/outputs/apk/preview/app-preview.apk`.
- [ ] **Step 3:** Run `$ANDROID_HOME/build-tools/37.0.0/apksigner verify --print-certs` on the preview APK — expect signer CN=FRAMEFLOW Preview.
- [ ] **Step 4:** Commit `build: multi-module foundation`.

### Task 2: CI workflow publishing preview APKs

**Files:**
- Create: `.github/workflows/android.yml`

**Interfaces:**
- Consumes: Task 1 build types and `frameflow.versionCode`.
- Produces: on every push/PR: `./gradlew testDebugUnitTest assemblePreview -Pframeflow.versionCode=$GITHUB_RUN_NUMBER`; on push only: `gh release create preview-build-<run> FRAMEFLOW-Studio-0.1.0-build<run>.apk --prerelease --target $GITHUB_SHA`, then prune preview releases beyond 30 (`gh release delete <tag> --cleanup-tag -y`). Permissions `contents: write`. JDK 21 Temurin, `gradle/actions/setup-gradle`.

- [ ] **Step 1:** Write the workflow; validate YAML with `python3 -c "import yaml,sys; yaml.safe_load(open('.github/workflows/android.yml'))"` — expect no error.
- [ ] **Step 2:** Commit `ci: build and publish preview APK`.

### Task 3: Core model and common utilities

**Files:**
- Create in `core/model/src/main/kotlin/com/frameflow/studio/core/model/`: `ProjectType.kt`, `MediaAsset.kt`, `Canvas.kt` (`AspectRatio`, `ResolutionPreset`, `Canvas`), `Timeline.kt` (`Timeline`, `Track`, `TrackKind`, `Clip`), `EditorState.kt`, `ProjectDocument.kt`, `ProjectSummary.kt` (+ `ProjectSort`, `ProjectFilter`), `AppSettings.kt` (`ThemeMode`, `AspectChoice`, `AppSettings`), `ai/AiFeature.kt`, `TimeFormat.kt`, `DocumentOps.kt`
- Create in `core/common/src/main/kotlin/com/frameflow/studio/core/common/`: `Clock.kt`, `IdGenerator.kt`, `Dispatchers.kt`
- Test: `core/model/src/test/kotlin/.../TimelineTest.kt`, `DocumentOpsTest.kt`, `TimeFormatTest.kt`, `CanvasRulesTest.kt`, `AiStatusTest.kt`, `ProjectDocumentJsonTest.kt`

**Interfaces:**
- `data class MediaAsset(id, uri, kind: MediaKind, displayName, mimeType: String?, durationUs: Long, width: Int, height: Int, rotationDegrees: Int, frameRate: Float?, hasAudio: Boolean, sizeBytes: Long, dateTakenMillis: Long?, importedAtMillis: Long)` with `displayWidth`/`displayHeight` (rotation applied).
- `data class Clip(id, assetId, startUs, sourceStartUs, sourceEndUs, speed = 1f, volume = 1f)`; `durationUs`, `endUs`.
- `data class Track(id, kind: TrackKind, clips, muted, locked, hidden)`; `data class Timeline(tracks)` with `mainTrack`, `durationUs`.
- `data class ProjectDocument(schemaVersion = 1, id, name, type, canvas, assets, timeline, editorState, createdAtMillis, updatedAtMillis)`; `ProjectDocument.json` (lenient `Json`, `ignoreUnknownKeys`, `encodeDefaults`).
- `object CanvasRules { fun resolveAspect(choice: AspectChoice, assets: List<MediaAsset>): AspectRatio }` — AUTO uses first visual asset's display orientation (portrait→9:16, landscape→16:9, square→1:1); empty → 9:16.
- `DocumentOps`: `ProjectDocument.appendAssets(assets, photoDurationUs, ids: IdGenerator, now)`, `removeClip(clipId, now)`, `relinkAsset(assetId, replacement: MediaAsset, now)` (keeps id; clamps clip source ranges to new duration), `renamed(name, now)`, `withEditorState(state)`; main track always contiguous from 0.
- `object TimeFormat { fun duration(us: Long): String /* m:ss or h:mm:ss */; fun timecode(us: Long, fps: Int): String /* mm:ss:ff */ }`.
- `enum class AiFeatureId(category, requirement, targetPhase)`, `enum class AiFeatureStatus { AVAILABLE, IN_DEVELOPMENT, REQUIRES_API }`, `fun resolveAiStatus(implemented: Boolean, requirement: AiRequirement, providerConfigured: Boolean): AiFeatureStatus`.
- `interface Clock { fun nowMillis(): Long }`, `interface IdGenerator { fun newId(): String }`, qualifiers `@IoDispatcher`, `@DefaultDispatcher`, `@ApplicationScope`.

- [ ] **Step 1:** Write failing tests, including:
  - `appendAssets` with video(5 s) + image → clips at 0 and 5 000 000, image clip 3 000 000 long.
  - `removeClip` of the middle clip shifts the next clip to the removed clip's start.
  - `relinkAsset` with a shorter replacement clamps `sourceEndUs` to the new duration.
  - `CanvasRules.resolveAspect(AUTO, [1920×1080 rotation 90])` == `AspectRatio(9, 16)` (Review Focus).
  - `TimeFormat.duration(65_000_000) == "1:05"`, `duration(3_725_000_000) == "1:02:05"`, `timecode(1_500_000, 30) == "00:01:15"`.
  - `resolveAiStatus(false, CLOUD_API, false) == IN_DEVELOPMENT`; `(true, CLOUD_API, false) == REQUIRES_API`; `(true, ON_DEVICE, false) == AVAILABLE`.
  - JSON round trip equals original; JSON with an unknown field decodes.
- [ ] **Step 2:** `./gradlew :core:model:test` — expect compilation FAIL.
- [ ] **Step 3:** Implement the interfaces above.
- [ ] **Step 4:** `./gradlew :core:model:test :core:common:build` — expect PASS.
- [ ] **Step 5:** Commit `feat(model): project document, timeline rules, formatting`.

### Task 4: Design system

**Files:**
- Create in `core/designsystem/src/main/kotlin/com/frameflow/studio/core/designsystem/`: `theme/Color.kt`, `theme/Type.kt`, `theme/Shape.kt`, `theme/Spacing.kt`, `theme/Theme.kt`, `icon/FfIcons.kt`, `component/` (`FfButton`, `FfIconButton`, `FfTopBar`, `FfBottomBar`, `FfListRow`, `FfSectionHeader`, `FfDivider`, `FfChip`, `FfTabs`, `FfTag`, `FfSearchField`, `FfEmptyState`, `FfDialogs`, `FfSheet`, `FfProgress`)
- Create: `core/designsystem/src/main/res/font/` (Geist Regular/Medium/SemiBold, Geist Mono Medium), `res/drawable/ff_ic_*.xml` (Material Symbols, weight 300)
- Test: `core/designsystem/src/test/kotlin/.../ComponentsTest.kt` (Robolectric)

**Interfaces:**
- `@Composable fun FrameflowTheme(themeMode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit)`; `FrameflowTheme.colors` (extended: `canvas`, `surface1..3`, `hairline`, `textPrimary/Secondary/Tertiary`, `accent`, `onAccent`, `danger`), `FrameflowTheme.spacing`, typography with `timecode` style (Geist Mono, tabular).
- Accent `#E8B14A` (dark) — the only saturated colour besides `danger` `#E5484D`.
- `FfBottomBar(items: List<FfNavItem>, selected: Int, onSelect: (Int) -> Unit)`.
- `FfTag(text, style: FfTagStyle { Neutral, Accent, Outline, Muted })`.

- [ ] **Step 1:** Write failing Robolectric tests: `FfButton` click invokes callback; disabled `FfButton` does not; `FfBottomBar` marks selected item `selected=true` in semantics.
- [ ] **Step 2:** `./gradlew :core:designsystem:testDebugUnitTest` — expect FAIL.
- [ ] **Step 3:** Implement theme, icons and components.
- [ ] **Step 4:** Run again — expect PASS.
- [ ] **Step 5:** Commit `feat(designsystem): minimal dark theme, type, icons, components`.

### Task 5: Project document store (atomic files, backup, snapshots)

**Files:**
- Create: `core/data/src/main/kotlin/com/frameflow/studio/core/data/project/AtomicFileWriter.kt`, `ProjectDocumentStore.kt`
- Test: `core/data/src/test/kotlin/.../ProjectDocumentStoreTest.kt`

**Interfaces:**
- `class ProjectDocumentStore(rootDir: File, json: Json)`: `fun projectDir(id): File`, `fun thumbnailFile(id): File`, `fun write(doc: ProjectDocument)`, `fun read(id): DocumentReadResult`, `fun snapshot(doc, reason: String, now: Long)`, `fun listSnapshots(id): List<SnapshotInfo>` (newest first, max 20 kept), `fun readSnapshot(id, fileName): ProjectDocument`, `fun copyProject(fromId, toId)`, `fun delete(id)`, `fun sizeBytes(): Long`.
- `sealed interface DocumentReadResult { Ok(doc); Recovered(doc, source: RecoverySource); Missing; Unreadable }`, `enum RecoverySource { BACKUP, SNAPSHOT }`.

- [ ] **Step 1:** Failing tests: write/read round trip; truncated `project.json` with valid backup → `Recovered(BACKUP)` (Review Focus); both broken but a snapshot exists → `Recovered(SNAPSHOT)`; nothing readable → `Unreadable`; 25 snapshots → 20 kept, newest first.
- [ ] **Step 2:** `./gradlew :core:data:testDebugUnitTest --tests '*ProjectDocumentStoreTest*'` — expect FAIL.
- [ ] **Step 3:** Implement (temp file → `fd.sync()` → rename; previous file moved to `project.json.bak`).
- [ ] **Step 4:** Run — expect PASS.
- [ ] **Step 5:** Commit `feat(data): atomic project document store with recovery`.

### Task 6: Database and preferences

**Files:**
- Create: `core/database/.../FrameflowDatabase.kt`, `ProjectEntity.kt`, `ProjectDao.kt`, `di/DatabaseModule.kt`; schema dir `core/database/schemas`
- Create: `core/datastore/.../SettingsDataSource.kt`, `SessionDataSource.kt`, `di/DataStoreModule.kt`
- Test: `core/database/src/test/.../ProjectDaoTest.kt` (Robolectric, in-memory), `core/datastore/src/test/.../SettingsDataSourceTest.kt`, `SessionDataSourceTest.kt`

**Interfaces:**
- `ProjectEntity(id, name, type, createdAt, updatedAt, lastOpenedAt, durationUs, aspectWidth, aspectHeight, clipCount, thumbnailPath, exportedAt, deletedAt)`.
- `ProjectDao`: `observeActive(): Flow<List<ProjectEntity>>`, `observeDeleted()`, `observe(id)`, `get(id)`, `upsert(e)`, `rename(id, name, at)`, `markOpened(id, at)`, `moveToTrash(id, at)`, `restore(id)`, `delete(id)`, `getDeletedBefore(cutoff)`.
- `SettingsDataSource.settings: Flow<AppSettings>`; setters `setTheme`, `setDefaultResolution`, `setDefaultFrameRate`, `setDefaultAspect`, `setPhotoDurationMs`.
- `SessionDataSource.activeEditorProjectId: Flow<String?>`, `suspend fun setActiveEditorProjectId(id: String?)`.

- [ ] **Step 1:** Failing tests: trashed project leaves `observeActive` and appears in `observeDeleted`; `getDeletedBefore` returns only older entries; settings defaults are DARK/1080p/30 fps/AUTO/3000 ms and persist across a new data source on the same file; session id round trips and clears.
- [ ] **Step 2:** Run module tests — expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run — expect PASS.
- [ ] **Step 5:** Commit `feat(data): room project index and datastore preferences`.

### Task 7: Project repository, autosave session, session tracker

**Files:**
- Create in `core/data/.../`: `project/ProjectRepository.kt` (interface), `project/DefaultProjectRepository.kt`, `project/ProjectSession.kt`, `project/ProjectFileCodec.kt` (`.ffproj`), `session/SessionTracker.kt`, `settings/SettingsRepository.kt`, `storage/StorageRepository.kt`, `ai/AiCatalogRepository.kt`, `di/DataModule.kt`
- Test: `DefaultProjectRepositoryTest.kt` (Robolectric), `ProjectSessionTest.kt`, `SessionTrackerTest.kt`, `ProjectFileCodecTest.kt`, `StorageRepositoryTest.kt`

**Interfaces:**
- `ProjectRepository`: `observeProjects(): Flow<List<ProjectSummary>>`, `observeTrash()`, `observeSummary(id)`, `suspend createProject(type, assets, settings: AppSettings): String`, `rename`, `duplicate(id): String`, `moveToTrash`, `restoreFromTrash`, `deletePermanently`, `emptyTrash`, `purgeTrash(olderThanMillis = 30 days)`, `openSession(id, scope): ProjectSession`, `markOpened`, `history(id): List<SnapshotInfo>`, `exportTo(id, out: OutputStream)`, `importFrom(input: InputStream): String`, `setThumbnail(id, file)`.
- `class ProjectSession`: `document: StateFlow<ProjectDocument>`, `saveState: StateFlow<SaveState>` (`Saved`, `Pending`, `Saving`, `Failed`), `recovered: RecoverySource?`, `fun edit(structural: Boolean = true, transform: (ProjectDocument) -> ProjectDocument)`, `fun updateEditorState(transform: (EditorState) -> EditorState)`, `suspend fun flush()`, `suspend fun restoreSnapshot(fileName)`, `fun close()`.
- `SessionTracker`: `pendingResume: StateFlow<String?>`, `suspend onEditorOpened(id)`, `suspend onEditorClosed()`, `suspend dismissResume()`.
- `StorageRepository.usage(): StorageUsage(projectBytes, thumbnailCacheBytes, tempBytes)`, `clearThumbnailCache()`, `clearTemporaryFiles()`.
- `AiCatalogRepository.features: Flow<List<AiFeatureState>>` (`AiFeatureState(id, status)`; Phase 1: no implemented features, no providers).

- [ ] **Step 1:** Failing tests: create → summary listed with clip count/duration and a JSON file; rename updates both Room and document; duplicate creates "Name (copy)" with new id and same clips; trash/restore/purge (31-day-old purged, 29-day kept); session: three edits within 300 ms → one write; `flush()` writes immediately; editor-state-only change writes after 1 s and adds no snapshot; tracker: id left set from a previous run → `pendingResume` = id, `onEditorOpened` clears it; `.ffproj` round trip; export of a project with name `a/b:c` produces filename `a_b_c.ffproj`.
- [ ] **Step 2:** Run — expect FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run — expect PASS.
- [ ] **Step 5:** Commit `feat(data): project repository, autosave sessions, resume tracking`.

### Task 8: Media engine

**Files:**
- Create in `core/media/.../`: `store/MediaStoreSource.kt` (`DeviceMedia`, `DeviceAlbum`, `MediaQuery`), `store/CursorMapping.kt`, `probe/MediaProbe.kt`, `probe/MediaAccess.kt`, `thumbnail/ThumbnailRequest.kt`, `thumbnail/ThumbnailFetcher.kt`, `thumbnail/ProjectThumbnailGenerator.kt`, `preview/CompositionFactory.kt`, `preview/ProjectPreviewPlayer.kt`, `di/MediaModule.kt`
- Test: `CursorMappingTest.kt` (Robolectric `MatrixCursor`), `CompositionFactoryTest.kt`

**Interfaces:**
- `DeviceMedia(id: Long, uri: String, kind: MediaKind, displayName, mimeType, durationMs, width, height, orientation, sizeBytes, dateTakenMillis, bucketId, bucketName)`; `DeviceAlbum(id: String?, name, coverUri, coverKind, count)` (`id == null` = All media).
- `MediaStoreSource`: `suspend fun query(kinds: Set<MediaKind>, bucketId: String?): List<DeviceMedia>`, `suspend fun albums(kinds): List<DeviceAlbum>`, `fun changes(): Flow<Unit>`.
- `MediaProbe.probe(uri: String, hint: DeviceMedia?): Result<MediaAsset>`; `MediaAccess.isReadable(uri): Boolean`.
- `ThumbnailRequest(uri: String, kind: MediaKind, sizePx: Int)`; `ThumbnailFetcher.Factory` registered in the app's Coil `ImageLoader`.
- `ProjectThumbnailGenerator.generate(asset: MediaAsset, target: File): Boolean`.
- `CompositionFactory.build(doc: ProjectDocument, offlineAssetIds: Set<String>): Composition?` (null when nothing playable).
- `ProjectPreviewPlayer(context)`: `state: StateFlow<PreviewState(isPlaying, positionUs, durationUs, ready)>`, `setComposition(c, startUs)`, `play()`, `pause()`, `seekTo(us)`, `release()`, `player: Player`.

- [ ] **Step 1:** Failing tests: cursor row with video MIME + 90° orientation maps to `MediaKind.VIDEO` and `orientation = 90`; null bucket name maps to "Unknown"; composition skips offline asset (Review Focus); doc with no clips → `null` (Review Focus); image clip gets its clip duration.
- [ ] **Step 2:** Run — expect FAIL.
- [ ] **Step 3:** Implement (API 29+ `loadThumbnail`, legacy thumbnails below; `MediaExtractor` for frame rate/audio; `ExifInterface` for image rotation; `CompositionPlayer` + `media3-ui-compose` surface).
- [ ] **Step 4:** Run — expect PASS.
- [ ] **Step 5:** Commit `feat(media): mediastore source, probing, thumbnails, preview composition`.

### Task 9: Import use case

**Files:**
- Create: `core/data/.../importing/ImportMediaUseCase.kt`
- Test: `ImportMediaUseCaseTest.kt`

**Interfaces:**
- `ImportMediaUseCase`: `suspend fun createProject(type: ProjectType, items: List<ImportItem>, onProgress: (done: Int, total: Int) -> Unit): ImportResult`, `suspend fun addToProject(session: ProjectSession, items, onProgress): ImportResult`, `suspend fun relink(session, assetId, item): ImportResult`. `ImportItem(uri: String, hint: DeviceMedia?)`. `ImportResult(projectId: String?, imported: Int, skipped: Int)`.

- [ ] **Step 1:** Failing tests with a fake probe: 3 items, 1 failing → project with 2 assets, `skipped = 1`; all failing → `projectId == null` and no Room row (Review Focus); thumbnail generated from the first asset; relink with a different kind is rejected.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(data): media import into projects`.

### Task 10: App shell and navigation

**Files:**
- Modify: `app/.../MainActivity.kt`, `FrameflowApplication.kt`
- Create: `app/.../FrameflowApp.kt`, `navigation/TopLevelDestination.kt`, `navigation/FrameflowNavHost.kt`, `app/src/main/res/xml/data_extraction_rules.xml`, `backup_rules.xml`, `locales_config.xml`
- Create per feature: `navigation/<Feature>Navigation.kt` exposing `NavGraphBuilder.xxxScreen(...)` and `NavController.navigateToXxx(...)`
- Test: `app/src/test/.../NavigationTest.kt` (Robolectric Compose)

**Interfaces:**
- Routes (`@Serializable`): `HomeRoute`, `ProjectsRoute(filter: ProjectFilter = ALL)`, `AiStudioRoute`, `TemplatesRoute`, `SettingsRoute`, `GalleryRoute(mode: GalleryMode, projectId: String? = null, assetId: String? = null)`, `EditorRoute(projectId)`, `TrashRoute`, `StorageRoute`, `AboutRoute`, `PrivacyRoute`.
- Bottom bar visible only on the five top-level routes; tabs keep state (`saveState`/`restoreState`).
- Application: Coil `SingletonImageLoader.Factory` with `ThumbnailFetcher.Factory`; on start `purgeTrash()` and temp cleanup.

- [ ] **Step 1:** Failing test: launch app, tap each tab label, assert its screen title is displayed; back from Projects returns to Home.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(app): five-tab navigation shell`.

### Task 11: Gallery

**Files:**
- Create in `feature/gallery/.../`: `GalleryMode.kt`, `SelectionState.kt`, `GalleryViewModel.kt`, `GalleryScreen.kt`, `MediaGrid.kt`, `AlbumList.kt`, `SelectionTray.kt`, `PermissionContent.kt`, `MediaPreview.kt`, `MediaPermissions.kt`
- Test: `SelectionStateTest.kt`, `GalleryViewModelTest.kt`

**Interfaces:**
- `enum class GalleryMode(kinds: Set<MediaKind>, maxSelection: Int) { NEW_VIDEO_PROJECT(VIDEO+IMAGE, 100), NEW_PHOTO_PROJECT(IMAGE, 1), ADD_TO_PROJECT(VIDEO+IMAGE, 100), RELINK_VIDEO(VIDEO, 1), RELINK_IMAGE(IMAGE, 1) }`.
- `data class SelectionState(val ids: List<Long>)`: `toggle(id, max): SelectionResult` (`Changed`, `LimitReached`), `orderOf(id): Int?` (1-based), `remove(id)`.
- `enum class MediaAccessLevel { FULL, PARTIAL, DENIED, NOT_REQUESTED }`.
- ViewModel effects: `OpenEditor(projectId)`, `Finished` (add/relink), `ShowMessage(text)`.

- [ ] **Step 1:** Failing tests: toggling 3 ids gives orders 1,2,3; removing #2 renumbers #3 → 2; selecting past max returns `LimitReached`; single-select mode replaces the selection; VM: confirm with 2 selected calls import and emits `OpenEditor`.
- [ ] **Step 2–4:** Run (FAIL) → implement (tabs Video/Photo/Album, "All media" album first, durations, order badges, long-press preview, tray, partial-access banner, denied state with Photo Picker fallback, import progress) → run (PASS).
- [ ] **Step 5:** Commit `feat(gallery): custom gallery with ordered multi-select`.

### Task 12: Project workspace (editor shell)

**Files:**
- Create in `feature/editor/.../`: `EditorViewModel.kt`, `EditorScreen.kt`, `PreviewSurface.kt`, `ClipStrip.kt`, `VersionHistorySheet.kt`, `PhotoWorkspace.kt`, `RenameDialog.kt`
- Test: `EditorViewModelTest.kt`

**Interfaces:**
- `EditorUiState(name, type, aspect: AspectRatio, saveState, clips: List<ClipUi>, selectedClipId, offlineAssetIds, preview: PreviewState, recovered: Boolean, isEmpty)`; `ClipUi(id, assetId, uri, kind, durationUs, offline)`.
- Actions: `togglePlay()`, `seekTo(us)`, `selectClip(id)`, `removeClip(id)` + `undoRemove()`, `rename(name)`, `restoreVersion(fileName)`, `onStop()` (flush), `close()`.
- On open: `SessionTracker.onEditorOpened`, restore playhead/selection from `editorState`; on close: flush + `onEditorClosed`.

- [ ] **Step 1:** Failing tests (fake repository/session): remove + undo restores the clip order; offline asset shows in `offlineAssetIds` (Review Focus); removing the last clip yields `isEmpty = true` and no composition is sent to the player (Review Focus); playhead update is written into editor state.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(editor): phase 1 project workspace with preview and autosave`.

### Task 13: Home

**Files:**
- Create in `feature/home/.../`: `HomeViewModel.kt`, `HomeScreen.kt`, `HomeTools.kt`
- Test: `HomeViewModelTest.kt`

**Interfaces:**
- `HomeUiState(recent: List<ProjectSummary> /* max 5 */, draftCount: Int, resume: ProjectSummary?)`.
- Callbacks: `onNewVideo`, `onNewPhoto`, `onImport`, `onOpenProject(id)`, `onSeeAllProjects`, `onOpenDrafts`, `onOpenTemplates`, `onOpenAiStudio`; unbuilt tools show a snackbar naming their phase.

- [ ] **Step 1:** Failing tests: 7 projects → 5 most recent; resume shows only when tracker has a pending id of an existing project; dismiss clears it.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(home): dashboard with resume and recent projects`.

### Task 14: Projects and Recently deleted

**Files:**
- Create in `feature/projects/.../`: `ProjectsViewModel.kt`, `ProjectsScreen.kt`, `ProjectGrid.kt`, `ProjectMenu.kt`, `TrashViewModel.kt`, `TrashScreen.kt`
- Test: `ProjectsViewModelTest.kt`

**Interfaces:**
- `fun List<ProjectSummary>.query(text: String, filter: ProjectFilter, sort: ProjectSort): List<ProjectSummary>` (case-insensitive name search; DRAFTS = `exportedAt == null`).
- Effects for SAF: `RequestExport(id, suggestedName)`, `RequestImport`; snackbar with Undo after delete.

- [ ] **Step 1:** Failing tests: search "trip" matches "Bali Trip"; filter PHOTO; sort NAME ascending, LAST_EDITED descending; delete then undo restores.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(projects): manage, search, trash, export and import`.

### Task 15: AI Studio and Templates

**Files:**
- Create: `feature/aistudio/.../AiStudioViewModel.kt`, `AiStudioScreen.kt`, `AiFeatureText.kt`; `feature/templates/.../TemplatesScreen.kt`
- Test: `AiStudioViewModelTest.kt`

**Interfaces:**
- `AiStudioUiState(filter: AiFeatureStatus?, counts: Map<AiFeatureStatus, Int>, groups: List<AiGroup>)`.

- [ ] **Step 1:** Failing test: Phase 1 catalogue → 16 features, all `IN_DEVELOPMENT`; filter `AVAILABLE` → empty groups and count 0.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(ai,templates): honest catalogues with status`.

### Task 16: Settings

**Files:**
- Create in `feature/settings/.../`: `SettingsViewModel.kt`, `SettingsScreen.kt`, `ChoiceDialog.kt`, `StorageScreen.kt` (+ VM), `PrivacyScreen.kt`, `AboutScreen.kt`, `LanguageController.kt`
- Test: `SettingsViewModelTest.kt`, `StorageViewModelTest.kt`

**Interfaces:**
- Language via `AppCompatDelegate.setApplicationLocales`; options System / English / Bahasa Melayu / Bahasa Indonesia.
- Storage shows `StorageUsage` with `Formatter.formatShortFileSize`; clear actions re-measure.

- [ ] **Step 1:** Failing tests: choosing 60 fps persists; clearing thumbnail cache refreshes usage to 0 for that bucket.
- [ ] **Step 2–4:** Run (FAIL) → implement → run (PASS).
- [ ] **Step 5:** Commit `feat(settings): appearance, language, defaults, storage, about`.

### Task 17: Translations, polish and release check

**Files:**
- Create: `values-ms/strings.xml`, `values-in/strings.xml` in every module with strings
- Modify: `README.md` (what Phase 1 contains, how to install the preview APK, build commands)

- [ ] **Step 1:** Run `./gradlew testDebugUnitTest assemblePreview lintDebug` — expect BUILD SUCCESSFUL, no missing-translation errors.
- [ ] **Step 2:** Commit `feat: malay and indonesian translations, readme`.
- [ ] **Step 3:** Push the branch; confirm the workflow published `preview-build-<n>` with an `.apk` asset.
