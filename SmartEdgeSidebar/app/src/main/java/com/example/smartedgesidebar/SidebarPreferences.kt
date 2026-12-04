package com.example.smartedgesidebar

import android.content.Context
import org.json.JSONObject

object SidebarPreferences {
    private const val FILE_NAME = "smart_edge_preferences"
    const val GESTURE_SWIPE_LEFT = "swipe_left"
    const val GESTURE_SWIPE_RIGHT = "swipe_right"
    const val GESTURE_SWIPE_UP = "swipe_up"
    const val GESTURE_SWIPE_DOWN = "swipe_down"
    const val GESTURE_TAP = "tap"
    const val GESTURE_DOUBLE_TAP = "double_tap"
    const val GESTURE_TRIPLE_TAP = "triple_tap"
    const val GESTURE_LONG_PRESS = "long_press"
    const val TOUCH_ZONE_TOP = "top"
    const val TOUCH_ZONE_BOTTOM = "bottom"
    private val zonedGestures = listOf(GESTURE_TAP, GESTURE_DOUBLE_TAP, GESTURE_TRIPLE_TAP, GESTURE_LONG_PRESS)
    const val DEFAULT_GESTURE_ACTION_DELAY_MS = 100
    const val DEFAULT_APP_MENU_LONG_PRESS_MS = 1_000

    internal fun tapGestureForCount(count: Int): String? = when (count) {
        1 -> GESTURE_TAP
        2 -> GESTURE_DOUBLE_TAP
        3 -> GESTURE_TRIPLE_TAP
        else -> null
    }

    private val gestureKeys = listOf(
        GESTURE_SWIPE_LEFT,
        GESTURE_SWIPE_RIGHT,
        GESTURE_SWIPE_UP,
        GESTURE_SWIPE_DOWN,
        GESTURE_TAP,
        GESTURE_DOUBLE_TAP,
        GESTURE_TRIPLE_TAP,
        GESTURE_LONG_PRESS
    )

    const val ACTION_NONE = "none"
    const val ACTION_TOGGLE_PANEL = "toggle_panel"
    const val ACTION_OPEN_PANEL = "open_panel"
    const val ACTION_CLOSE_PANEL = "close_panel"
    const val ACTION_OPEN_SETTINGS = "open_settings"
    const val ACTION_LAUNCH_APP = "launch_app"
    const val ACTION_VOLUME_UP = "volume_up"
    const val ACTION_VOLUME_DOWN = "volume_down"
    const val ACTION_VOLUME_MUTE = "volume_mute"
    const val ACTION_VOLUME_MAX = "volume_max"
    const val ACTION_TORCH = "torch"
    const val ACTION_CALCULATOR = "calculator"
    const val ACTION_MEDIA_PLAY_PAUSE = "media_play_pause"
    const val ACTION_MEDIA_NEXT = "media_next"
    const val ACTION_MEDIA_PREVIOUS = "media_previous"
    const val ACTION_SCREENSHOT = "screenshot"
    const val ACTION_NOTIFICATIONS = "notifications"
    const val ACTION_QUICK_SETTINGS = "quick_settings"
    const val ACTION_HOME = "home"
    const val ACTION_RECENTS = "recents"
    const val ACTION_LOCK_SCREEN = "lock_screen"

    data class Config(
        val iconSizeDp: Int = 60,
        val compactGrid: Boolean = true,
        val gridColumns: Int = 3,
        val gridSpacingDp: Int = 4,
        val hideFavoriteLabels: Boolean = false,
        val hideAllLabels: Boolean = false,
        val multiTapDelayMs: Int = 180,
        val gestureActionDelaysMs: Map<String, Int> = gestureKeys.associateWith { DEFAULT_GESTURE_ACTION_DELAY_MS },
        val touchZoneTopPercent: Map<String, Int> = zonedGestures.associateWith { 20 },
        val touchZoneBottomPercent: Map<String, Int> = zonedGestures.associateWith { 20 },
        val touchZoneActions: Map<String, Map<String, String>> = zonedGestures.associateWith {
            mapOf(TOUCH_ZONE_TOP to ACTION_NONE, TOUCH_ZONE_BOTTOM to ACTION_NONE)
        },
        val touchZoneTopColor: Long = 0xFF1565C0,
        val touchZoneBottomColor: Long = 0xFF8E24AA,
        val touchZoneGeneralColor: Long = 0L,
        val touchZonePreviewGesture: String = GESTURE_TAP,
        val appMenuLongPressAllMs: Int = DEFAULT_APP_MENU_LONG_PRESS_MS,
        val appMenuLongPressFavoritesMs: Int = DEFAULT_APP_MENU_LONG_PRESS_MS,
        val favoritesOnly: Boolean = false,
        val favoritePackages: Set<String> = emptySet(),
        val favoriteOrder: List<String> = emptyList(),
        val allOrder: List<String> = emptyList(),
        val fullView: Boolean = false,
        val panelWidthDp: Int = 260,
        val handleVisibleWidthDp: Int = 20,
        val handleHitWidthDp: Int = 56,
        val handleHeightDp: Int = 52,
        val handleMovable: Boolean = false,
        val handlePositionY: Int = -1,
        val handleColor: Long = 0xFF155B4D,
        val panelBackgroundColor: Long = 0xFF1B1B1D,
        val panelBackgroundAlpha: Int = 242,
        val selectedAppPackage: String? = null,
        val autoStartOnBoot: Boolean = false,
        val hiddenPackages: Set<String> = emptySet(),
        val customLabels: Map<String, String> = emptyMap(),
        val gestures: Map<String, String> = mapOf(
            GESTURE_SWIPE_LEFT to ACTION_TOGGLE_PANEL,
            GESTURE_SWIPE_RIGHT to ACTION_NONE,
            GESTURE_SWIPE_UP to ACTION_NONE,
            GESTURE_SWIPE_DOWN to ACTION_NONE,
            GESTURE_TAP to ACTION_TOGGLE_PANEL,
            GESTURE_DOUBLE_TAP to ACTION_NONE,
            GESTURE_TRIPLE_TAP to ACTION_NONE,
            GESTURE_LONG_PRESS to ACTION_NOTIFICATIONS
        )
    )

    internal data class FavoriteState(val packages: Set<String>, val order: List<String>)

    internal fun addFavoritesState(
        currentPackages: Set<String>,
        currentOrder: List<String>,
        requestedPackages: Set<String>
    ): FavoriteState {
        val additions = requestedPackages.filter { it.isNotBlank() }.distinct()
        val order = (currentOrder.filter { it.isNotBlank() }.distinct() + additions).distinct()
        return FavoriteState(currentPackages + additions, order)
    }

    internal fun removeFavoritesState(
        currentPackages: Set<String>,
        currentOrder: List<String>,
        removedPackages: Set<String>
    ): FavoriteState = FavoriteState(
        packages = currentPackages - removedPackages,
        order = currentOrder.filter { it.isNotBlank() && it !in removedPackages }.distinct()
    )

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): Config {
        val prefs = preferences(context)
        val defaults = Config()
        return Config(
            iconSizeDp = prefs.getInt("icon_size_dp", defaults.iconSizeDp).coerceIn(36, 88),
            gridColumns = prefs.getInt("grid_columns", defaults.gridColumns).coerceIn(1, 5),
            hideFavoriteLabels = prefs.getBoolean("hide_favorite_labels", defaults.hideFavoriteLabels),
            hideAllLabels = prefs.getBoolean("hide_all_labels", defaults.hideAllLabels),
            favoritesOnly = prefs.getBoolean("favorites_only", defaults.favoritesOnly),
            gestureActionDelaysMs = gestureKeys.associateWith { gesture ->
                prefs.getInt("gesture_action_delay_$gesture", DEFAULT_GESTURE_ACTION_DELAY_MS).coerceIn(100, 3_000)
            },
            touchZoneTopPercent = zonedGestures.associateWith { gesture ->
                prefs.getInt("touch_zone_top_percent_$gesture", 20).coerceIn(0, 100)
            },
            touchZoneBottomPercent = zonedGestures.associateWith { gesture ->
                prefs.getInt("touch_zone_bottom_percent_$gesture", 20).coerceIn(0, 100)
            },
            touchZoneActions = zonedGestures.associateWith { gesture ->
                mapOf(
                    TOUCH_ZONE_TOP to (prefs.getString("touch_zone_top_action_$gesture", ACTION_NONE) ?: ACTION_NONE),
                    TOUCH_ZONE_BOTTOM to (prefs.getString("touch_zone_bottom_action_$gesture", ACTION_NONE) ?: ACTION_NONE)
                )
            },
            touchZoneTopColor = prefs.getLong("touch_zone_top_color", defaults.touchZoneTopColor),
            touchZoneBottomColor = prefs.getLong("touch_zone_bottom_color", defaults.touchZoneBottomColor),
            touchZoneGeneralColor = prefs.getLong("touch_zone_general_color", defaults.touchZoneGeneralColor),
            touchZonePreviewGesture = prefs.getString("touch_zone_preview_gesture", defaults.touchZonePreviewGesture)
                ?.takeIf { it in zonedGestures } ?: defaults.touchZonePreviewGesture,
            appMenuLongPressAllMs = prefs.getInt("app_menu_long_press_all_ms", defaults.appMenuLongPressAllMs).coerceIn(100, 2_000),
            appMenuLongPressFavoritesMs = prefs.getInt("app_menu_long_press_favorites_ms", defaults.appMenuLongPressFavoritesMs).coerceIn(100, 2_000),
            favoritePackages = prefs.getStringSet("favorite_packages", emptySet())?.toSet() ?: emptySet(),
            favoriteOrder = prefs.getString("favorite_order", "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
            allOrder = prefs.getString("all_order", "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
            fullView = prefs.getBoolean("full_view", defaults.fullView),
            panelWidthDp = prefs.getInt("panel_width_dp", run {
                val columns = prefs.getInt("grid_columns", defaults.gridColumns).coerceIn(1, 5)
                val rawIcon = prefs.getInt("icon_size_dp", defaults.iconSizeDp).coerceIn(36, 88)
                val compact = prefs.getBoolean("compact_grid", defaults.compactGrid)
                val icon = if (compact) minOf(rawIcon, 44) else rawIcon
                val spacing = prefs.getInt("grid_spacing_dp", defaults.gridSpacingDp).coerceIn(0, 18)
                maxOf(260, columns * (icon + if (compact) 12 else 20) + (columns - 1) * spacing + if (compact) 8 else 16)
            }).coerceIn(160, 360),
            compactGrid = prefs.getBoolean("compact_grid", defaults.compactGrid),
            gridSpacingDp = prefs.getInt("grid_spacing_dp", defaults.gridSpacingDp).coerceIn(0, 18),
            multiTapDelayMs = prefs.getInt("multi_tap_delay_ms", defaults.multiTapDelayMs).coerceIn(100, 300),
            handleVisibleWidthDp = prefs.getInt("handle_visible_width_dp", defaults.handleVisibleWidthDp).coerceIn(1, 72),
            handleHitWidthDp = prefs.getInt("handle_hit_width_dp", defaults.handleHitWidthDp).coerceIn(1, 100),
            handleHeightDp = prefs.getInt("handle_height_dp", defaults.handleHeightDp).coerceIn(1, 300),
            handleMovable = prefs.getBoolean("handle_movable", defaults.handleMovable),
            handlePositionY = prefs.getInt("handle_position_y", defaults.handlePositionY),
            handleColor = prefs.getLong("handle_color", defaults.handleColor),
            panelBackgroundColor = prefs.getLong("panel_background_color", defaults.panelBackgroundColor),
            panelBackgroundAlpha = prefs.getInt("panel_background_alpha", defaults.panelBackgroundAlpha).coerceIn(0, 255),
            selectedAppPackage = prefs.getString("selected_app_package", null),
            autoStartOnBoot = prefs.getBoolean("auto_start_on_boot", defaults.autoStartOnBoot),
            hiddenPackages = prefs.getStringSet("hidden_packages", emptySet())?.toSet() ?: emptySet(),
            customLabels = runCatching {
                val json = JSONObject(prefs.getString("custom_labels", "{}") ?: "{}")
                buildMap { json.keys().forEach { key -> put(key, json.optString(key)) } }
            }.getOrDefault(emptyMap()),
            gestures = mapOf(
                GESTURE_SWIPE_LEFT to (prefs.getString(GESTURE_SWIPE_LEFT, defaults.gestures.getValue(GESTURE_SWIPE_LEFT)) ?: ACTION_NONE),
                GESTURE_SWIPE_RIGHT to (prefs.getString(GESTURE_SWIPE_RIGHT, defaults.gestures.getValue(GESTURE_SWIPE_RIGHT)) ?: ACTION_NONE),
                GESTURE_SWIPE_UP to (prefs.getString(GESTURE_SWIPE_UP, defaults.gestures.getValue(GESTURE_SWIPE_UP)) ?: ACTION_NONE),
                GESTURE_SWIPE_DOWN to (prefs.getString(GESTURE_SWIPE_DOWN, defaults.gestures.getValue(GESTURE_SWIPE_DOWN)) ?: ACTION_NONE),
                GESTURE_TAP to (prefs.getString(GESTURE_TAP, defaults.gestures.getValue(GESTURE_TAP)) ?: ACTION_NONE),
                GESTURE_DOUBLE_TAP to (prefs.getString(GESTURE_DOUBLE_TAP, defaults.gestures.getValue(GESTURE_DOUBLE_TAP)) ?: ACTION_NONE),
                GESTURE_TRIPLE_TAP to (prefs.getString(GESTURE_TRIPLE_TAP, defaults.gestures.getValue(GESTURE_TRIPLE_TAP)) ?: ACTION_NONE),
                GESTURE_LONG_PRESS to (prefs.getString(GESTURE_LONG_PRESS, defaults.gestures.getValue(GESTURE_LONG_PRESS)) ?: ACTION_NONE)
            )
        )
    }

    fun setIconSize(context: Context, value: Int) = preferences(context).edit().putInt("icon_size_dp", value.coerceIn(36, 88)).apply()
    fun setCompactGrid(context: Context, value: Boolean) = preferences(context).edit().putBoolean("compact_grid", value).apply()
    fun setGridColumns(context: Context, value: Int) = preferences(context).edit().putInt("grid_columns", value.coerceIn(1, 5)).apply()
    fun setHideFavoriteLabels(context: Context, value: Boolean) = preferences(context).edit().putBoolean("hide_favorite_labels", value).apply()
    fun setHideAllLabels(context: Context, value: Boolean) = preferences(context).edit().putBoolean("hide_all_labels", value).apply()
    fun setGridSpacing(context: Context, value: Int) = preferences(context).edit().putInt("grid_spacing_dp", value.coerceIn(0, 18)).apply()
    fun setMultiTapDelay(context: Context, value: Int) = preferences(context).edit().putInt("multi_tap_delay_ms", value.coerceIn(100, 300)).apply()
    fun setGestureActionDelay(context: Context, gesture: String, value: Int) {
        if (gesture !in gestureKeys) return
        preferences(context).edit().putInt("gesture_action_delay_$gesture", value.coerceIn(100, 3_000)).apply()
    }
    fun setTouchZonePercentage(context: Context, gesture: String, zone: String, value: Int) {
        if (gesture !in zonedGestures || zone !in setOf(TOUCH_ZONE_TOP, TOUCH_ZONE_BOTTOM)) return
        preferences(context).edit().putInt("touch_zone_${zone}_percent_$gesture", value.coerceIn(0, 100)).apply()
    }
    fun setTouchZoneAction(context: Context, gesture: String, zone: String, action: String) {
        if (gesture !in zonedGestures || zone !in setOf(TOUCH_ZONE_TOP, TOUCH_ZONE_BOTTOM)) return
        preferences(context).edit().putString("touch_zone_${zone}_action_$gesture", action).apply()
    }
    fun setTouchZonePreviewGesture(context: Context, gesture: String) {
        if (gesture !in zonedGestures) return
        preferences(context).edit().putString("touch_zone_preview_gesture", gesture).apply()
    }
    fun setTouchZoneColor(context: Context, zone: String, color: Long) {
        val key = when (zone) {
            TOUCH_ZONE_TOP -> "touch_zone_top_color"
            TOUCH_ZONE_BOTTOM -> "touch_zone_bottom_color"
            "general" -> "touch_zone_general_color"
            else -> return
        }
        preferences(context).edit().putLong(key, color or 0xFF000000).apply()
    }

    internal fun selectTouchZoneAction(
        yPercent: Int,
        topPercent: Int,
        bottomPercent: Int,
        topAction: String,
        bottomAction: String,
        generalAction: String
    ): String = when {
        topPercent.coerceIn(0, 100) > 0 && yPercent.coerceIn(0, 100) <= topPercent.coerceIn(0, 100) && topAction != ACTION_NONE -> topAction
        bottomPercent.coerceIn(0, 100) > 0 && yPercent.coerceIn(0, 100) >= 100 - bottomPercent.coerceIn(0, 100) && bottomAction != ACTION_NONE -> bottomAction
        else -> generalAction
    }
    fun setAppMenuLongPressAll(context: Context, value: Int) =
        preferences(context).edit().putInt("app_menu_long_press_all_ms", value.coerceIn(100, 2_000)).apply()
    fun setAppMenuLongPressFavorites(context: Context, value: Int) =
        preferences(context).edit().putInt("app_menu_long_press_favorites_ms", value.coerceIn(100, 2_000)).apply()
    fun setFavoritesOnly(context: Context, value: Boolean) = preferences(context).edit().putBoolean("favorites_only", value).apply()
    fun setFullView(context: Context, value: Boolean) = preferences(context).edit().putBoolean("full_view", value).apply()
    fun setPanelWidth(context: Context, value: Int) = preferences(context).edit().putInt("panel_width_dp", value.coerceIn(160, 360)).apply()
    fun setHandleVisibleWidth(context: Context, value: Int) = preferences(context).edit().putInt("handle_visible_width_dp", value.coerceIn(1, 72)).apply()
    fun setHandleHitWidth(context: Context, value: Int) = preferences(context).edit().putInt("handle_hit_width_dp", value.coerceIn(1, 100)).apply()
    fun setHandleHeight(context: Context, value: Int) = preferences(context).edit().putInt("handle_height_dp", value.coerceIn(1, 300)).apply()
    fun setHandleMovable(context: Context, value: Boolean) = preferences(context).edit().putBoolean("handle_movable", value).apply()
    fun setHandlePositionY(context: Context, value: Int) = preferences(context).edit().putInt("handle_position_y", value.coerceAtLeast(0)).apply()
    fun setHandleColor(context: Context, value: Long) = preferences(context).edit().putLong("handle_color", value).apply()
    fun setAutoStartOnBoot(context: Context, enabled: Boolean) = preferences(context).edit().putBoolean("auto_start_on_boot", enabled).apply()
    fun setSelectedApp(context: Context, packageName: String?) = preferences(context).edit().putString("selected_app_package", packageName).apply()
    fun setFavoriteOrder(context: Context, packages: List<String>) =
        persistVisibleOrder(context, "favorite_order", packages)
    fun setAllOrder(context: Context, packages: List<String>) =
        persistVisibleOrder(context, "all_order", packages)
    fun rememberInstalledApps(context: Context, packageNames: List<String>) {
        val prefs = preferences(context)
        val order = prefs.getString("all_order", "")?.split('\n')
            ?.filter { it.isNotBlank() }?.distinct()?.toMutableList() ?: mutableListOf()
        var changed = false
        packageNames.filter { it.isNotBlank() }.distinct().forEach { packageName ->
            if (packageName !in order) {
                order.add(packageName)
                changed = true
            }
        }
        if (changed) prefs.edit().putString("all_order", order.joinToString("\n")).apply()
    }
    fun setPanelBackgroundColor(context: Context, color: Long) =
        preferences(context).edit().putLong("panel_background_color", color or 0xFF000000).apply()
    fun setPanelBackgroundAlpha(context: Context, alpha: Int) =
        preferences(context).edit().putInt("panel_background_alpha", alpha.coerceIn(0, 255)).apply()

    /** Replace only the displayed slots in one preference write; hidden/stale package slots stay fixed. */
    private fun persistVisibleOrder(context: Context, key: String, visiblePackages: List<String>) {
        val prefs = preferences(context)
        val oldOrder = prefs.getString(key, "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        val order = mergeVisibleOrder(oldOrder, visiblePackages)
        prefs.edit().putString(key, order.joinToString("\n")).apply()
    }

    internal fun mergeVisibleOrder(previousOrder: List<String>, visiblePackages: List<String>): List<String> {
        val visible = visiblePackages.distinct()
        val visibleSet = visible.toSet()
        val order = previousOrder.distinct().toMutableList()
        visible.forEach { packageName -> if (packageName !in order) order.add(packageName) }
        var nextVisible = 0
        for (index in order.indices) {
            if (order[index] in visibleSet && nextVisible < visible.size) {
                order[index] = visible[nextVisible++]
            }
        }
        return order
    }

    /** Swaps exactly the two requested entries; all other positions remain unchanged. */
    fun swapFavoritePositions(packages: List<String>, firstPackage: String, secondPackage: String): List<String> {
        val order = packages.toMutableList()
        val first = order.indexOf(firstPackage)
        val second = order.indexOf(secondPackage)
        if (first >= 0 && second >= 0 && first != second) {
            val item = order[first]
            order[first] = order[second]
            order[second] = item
        }
        return order
    }

    fun toggleFavorite(context: Context, packageName: String) {
        val prefs = preferences(context)
        val favorites = prefs.getStringSet("favorite_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        val wasAdded = favorites.add(packageName)
        if (!wasAdded) favorites.remove(packageName)
        val hidden = prefs.getStringSet("hidden_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        if (wasAdded) hidden.remove(packageName)
        prefs.edit().putStringSet("favorite_packages", favorites.toSet())
            .putStringSet("hidden_packages", hidden.toSet()).apply()
    }

    fun addPackagesToFavorites(context: Context, packageNames: Set<String>) {
        if (packageNames.none { it.isNotBlank() }) return
        val prefs = preferences(context)
        val favorites = prefs.getStringSet("favorite_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        val hidden = prefs.getStringSet("hidden_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        val favoriteOrder = prefs.getString("favorite_order", "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        val updated = addFavoritesState(favorites, favoriteOrder, packageNames)
        hidden.removeAll(packageNames)
        prefs.edit()
            .putStringSet("favorite_packages", updated.packages)
            .putStringSet("hidden_packages", hidden.toSet())
            .putString("favorite_order", updated.order.joinToString("\n"))
            .apply()
    }

    /** Removes apps from the Favorites tab only; it never marks them globally hidden. */
    fun removeFavorites(context: Context, packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        val prefs = preferences(context)
        val favorites = prefs.getStringSet("favorite_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        val favoriteOrder = prefs.getString("favorite_order", "")?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
        val updated = removeFavoritesState(favorites, favoriteOrder, packageNames)
        prefs.edit()
            .putStringSet("favorite_packages", updated.packages)
            .putString("favorite_order", updated.order.joinToString("\n"))
            .apply()
    }

    fun setCustomLabel(context: Context, packageName: String, label: String?) {
        val prefs = preferences(context)
        val json = runCatching { JSONObject(prefs.getString("custom_labels", "{}") ?: "{}") }
            .getOrDefault(JSONObject())
        if (label.isNullOrBlank()) json.remove(packageName) else json.put(packageName, label.trim())
        prefs.edit().putString("custom_labels", json.toString()).apply()
    }

    /** Hides a launcher entry from Smart Edge and removes its personal metadata; it does not uninstall the app. */
    fun hidePackage(context: Context, packageName: String) {
        hidePackages(context, setOf(packageName))
    }

    /** Removes multiple launcher entries from Smart Edge without uninstalling their Android packages. */
    fun hidePackages(context: Context, packageNames: Set<String>) {
        if (packageNames.isEmpty()) return
        val prefs = preferences(context)
        val hidden = prefs.getStringSet("hidden_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        hidden.addAll(packageNames)
        val favorites = prefs.getStringSet("favorite_packages", emptySet())?.toMutableSet() ?: mutableSetOf()
        favorites.removeAll(packageNames)
        val order = prefs.getString("favorite_order", "")?.split('\n')
            ?.filter { it.isNotBlank() && it !in packageNames } ?: emptyList()
        val json = runCatching { JSONObject(prefs.getString("custom_labels", "{}") ?: "{}") }.getOrDefault(JSONObject())
        packageNames.forEach(json::remove)
        val editor = prefs.edit()
            .putStringSet("hidden_packages", hidden.toSet())
            .putStringSet("favorite_packages", favorites.toSet())
            .putString("favorite_order", order.joinToString("\n"))
            .putString("custom_labels", json.toString())
        if (prefs.getString("selected_app_package", null) in packageNames) editor.remove("selected_app_package")
        editor.apply()
    }

    fun isFavorite(context: Context, packageName: String): Boolean =
        packageName in (preferences(context).getStringSet("favorite_packages", emptySet()) ?: emptySet())

    fun setGesture(context: Context, gesture: String, action: String) =
        preferences(context).edit().putString(gesture, action).apply()

    fun actionLabel(action: String): String = when (action) {
        ACTION_TOGGLE_PANEL -> "Abrir/cerrar panel"
        ACTION_OPEN_PANEL -> "Abrir panel"
        ACTION_CLOSE_PANEL -> "Cerrar panel"
        ACTION_OPEN_SETTINGS -> "Abrir ajustes"
        ACTION_LAUNCH_APP -> "Abrir app seleccionada"
        ACTION_VOLUME_UP -> "Subir volumen"
        ACTION_VOLUME_DOWN -> "Bajar volumen"
        ACTION_VOLUME_MUTE -> "Silenciar/restaurar medios"
        ACTION_VOLUME_MAX -> "Volumen máximo"
        ACTION_TORCH -> "Alternar linterna"
        ACTION_CALCULATOR -> "Abrir calculadora"
        ACTION_MEDIA_PLAY_PAUSE -> "Reproducir/pausar medios"
        ACTION_MEDIA_NEXT -> "Siguiente pista"
        ACTION_MEDIA_PREVIOUS -> "Pista anterior"
        ACTION_SCREENSHOT -> "Captura de pantalla"
        ACTION_NOTIFICATIONS -> "Abrir notificaciones / barra superior"
        ACTION_QUICK_SETTINGS -> "Abrir Ajustes rápidos"
        ACTION_HOME -> "Inicio (ocultar apps abiertas)"
        ACTION_RECENTS -> "Ver apps abiertas (Recientes)"
        ACTION_LOCK_SCREEN -> "Apagar pantalla"
        else -> "Sin acción"
    }

    val availableActions: List<Pair<String, String>> = listOf(
        ACTION_NONE to "Sin acción",
        ACTION_TOGGLE_PANEL to "Abrir/cerrar panel",
        ACTION_OPEN_PANEL to "Abrir panel",
        ACTION_CLOSE_PANEL to "Cerrar panel",
        ACTION_OPEN_SETTINGS to "Abrir ajustes",
        ACTION_LAUNCH_APP to "Abrir app seleccionada",
        ACTION_VOLUME_UP to "Subir volumen",
        ACTION_VOLUME_DOWN to "Bajar volumen",
        ACTION_VOLUME_MUTE to "Silenciar/restaurar medios",
        ACTION_VOLUME_MAX to "Volumen máximo",
        ACTION_TORCH to "Alternar linterna",
        ACTION_CALCULATOR to "Abrir calculadora",
        ACTION_MEDIA_PLAY_PAUSE to "Reproducir/pausar medios",
        ACTION_MEDIA_NEXT to "Siguiente pista",
        ACTION_MEDIA_PREVIOUS to "Pista anterior",
        ACTION_SCREENSHOT to "Captura de pantalla",
        ACTION_NOTIFICATIONS to "Abrir notificaciones / barra superior",
        ACTION_QUICK_SETTINGS to "Abrir Ajustes rápidos",
        ACTION_HOME to "Inicio (ocultar apps abiertas)",
        ACTION_RECENTS to "Ver apps abiertas (Recientes)",
        ACTION_LOCK_SCREEN to "Apagar pantalla"
    )
}
