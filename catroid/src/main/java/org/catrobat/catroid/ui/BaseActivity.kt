/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.ui

import android.view.View
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import org.catrobat.catroid.R
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.preference.PreferenceManager
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.menu.MenuBuilder
import com.danvexteam.lunoscript_annotations.LunoClass
import com.google.android.gms.analytics.HitBuilders.ScreenViewBuilder
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.cast.CastManager
import org.catrobat.catroid.content.MyActivityManager
import org.catrobat.catroid.ui.MainMenuActivity.Companion.surveyCampaign
import org.catrobat.catroid.ui.runtimepermissions.PermissionHandlingActivity
import org.catrobat.catroid.ui.runtimepermissions.PermissionRequestActivityExtension
import org.catrobat.catroid.ui.runtimepermissions.RequiresPermissionTask
import org.catrobat.catroid.ui.settingsfragments.AccessibilityProfile
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import kotlin.math.abs

internal const val RECOVERED_FROM_CRASH = "RECOVERED_FROM_CRASH"

@LunoClass
abstract class BaseActivity : AppCompatActivity(), PermissionHandlingActivity {
    lateinit var optionsMenu: Menu
    private val permissionRequestActivityExtension = PermissionRequestActivityExtension()
    private var savedInstanceStateExpected = false

    private var touchDownX = 0f
    private var touchDownY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    if (v.background == null) {
                        v.setBackgroundColor(ContextCompat.getColor(this@BaseActivity, R.color.nc_bg))
                    }
                }
            },
            true
        )
        SettingsFragment.setToChosenLanguage(this)
        applyAccessibilityStyles()

        // Thread.setDefaultUncaughtExceptionHandler(BaseExceptionHandler(this))
        checkIfCrashRecoveryAndFinishActivity(this)
        checkIfProcessRecreatedAndFinishActivity(savedInstanceState)

        if (SettingsFragment.isCastSharedPreferenceEnabled(this)) {
            CastManager.getInstance().initializeCast(this)
        }
        MyActivityManager.base_activity = this
    }

    override fun attachBaseContext(newBase: Context) {
        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(newBase)
        val scaleString = sharedPreferences.getString("accessibility_brick_scale", "1.0") ?: "1.0"
        val scaleFactor = scaleString.toFloatOrNull() ?: 1.0f

        val config = Configuration(newBase.resources.configuration)
        config.fontScale = scaleFactor

        val context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            newBase.createConfigurationContext(config)
        } else {
            @Suppress("DEPRECATION")
            newBase.resources.updateConfiguration(config, newBase.resources.displayMetrics)
            newBase
        }
        super.attachBaseContext(context)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val isAprilFoolsEnabled = PreferenceManager.getDefaultSharedPreferences(CatroidApplication.getAppContext()).getBoolean("pref_1_april_enabled", false);

        if (LimboMinigameManager.isPlaying || SansMinigameManager.isPlaying || OtherPranksManager.isPrankRunning) {
            return super.dispatchTouchEvent(ev)
        }

        if (isAprilFoolsEnabled) {
            if (ev.action == android.view.MotionEvent.ACTION_DOWN) {
                touchDownX = ev.rawX
                touchDownY = ev.rawY
            } else if (ev.action == android.view.MotionEvent.ACTION_UP) {
                if (Math.abs(ev.rawX - touchDownX) < 50 && Math.abs(ev.rawY - touchDownY) < 50) {
                    val targetView = LimboMinigameManager.findClickableView(window.decorView, ev.rawX.toInt(), ev.rawY.toInt())

                    if (targetView != null) {
                        if (Math.random() < 0.10) {

                            val prankType = Math.random()

                            when {
                                prankType < 0.20 -> {
                                    LimboMinigameManager.startLimbo(this, targetView)
                                    return true
                                }
                                prankType < 0.40 -> {
                                    SansMinigameManager.startSans(this, targetView)
                                    return true
                                }
                                prankType < 0.60 -> {
                                    OtherPranksManager.runAway(this, targetView)
                                    return true
                                }
                                prankType < 0.80 -> {
                                    OtherPranksManager.gravityDrop(this, targetView)
                                    return true
                                }
                                else -> {
                                    OtherPranksManager.doBarrelRoll(this, targetView)
                                    return true
                                }
                            }
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("RestrictedApi")
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (menu is MenuBuilder) {
            menu.setOptionalIconsVisible(true)
        }
        optionsMenu = menu
        return super.onCreateOptionsMenu(menu)
    }

    private fun checkIfProcessRecreatedAndFinishActivity(savedInstanceState: Bundle?) {
        if (savedInstanceStateExpected || savedInstanceState == null || this is MainMenuActivity) {
            savedInstanceStateExpected = true
        } else {
            val activityName = javaClass.simpleName
            Log.e(
                activityName,
                "$activityName does not support recovery from process recreation, finishing activity."
            )
            finish()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        Log.d("BaseActivity", "Configuration changed! New orientation: ${newConfig.orientation}")
    }

    private fun applyAccessibilityStyles() {
        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        val profile = AccessibilityProfile.fromCurrentPreferences(sharedPreferences)
        profile.applyAccessibilityStyles(theme)
    }

    override fun onResume() {
        super.onResume()
        SettingsFragment.setToChosenLanguage(this)
        if (SettingsFragment.isCastSharedPreferenceEnabled(this)) {
            CastManager.getInstance().initializeCast(this)
        }

        invalidateOptionsMenu()
        googleAnalyticsTrackScreenResume()

        surveyCampaign?.startAppTime(this)
    }

    protected fun googleAnalyticsTrackScreenResume() {
        val googleTracker = (application as CatroidApplication).defaultTracker
        googleTracker.setScreenName(this.javaClass.name)
        googleTracker.send(ScreenViewBuilder().build())
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> onBackPressed()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun checkIfCrashRecoveryAndFinishActivity(activity: Activity) {
        if (isRecoveringFromCrash) {
            if (activity is MainMenuActivity) {
                PreferenceManager.getDefaultSharedPreferences(this).edit()
                    .putBoolean(RECOVERED_FROM_CRASH, false)
                    .apply()
            } else {
                activity.finish()
            }
        }
    }

    private val isRecoveringFromCrash: Boolean
        get() = PreferenceManager.getDefaultSharedPreferences(this)
            .getBoolean(RECOVERED_FROM_CRASH, false)

    override fun addToRequiresPermissionTaskList(task: RequiresPermissionTask) {
        permissionRequestActivityExtension.addToRequiresPermissionTaskList(task)
    }

    override fun onDestroy() {
        try {
            MainMenuActivity.pythonEngine?.shutdown()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permissionRequestActivityExtension.onRequestPermissionsResult(
            this,
            requestCode,
            permissions,
            grantResults
        )
    }

    override fun onPause() {
        super.onPause()
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (isApplicationSentToBackground(this) || !pm.isInteractive) {
            surveyCampaign?.endAppTime(this)
        }
    }

    private fun isApplicationSentToBackground(context: Context): Boolean {
        val activityManager = context.getSystemService(ACTIVITY_SERVICE) as ActivityManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val tasks = activityManager.getRunningTasks(1)
            if (tasks == null || tasks.isEmpty()) {
                return true
            }
            val topActivity = tasks[0].topActivity
            if (topActivity?.packageName == context.packageName) {
                return false
            }
        } else {
            val runningProcesses = activityManager.runningAppProcesses
            for (processInfo in runningProcesses) {
                if (processInfo.importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
                    return checkActiveProcess(processInfo, context)
                }
            }
        }
        return true
    }

    private fun checkActiveProcess(processInfo: RunningAppProcessInfo, context: Context): Boolean {
        for (activeProcess in processInfo.pkgList) {
            if (activeProcess == context.packageName) {
                return false
            }
        }
        return true
    }
}
