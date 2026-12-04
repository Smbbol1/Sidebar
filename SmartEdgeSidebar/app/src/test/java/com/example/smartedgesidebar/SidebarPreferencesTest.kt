package com.example.smartedgesidebar

import org.junit.Assert.assertEquals
import org.junit.Test

class SidebarPreferencesTest {
    @Test
    fun tapCounterMapsSingleDoubleAndTripleGestures() {
        assertEquals(SidebarPreferences.GESTURE_TAP, SidebarPreferences.tapGestureForCount(1))
        assertEquals(SidebarPreferences.GESTURE_DOUBLE_TAP, SidebarPreferences.tapGestureForCount(2))
        assertEquals(SidebarPreferences.GESTURE_TRIPLE_TAP, SidebarPreferences.tapGestureForCount(3))
        assertEquals(null, SidebarPreferences.tapGestureForCount(0))
        assertEquals(null, SidebarPreferences.tapGestureForCount(4))
    }

    @Test
    fun doubleAndTripleTapCanRouteToTheirOwnEdgeActions() {
        listOf(
            SidebarPreferences.GESTURE_DOUBLE_TAP to "double",
            SidebarPreferences.GESTURE_TRIPLE_TAP to "triple"
        ).forEach { (gesture, name) ->
            assertEquals(
                "${name}_top",
                SidebarPreferences.selectTouchZoneAction(10, 20, 20, "${name}_top", "${name}_bottom", "${name}_general")
            )
            assertEquals(
                "${name}_bottom",
                SidebarPreferences.selectTouchZoneAction(90, 20, 20, "${name}_top", "${name}_bottom", "${name}_general")
            )
            assertEquals(
                "${name}_general",
                SidebarPreferences.selectTouchZoneAction(50, 20, 20, "${name}_top", "${name}_bottom", "${name}_general")
            )
            assertEquals(gesture, SidebarPreferences.tapGestureForCount(if (name == "double") 2 else 3))
        }
    }

    @Test
    fun swapWithLastFavoriteSwapsOnlyTheTwoPositions() {
        val input = listOf("app-1", "app-2", "app-3", "app-4", "app-5", "app-6")

        val result = SidebarPreferences.swapFavoritePositions(input, "app-1", "app-6")

        assertEquals(listOf("app-6", "app-2", "app-3", "app-4", "app-5", "app-1"), result)
    }

    @Test
    fun swapBetweenMiddlePositionsDoesNotShiftInterveningFavorites() {
        val input = listOf("app-1", "app-2", "app-3", "app-4", "app-5")

        val result = SidebarPreferences.swapFavoritePositions(input, "app-2", "app-4")

        assertEquals(listOf("app-1", "app-4", "app-3", "app-2", "app-5"), result)
    }

    @Test
    fun persistingVisibleOrderKeepsHiddenSlotsFixed() {
        val previous = listOf("app-1", "hidden.app", "app-2", "app-3")

        val merged = SidebarPreferences.mergeVisibleOrder(
            previousOrder = previous,
            visiblePackages = listOf("app-3", "app-2", "app-1")
        )

        assertEquals(listOf("app-3", "hidden.app", "app-2", "app-1"), merged)
    }

    @Test
    fun swappingSameOrMissingPackageLeavesOrderUnchanged() {
        val input = listOf("app-1", "app-2", "app-3")

        assertEquals(input, SidebarPreferences.swapFavoritePositions(input, "app-2", "app-2"))
        assertEquals(input, SidebarPreferences.swapFavoritePositions(input, "missing", "app-3"))
    }

    @Test
    fun addingFavoriteIsIdempotentAndPreservesExistingOrder() {
        val result = SidebarPreferences.addFavoritesState(
            currentPackages = setOf("app-1", "app-2"),
            currentOrder = listOf("app-2", "app-1"),
            requestedPackages = setOf("app-2", "app-3")
        )

        assertEquals(setOf("app-1", "app-2", "app-3"), result.packages)
        assertEquals(listOf("app-2", "app-1", "app-3"), result.order)
    }

    @Test
    fun removingFavoriteLeavesOtherFavoritesAndOrderUnchanged() {
        val result = SidebarPreferences.removeFavoritesState(
            currentPackages = setOf("app-1", "app-2", "app-3"),
            currentOrder = listOf("app-2", "app-1", "app-3"),
            removedPackages = setOf("app-1")
        )

        assertEquals(setOf("app-2", "app-3"), result.packages)
        assertEquals(listOf("app-2", "app-3"), result.order)
    }

    @Test
    fun lockScreenActionIsAvailableForGestureAssignment() {
        assertEquals("Apagar pantalla", SidebarPreferences.actionLabel(SidebarPreferences.ACTION_LOCK_SCREEN))
        assertEquals(
            "Apagar pantalla",
            SidebarPreferences.availableActions.first { it.first == SidebarPreferences.ACTION_LOCK_SCREEN }.second
        )
    }

    @Test
    fun touchZonesChooseTopBottomOrGeneralAction() {
        assertEquals(
            "top",
            SidebarPreferences.selectTouchZoneAction(10, 20, 20, "top", "bottom", "general")
        )
        assertEquals(
            "bottom",
            SidebarPreferences.selectTouchZoneAction(90, 20, 20, "top", "bottom", "general")
        )
        assertEquals(
            "general",
            SidebarPreferences.selectTouchZoneAction(50, 20, 20, "top", "bottom", "general")
        )
    }

    @Test
    fun zeroPercentDisablesEdgeAndOverlappingEdgesPreferTop() {
        assertEquals(
            "general",
            SidebarPreferences.selectTouchZoneAction(0, 0, 0, "top", "bottom", "general")
        )
        assertEquals(
            "top",
            SidebarPreferences.selectTouchZoneAction(50, 60, 60, "top", "bottom", "general")
        )
    }

    @Test
    fun newRightSwipeIsIndependentAndDefaultsToNoActionAt100Ms() {
        val defaults = SidebarPreferences.Config()

        assertEquals(SidebarPreferences.ACTION_NONE, defaults.gestures[SidebarPreferences.GESTURE_SWIPE_RIGHT])
        assertEquals(100, defaults.gestureActionDelaysMs[SidebarPreferences.GESTURE_SWIPE_RIGHT])
        assertEquals(180, defaults.multiTapDelayMs)
        assertEquals(SidebarPreferences.ACTION_NOTIFICATIONS, defaults.gestures[SidebarPreferences.GESTURE_LONG_PRESS])
    }

    @Test
    fun longPressZonesUseTheSameTopBottomGeneralRouting() {
        assertEquals(
            "top_action",
            SidebarPreferences.selectTouchZoneAction(12, 20, 25, "top_action", "bottom_action", "general_action")
        )
        assertEquals(
            "bottom_action",
            SidebarPreferences.selectTouchZoneAction(90, 20, 25, "top_action", "bottom_action", "general_action")
        )
        assertEquals(
            "general_action",
            SidebarPreferences.selectTouchZoneAction(55, 20, 25, "top_action", "bottom_action", "general_action")
        )
    }
}
