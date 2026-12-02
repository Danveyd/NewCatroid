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

package org.catrobat.catroid.ui.fragment

import android.preference.PreferenceManager
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.danvexteam.lunoscript_annotations.LunoClass
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.ui.adapter.BrickCategoryAdapter
import org.catrobat.catroid.ui.settingsfragments.AccessibilityProfile
import org.catrobat.catroid.ui.settingsfragments.RaspberryPiSettingsFragment
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment
import java.io.File

@LunoClass
class BrickCategoryListBuilder(private val activity: FragmentActivity) {

    private fun onlyBeginnerBricks(): Boolean = PreferenceManager.getDefaultSharedPreferences(activity).getBoolean(
        AccessibilityProfile.BEGINNER_BRICKS, false)

    @SuppressWarnings("ComplexMethod")
    fun getBrickCategoryViews(): MutableList<View> {
        val categories: MutableList<View> = ArrayList()
        val inflater = activity.layoutInflater

        categories.add(inflater.inflate(R.layout.brick_category_favorites, null))

        categories.add(inflater.inflate(R.layout.brick_category_recently_used, null))

        if (SettingsFragment.isEmroiderySharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_embroidery, null))
        }
        if (SettingsFragment.isPlotSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_plot, null))
        }
        if (SettingsFragment.isNeuralSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_neural, null))
        }
        if (SettingsFragment.isPocketensorSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_pocketensor, null))
        }
        if (SettingsFragment.isFast2dSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_fast2d, null))
        }
        if (SettingsFragment.isThreedSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_threed, null))
        }
        if (SettingsFragment.isInternetSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_internet, null))
        }
        if (SettingsFragment.isMindstormsNXTSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_lego_nxt, null))
        }
        if (SettingsFragment.isMindstormsEV3SharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_lego_ev3, null))
        }
        if (SettingsFragment.isDroneSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_drone, null))
        }
        if (SettingsFragment.isJSSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_drone_js, null))
        }
        if (SettingsFragment.isArduinoSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_arduino, null))
        }
        if (RaspberryPiSettingsFragment.isRaspiSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_raspi, null))
        }
        if (SettingsFragment.isPhiroSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_phiro, null))
        }
        if (ProjectManager.getInstance().currentProject.isCastProject) {
            categories.add(inflater.inflate(R.layout.brick_category_chromecast, null))
        }

        categories.add(inflater.inflate(R.layout.brick_category_event, null))
        categories.add(inflater.inflate(R.layout.brick_category_control, null))
        categories.add(inflater.inflate(R.layout.brick_category_motion, null))
        categories.add(inflater.inflate(R.layout.brick_category_sound, null))
        categories.add(inflater.inflate(R.layout.brick_category_looks, null))

        if (!onlyBeginnerBricks()) {
            categories.add(inflater.inflate(R.layout.brick_category_pen, null))
        }

        categories.add(inflater.inflate(R.layout.brick_category_data, null))
        categories.add(inflater.inflate(R.layout.brick_category_device, null))
        categories.add(inflater.inflate(R.layout.brick_category_file, null))

        if (!onlyBeginnerBricks()) {
            categories.add(inflater.inflate(R.layout.brick_category_userbrick, null))
        }

        categories.add(inflater.inflate(R.layout.brick_category_libs, null))

        if (SettingsFragment.isTestSharedPreferenceEnabled(activity)) {
            categories.add(inflater.inflate(R.layout.brick_category_assert, null))
        }

        val currentProject = ProjectManager.getInstance().currentProject
        for (ext in org.catrobat.catroid.extensions.ExtensionManager.getExtensions()) {
            val categoryLayout = inflater.inflate(R.layout.item_brick_category_extension, null) as LinearLayout

            val tvName = categoryLayout.findViewById<TextView>(R.id.tvCategoryName)
            tvName.text = ext.name

            val ivIcon = categoryLayout.findViewById<ImageView>(R.id.ivCategoryIcon)
            val iconFile = File(currentProject?.directory, "extensions/${ext.id}/${ext.icon}")
            if (iconFile.exists()) {
                val bitmap = getScaledIcon(iconFile)
                ivIcon.setImageBitmap(bitmap)
            } else {
                ivIcon.setImageResource(R.drawable.sdk_24px)
            }

            try {
                val color = android.graphics.Color.parseColor(ext.color)
                categoryLayout.background?.mutate()?.setColorFilter(
                    color,
                    android.graphics.PorterDuff.Mode.SRC_ATOP
                )
            } catch (ignored: Exception) {}

            val btnAi = categoryLayout.findViewById<View>(R.id.btnCategoryAi)
            btnAi.setOnClickListener {
                val appCompatActivity = activity as? AppCompatActivity ?: return@setOnClickListener
                val projDir = currentProject?.directory ?: return@setOnClickListener

                org.catrobat.catroid.extensions.ai.ExtensionAiDialog.show(
                    context = appCompatActivity,
                    scope = (appCompatActivity as androidx.lifecycle.LifecycleOwner).lifecycleScope,
                    projectDir = projDir,
                    manifest = ext,
                    onSuccess = {
                        org.catrobat.catroid.extensions.ExtensionManager.loadAllExtensions(
                            appCompatActivity,
                            projDir.absolutePath
                        )
                    }
                )
            }

            categories.add(categoryLayout)
        }

        return categories
    }

    fun getCategoryNames(): List<String> {
        val categoryNames = arrayListOf<String>()

        val brickCategoryAdapter = BrickCategoryAdapter(getBrickCategoryViews())
        for (categoryIndex in 0 until brickCategoryAdapter.count) {
            categoryNames.add(brickCategoryAdapter.getItem(categoryIndex))
        }

        return categoryNames
    }

    fun getScaledIcon(file: File, maxDim: Int = 128): android.graphics.Bitmap? {
        if (!file.exists()) return null
        try {
            val options = android.graphics.BitmapFactory.Options()
            options.inJustDecodeBounds = true
            android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)

            var scale = 1
            while (options.outWidth / scale / 2 >= maxDim && options.outHeight / scale / 2 >= maxDim) {
                scale *= 2
            }

            val decodeOptions = android.graphics.BitmapFactory.Options()
            decodeOptions.inSampleSize = scale
            return android.graphics.BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        } catch (e: Exception) {
            return null
        }
    }
}
