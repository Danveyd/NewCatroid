package org.catrobat.catroid.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayout.OnTabSelectedListener
import com.google.android.material.tabs.TabLayout.Tab
import org.catrobat.catroid.BuildConfig
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_LOOKS
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_SCRIPTS
import org.catrobat.catroid.ui.SpriteActivity.FRAGMENT_SOUNDS
import org.catrobat.catroid.ui.design.MotionKit
import org.catrobat.catroid.ui.design.NcTransitions
import org.catrobat.catroid.ui.recyclerview.fragment.CatblocksScriptFragment
import org.catrobat.catroid.ui.recyclerview.fragment.CatblocksScriptFragment.Companion.TAG
import org.catrobat.catroid.ui.recyclerview.fragment.LookListFragment
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment
import org.catrobat.catroid.ui.recyclerview.fragment.SoundListFragment
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import kotlin.reflect.KFunction1

@SuppressWarnings("EmptyFunctionBlock")
private class SpriteActivityOnTabSelectedListener(val loadFragment: KFunction1<Int, Unit>) :
    OnTabSelectedListener {
    override fun onTabReselected(tab: Tab?) {}

    override fun onTabUnselected(tab: Tab?) {}

    override fun onTabSelected(tab: Tab?) {
        tab?.view?.let { MotionKit.hapticTick(it) }
        loadFragment(tab?.position ?: FRAGMENT_SCRIPTS)
    }
}

fun Activity?.removeTabLayout() {
    if (this is SpriteActivity) {
        val workspace = this.findViewById<View>(R.id.workspace_layout)
        if (workspace != null && workspace.visibility == View.VISIBLE) {
            return
        }

        val tabLayout = findViewById<View>(R.id.tab_layout)
        val viewGroup = findViewById<ViewGroup>(R.id.activity_sprite)
        viewGroup?.removeView(tabLayout)
    }
}

@SuppressLint("InflateParams")
fun Activity?.addTabLayout(selectedTabPosition: Int) {
    if (this is SpriteActivity) {
        val workspace = this.findViewById<View>(R.id.workspace_layout)
        if (workspace != null && workspace.visibility == View.VISIBLE) {
            return
        }

        val tabLayoutView = layoutInflater.inflate(R.layout.layout_tabs_sprite_activity, null)
        val gv = findViewById<ViewGroup?>(R.id.activity_sprite)
        gv?.addView(tabLayoutView, 1)
        val tabLayout = findViewById<TabLayout?>(R.id.tab_layout)
        tabLayout?.apply {
            setBackgroundColor(ContextCompat.getColor(this@addTabLayout, R.color.nc_bg))
            setTabTextColors(
                ContextCompat.getColor(this@addTabLayout, R.color.nc_text_secondary),
                ContextCompat.getColor(this@addTabLayout, R.color.nc_accent)
            )
            setSelectedTabIndicatorColor(ContextCompat.getColor(this@addTabLayout, R.color.nc_accent))
            elevation = 0f
            getTabAt(selectedTabPosition)?.select()
            addOnTabSelectedListener(SpriteActivityOnTabSelectedListener(this@addTabLayout::loadFragment))
        }
    }
}

fun SpriteActivity.loadFragment(fragmentPosition: Int) {
    val current = currentFragment
    if (unableToSelectNewFragmentFromCurrent(current)) {
        setTabSelection(current)
        return
    }

    val newFragment: Fragment
    val newTag: String
    when (fragmentPosition) {
        FRAGMENT_SCRIPTS -> {
            if (!BuildConfig.FEATURE_CATBLOCKS_ENABLED || !SettingsFragment.useCatBlocks(this)) {
                newFragment = ScriptFragment()
                newTag = ScriptFragment.TAG
            } else {
                newFragment = CatblocksScriptFragment(null)
                newTag = TAG
            }
        }
        FRAGMENT_LOOKS -> {
            newFragment = LookListFragment()
            newTag = LookListFragment.TAG
        }
        FRAGMENT_SOUNDS -> {
            newFragment = SoundListFragment()
            newTag = SoundListFragment.TAG
        }
        else -> throw IllegalArgumentException("Invalid fragmentPosition in Activity.")
    }

    if (current == null) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_container, newFragment, newTag)
            .commit()
    } else {
        val oldPos = current.getTabPositionInSpriteActivity()
        if (oldPos == fragmentPosition && current.isFragmentWithTablayout()) return
        val movingForward = fragmentPosition > oldPos
        NcTransitions.switchTabFragment(
            supportFragmentManager,
            R.id.fragment_container,
            newFragment,
            newTag,
            movingForward
        )
    }
}

fun Fragment?.isFragmentWithTablayout() =
    this is ScriptFragment || this is LookListFragment || this is SoundListFragment

fun Fragment?.getTabPositionInSpriteActivity(): Int = when (this) {
    is ScriptFragment -> FRAGMENT_SCRIPTS
    is LookListFragment -> FRAGMENT_LOOKS
    is SoundListFragment -> FRAGMENT_SOUNDS
    else -> FRAGMENT_SCRIPTS
}

private fun unableToSelectNewFragmentFromCurrent(fragment: Fragment?) =
    fragment is ScriptFragment && fragment.isCurrentlyMoving

private fun SpriteActivity?.setTabSelection(fragment: Fragment?) {
    val tabLayout = this?.findViewById<TabLayout?>(R.id.tab_layout)
    tabLayout?.getTabAt(fragment.getTabPositionInSpriteActivity())?.select()
}