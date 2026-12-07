package org.catrobat.catroid.ui.design

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import androidx.annotation.DrawableRes

enum class IslandType {
    INFO,
    SUCCESS,
    ERROR,
    PROGRESS
}

enum class IslandMode {
    HIDDEN,
    COMPACT_PILL,
    DOCKED_ORB,
    EXPANDED_SINGLE,
    EXPANDED_MULTI,
    CONFIRM_CANCEL
}

enum class DockCorner(val isLeft: Boolean, val isTop: Boolean) {
    TOP_LEFT(true, true),
    TOP_RIGHT(false, true),
    BOTTOM_LEFT(true, false),
    BOTTOM_RIGHT(false, false)
}

sealed class IslandVisual {
    object MorphingLoader : IslandVisual()
    data class Icon(
        @DrawableRes val resId: Int,
        val tintColor: Int? = null,
        val pulse: Boolean = false
    ) : IslandVisual()
    data class CustomCanvas(
        val drawer: (Canvas, RectF, Long) -> Unit
    ) : IslandVisual()
}

sealed class IslandProgressMode {
    data class WavyBar(val percent: Int) : IslandProgressMode()
    object IndeterminateWave : IslandProgressMode()
    data class Steps(val current: Int, val total: Int) : IslandProgressMode()
    object None : IslandProgressMode()
}

enum class IslandActionStyle {
    PRIMARY,
    TONAL,
    DANGER
}

data class IslandAction(
    val label: String,
    val style: IslandActionStyle = IslandActionStyle.TONAL,
    val dismissAfterClick: Boolean = false,
    val onClick: () -> Unit
)

data class IslandTask(
    val id: String,
    val type: IslandType = IslandType.PROGRESS,
    val title: String,
    val subtitle: String? = null,
    val progress: Int = -1, // -1 = indeterminate, 0..100 = determinate
    val visual: IslandVisual = IslandVisual.MorphingLoader,
    val progressMode: IslandProgressMode? = null,
    val accentColor: Int? = null,
    val badges: List<String> = emptyList(),
    val footerMeta: String? = null,
    val actions: List<IslandAction> = emptyList(),
    val customBody: ((Context) -> View)? = null,
    val cancellable: Boolean = false,
    val cancelLabel: String = "Отменить",
    val actionLabel: String? = null,
    val onCancel: (() -> Unit)? = null,
    val onAction: (() -> Unit)? = null
) {
    fun resolvedProgressMode(): IslandProgressMode {
        progressMode?.let { return it }
        if (type != IslandType.PROGRESS) return IslandProgressMode.None
        return if (progress in 0..100) IslandProgressMode.WavyBar(progress) else IslandProgressMode.IndeterminateWave
    }

    fun effectivePercent(): Int {
        return when (val pm = resolvedProgressMode()) {
            is IslandProgressMode.WavyBar -> pm.percent.coerceIn(0, 100)
            is IslandProgressMode.Steps -> if (pm.total > 0) ((pm.current * 100) / pm.total).coerceIn(0, 100) else -1
            else -> -1
        }
    }
}

data class IslandToast(
    val type: IslandType,
    val title: String,
    val subtitle: String? = null,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

data class IslandSnapshot(
    val tasks: List<IslandTask>,
    val activeToast: IslandToast?,
    val aggregateProgress: Int
)
