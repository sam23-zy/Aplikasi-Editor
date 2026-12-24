package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.plan.LeftOut
import com.frameflow.studio.core.autoedit.plan.LeftOutReason
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.TemplateSlot
import kotlin.test.assertEquals
import org.junit.Test

class SlotFillingTest {

    private fun slots(count: Int) = List(count) { TemplateSlot(beats = 2f) }

    private fun slots(vararg hints: MediaHint) = hints.map { TemplateSlot(beats = 2f, hint = it) }

    private val always: (PlanItem, Int) -> Boolean = { _, _ -> true }

    private fun PlanItem.leftOut(reason: LeftOutReason) = LeftOut(asset.id, reason)

    @Test
    fun itemsFillSlotsInPickedOrder() {
        val items = listOf(video(), photo(), video())

        val assignment = SlotFilling.assign(slots(3), items, emptyMap(), always)

        assertEquals(items, assignment.items)
        assertEquals(emptyList(), assignment.leftOut)
    }

    @Test
    fun fewerItemsAreReusedInOrder() {
        val items = listOf(video(), photo(), video())

        val assignment = SlotFilling.assign(slots(7), items, emptyMap(), always)

        assertEquals(listOf(0, 1, 2, 0, 1, 2, 0).map { items[it] }, assignment.items)
        assertEquals(emptyList(), assignment.leftOut)
    }

    @Test
    fun hintsPreferTheirKindWithinARound() {
        val p1 = photo()
        val p2 = photo()
        val v1 = video()
        val v2 = video()
        val hinted = slots(MediaHint.PREFER_VIDEO, MediaHint.PREFER_PHOTO, MediaHint.PREFER_VIDEO, MediaHint.PREFER_PHOTO)

        val assignment = SlotFilling.assign(hinted, listOf(p1, p2, v1, v2), emptyMap(), always)

        assertEquals(listOf(v1, p1, v2, p2), assignment.items)
    }

    @Test
    fun aHintWithNoneOfItsKindLeftTakesTheNextItem() {
        val v1 = video()
        val p1 = photo()
        val p2 = photo()
        val hinted = slots(MediaHint.PREFER_VIDEO, MediaHint.PREFER_VIDEO, MediaHint.ANY)

        val assignment = SlotFilling.assign(hinted, listOf(p1, p2, v1), emptyMap(), always)

        assertEquals(listOf(v1, p1, p2), assignment.items)
    }

    @Test
    fun pinnedSlotsKeepTheirItem() {
        // A pin takes the place of the item its slot would have had, so the slots after it keep theirs.
        val items = listOf(video(), video())
        val pin = photo()

        val assignment = SlotFilling.assign(slots(3), items, mapOf(1 to pin), always)

        assertEquals(listOf(items[0], pin, items[0]), assignment.items)
        assertEquals(listOf(items[1].leftOut(LeftOutReason.NO_ROOM)), assignment.leftOut)
    }

    @Test
    fun aPinChangesOnlyItsOwnSlot() {
        val items = listOf(video(), photo(), video(), photo())
        val pin = photo()
        val hinted = slots(MediaHint.ANY, MediaHint.PREFER_PHOTO, MediaHint.PREFER_VIDEO, MediaHint.ANY, MediaHint.ANY)

        val natural = SlotFilling.assign(hinted, items, emptyMap(), always)
        val pinned = SlotFilling.assign(hinted, items, mapOf(2 to pin), always)

        assertEquals(natural.items.toMutableList().also { it[2] = pin }, pinned.items)
    }

    @Test
    fun cardSlotsTakeNoItem() {
        val card = TemplateSlot(beats = 4f, art = OwnedMedia.backgroundUri("ember", 1920, 1080))
        val items = listOf(video(), photo())

        val assignment = SlotFilling.assign(listOf(card) + slots(2), items, emptyMap(), always)

        assertEquals(listOf(null, items[0], items[1]), assignment.items)
    }

    @Test
    fun extraItemsAreLeftOutAsNoRoom() {
        val items = List(4) { video() }

        val assignment = SlotFilling.assign(slots(2), items, emptyMap(), always)

        assertEquals(items.take(2), assignment.items)
        assertEquals(items.drop(2).map { it.leftOut(LeftOutReason.NO_ROOM) }, assignment.leftOut)
    }

    @Test
    fun anItemThatFitsNoSlotIsLeftOutAsTooShort() {
        val short = video(durationUs = 300_000)
        val long = video()
        val fits = { item: PlanItem, _: Int -> item !== short }

        val assignment = SlotFilling.assign(slots(3), listOf(short, long), emptyMap(), fits)

        assertEquals(listOf(long, long, long), assignment.items)
        assertEquals(listOf(short.leftOut(LeftOutReason.TOO_SHORT)), assignment.leftOut)
    }

    @Test
    fun aSlotPassesOverAnItemTooShortForIt() {
        // Slot 0 is long: the short video waits for the short slots after it.
        val short = video(durationUs = 600_000)
        val long = video()
        val fits = { item: PlanItem, slot: Int -> item !== short || slot > 0 }

        val assignment = SlotFilling.assign(slots(3), listOf(short, long), emptyMap(), fits)

        assertEquals(listOf(long, short, short), assignment.items)
        assertEquals(emptyList(), assignment.leftOut)
    }

    @Test
    fun aSlotNoItemFitsIsLeftEmpty() {
        val short = video(durationUs = 600_000)
        val fits = { _: PlanItem, slot: Int -> slot != 1 }

        val assignment = SlotFilling.assign(slots(3), listOf(short), emptyMap(), fits)

        assertEquals(listOf(short, null, short), assignment.items)
        assertEquals(emptyList(), assignment.leftOut)
    }

    @Test
    fun aVideoWithoutAnalysisIsUnreadable() {
        val unread = video().copy(analysis = null)
        val still = photo().copy(analysis = null)

        val assignment = SlotFilling.assign(slots(2), listOf(unread, still), emptyMap(), always)

        assertEquals(listOf(still, still), assignment.items)
        assertEquals(listOf(unread.leftOut(LeftOutReason.UNREADABLE)), assignment.leftOut)
    }

    @Test
    fun aPinThatCannotFillItsSlotIsLeftOut() {
        // The view model drops such a pin and says so; the slot is filled as if it had none.
        val items = listOf(video(), photo())
        val short = video(durationUs = 200_000)
        val unread = video().copy(analysis = null)
        val fits = { item: PlanItem, _: Int -> item !== short }

        val assignment = SlotFilling.assign(slots(3), items, mapOf(0 to short, 2 to unread), fits)

        assertEquals(listOf(items[0], items[1], items[0]), assignment.items)
        assertEquals(listOf(short.leftOut(LeftOutReason.TOO_SHORT), unread.leftOut(LeftOutReason.UNREADABLE)), assignment.leftOut)
    }
}
