package org.catrobat.catroid.ui.design

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.database.DataSetObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.preference.ListPreference
import android.preference.Preference
import android.preference.PreferenceCategory
import android.preference.PreferenceScreen
import android.preference.TwoStatePreference
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListAdapter
import android.widget.ListView
import android.widget.TextView
import android.widget.WrapperListAdapter
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import org.catrobat.catroid.R
import java.util.WeakHashMap

object NcPreferenceStyler {

    private const val TAG_SWITCH_CONTAINER = "nc_pref_switch_container"
    private const val TAG_CHEVRON = "nc_pref_chevron"
    private val hookedLists = WeakHashMap<ListView, Boolean>()

    @JvmStatic
    fun setupSettingsActivity(activity: AppCompatActivity) {
        val bg = ContextCompat.getColor(activity, R.color.nc_bg)
        activity.window?.decorView?.setBackgroundColor(bg)

        val toolbar = activity.findViewById<Toolbar?>(R.id.toolbar)
        toolbar?.apply {
            setBackgroundColor(Color.TRANSPARENT)
            elevation = 0f
            setTitleTextColor(ContextCompat.getColor(activity, R.color.nc_text_primary))
            MotionKit.attachToolbarSpring(this)
        }

        val scrim = activity.findViewById<View?>(R.id.nc_toolbar_scrim)
        val contentFrame = activity.findViewById<ViewGroup?>(R.id.content_frame) ?: return
        contentFrame.setBackgroundColor(bg)

        val scanAndStyle = {
            findListViews(contentFrame).forEach { lv ->
                stylePreferenceListView(lv, scrim)
            }
        }

        contentFrame.viewTreeObserver.addOnPreDrawListener {
            scanAndStyle()
            true
        }
        contentFrame.post(scanAndStyle)

        @Suppress("DEPRECATION")
        activity.fragmentManager.addOnBackStackChangedListener {
            scanAndStyle()
            contentFrame.post(scanAndStyle)
        }
    }

    @JvmStatic
    fun stylePreferenceDialog(dialog: Dialog?) {
        val window = dialog?.window ?: return
        val context = dialog.context
        val bg = ContextCompat.getColor(context, R.color.nc_bg)
        window.decorView.setBackgroundColor(bg)
        val decor = window.decorView as? ViewGroup ?: return
        decor.post {
            decor.findViewById<Toolbar?>(R.id.toolbar)?.apply {
                setBackgroundColor(bg)
                elevation = 0f
                setTitleTextColor(ContextCompat.getColor(context, R.color.nc_text_primary))
                MotionKit.attachToolbarSpring(this)
            }
            findListViews(decor).forEach { lv ->
                stylePreferenceListView(lv, null)
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun stylePreferenceListView(listView: ListView, activityScrim: View? = null) {
        val adapter = listView.adapter ?: return
        if (adapter !is NcPreferenceAdapterWrapper) {
            listView.adapter = NcPreferenceAdapterWrapper(adapter)
        }

        val scrim = activityScrim ?: listView.rootView?.findViewById<View?>(R.id.nc_toolbar_scrim)
        val density = listView.resources.displayMetrics.density
        val fadePx = (28f * density).coerceAtLeast(1f)

        fun updateScrimAlpha() {
            scrim ?: return
            val firstPos = listView.firstVisiblePosition
            val offset = if (firstPos > 0) {
                fadePx
            } else {
                val firstChild = listView.getChildAt(0)
                if (firstChild == null) 0f
                else (listView.paddingTop - firstChild.top).toFloat().coerceAtLeast(0f)
            }
            scrim.alpha = (offset / fadePx).coerceIn(0f, 1f)
        }

        if (hookedLists.put(listView, true) == true) {
            if (scrim != null) {
                scrim.animate().cancel()
                val firstPos = listView.firstVisiblePosition
                val offset = if (firstPos > 0) fadePx else {
                    val c = listView.getChildAt(0)
                    if (c == null) 0f else (listView.paddingTop - c.top).toFloat().coerceAtLeast(0f)
                }
                scrim.animate().alpha((offset / fadePx).coerceIn(0f, 1f)).setDuration(150L).start()
            }
            return
        }

        val bg = ContextCompat.getColor(listView.context, R.color.nc_bg)
        listView.setBackgroundColor(bg)
        listView.cacheColorHint = bg
        listView.divider = ColorDrawable(Color.TRANSPARENT)
        listView.dividerHeight = (3f * density).toInt().coerceAtLeast(1)
        listView.selector = ColorDrawable(Color.TRANSPARENT)
        listView.clipToPadding = false
        listView.isVerticalScrollBarEnabled = false

        val applyPadding: (Boolean) -> Unit = { resetTop ->
            val w = if (listView.width > 0) listView.width else listView.resources.displayMetrics.widthPixels
            val maxW = listView.resources.getDimensionPixelSize(R.dimen.nc_content_max_width)
            val minMargin = (16f * density).toInt()
            val sidePad = if (w > maxW + minMargin * 2) (w - maxW) / 2 else minMargin
            val topPad = if (scrim != null) {
                MotionKit.resolveActionBarHeight(listView.context) + (8f * density).toInt()
            } else {
                (12f * density).toInt()
            }
            val bottomPad = (112f * density).toInt()
            if (listView.paddingLeft != sidePad || listView.paddingTop != topPad || listView.paddingBottom != bottomPad) {
                listView.setPadding(sidePad, topPad, sidePad, bottomPad)
            }
            if (resetTop) {
                listView.setSelectionFromTop(0, topPad)
            }
        }

        applyPadding(true)
        listView.post {
            applyPadding(false)
            updateScrimAlpha()
        }

        listView.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if ((right - left) != (oldRight - oldLeft)) {
                applyPadding(false)
            }
        }

        if (scrim != null) {
            listView.setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {}
                override fun onScroll(
                    view: AbsListView?,
                    firstVisibleItem: Int,
                    visibleItemCount: Int,
                    totalItemCount: Int
                ) {
                    updateScrimAlpha()
                }
            })
        }
    }

    private fun findListViews(root: View): List<ListView> {
        val result = mutableListOf<ListView>()
        if (root is ListView) {
            result.add(root)
            return result
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                result.addAll(findListViews(root.getChildAt(i)))
            }
        }
        return result
    }

    private class NonInterceptSwitchHost(context: Context) : FrameLayout(context) {
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true
        override fun onTouchEvent(event: MotionEvent): Boolean = false
    }

    @Suppress("DEPRECATION")
    private class NcPreferenceAdapterWrapper(
        private val wrapped: ListAdapter
    ) : WrapperListAdapter {

        override fun getWrappedAdapter(): ListAdapter = wrapped

        override fun getCount(): Int = wrapped.count
        override fun getItem(position: Int): Any? = wrapped.getItem(position)
        override fun getItemId(position: Int): Long = wrapped.getItemId(position)
        override fun hasStableIds(): Boolean = wrapped.hasStableIds()
        override fun getItemViewType(position: Int): Int = wrapped.getItemViewType(position)
        override fun getViewTypeCount(): Int = wrapped.viewTypeCount
        override fun isEmpty(): Boolean = wrapped.isEmpty
        override fun areAllItemsEnabled(): Boolean = wrapped.areAllItemsEnabled()
        override fun isEnabled(position: Int): Boolean = wrapped.isEnabled(position)

        override fun registerDataSetObserver(observer: DataSetObserver) {
            wrapped.registerDataSetObserver(observer)
        }

        override fun unregisterDataSetObserver(observer: DataSetObserver) {
            wrapped.unregisterDataSetObserver(observer)
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = wrapped.getView(position, convertView, parent)
            val item = wrapped.getItem(position)
            val ctx = row.context
            val density = ctx.resources.displayMetrics.density

            if (item is PreferenceCategory) {
                row.background = null
                row.minimumHeight = 0
                val catPadH = (12f * density).toInt()
                val catPadTop = (18f * density).toInt()
                val catPadBot = (6f * density).toInt()
                if (row.paddingLeft != catPadH || row.paddingTop != catPadTop || row.paddingBottom != catPadBot) {
                    row.setPadding(catPadH, catPadTop, catPadH, catPadBot)
                }
                row.findViewById<TextView?>(android.R.id.title)?.apply {
                    if (paddingTop != 0 || paddingBottom != 0) setPadding(0, 0, 0, 0)
                    setTextColor(ContextCompat.getColor(ctx, R.color.nc_accent))
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    isAllCaps = false
                    letterSpacing = 0.01f
                }
                return row
            }

            if (item is Preference) {
                (row as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS

                val prev = if (position > 0) wrapped.getItem(position - 1) else null
                val next = if (position < wrapped.count - 1) wrapped.getItem(position + 1) else null
                val isFirst = prev == null || prev is PreferenceCategory
                val isLast = next == null || next is PreferenceCategory

                val groupPos = when {
                    isFirst && isLast -> GroupPosition.SINGLE
                    isFirst -> GroupPosition.TOP
                    isLast -> GroupPosition.BOTTOM
                    else -> GroupPosition.MIDDLE
                }

                applySegmentedRowBackground(row, groupPos, item.isEnabled)
                val targetMinH = (56f * density).toInt()
                if (row.minimumHeight != targetMinH) {
                    row.minimumHeight = targetMinH
                }
                val padStart = (16f * density).toInt()
                val padV = (12f * density).toInt()
                val padEnd = (14f * density).toInt()
                if (row.paddingLeft != padStart || row.paddingTop != padV || row.paddingRight != padEnd || row.paddingBottom != padV) {
                    row.setPadding(padStart, padV, padEnd, padV)
                }

                val textPrimary = ContextCompat.getColor(ctx, R.color.nc_text_primary)
                val textSecondary = ContextCompat.getColor(ctx, R.color.nc_text_secondary)
                val accent = ContextCompat.getColor(ctx, R.color.nc_accent)

                row.findViewById<TextView?>(android.R.id.title)?.apply {
                    (this.parent as? View)?.let { p ->
                        if (p.paddingTop != 0 || p.paddingBottom != 0) {
                            p.setPadding(p.paddingLeft, 0, p.paddingRight, 0)
                        }
                    }
                    setTextColor(textPrimary)
                    alpha = if (item.isEnabled) 1f else 0.45f
                    textSize = 15.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                }

                row.findViewById<TextView?>(android.R.id.summary)?.apply {
                    setTextColor(textSecondary)
                    alpha = if (item.isEnabled) 1f else 0.45f
                    textSize = 13f
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                }

                row.findViewById<ImageView?>(android.R.id.icon)?.apply {
                    if (drawable != null) {
                        ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(accent))
                        alpha = if (item.isEnabled) 1f else 0.45f
                    }
                }

                val widgetFrame = row.findViewById<ViewGroup?>(android.R.id.widget_frame)
                if (widgetFrame != null) {
                    widgetFrame.isClickable = false
                    widgetFrame.isFocusable = false
                    val nativeCheckbox = widgetFrame.findViewById<View?>(android.R.id.checkbox)
                    nativeCheckbox?.visibility = View.GONE

                    var switchHost = widgetFrame.findViewWithTag<ViewGroup?>(TAG_SWITCH_CONTAINER)
                    var chevron = widgetFrame.findViewWithTag<ImageView?>(TAG_CHEVRON)

                    when {
                        item is TwoStatePreference -> {
                            widgetFrame.visibility = View.VISIBLE
                            chevron?.visibility = View.GONE

                            val ncSwitch: NcSwitch
                            if (switchHost == null) {
                                switchHost = NonInterceptSwitchHost(ctx).apply {
                                    tag = TAG_SWITCH_CONTAINER
                                    isClickable = false
                                    isFocusable = false
                                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                                }
                                ncSwitch = LayoutInflater.from(ctx).inflate(
                                    R.layout.nc_pref_switch_widget,
                                    switchHost,
                                    false
                                ) as NcSwitch
                                ncSwitch.isClickable = false
                                ncSwitch.isFocusable = false
                                ncSwitch.isFocusableInTouchMode = false
                                ncSwitch.scaleX = 0.94f
                                ncSwitch.scaleY = 0.94f
                                switchHost.addView(ncSwitch)
                                widgetFrame.addView(switchHost)
                            } else {
                                ncSwitch = switchHost.getChildAt(0) as NcSwitch
                            }

                            ncSwitch.isClickable = false
                            ncSwitch.isFocusable = false
                            switchHost.visibility = View.VISIBLE
                            ncSwitch.alpha = if (item.isEnabled) 1f else 0.45f

                            val sameItem = ncSwitch.tag == item.key
                            ncSwitch.tag = item.key
                            if (ncSwitch.isChecked != item.isChecked) {
                                ncSwitch.isChecked = item.isChecked
                                if (!sameItem) {
                                    ncSwitch.jumpDrawablesToCurrentState()
                                }
                            } else if (!sameItem) {
                                ncSwitch.jumpDrawablesToCurrentState()
                            }
                        }

                        item is PreferenceScreen || item is ListPreference || item.intent != null -> {
                            widgetFrame.visibility = View.VISIBLE
                            switchHost?.visibility = View.GONE

                            if (chevron == null) {
                                chevron = LayoutInflater.from(ctx).inflate(
                                    R.layout.nc_pref_chevron_widget,
                                    widgetFrame,
                                    false
                                ) as ImageView
                                chevron.tag = TAG_CHEVRON
                                widgetFrame.addView(chevron)
                            }
                            chevron.visibility = View.VISIBLE
                            chevron.alpha = if (item.isEnabled) 0.75f else 0.35f
                        }

                        else -> {
                            switchHost?.visibility = View.GONE
                            chevron?.visibility = View.GONE
                            widgetFrame.visibility = View.GONE
                        }
                    }
                }
            }

            return row
        }

        private fun applySegmentedRowBackground(
            view: View,
            pos: GroupPosition,
            enabled: Boolean
        ) {
            view.scaleX = 1f
            view.scaleY = 1f
            val density = view.resources.displayMetrics.density
            val bigR = 18f * density
            val smallR = 5f * density
            val topR = if (pos == GroupPosition.TOP || pos == GroupPosition.SINGLE) bigR else smallR
            val bottomR = if (pos == GroupPosition.BOTTOM || pos == GroupPosition.SINGLE) bigR else smallR
            val radii = floatArrayOf(topR, topR, topR, topR, bottomR, bottomR, bottomR, bottomR)

            val bgColor = ContextCompat.getColor(view.context, R.color.nc_surface)
            val accentColor = ContextCompat.getColor(view.context, R.color.nc_accent)
            val rippleColor = Color.argb(38, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))

            val shape = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadii = radii
            }
            val mask = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadii = radii
            }
            view.background = if (enabled) {
                RippleDrawable(ColorStateList.valueOf(rippleColor), shape, mask)
            } else {
                shape
            }
        }
    }
}
