package org.catrobat.catroid.ui.design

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
    EXPANDED_MULTI
}

enum class DockCorner(val isLeft: Boolean, val isTop: Boolean) {
    TOP_LEFT(true, true),
    TOP_RIGHT(false, true),
    BOTTOM_LEFT(true, false),
    BOTTOM_RIGHT(false, false)
}

data class IslandTask(
    val id: String,
    val type: IslandType = IslandType.PROGRESS,
    val title: String,
    val subtitle: String? = null,
    val progress: Int = -1, // -1 = indeterminate, 0..100 = determinate
    val cancellable: Boolean = false,
    val cancelLabel: String = "Отменить",
    val actionLabel: String? = null,
    val onCancel: (() -> Unit)? = null,
    val onAction: (() -> Unit)? = null
)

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
