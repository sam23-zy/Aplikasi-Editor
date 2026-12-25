package com.frameflow.studio.feature.gallery

import app.cash.turbine.test
import com.frameflow.studio.core.data.importing.ImportItem
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.setPhotoCutout
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeMediaStoreSource
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.deviceMedia
import com.frameflow.studio.feature.gallery.navigation.GalleryRoute
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class GalleryViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val source = FakeMediaStoreSource()
    private val probe = FakeMediaProbe()
    private val repository = FakeProjectRepository()
    private val settings = FakeSettingsRepository(AppSettings(photoDurationMs = 2_000))
    private var nextId = 0
    private val importer = ImportMediaUseCase(
        probe = probe,
        thumbnails = FakeThumbnailGenerator(),
        repository = repository,
        settings = settings,
        ids = { "id${++nextId}" },
        clock = { 0L },
    )

    private fun viewModel(
        mode: GalleryMode = GalleryMode.NEW_VIDEO_PROJECT,
        projectId: String? = null,
        assetId: String? = null,
        atUs: Long? = null,
        templateId: String? = null,
        slot: Int? = null,
        clipId: String? = null,
        limit: Int? = null,
    ) = GalleryViewModel(
        GalleryRoute(mode, projectId, assetId, atUs, templateId = templateId, slot = slot, clipId = clipId, limit = limit),
        source,
        importer,
        repository,
        settings,
    )

    private fun library(vararg media: DeviceMedia) {
        source.media.value = media.toList()
    }

    @Test
    fun nothingIsReadBeforeAccessIsGranted() {
        library(deviceMedia(1))
        val viewModel = viewModel()

        assertEquals(0, source.queries)
        assertTrue(viewModel.uiState.value.videos.isEmpty())

        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        assertEquals(listOf(1L), viewModel.uiState.value.videos.map { it.id })
    }

    @Test
    fun videosAndPhotosAreListedNewestFirstWithAllMediaFirstAmongAlbums() {
        library(
            deviceMedia(1, MediaKind.VIDEO, dateTakenMillis = 10),
            deviceMedia(2, MediaKind.IMAGE, dateTakenMillis = 30, bucketId = "shots", bucketName = "Screenshots"),
            deviceMedia(3, MediaKind.VIDEO, dateTakenMillis = 20),
        )
        val viewModel = viewModel()

        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        val state = viewModel.uiState.value
        assertEquals(listOf(3L, 1L), state.videos.map { it.id })
        assertEquals(listOf(2L), state.photos.map { it.id })
        assertNull(state.albums.first().id)
        assertEquals(3, state.albums.first().count)
        assertEquals(listOf("shots", "camera"), state.albums.drop(1).map { it.id })
    }

    @Test
    fun photoOnlyModesHaveNoVideoTab() {
        val state = viewModel(GalleryMode.NEW_PHOTO_PROJECT).uiState.value

        assertEquals(listOf(GalleryTab.PHOTO, GalleryTab.ALBUM), state.tabs)
        assertEquals(GalleryTab.PHOTO, state.tab)
    }

    @Test
    fun numberingIsKeptAcrossTabsAndAlbums() {
        val video = deviceMedia(1, MediaKind.VIDEO)
        val photo = deviceMedia(2, MediaKind.IMAGE, bucketId = "shots", bucketName = "Screenshots")
        library(video, photo)
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        viewModel.toggle(video)
        viewModel.selectTab(GalleryTab.PHOTO)
        viewModel.toggle(photo)
        viewModel.selectTab(GalleryTab.ALBUM)
        viewModel.openAlbum(viewModel.uiState.value.albums.first { it.id == "camera" })

        val state = viewModel.uiState.value
        assertEquals(listOf(video), state.albumItems)
        assertEquals(1, state.selection.orderOf(1))
        assertEquals(2, state.selection.orderOf(2))
        assertEquals(listOf(video, photo), state.selectedItems)
        assertEquals(7_000_000, state.totalDurationUs)
    }

    @Test
    fun pickingPastTheLimitTellsTheUser() = runTest {
        val media = (1L..101L).map { deviceMedia(it) }
        library(*media.toTypedArray())
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        media.take(100).forEach(viewModel::toggle)

        viewModel.effects.test {
            viewModel.toggle(media.last())

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.LimitReached(100)), awaitItem())
        }
        assertEquals(100, viewModel.uiState.value.selection.size)
    }

    @Test
    fun confirmingCreatesTheProjectInPickOrderAndOpensTheEditor() = runTest {
        val first = deviceMedia(1)
        val second = deviceMedia(2)
        library(first, second, deviceMedia(3))
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(second)
        viewModel.toggle(first)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            assertEquals(0, effect.skipped)
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.VIDEO, document.type)
            assertEquals(listOf(second.uri, first.uri), document.assets.map { it.uri })
        }
        assertNull(viewModel.uiState.value.importProgress)
    }

    @Test
    fun quickToolsPickOneVideo_andMakeAVideoProjectOfIt() = runTest {
        val first = deviceMedia(1)
        val second = deviceMedia(2)
        library(first, second, deviceMedia(3, MediaKind.IMAGE))
        for (mode in listOf(GalleryMode.QUICK_TRIM, GalleryMode.QUICK_SPEED)) {
            val viewModel = viewModel(mode)
            viewModel.onAccessChanged(MediaAccessLevel.FULL)
            assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)
            assertTrue(viewModel.uiState.value.photos.isEmpty())

            viewModel.toggle(first)
            viewModel.toggle(second)
            assertEquals(listOf(second), viewModel.uiState.value.selectedItems)

            viewModel.effects.test {
                viewModel.confirm()

                val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
                val document = repository.stored(effect.projectId)!!
                assertEquals(ProjectType.VIDEO, document.type)
                assertEquals(listOf(second.uri), document.assets.map { it.uri })
            }
        }
    }

    @Test
    fun quickScenesTakesOneVideo() = runTest {
        val first = deviceMedia(1)
        val second = deviceMedia(2)
        library(first, second, deviceMedia(3, MediaKind.IMAGE))
        val viewModel = viewModel(GalleryMode.QUICK_SCENES)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)
        assertTrue(viewModel.uiState.value.photos.isEmpty())

        viewModel.toggle(first)
        viewModel.toggle(second)
        assertEquals(listOf(second), viewModel.uiState.value.selectedItems)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.VIDEO, document.type)
            assertEquals(listOf(second.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickCutoutMakesAPhotoProject() = runTest {
        val photo = deviceMedia(1, MediaKind.IMAGE)
        library(photo, deviceMedia(2, MediaKind.IMAGE), deviceMedia(3))
        assertEquals(1, GalleryMode.QUICK_CUTOUT.maxSelection)
        val viewModel = viewModel(GalleryMode.QUICK_CUTOUT)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.PHOTO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)
        assertTrue(viewModel.uiState.value.videos.isEmpty())
        viewModel.toggle(photo)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.PHOTO, document.type)
            assertEquals(listOf(photo.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickReframeMakesAVideoProjectFromOneVideo() = runTest {
        val video = deviceMedia(1)
        library(video, deviceMedia(2, MediaKind.IMAGE))
        assertEquals(1, GalleryMode.QUICK_REFRAME.maxSelection)
        assertEquals(setOf(MediaKind.VIDEO), GalleryMode.QUICK_REFRAME.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_REFRAME)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)
        viewModel.toggle(video)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.VIDEO, document.type)
            assertEquals(listOf(video.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickCaptionsMakesAVideoProjectFromOneVideo() = runTest {
        val video = deviceMedia(1)
        library(video, deviceMedia(2, MediaKind.IMAGE))
        assertEquals(1, GalleryMode.QUICK_CAPTIONS.maxSelection)
        assertEquals(setOf(MediaKind.VIDEO), GalleryMode.QUICK_CAPTIONS.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_CAPTIONS)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(video)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.VIDEO, document.type)
            assertEquals(listOf(video.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickEraseMakesAPhotoProject() = runTest {
        val photo = deviceMedia(1, MediaKind.IMAGE)
        library(photo, deviceMedia(2))
        assertEquals(1, GalleryMode.QUICK_ERASE.maxSelection)
        assertEquals(setOf(MediaKind.IMAGE), GalleryMode.QUICK_ERASE.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_ERASE)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(photo)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.PHOTO, document.type)
            assertEquals(listOf(photo.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickUpscaleMakesAPhotoProject() = runTest {
        val photo = deviceMedia(1, MediaKind.IMAGE)
        library(photo, deviceMedia(2))
        assertEquals(1, GalleryMode.QUICK_UPSCALE.maxSelection)
        assertEquals(setOf(MediaKind.IMAGE), GalleryMode.QUICK_UPSCALE.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_UPSCALE)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(photo)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.PHOTO, document.type)
            assertEquals(listOf(photo.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickEnhanceMakesAPhotoProject() = runTest {
        val photo = deviceMedia(1, MediaKind.IMAGE)
        library(photo, deviceMedia(2))
        assertEquals(1, GalleryMode.QUICK_ENHANCE.maxSelection)
        assertEquals(setOf(MediaKind.IMAGE), GalleryMode.QUICK_ENHANCE.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_ENHANCE)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(photo)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.PHOTO, document.type)
            assertEquals(listOf(photo.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun quickRetouchMakesAPhotoProject() = runTest {
        val photo = deviceMedia(1, MediaKind.IMAGE)
        library(photo, deviceMedia(2))
        assertEquals(1, GalleryMode.QUICK_RETOUCH.maxSelection)
        assertEquals(setOf(MediaKind.IMAGE), GalleryMode.QUICK_RETOUCH.kinds)
        val viewModel = viewModel(GalleryMode.QUICK_RETOUCH)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(photo)

        viewModel.effects.test {
            viewModel.confirm()

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            val document = repository.stored(effect.projectId)!!
            assertEquals(ProjectType.PHOTO, document.type)
            assertEquals(listOf(photo.uri), document.assets.map { it.uri })
        }
    }

    @Test
    fun cutoutBackgroundSetsThePhotoAndFinishes() = runTest {
        val base = probe.probe("content://base", deviceMedia(90, MediaKind.IMAGE)).getOrThrow()
        val projectId = repository.createProject(ProjectType.PHOTO, listOf(base), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        session.edit { it.setPhotoCutout(PhotoCutout(OwnedMedia.projectUri("cutout-m1.png")), nowMillis = 1) }
        val beach = deviceMedia(1, MediaKind.IMAGE)
        library(beach, deviceMedia(2, MediaKind.VIDEO))
        assertEquals(1, GalleryMode.CUTOUT_BACKGROUND.maxSelection)
        val viewModel = viewModel(GalleryMode.CUTOUT_BACKGROUND, projectId = projectId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.PHOTO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)
        viewModel.toggle(beach)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        val document = session.document.value
        val behind = assertIs<CutoutBackground.Photo>(document.photo.cutout!!.background)
        assertEquals(beach.uri, document.asset(behind.assetId)!!.uri)
        assertEquals(1, repository.openedSessions.size, "through the session the editor has open")

        // The same photo again is no change, and no failure.
        assertEquals(listOf(beach), viewModel.uiState.value.selectedItems)
        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
    }

    @Test
    fun aCutoutBackgroundThatCannotBeReadSaysSo() = runTest {
        val base = probe.probe("content://base", deviceMedia(90, MediaKind.IMAGE)).getOrThrow()
        val projectId = repository.createProject(ProjectType.PHOTO, listOf(base), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        session.edit { it.setPhotoCutout(PhotoCutout(OwnedMedia.projectUri("cutout-m1.png")), nowMillis = 1) }
        val broken = deviceMedia(1, MediaKind.IMAGE)
        probe.failing += broken.uri
        library(broken)
        val viewModel = viewModel(GalleryMode.CUTOUT_BACKGROUND, projectId = projectId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(broken)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.CannotUse), awaitItem())
        }
        assertEquals(CutoutBackground.None, session.document.value.photo.cutout!!.background)
    }

    @Test
    fun compressStillHandsOverOneFile() = runTest {
        val video = deviceMedia(1)
        library(video, deviceMedia(2, MediaKind.IMAGE))
        val viewModel = viewModel(GalleryMode.COMPRESS)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)

        viewModel.toggle(video)
        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Picked(listOf(video.uri), listOf(video.dateTakenMillis)), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty(), "no project is made")
    }

    @Test
    fun autoEditHandsOverThePickedMediaInOrder() = runTest {
        val first = deviceMedia(3, MediaKind.VIDEO, dateTakenMillis = 20)
        val second = deviceMedia(1, MediaKind.VIDEO, dateTakenMillis = 10)
        val third = deviceMedia(2, MediaKind.IMAGE, dateTakenMillis = 30)
        library(second, third, first)
        val viewModel = viewModel(GalleryMode.AUTO_EDIT)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        viewModel.toggle(first)
        viewModel.toggle(second)
        viewModel.toggle(third)
        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Picked(listOf(first.uri, second.uri, third.uri), listOf(20L, 10L, 30L)), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty(), "no project is made")
        assertTrue(probe.probed.isEmpty(), "nothing is imported: Auto Edit reads the files itself")
        assertEquals(3, viewModel.uiState.value.selectedItems.size, "the picks stay, for coming back to change them")
    }

    @Test
    fun autoEditTakesBothKindsUpToFifty() = runTest {
        val media = (1L..51L).map { deviceMedia(it, if (it % 2 == 0L) MediaKind.IMAGE else MediaKind.VIDEO) }
        library(*media.toTypedArray())
        val viewModel = viewModel(GalleryMode.AUTO_EDIT)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.PHOTO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)

        media.take(50).forEach(viewModel::toggle)
        assertEquals(50, viewModel.uiState.value.selectedItems.size)
        viewModel.effects.test {
            viewModel.toggle(media.last())

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.LimitReached(50)), awaitItem())
        }
        assertEquals(50, viewModel.uiState.value.selectedItems.size)
    }

    @Test
    fun autoEditFromTheSystemPickerHasNoDates() = runTest {
        val viewModel = viewModel(GalleryMode.AUTO_EDIT)
        viewModel.onAccessChanged(MediaAccessLevel.DENIED)

        viewModel.effects.test {
            viewModel.onPickedWithSystemPicker(listOf("content://picker/7", "content://picker/8"))

            assertEquals(GalleryEffect.Picked(listOf("content://picker/7", "content://picker/8"), listOf(0L, 0L)), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty(), "no project is made")
    }

    @Test
    fun templateModeHandsOverInPickedOrder() = runTest {
        val first = deviceMedia(3, MediaKind.VIDEO, dateTakenMillis = 20)
        val second = deviceMedia(1, MediaKind.IMAGE, dateTakenMillis = 10)
        library(second, first)
        val viewModel = viewModel(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 8)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(listOf(GalleryTab.VIDEO, GalleryTab.PHOTO, GalleryTab.ALBUM), viewModel.uiState.value.tabs)

        viewModel.toggle(first)
        viewModel.toggle(second)
        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Picked(listOf(first.uri, second.uri), listOf(20L, 10L)), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty(), "no project is made")
        assertTrue(probe.probed.isEmpty(), "nothing is imported: the template reads the files itself")
    }

    @Test
    fun templateModePicksNoMoreThanItsLimit() = runTest {
        val media = (1L..20L).map { deviceMedia(it) }
        library(*media.toTypedArray())
        val viewModel = viewModel(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 3)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertEquals(3, viewModel.uiState.value.maxSelection)

        media.take(3).forEach(viewModel::toggle)
        viewModel.effects.test {
            viewModel.toggle(media[3])
            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.LimitReached(3)), awaitItem())

            // The system picker can hand back more than it was asked for: only the first three are taken.
            viewModel.onPickedWithSystemPicker(media.take(5).map { it.uri })
            assertEquals(GalleryEffect.Picked(media.take(3).map { it.uri }, listOf(0L, 0L, 0L)), awaitItem())
        }
        assertEquals(3, viewModel.uiState.value.selection.size)
        // No template has more slots than sixteen, whatever the route asks for.
        assertEquals(Template.MAX_SLOTS, viewModel(GalleryMode.TEMPLATE, templateId = "glow-up", limit = 40).uiState.value.maxSelection)
        assertEquals(Template.MAX_SLOTS, viewModel(GalleryMode.TEMPLATE, templateId = "glow-up").uiState.value.maxSelection)
    }

    @Test
    fun templateSlotHandsOverOne() = runTest {
        val first = deviceMedia(1, MediaKind.VIDEO, dateTakenMillis = 10)
        val second = deviceMedia(2, MediaKind.IMAGE, dateTakenMillis = 20)
        library(first, second)
        val viewModel = viewModel(GalleryMode.TEMPLATE_SLOT, slot = 2)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        viewModel.toggle(first)
        viewModel.toggle(second)
        assertEquals(listOf(second), viewModel.uiState.value.selectedItems, "a second pick takes the first one's place")
        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Picked(listOf(second.uri), listOf(20L)), awaitItem())
        }
        assertTrue(probe.probed.isEmpty())
    }

    /** A project of one five-second video, open, and the id of its one clip. */
    private suspend fun TestScope.oneClipProject(): Triple<String, ProjectSession, String> {
        val video = probe.probe("content://media/external/video/media/90", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(video), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        return Triple(projectId, session, session.document.value.timeline.mainTrack!!.clips.single().id)
    }

    @Test
    fun replaceClipReplacesAndFinishes() = runTest {
        val (projectId, session, clipId) = oneClipProject()
        val before = session.document.value.timeline.mainTrack!!.clips.single()
        val replacement = deviceMedia(5, MediaKind.IMAGE)
        library(replacement)
        val viewModel = viewModel(GalleryMode.REPLACE_CLIP, projectId = projectId, clipId = clipId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(replacement)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        val document = session.document.value
        val clip = document.timeline.mainTrack!!.clips.single()
        assertEquals(clipId, clip.id)
        assertEquals(replacement.uri, document.asset(clip.assetId)?.uri)
        assertEquals(before.durationUs, clip.durationUs, "the clip keeps its length")
    }

    @Test
    fun aVideoTooShortToReplaceSaysSo() = runTest {
        val (projectId, session, clipId) = oneClipProject()
        val before = session.document.value
        val short = deviceMedia(5, MediaKind.VIDEO, durationMs = 1_000)
        library(short)
        val viewModel = viewModel(GalleryMode.REPLACE_CLIP, projectId = projectId, clipId = clipId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(short)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.TooShortToReplace), awaitItem())
        }
        assertEquals(before, session.document.value)
    }

    @Test
    fun anUnreadableReplacementSaysSo() = runTest {
        val (projectId, session, clipId) = oneClipProject()
        val before = session.document.value
        val unreadable = deviceMedia(5)
        probe.failing += unreadable.uri
        library(unreadable)
        val viewModel = viewModel(GalleryMode.REPLACE_CLIP, projectId = projectId, clipId = clipId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(unreadable)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.CannotUse), awaitItem())
        }
        assertEquals(before, session.document.value)
    }

    @Test
    fun itemsThatCannotBeReadAreCountedForTheEditor() = runTest {
        val good = deviceMedia(1)
        val bad = deviceMedia(2)
        library(good, bad)
        probe.failing += bad.uri
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(good)
        viewModel.toggle(bad)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(1, assertIs<GalleryEffect.OpenEditor>(awaitItem()).skipped)
        }
    }

    @Test
    fun whenNothingCanBeReadNoProjectIsMadeAndTheUserIsTold() = runTest {
        val bad = deviceMedia(1)
        library(bad)
        probe.failing += bad.uri
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(bad)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.NothingImported), awaitItem())
        }
        assertTrue(repository.entries.value.isEmpty())
        assertEquals(listOf(1L), viewModel.uiState.value.selection.ids)
    }

    @Test
    fun addingGoesIntoTheProjectAlreadyOpenAndReturns() = runTest {
        val existing = probe.probe("content://existing", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(existing), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        val added = deviceMedia(1, MediaKind.IMAGE)
        library(added)
        val viewModel = viewModel(GalleryMode.ADD_TO_PROJECT, projectId = projectId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(added)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        assertEquals(listOf("content://existing", added.uri), session.document.value.assets.map { it.uri })
        assertEquals(1, repository.openedSessions.size)
    }

    @Test
    fun addLayersPicksPhotosOnly_andFinishes() = runTest {
        val base = probe.probe("content://base", deviceMedia(90, MediaKind.IMAGE)).getOrThrow()
        val projectId = repository.createProject(ProjectType.PHOTO, listOf(base), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        val logo = deviceMedia(1, MediaKind.IMAGE)
        val sticker = deviceMedia(2, MediaKind.IMAGE)
        library(logo, sticker, deviceMedia(3, MediaKind.VIDEO))
        assertEquals(listOf(GalleryTab.PHOTO, GalleryTab.ALBUM), GalleryMode.ADD_LAYERS.tabs)
        assertEquals(10, GalleryMode.ADD_LAYERS.maxSelection)
        val viewModel = viewModel(GalleryMode.ADD_LAYERS, projectId = projectId)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertTrue(viewModel.uiState.value.videos.isEmpty())
        viewModel.toggle(logo)
        viewModel.toggle(sticker)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        val document = session.document.value
        assertEquals(listOf(logo.uri, sticker.uri), document.photo.layers.map { layer -> document.asset(layer.assetId)!!.uri })
        assertTrue(document.timeline.clips.size <= 1, "layers are not clips")
    }

    @Test
    fun overlayMode_addsThePickAtTheRoutesTime() = runTest {
        val main = probe.probe("content://main", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(main), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        val logo = deviceMedia(1, MediaKind.IMAGE)
        library(logo, deviceMedia(2))
        assertEquals(setOf(MediaKind.VIDEO, MediaKind.IMAGE), GalleryMode.ADD_OVERLAY.kinds)
        assertEquals(1, GalleryMode.ADD_OVERLAY.maxSelection)
        val viewModel = viewModel(GalleryMode.ADD_OVERLAY, projectId = projectId, atUs = 1_000_000)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(logo)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        val document = session.document.value
        val overlay = document.timeline.tracks.single { it.kind == TrackKind.OVERLAY }.clips.single()
        assertEquals(logo.uri, document.asset(overlay.assetId)?.uri)
        assertEquals(1_000_000L, overlay.startUs)
    }

    @Test
    fun overlayMode_saysWhenThereIsNoRoom() = runTest {
        val main = probe.probe("content://main", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(main), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        val logo = deviceMedia(1, MediaKind.IMAGE)
        repeat(3) { importer.addOverlay(session, ImportItem(logo.uri, logo), atUs = 0) }
        library(logo)
        val viewModel = viewModel(GalleryMode.ADD_OVERLAY, projectId = projectId, atUs = 500_000)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(logo)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.NoRoomForOverlay), awaitItem())
        }
        assertEquals(3, session.document.value.timeline.tracks.count { it.kind == TrackKind.OVERLAY })
    }

    @Test
    fun relinkPointsTheMissingAssetAtTheNewFile() = runTest {
        val missing = probe.probe("content://gone", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(missing), settings.settings.value)
        val session = repository.openSession(projectId, backgroundScope)
        val replacement = deviceMedia(5)
        library(replacement)
        val viewModel = viewModel(GalleryMode.RELINK_VIDEO, projectId = projectId, assetId = missing.id)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(replacement)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.Finished(skipped = 0), awaitItem())
        }
        assertEquals(replacement.uri, session.document.value.asset(missing.id)?.uri)
    }

    @Test
    fun aFileThatCannotReplaceTheAssetKeepsTheGalleryOpen() = runTest {
        val missing = probe.probe("content://gone", deviceMedia(90)).getOrThrow()
        val projectId = repository.createProject(ProjectType.VIDEO, listOf(missing), settings.settings.value)
        repository.openSession(projectId, backgroundScope)
        val unreadable = deviceMedia(5)
        probe.failing += unreadable.uri
        library(unreadable)
        val viewModel = viewModel(GalleryMode.RELINK_VIDEO, projectId = projectId, assetId = missing.id)
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(unreadable)

        viewModel.effects.test {
            viewModel.confirm()

            assertEquals(GalleryEffect.ShowMessage(GalleryMessage.CannotUse), awaitItem())
        }
    }

    @Test
    fun anItemDeletedFromTheDeviceLeavesTheSelection() {
        val kept = deviceMedia(1)
        val deleted = deviceMedia(2)
        library(kept, deleted)
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.toggle(deleted)
        viewModel.toggle(kept)

        library(kept)
        source.notifyChanged()

        assertEquals(listOf(1L), viewModel.uiState.value.selection.ids)
        assertEquals(listOf(kept), viewModel.uiState.value.selectedItems)
    }

    @Test
    fun systemPickerChoicesAreImportedWithoutGalleryAccess() = runTest {
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.DENIED)

        viewModel.effects.test {
            viewModel.onPickedWithSystemPicker(listOf("content://picker/7"))

            val effect = assertIs<GalleryEffect.OpenEditor>(awaitItem())
            assertEquals(listOf("content://picker/7"), repository.stored(effect.projectId)!!.assets.map { it.uri })
        }
        assertEquals(0, source.queries)
    }
}
