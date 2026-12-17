package net.jwowk.clickupwidget.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetMathTest {
  @Test fun quantizeOpacityRoundsToNearestTen() {
    assertEquals(0, WidgetMath.quantizeOpacity(0))
    assertEquals(0, WidgetMath.quantizeOpacity(4))
    assertEquals(10, WidgetMath.quantizeOpacity(5))
    assertEquals(70, WidgetMath.quantizeOpacity(66))
    assertEquals(100, WidgetMath.quantizeOpacity(96))
    assertEquals(100, WidgetMath.quantizeOpacity(140))
    assertEquals(0, WidgetMath.quantizeOpacity(-3))
  }

  @Test fun headerLayoutDropsPartsAsWidthShrinks() {
    val wide = WidgetMath.headerLayout(320f, 1f, showCount = true)
    assertTrue(wide.showTasksWord && wide.showCount && wide.showRefresh)
    assertEquals(48, wide.buttonDp)
    val mid = WidgetMath.headerLayout(250f, 1f, showCount = true)
    assertTrue(!mid.showTasksWord && mid.showCount && mid.showRefresh)
    val small = WidgetMath.headerLayout(170f, 1f, showCount = true, compact = true)
    assertTrue(!small.showCount && small.showRefresh)
    assertEquals(32, small.buttonDp)
    val tiny = WidgetMath.headerLayout(120f, 1f, showCount = true)
    assertTrue(!tiny.showCount && !tiny.showRefresh)
  }

  @Test fun headerLayoutHonoursShowCountOffAndScale() {
    val off = WidgetMath.headerLayout(400f, 1f, showCount = false)
    assertTrue(!off.showCount && !off.showTasksWord && off.showRefresh)
    assertTrue(!WidgetMath.headerLayout(290f, 1.4f, showCount = true).showTasksWord)
  }

  @Test fun wrapRowsFillsGreedily() {
    val rows = WidgetMath.wrapRows(listOf(50f, 50f, 50f, 120f, 10f), availableDp = 120f)
    assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3), listOf(4)), rows)
  }

  @Test fun wrapRowsOversizedChipGetsOwnRow() {
    val rows = WidgetMath.wrapRows(listOf(300f, 20f), availableDp = 100f)
    assertEquals(listOf(listOf(0), listOf(1)), rows)
  }

  @Test fun wrapRowsCapsChipsPerRow() {
    val rows = WidgetMath.wrapRows(List(5) { 1f }, availableDp = 1000f, maxPerRow = 2)
    assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), rows)
  }

  @Test fun wrapRowsEmpty() {
    assertTrue(WidgetMath.wrapRows(emptyList(), 100f).isEmpty())
  }

  @Test fun chipWidthGrowsWithLabelAndFont() {
    assertEquals(WidgetMath.CHIP_CHROME_DP, WidgetMath.chipWidthDp("", 11f), 0.001f)
    assertTrue(WidgetMath.chipWidthDp("In Progress", 11f) > WidgetMath.chipWidthDp("Open", 11f))
    assertTrue(WidgetMath.chipWidthDp("Open", 14f) > WidgetMath.chipWidthDp("Open", 11f))
  }

  @Test fun fitTextKeepsWholeTextOrEllipsizesToTheRoom() {
    // ESTIMATE at 12sp: 7.2dp per char. "Engineering" = 79.2dp.
    assertEquals("Engineering", WidgetMath.fitText("Engineering", 79.3f, 12f))
    assertEquals("Enginee…", WidgetMath.fitText("Engineering", 60f, 12f)) // 8 chars = 57.6dp
    assertEquals("Engin…", WidgetMath.fitText("Engineering", 10f, 12f)) // floor: 6 chars
    assertEquals("Ops", WidgetMath.fitText("Ops", 1f, 12f)) // shorter than the floor: kept
  }

  @Test fun breakpoints() {
    assertEquals(WidgetMath.Breakpoints(narrow = true, short = true), WidgetMath.breakpoints(150f, 100f))
    assertEquals(WidgetMath.Breakpoints(narrow = false, short = false), WidgetMath.breakpoints(250f, 200f))
  }

  @Test fun textScaleClamps() {
    assertEquals(1f, WidgetMath.textScale(100), 0.001f)
    assertEquals(1.4f, WidgetMath.textScale(200), 0.001f)
    assertEquals(0.8f, WidgetMath.textScale(10), 0.001f)
  }

  @Test fun headerExtrasGiveWayToTheTitleLogoFirst() {
    assertEquals(true to true, WidgetMath.headerExtras(200f, 100f, 40f, 48f))
    assertEquals(false to true, WidgetMath.headerExtras(160f, 100f, 40f, 48f))
    assertEquals(false to false, WidgetMath.headerExtras(120f, 100f, 40f, 48f))
    // A title that can't fit anyway still leaves nothing else in its way.
    assertEquals(false to false, WidgetMath.headerExtras(50f, 100f, 40f, 48f))
    assertEquals(true to false, WidgetMath.headerExtras(150f, 100f, 40f, null))
  }

  @Test fun fitPartsKeepsEverythingThatFits() {
    assertEquals(listOf(0, 1, 2), WidgetMath.fitParts(listOf(10f, 20f, 30f), listOf(2, 0, 1), 60f))
  }

  @Test fun fitPartsDropsTheLeastImportantFirst() {
    // Room for two: the lowest ranks win, and come back in line order.
    assertEquals(listOf(1, 2), WidgetMath.fitParts(listOf(30f, 30f, 30f), listOf(2, 0, 1), 60f))
  }

  @Test fun fitPartsLetsASmallerPartUseRoomABiggerOneCouldNot() {
    assertEquals(listOf(0, 2), WidgetMath.fitParts(listOf(30f, 50f, 20f), listOf(0, 1, 2), 55f))
    assertEquals(emptyList<Int>(), WidgetMath.fitParts(listOf(30f), listOf(0), 29f))
  }

  @Test fun stableIdIsDeterministicAndNonNegative() {
    val a = WidgetMath.stableId("86abc123")
    assertEquals(a, WidgetMath.stableId("86abc123"))
    assertNotEquals(a, WidgetMath.stableId("86abc124"))
    listOf("", "x", "task-1", "__filter").forEach { assertTrue(WidgetMath.stableId(it) >= 0) }
  }

  @Test fun ellipsize() {
    assertEquals("short", WidgetMath.ellipsize("short", 10))
    assertEquals("abcd…", WidgetMath.ellipsize("abcdefghij", 5))
    assertFalse(WidgetMath.ellipsize("abcdefghij", 5).length > 5)
  }

  @Test fun sampleSizeKeepsLongEdgeUnderLimit() {
    assertEquals(1, WidgetMath.sampleSize(720, 400, 720))
    assertEquals(2, WidgetMath.sampleSize(1440, 900, 720))
    assertEquals(8, WidgetMath.sampleSize(3000, 4000, 720))
  }
}
