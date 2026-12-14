package org.catrobat.catroid.ui.fragment

import org.catrobat.catroid.ui.design.NcTransitions
import android.Manifest.permission
import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.text.Editable
import android.util.Base64
import android.util.Log
import android.view.LayoutInflater
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.AutoCompleteTextView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.transition.AutoTransition
import androidx.transition.Fade
import androidx.transition.Slide
import androidx.transition.TransitionManager
import androidx.transition.TransitionSet
import com.android.apksig.ApkSigner
import com.danvexteam.lunoscript_annotations.LunoClass
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.hcaptcha.sdk.HCaptcha
import com.hcaptcha.sdk.HCaptchaConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.catrobat.catroid.BuildConfig
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.apkbuild.ApkToolboxManager
import org.catrobat.catroid.apkbuild.ProjectScanner
import org.catrobat.catroid.apkbuild.TemplateManager
import org.catrobat.catroid.common.Constants
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.common.Nameable
import org.catrobat.catroid.common.ProjectData
import org.catrobat.catroid.common.ScreenModes
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.XmlHeader
import org.catrobat.catroid.databinding.FragmentProjectOptionsBinding
import org.catrobat.catroid.io.StorageOperations
import org.catrobat.catroid.io.XstreamSerializer
import org.catrobat.catroid.io.asynctask.ProjectExportTask
import org.catrobat.catroid.io.asynctask.ProjectSaver
import org.catrobat.catroid.io.asynctask.loadProject
import org.catrobat.catroid.io.asynctask.renameProject
import org.catrobat.catroid.io.asynctask.saveProjectSerial
import org.catrobat.catroid.merge.NewProjectNameTextWatcher
import org.catrobat.catroid.ui.BottomBar.hideBottomBar
import org.catrobat.catroid.ui.CommunityLoginActivity
import org.catrobat.catroid.ui.PROJECT_DIR
import org.catrobat.catroid.ui.ProjectUploadActivity
import org.catrobat.catroid.ui.SettingsActivity
import org.catrobat.catroid.ui.design.DynamicIslandManager
import org.catrobat.catroid.ui.design.IslandTask
import org.catrobat.catroid.ui.design.MotionKit
import org.catrobat.catroid.ui.design.NcDropdownMenu
import org.catrobat.catroid.ui.design.NcSegmentedToggle
import org.catrobat.catroid.ui.design.NcSwitch
import org.catrobat.catroid.ui.design.applySpringTouch
import org.catrobat.catroid.ui.runtimepermissions.RequiresPermissionTask
import org.catrobat.catroid.utils.MatryoshkaManager
import org.catrobat.catroid.utils.ProjectTrashManager
import org.catrobat.catroid.utils.Utils
import org.catrobat.catroid.utils.community.CommunityTokenManager
import org.catrobat.catroid.utils.git.GitController
import org.catrobat.catroid.utils.git.GitResult
import org.catrobat.catroid.utils.git.TokenManager
import org.catrobat.catroid.utils.lunoscript.baker.ProjectBaker
import org.catrobat.catroid.utils.notifications.StatusBarNotificationManager
import org.json.JSONArray
import org.json.JSONObject
import org.koin.android.ext.android.inject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

@LunoClass
class ProjectOptionsFragment : Fragment() {

    private val projectManager: ProjectManager by inject()
    private var _binding: FragmentProjectOptionsBinding? = null
    private val binding get() = _binding!!
    private var project: Project? = null
    private var sceneName: String? = null
    private var projectInZip: File? = null
    private var buildFilename: String? = null
    private var zipTempDir: File? = null
    private lateinit var gitController: GitController

    private var activeBuildJob: Job? = null
    private var activePublishJob: Job? = null
    private var activeCacheJob: Job? = null
    private var activeBakeJob: Job? = null
    private var activeMatryoshkaJob: Job? = null
    private var activeGitJob: Job? = null
    private var fetchTemplatesJob: Job? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val genresList = listOf(
        "Action", "Adventure", "Arcade", "Casual", "Platformer", "Puzzle", "RPG", "Racing", "Shooter", "Simulation",
        "Sports", "Strategy", "Fighting", "Survival", "Stealth", "Roguelike", "Sandbox", "Tower Defense", "MMO", "MOBA",
        "Indie", "Retro", "Pixel Art", "VR", "Multiplayer", "Singleplayer", "Co-op", "Educational", "Music", "Card",
        "Fantasy", "Sci-Fi", "Horror", "Cyberpunk", "Post-apocalyptic", "Steampunk", "Anime", "Cartoon", "Realistic",
        "Mystery", "Romance", "Comedy", "Thriller", "Historical", "Drama", "Other"
    )

    private var selectedCustomKeystoreFile: File? = null
    private var tempGenAlias: String? = null
    private var tempGenPass: String? = null
    private var tempGenOwner: String? = null

    private var activeDialogView: View? = null
    private var tvSelectedKeystorePathTag: TextView? = null
    private var shouldSaveOnPause = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProjectOptionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setHasOptionsMenu(true)
        (requireActivity() as AppCompatActivity).supportActionBar?.setTitle(R.string.project_options)

        project = projectManager.currentProject
        sceneName = projectManager.currentlyEditedScene.name

        gitController = GitController(project!!.directory)

        setupNameInputLayout()
        setupPhysicsInputLayout()
        setupDescriptionInputLayout()
        setupNotesAndCreditsInputLayout()
        addTags()
        setupProjectAspectRatio()
        setupCustomResolution()
        setupDisableScientificNotation()

        binding.projectOptionsUpload.visibility = View.VISIBLE
        binding.projectOptionsUpload.text = getString(R.string.community_publish_btn)
        binding.projectOptionsUpload.setOnClickListener {
            startCommunityPublishFlow()
        }

        setupProjectSaveExternal()
        setupRebuildCache()
        setupClearVars()
        setupChangeIcon()
        setupChangeOrientation()
        setupProjectMoreDetails()
        setupProjectOptionDelete()
        setupMishkFrede()
        setupExtensionsButton()

        setupGitButtons()
        setupBakeOption()

        binding.projectOptionsBuildApk.setOnClickListener {
            showBuildDialog()
        }

        if (BuildConfig.DEBUG) {
            binding.projectOptionsBuildApk.setOnLongClickListener {
                DynamicIslandManager.runDebugMultiTaskDemo()
                true
            }
        }

        hideBottomBar(requireActivity())

        MotionKit.bindActivityFloatingHeader(
            requireActivity(),
            binding.projectOptionsScroll,
            addTopBarPadding = true,
            addBottomPadding = false
        )

        MotionKit.applyExpressiveGroup(binding.groupSwitches)
        MotionKit.applyExpressiveGroup(binding.groupPublishBuild)
        MotionKit.applyExpressiveGroup(binding.groupProjectTools)
        MotionKit.applyExpressiveGroup(binding.groupExtra)
        binding.projectOptionsDelete.applySpringTouch()
    }

    override fun onDestroyView() {
        fetchTemplatesJob?.cancel()
        fetchTemplatesJob = null
        DynamicIslandManager.removeTaskSilently(TASK_FETCH_TEMPLATES)
        activeDialogView = null
        tvSelectedKeystorePathTag = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupExtensionsButton() {
        binding.projectOptionsExtensions.setOnClickListener {
            val fragment = ProjectExtensionsFragment()
            NcTransitions.pushFragment(
                requireActivity().supportFragmentManager,
                R.id.fragment_container,
                fragment,
                ProjectExtensionsFragment.TAG
            )
        }
    }

    private fun setupDisableScientificNotation() {
        binding.projectOptionsDisableScientificNotation.apply {
            isChecked = project?.isDisableScientificNotation ?: false
            setOnCheckedChangeListener { _, isChecked ->
                project?.setDisableScientificNotation(isChecked)
            }
        }
    }

    private fun showBuildDialog() {
        val context = requireContext()
        val currentProject = project ?: return

        val scanResult = ProjectScanner.scanProject(currentProject.directory)
        val dialogView = layoutInflater.inflate(R.layout.dialog_apk_build_settings, null)
        activeDialogView = dialogView

        val dialog = AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
            .setView(dialogView)
            .create()

        val tvStepSubtitle = dialogView.findViewById<TextView>(R.id.tvStepSubtitle)
        val stepProgressIndicator = dialogView.findViewById<ProgressBar>(R.id.stepProgressIndicator)

        val step1Container = dialogView.findViewById<LinearLayout>(R.id.step1Container)
        val step2Container = dialogView.findViewById<LinearLayout>(R.id.step2Container)
        val step3Container = dialogView.findViewById<LinearLayout>(R.id.step3Container)
        val step4Container = dialogView.findViewById<LinearLayout>(R.id.step4Container)

        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancel)
        val btnBack = dialogView.findViewById<MaterialButton>(R.id.btnBack)
        val btnNext = dialogView.findViewById<MaterialButton>(R.id.btnNext)

        val etAppName = dialogView.findViewById<TextInputEditText>(R.id.etBuildAppName)
        val etPackageName = dialogView.findViewById<TextInputEditText>(R.id.etBuildPackageName)
        val etVersionName = dialogView.findViewById<TextInputEditText>(R.id.etBuildVersionName)
        val etVersionCode = dialogView.findViewById<TextInputEditText>(R.id.etBuildVersionCode)
        val spinnerTemplates = dialogView.findViewById<AutoCompleteTextView>(R.id.etBuildTemplate)
        val tilTemplates = dialogView.findViewById<TextInputLayout>(R.id.tilTemplates)
        spinnerTemplates.isFocusable = false
        spinnerTemplates.isClickable = true
        spinnerTemplates.isCursorVisible = false

        val toggleGroupOrientation = dialogView.findViewById<NcSegmentedToggle>(R.id.toggleGroupOrientation)

        val switchPython = dialogView.findViewById<NcSwitch>(R.id.switchPython)
        val switchQemu = dialogView.findViewById<NcSwitch>(R.id.switchQemu)
        val switchCompiler = dialogView.findViewById<NcSwitch>(R.id.switchCompiler)
        val switchMkit = dialogView.findViewById<NcSwitch>(R.id.switchMkit)
        val switchOnnx = dialogView.findViewById<NcSwitch>(R.id.switchOnnx)
        val switchMnn = dialogView.findViewById<NcSwitch>(R.id.switchMnn)
        val cbArm64 = dialogView.findViewById<NcSwitch>(R.id.cbArm64)
        val cbArmv7 = dialogView.findViewById<NcSwitch>(R.id.cbArmv7)

        val cgDetectedPermissions = dialogView.findViewById<ChipGroup>(R.id.cgDetectedPermissions)
        val switchCustomizePermissions = dialogView.findViewById<NcSwitch>(R.id.switchCustomizePermissions)
        val llManualPermissions = dialogView.findViewById<LinearLayout>(R.id.llManualPermissions)

        val switchPermInternet = dialogView.findViewById<NcSwitch>(R.id.switchPermInternet)
        val switchPermStorage = dialogView.findViewById<NcSwitch>(R.id.switchPermStorage)
        val switchPermCamera = dialogView.findViewById<NcSwitch>(R.id.switchPermCamera)
        val switchPermAudio = dialogView.findViewById<NcSwitch>(R.id.switchPermAudio)
        val switchPermLocation = dialogView.findViewById<NcSwitch>(R.id.switchPermLocation)
        val switchPermBluetooth = dialogView.findViewById<NcSwitch>(R.id.switchPermBluetooth)
        val switchPermNfc = dialogView.findViewById<NcSwitch>(R.id.switchPermNfc)
        val switchPermVibrate = dialogView.findViewById<NcSwitch>(R.id.switchPermVibrate)
        val switchPermOverlay = dialogView.findViewById<NcSwitch>(R.id.switchPermOverlay)
        val switchPermBackground = dialogView.findViewById<NcSwitch>(R.id.switchPermBackground)

        val rgKeystore = dialogView.findViewById<RadioGroup>(R.id.rgKeystore)
        val llGenerateKeystoreFields = dialogView.findViewById<LinearLayout>(R.id.llGenerateKeystoreFields)
        val llCustomKeystoreFields = dialogView.findViewById<LinearLayout>(R.id.llCustomKeystoreFields)

        val etGenAlias = dialogView.findViewById<TextInputEditText>(R.id.etGenAlias)
        val etGenPass = dialogView.findViewById<TextInputEditText>(R.id.etGenPass)
        val etGenOwner = dialogView.findViewById<TextInputEditText>(R.id.etGenOwner)
        val btnGenerateAndExportKeystore = dialogView.findViewById<MaterialButton>(R.id.btnGenerateAndExportKeystore)

        val btnSelectKeystore = dialogView.findViewById<MaterialButton>(R.id.btnSelectKeystore)
        val tvSelectedKeystorePath = dialogView.findViewById<TextView>(R.id.tvSelectedKeystorePath)
        val etKeystoreAlias = dialogView.findViewById<TextInputEditText>(R.id.etKeystoreAlias)
        val etKeystorePass = dialogView.findViewById<TextInputEditText>(R.id.etKeystorePass)

        etAppName.setText(currentProject.name)
        var cleanProjName = currentProject.name.lowercase().replace(Regex("[^a-z0-9]"), "").ifEmpty { "game" }
        if (cleanProjName.isNotEmpty() && cleanProjName[0].isDigit()) {
            cleanProjName = "project_$cleanProjName"
        }
        etPackageName.setText("com.newcatroid.$cleanProjName")
        etVersionName.setText("1.0.0")
        etVersionCode.setText("1")

        switchPermInternet.isChecked = scanResult.needsInternet
        switchPermStorage.isChecked = scanResult.needsStorage
        switchPermCamera.isChecked = scanResult.needsCamera
        switchPermAudio.isChecked = scanResult.needsAudioRecord
        switchPermLocation.isChecked = scanResult.needsLocation
        switchPermBluetooth.isChecked = scanResult.needsBluetooth
        switchPermNfc.isChecked = scanResult.needsNfc
        switchPermVibrate.isChecked = scanResult.needsVibrate
        switchPermOverlay.isChecked = scanResult.needsOverlay
        switchPermBackground.isChecked = scanResult.needsBackground

        switchPython.isChecked = scanResult.hasPython
        switchQemu.isChecked = scanResult.hasQemu
        switchCompiler.isChecked = scanResult.hasCompiler
        switchMkit.isChecked = scanResult.hasMkit
        switchOnnx.isChecked = scanResult.hasOnnx
        switchMnn.isChecked = scanResult.hasMnn

        cgDetectedPermissions.removeAllViews()
        val addFriendlyPermissionChip = { text: String ->
            val chip = Chip(context).apply {
                this.text = text
                isClickable = false
                isCheckable = false
                setChipBackgroundColorResource(R.color.nc_accent_container)
                setTextColor(ContextCompat.getColor(context, R.color.nc_accent))
                chipStrokeWidth = 0f
            }
            cgDetectedPermissions.addView(chip)
        }

        if (scanResult.needsInternet) addFriendlyPermissionChip(getString(R.string.perm_internet_short))
        if (scanResult.needsStorage) addFriendlyPermissionChip(getString(R.string.perm_storage_short))
        if (scanResult.needsCamera) addFriendlyPermissionChip(getString(R.string.perm_camera_short))
        if (scanResult.needsAudioRecord) addFriendlyPermissionChip(getString(R.string.perm_audio_short))
        if (scanResult.needsLocation) addFriendlyPermissionChip(getString(R.string.perm_location_short))
        if (scanResult.needsBluetooth) addFriendlyPermissionChip(getString(R.string.perm_bluetooth_short))
        if (scanResult.needsNfc) addFriendlyPermissionChip(getString(R.string.perm_nfc_short))
        if (scanResult.needsVibrate) addFriendlyPermissionChip(getString(R.string.perm_vibrate_short))
        if (scanResult.needsOverlay) addFriendlyPermissionChip(getString(R.string.perm_overlay_short))
        if (scanResult.needsBackground) addFriendlyPermissionChip(getString(R.string.perm_background_short))

        val stepEasing = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)

        switchCustomizePermissions.setOnCheckedChangeListener { _, isChecked ->
            val transition = AutoTransition().apply {
                duration = 220L
                interpolator = stepEasing
            }
            TransitionManager.beginDelayedTransition(dialogView as ViewGroup, transition)
            llManualPermissions.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        val isLandscape = currentProject.xmlHeader.islandscapeMode()
        toggleGroupOrientation.setOptions(
            listOf(
                getString(R.string.orientation_portrait),
                getString(R.string.orientation_landscape),
                getString(R.string.orientation_sensor)
            ),
            initialIndex = if (isLandscape) 1 else 0
        )

        var availableTemplates = listOf<TemplateManager.TemplateRelease>()
        var templateNames = listOf<String>()
        var selectedTemplateIndex = -1

        fetchTemplatesJob?.cancel()
        fetchTemplatesJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_FETCH_TEMPLATES,
                    title = getString(R.string.fetching_templates),
                    subtitle = getString(R.string.apk_builder_title),
                    accentColor = ACCENT_SYSTEM,
                    cancellable = true,
                    cancelLabel = getString(R.string.cancel),
                    onCancel = { fetchTemplatesJob?.cancel() }
                )
            )
            try {
                availableTemplates = TemplateManager.fetchAvailableTemplates()
                if (!isAdded || !dialog.isShowing) {
                    DynamicIslandManager.removeTaskSilently(TASK_FETCH_TEMPLATES)
                    return@launch
                }
                if (availableTemplates.isEmpty()) {
                    DynamicIslandManager.failTask(
                        TASK_FETCH_TEMPLATES,
                        getString(R.string.error_fetch_templates)
                    )
                } else {
                    DynamicIslandManager.removeTaskSilently(TASK_FETCH_TEMPLATES)
                    templateNames = availableTemplates.map { "${it.tagName} (${it.fileName})" }

                    val currentVersionName = try {
                        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.2.0"
                    } catch (e: Exception) {
                        "2.2.0"
                    }

                    fun parseSemVer(versionStr: String): List<Int> {
                        val baseVersion = versionStr.substringBefore("-")
                        val clean = baseVersion.replace(Regex("[^0-9.]"), "")
                        return clean.split(".").mapNotNull { it.toIntOrNull() }
                    }

                    fun compareSemVer(v1: List<Int>, v2: List<Int>): Int {
                        val maxLen = maxOf(v1.size, v2.size)
                        for (i in 0 until maxLen) {
                            val part1 = v1.getOrNull(i) ?: 0
                            val part2 = v2.getOrNull(i) ?: 0
                            if (part1 != part2) return part1.compareTo(part2)
                        }
                        return 0
                    }

                    val parsedAppVersion = parseSemVer(currentVersionName)
                    var bestMatchIndex = -1
                    var bestMatchVersion: List<Int>? = null

                    for (index in availableTemplates.indices) {
                        val template = availableTemplates[index]
                        val parsedTemplateVersion = parseSemVer(template.tagName)
                        if (compareSemVer(parsedTemplateVersion, parsedAppVersion) <= 0) {
                            if (bestMatchVersion == null || compareSemVer(parsedTemplateVersion, bestMatchVersion) > 0) {
                                bestMatchVersion = parsedTemplateVersion
                                bestMatchIndex = index
                            }
                        }
                    }

                    val defaultIndex = if (bestMatchIndex != -1) bestMatchIndex else 0
                    spinnerTemplates.setText(templateNames[defaultIndex], false)
                    selectedTemplateIndex = defaultIndex
                }
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_FETCH_TEMPLATES)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(
                    TASK_FETCH_TEMPLATES,
                    getString(R.string.error_fetch_templates),
                    e.localizedMessage
                )
            }
        }

        val openTemplatesMenu = {
            if (templateNames.isNotEmpty()) {
                NcDropdownMenu.show(tilTemplates, templateNames, selectedTemplateIndex) { position ->
                    selectedTemplateIndex = position
                    spinnerTemplates.setText(templateNames[position], false)
                }
            }
        }
        spinnerTemplates.setOnClickListener { openTemplatesMenu() }
        tilTemplates.setEndIconOnClickListener { openTemplatesMenu() }

        rgKeystore.setOnCheckedChangeListener { _, checkedId ->
            MotionKit.hapticTick(rgKeystore)
            val transition = AutoTransition().apply {
                duration = 220L
                interpolator = stepEasing
            }
            TransitionManager.beginDelayedTransition(dialogView as ViewGroup, transition)
            when (checkedId) {
                R.id.rbAutoDebug -> {
                    llGenerateKeystoreFields.visibility = View.GONE
                    llCustomKeystoreFields.visibility = View.GONE
                }
                R.id.rbGenerateNew -> {
                    llGenerateKeystoreFields.visibility = View.VISIBLE
                    llCustomKeystoreFields.visibility = View.GONE
                }
                R.id.rbCustomKeystore -> {
                    llGenerateKeystoreFields.visibility = View.GONE
                    llCustomKeystoreFields.visibility = View.VISIBLE
                }
            }
        }

        btnGenerateAndExportKeystore.setOnClickListener {
            val genAlias = etGenAlias.text.toString().trim()
            val genPass = etGenPass.text.toString().trim()
            val genOwner = etGenOwner.text.toString().trim()

            if (genAlias.isEmpty() || genPass.isEmpty() || genOwner.isEmpty()) {
                DynamicIslandManager.showError(getString(R.string.error_fill_generation))
                return@setOnClickListener
            }

            tempGenAlias = genAlias
            tempGenPass = genPass
            tempGenOwner = genOwner

            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/x-pkcs12"
                putExtra(Intent.EXTRA_TITLE, "newcatroid_release_key.p12")
            }
            startActivityForResult(intent, REQUEST_CODE_GENERATE_KEYSTORE)
        }

        btnSelectKeystore.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(intent, REQUEST_CODE_SELECT_KEYSTORE)
        }
        tvSelectedKeystorePathTag = tvSelectedKeystorePath

        dialog.setOnDismissListener {
            fetchTemplatesJob?.cancel()
            fetchTemplatesJob = null
            DynamicIslandManager.removeTaskSilently(TASK_FETCH_TEMPLATES)
            activeDialogView = null
            tvSelectedKeystorePathTag = null
        }

        btnCancel.setOnClickListener { dialog.dismiss() }

        val stepsContainer = dialogView.findViewById<ViewGroup>(R.id.stepsContainer)
        var currentStep = 1
        var previousStep = 1

        fun updateStepUI() {
            val forward = currentStep >= previousStep
            previousStep = currentStep

            val transition = TransitionSet().apply {
                ordering = TransitionSet.ORDERING_TOGETHER
                addTransition(Fade(Fade.OUT).setDuration(130L))
                addTransition(Fade(Fade.IN).setStartDelay(50L).setDuration(190L))
                addTransition(
                    Slide(if (forward) android.view.Gravity.END else android.view.Gravity.START)
                        .setDuration(240L)
                )
                interpolator = stepEasing
            }
            TransitionManager.beginDelayedTransition(stepsContainer, transition)

            val targetProgress = currentStep * 25
            android.animation.ObjectAnimator.ofInt(stepProgressIndicator, "progress", targetProgress).apply {
                duration = 280L
                interpolator = stepEasing
                start()
            }

            when (currentStep) {
                1 -> {
                    tvStepSubtitle.text = getString(R.string.step_format, 1, getString(R.string.step_basic))
                    step1Container.visibility = View.VISIBLE
                    step2Container.visibility = View.GONE
                    step3Container.visibility = View.GONE
                    step4Container.visibility = View.GONE
                    btnBack.visibility = View.INVISIBLE
                    btnNext.text = getString(R.string.btn_next)
                }
                2 -> {
                    tvStepSubtitle.text = getString(R.string.step_format, 2, getString(R.string.step_modules))
                    step1Container.visibility = View.GONE
                    step2Container.visibility = View.VISIBLE
                    step3Container.visibility = View.GONE
                    step4Container.visibility = View.GONE
                    btnBack.visibility = View.VISIBLE
                    btnNext.text = getString(R.string.btn_next)
                }
                3 -> {
                    tvStepSubtitle.text = getString(R.string.step_format, 3, getString(R.string.step_permissions))
                    step1Container.visibility = View.GONE
                    step2Container.visibility = View.GONE
                    step3Container.visibility = View.VISIBLE
                    step4Container.visibility = View.GONE
                    btnBack.visibility = View.VISIBLE
                    btnNext.text = getString(R.string.btn_next)
                }
                4 -> {
                    tvStepSubtitle.text = getString(R.string.step_format, 4, getString(R.string.step_signature))
                    step1Container.visibility = View.GONE
                    step2Container.visibility = View.GONE
                    step3Container.visibility = View.GONE
                    step4Container.visibility = View.VISIBLE
                    btnBack.visibility = View.VISIBLE
                    btnNext.text = getString(R.string.btn_build)
                }
            }
        }

        btnBack.setOnClickListener {
            if (currentStep > 1) {
                MotionKit.hapticTick(btnBack)
                currentStep--
                updateStepUI()
            }
        }

        btnNext.setOnClickListener {
            when (currentStep) {
                1 -> {
                    val appName = etAppName.text.toString().trim()
                    val packageName = etPackageName.text.toString().trim()
                    val versionName = etVersionName.text.toString().trim()

                    if (appName.isEmpty() || packageName.isEmpty() || versionName.isEmpty()) {
                        DynamicIslandManager.showError(getString(R.string.error_fill_required))
                        return@setOnClickListener
                    }

                    if (!isValidPackageName(packageName)) {
                        DynamicIslandManager.showError(getString(R.string.apk_build_error_invalide_package))
                        return@setOnClickListener
                    }

                    MotionKit.hapticTick(btnNext)
                    currentStep = 2
                    updateStepUI()
                }
                2 -> {
                    if (!cbArm64.isChecked && !cbArmv7.isChecked) {
                        DynamicIslandManager.showError(getString(R.string.error_no_arch))
                        return@setOnClickListener
                    }
                    MotionKit.hapticTick(btnNext)
                    currentStep = 3
                    updateStepUI()
                }
                3 -> {
                    MotionKit.hapticTick(btnNext)
                    currentStep = 4
                    updateStepUI()
                }
                4 -> {
                    val appName = etAppName.text.toString().trim()
                    val packageName = etPackageName.text.toString().trim()
                    val versionName = etVersionName.text.toString().trim()
                    val versionCode = etVersionCode.text.toString().toIntOrNull() ?: 1

                    val selectedOrientation = when (toggleGroupOrientation.selectedIndex) {
                        1 -> "landscape"
                        2 -> "sensor"
                        else -> "portrait"
                    }

                    val template = if (availableTemplates.isNotEmpty() && selectedTemplateIndex in availableTemplates.indices) {
                        availableTemplates[selectedTemplateIndex]
                    } else {
                        null
                    }

                    if (template == null) {
                        DynamicIslandManager.showError(getString(R.string.error_select_template))
                        return@setOnClickListener
                    }

                    val isCustomKeystore = rgKeystore.checkedRadioButtonId == R.id.rbCustomKeystore
                    val isGenerateNewKeystore = rgKeystore.checkedRadioButtonId == R.id.rbGenerateNew
                    val customAlias = etKeystoreAlias.text.toString().trim()
                    val customPass = etKeystorePass.text.toString().trim()

                    if (isGenerateNewKeystore) {
                        DynamicIslandManager.showError(getString(R.string.error_key_generation_needed))
                        return@setOnClickListener
                    }

                    if (isCustomKeystore && (selectedCustomKeystoreFile == null || customAlias.isEmpty() || customPass.isEmpty())) {
                        DynamicIslandManager.showError(getString(R.string.error_fill_keystore))
                        return@setOnClickListener
                    }

                    MotionKit.hapticThreshold(btnNext)
                    dialog.dismiss()

                    val excludedLibraries = mutableListOf<String>()
                    if (!switchPython.isChecked) excludedLibraries.add("python")
                    if (!switchQemu.isChecked) excludedLibraries.add("qemu")
                    if (!switchCompiler.isChecked) excludedLibraries.add("compiler")
                    if (!switchMkit.isChecked) excludedLibraries.add("mkit")
                    if (!switchOnnx.isChecked) excludedLibraries.add("onnx")
                    if (!switchMnn.isChecked) excludedLibraries.add("mnn")

                    val excludedArches = mutableListOf<String>()
                    if (!cbArm64.isChecked) excludedArches.add("arm64-v8a")
                    if (!cbArmv7.isChecked) excludedArches.add("armeabi-v7a")
                    excludedArches.add("x86")
                    excludedArches.add("x86_64")

                    val useManual = switchCustomizePermissions.isChecked
                    val internet = if (useManual) switchPermInternet.isChecked else scanResult.needsInternet
                    val storage = if (useManual) switchPermStorage.isChecked else scanResult.needsStorage
                    val camera = if (useManual) switchPermCamera.isChecked else scanResult.needsCamera
                    val audio = if (useManual) switchPermAudio.isChecked else scanResult.needsAudioRecord
                    val location = if (useManual) switchPermLocation.isChecked else scanResult.needsLocation
                    val bluetooth = if (useManual) switchPermBluetooth.isChecked else scanResult.needsBluetooth
                    val nfc = if (useManual) switchPermNfc.isChecked else scanResult.needsNfc
                    val vibrate = if (useManual) switchPermVibrate.isChecked else scanResult.needsVibrate
                    val overlay = if (useManual) switchPermOverlay.isChecked else scanResult.needsOverlay
                    val background = if (useManual) switchPermBackground.isChecked else scanResult.needsBackground

                    val allowedPermissions = mutableListOf<String>().apply {
                        add("android.permission.POST_NOTIFICATIONS")
                        if (internet) {
                            add("android.permission.INTERNET")
                            add("android.permission.ACCESS_NETWORK_STATE")
                            add("android.permission.ACCESS_WIFI_STATE")
                        }
                        if (storage) {
                            add("android.permission.READ_EXTERNAL_STORAGE")
                            add("android.permission.WRITE_EXTERNAL_STORAGE")
                            add("android.permission.MANAGE_EXTERNAL_STORAGE")
                            add("android.permission.READ_MEDIA_AUDIO")
                            add("android.permission.READ_MEDIA_VIDEO")
                            add("android.permission.READ_MEDIA_IMAGES")
                        }
                        if (camera) add("android.permission.CAMERA")
                        if (audio) add("android.permission.RECORD_AUDIO")
                        if (location) {
                            add("android.permission.ACCESS_FINE_LOCATION")
                            add("android.permission.ACCESS_COARSE_LOCATION")
                        }
                        if (bluetooth) {
                            add("android.permission.BLUETOOTH")
                            add("android.permission.BLUETOOTH_ADMIN")
                            add("android.permission.BLUETOOTH_SCAN")
                            add("android.permission.BLUETOOTH_CONNECT")
                            add("android.permission.BLUETOOTH_ADVERTISE")
                            add("android.permission.NEARBY_WIFI_DEVICES")
                        }
                        if (nfc) add("android.permission.NFC")
                        if (vibrate) add("android.permission.VIBRATE")
                        if (overlay) add("android.permission.SYSTEM_ALERT_WINDOW")
                        if (background) {
                            add("android.permission.FOREGROUND_SERVICE")
                            add("android.permission.FOREGROUND_SERVICE_DATA_SYNC")
                        }
                    }

                    executeApkBuildProcess(
                        appName, packageName, versionName, versionCode, selectedOrientation,
                        template, excludedLibraries, excludedArches,
                        isCustomKeystore, selectedCustomKeystoreFile, customAlias, customPass,
                        allowedPermissions
                    )
                }
            }
        }

        btnNext.applySpringTouch()
        btnBack.applySpringTouch()
        btnCancel.applySpringTouch()
        btnGenerateAndExportKeystore.applySpringTouch()
        btnSelectKeystore.applySpringTouch()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun isValidPackageName(packageName: String): Boolean {
        val regex = "^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$".toRegex()
        if (!packageName.matches(regex)) {
            return false
        }

        val javaKeywords = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null"
        )

        val segments = packageName.split(".")
        for (segment in segments) {
            if (javaKeywords.contains(segment)) {
                return false
            }
        }
        return true
    }

    private fun processProjectIcon(sourceFile: File, destFile: File): Boolean {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = false
            }
            val originalBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, options) ?: return false

            val width = originalBitmap.width
            val height = originalBitmap.height

            val squareSize = minOf(width, height)
            val xOffset = (width - squareSize) / 2
            val yOffset = (height - squareSize) / 2

            val squareBitmap = Bitmap.createBitmap(originalBitmap, xOffset, yOffset, squareSize, squareSize)
            val resizedBitmap = Bitmap.createScaledBitmap(squareBitmap, 512, 512, true)

            FileOutputStream(destFile).use { out ->
                resizedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            if (originalBitmap != resizedBitmap) originalBitmap.recycle()
            if (squareBitmap != resizedBitmap) squareBitmap.recycle()
            resizedBitmap.recycle()
            true
        } catch (e: Exception) {
            Log.e("ApkBuilder", "Failed to process launcher icon", e)
            false
        }
    }

    private fun executeApkBuildProcess(
        appName: String,
        packageName: String,
        versionName: String,
        versionCode: Int,
        orientation: String,
        template: TemplateManager.TemplateRelease,
        excludedLibraries: List<String>,
        excludedArches: List<String>,
        useCustomKeystore: Boolean,
        keystoreFile: File?,
        keystoreAlias: String?,
        keystorePass: String?,
        allowedPermissions: List<String>
    ) {
        val currentProject = project ?: return
        val appContext = requireContext().applicationContext
        val projectDir = currentProject.directory
        val titleBuilding = getString(R.string.apk_builder_title)
        val txtDownloading = getString(R.string.downloading_template)
        val txtPreparing = getString(R.string.preparing_project)
        val txtStructure = getString(R.string.preparing_apk_structure)
        val txtCustomizing = getString(R.string.customizing_apk)
        val txtSigning = getString(R.string.signing_apk)
        val txtSuccess = getString(R.string.success_build)
        val txtErrDownload = getString(R.string.error_download_template)
        val txtErrOptimize = getString(R.string.error_build_optimization)
        val txtErrSign = getString(R.string.error_signing_apk)
        val cancelLabel = appContext.getString(R.string.cancel)
        val shareLabel = resolveShareLabel(appContext)
        val shareTitle = appContext.getString(R.string.share_apk_title, appName)

        activeBuildJob?.cancel()
        activeBuildJob = DynamicIslandManager.backgroundScope.launch {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_APK_BUILD,
                    title = txtDownloading,
                    subtitle = template.fileName,
                    accentColor = ACCENT_SYSTEM,
                    progress = 0,
                    badges = listOf(packageName, "v$versionName"),
                    footerMeta = template.tagName,
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activeBuildJob?.cancel()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                val downloadedTemplateApk = TemplateManager.downloadTemplate(
                    appContext, template.downloadUrl, template.fileName
                ) { progress ->
                    DynamicIslandManager.updateTask(
                        TASK_APK_BUILD,
                        progress = progress,
                        title = txtDownloading,
                        subtitle = template.fileName
                    )
                }

                ensureActive()

                if (downloadedTemplateApk == null || !downloadedTemplateApk.exists()) {
                    DynamicIslandManager.failTask(TASK_APK_BUILD, txtErrDownload)
                    return@launch
                }

                DynamicIslandManager.updateTask(TASK_APK_BUILD, progress = -1, title = titleBuilding, subtitle = txtPreparing)

                val projectZipFile = withContext(Dispatchers.IO) {
                    val file = File(appContext.cacheDir, "project_clean.zip")
                    ZipOutputStream(FileOutputStream(file)).use { zos ->
                        zipProjectWithoutSaves(projectDir, zos)
                    }
                    file
                }

                ensureActive()
                DynamicIslandManager.updateTask(TASK_APK_BUILD, progress = -1, title = titleBuilding, subtitle = txtStructure)

                val unsignedApkFile = File(appContext.cacheDir, "build_unsigned.apk")
                val finalApkFile = File(appContext.cacheDir, "${appName}_build.apk")

                withContext(Dispatchers.IO) {
                    downloadedTemplateApk.copyTo(unsignedApkFile, overwrite = true)
                }

                ensureActive()
                DynamicIslandManager.updateTask(TASK_APK_BUILD, progress = -1, title = titleBuilding, subtitle = txtCustomizing)

                val rawIconFile = getProjectIconFile(projectDir)
                var iconFile: File? = null
                if (rawIconFile != null && rawIconFile.exists()) {
                    val processedIcon = File(appContext.cacheDir, "processed_icon.png")
                    if (processProjectIcon(rawIconFile, processedIcon)) {
                        iconFile = processedIcon
                    }
                }

                val buildOptions = ApkToolboxManager.BuildOptions(
                    appName = appName,
                    packageName = packageName,
                    versionName = versionName,
                    versionCode = versionCode,
                    orientation = orientation,
                    iconFile = iconFile,
                    projectZipFile = projectZipFile,
                    excludedArches = excludedArches,
                    excludedLibraries = excludedLibraries,
                    allowedPermissions = allowedPermissions
                )

                val customizationSuccess = withContext(Dispatchers.IO) {
                    ApkToolboxManager.customizeApk(unsignedApkFile.absolutePath, buildOptions)
                }
                projectZipFile.delete()

                ensureActive()

                if (!customizationSuccess) {
                    DynamicIslandManager.failTask(TASK_APK_BUILD, txtErrOptimize)
                    unsignedApkFile.delete()
                    return@launch
                }

                DynamicIslandManager.updateTask(TASK_APK_BUILD, progress = -1, title = titleBuilding, subtitle = txtSigning)

                val signSuccess = withContext(Dispatchers.IO) {
                    if (useCustomKeystore && keystoreFile != null) {
                        ApkToolboxManager.signApk(
                            appContext, unsignedApkFile.absolutePath, finalApkFile.absolutePath,
                            keystoreFile.absolutePath, keystoreAlias, keystorePass
                        )
                    } else {
                        ApkToolboxManager.signApk(
                            appContext, unsignedApkFile.absolutePath, finalApkFile.absolutePath,
                            null, null, null
                        )
                    }
                }
                unsignedApkFile.delete()

                if (signSuccess && finalApkFile.exists()) {
                    val shareAction = {
                        val chooser = createShareChooserIntent(
                            appContext = appContext,
                            file = finalApkFile,
                            mimeType = "application/vnd.android.package-archive",
                            chooserTitle = shareTitle
                        )
                        appContext.startActivity(chooser)
                    }

                    DynamicIslandManager.completeTask(
                        id = TASK_APK_BUILD,
                        title = txtSuccess,
                        subtitle = finalApkFile.name,
                        durationMs = 5000L,
                        actionLabel = shareLabel,
                        onAction = shareAction
                    )
                    if (isAdded) {
                        shareAction()
                    }
                } else {
                    DynamicIslandManager.failTask(TASK_APK_BUILD, txtErrSign)
                    finalApkFile.delete()
                }
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_APK_BUILD)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(TASK_APK_BUILD, txtErrSign, e.localizedMessage)
            }
        }
    }

    private fun createShareChooserIntent(
        appContext: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ): Intent {
        val uri = FileProvider.getUriForFile(
            appContext,
            appContext.packageName + ".fileProvider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveShareLabel(context: Context): String {
        val resId = context.resources.getIdentifier("share", "string", context.packageName)
        return if (resId != 0) context.getString(resId) else "Поделиться"
    }

    private fun zipProjectWithoutSaves(dir: File, zos: ZipOutputStream, basePath: String = "") {
        val ignoredFiles = listOf("DeviceVariables.json", "DeviceLists.json", "undo_code.xml")

        dir.listFiles()?.forEach { file ->
            val filePath = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"

            if (ignoredFiles.contains(file.name)) {
                return@forEach
            }

            if (file.isDirectory) {
                val dirEntry = ZipEntry("$filePath/")
                zos.putNextEntry(dirEntry)
                zos.closeEntry()
                zipProjectWithoutSaves(file, zos, filePath)
            } else {
                FileInputStream(file).use { fis ->
                    zos.putNextEntry(ZipEntry(filePath))
                    fis.copyTo(zos)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun parseServerError(errorJson: String?): String {
        val appContext = CatroidApplication.getAppContext()
        if (errorJson.isNullOrEmpty()) return appContext.getString(R.string.po_unknown_server_error)
        return try {
            val json = JSONObject(errorJson)
            json.optString("detail", json.optString("message", appContext.getString(R.string.po_server_error)))
        } catch (e: Exception) {
            appContext.getString(R.string.po_server_parse_error)
        }
    }

    private fun startCommunityPublishFlow() {
        val context = requireContext()

        if (!CommunityTokenManager.isLoggedIn(context)) {
            showLoginRequiredCommunityDialog()
            return
        }

        val currentProject = project ?: return

        val iconFile = getProjectIconFile(currentProject.directory)
        if (iconFile == null) {
            AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
                .setTitle(R.string.community_publish_error_no_cover_title)
                .setMessage(R.string.community_publish_error_no_cover)
                .setPositiveButton(R.string.ok, null)
                .show()
            return
        }

        val rawDescription = currentProject.description ?: ""
        val cleanDescription = rawDescription.replace(Regex("""!\[.*?\]\(.*?\)"""), "").trim()

        val dialogView = layoutInflater.inflate(R.layout.dialog_publish_preparation, null)

        val dialog = AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
            .setView(dialogView)
            .create()

        val etTitle = dialogView.findViewById<TextInputEditText>(R.id.etPublishTitle)
        val etDesc = dialogView.findViewById<TextInputEditText>(R.id.etPublishDescription)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupPublishGenres)
        val btnSubmit = dialogView.findViewById<MaterialButton>(R.id.btnSubmitPublish)
        val tvRulesLink = dialogView.findViewById<TextView>(R.id.tvPublishRulesLink)

        etTitle.setText(currentProject.name)
        etDesc.setText(cleanDescription)

        tvRulesLink.applySpringTouch(0.97f)
        tvRulesLink.setOnClickListener {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://newcatroid.mindpy.dev/market/documents"))
            startActivity(browserIntent)
        }

        val chipBgColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                ContextCompat.getColor(context, R.color.nc_accent_container),
                ContextCompat.getColor(context, R.color.nc_surface_elevated)
            )
        )
        val chipStrokeColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                ContextCompat.getColor(context, R.color.nc_accent),
                ContextCompat.getColor(context, R.color.nc_outline)
            )
        )
        val chipTextColors = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(
                ContextCompat.getColor(context, R.color.nc_accent),
                ContextCompat.getColor(context, R.color.nc_text_secondary)
            )
        )

        genresList.forEach { genreName ->
            val chip = Chip(context).apply {
                val resourceName = "genre_${genreName.replace(" ", "_").replace("-", "_")}"
                val resId = context.resources.getIdentifier(resourceName, "string", context.packageName)
                text = if (resId != 0) context.getString(resId) else genreName

                isCheckable = true
                chipBackgroundColor = chipBgColors
                chipStrokeColor = chipStrokeColors
                chipStrokeWidth = resources.displayMetrics.density * 1f
                setTextColor(chipTextColors)
                checkedIconTint = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.nc_accent))
                tag = genreName
                setOnCheckedChangeListener { v, _ -> MotionKit.hapticTick(v) }
                applySpringTouch(0.95f)
            }
            chipGroup.addView(chip)
        }

        btnSubmit.applySpringTouch()
        btnSubmit.setOnClickListener {
            val title = etTitle.text.toString().trim()
            val desc = etDesc.text.toString().trim()

            if (title.isEmpty()) {
                DynamicIslandManager.showError(getString(R.string.po_title_empty))
                return@setOnClickListener
            }
            if (title.length > 30) {
                DynamicIslandManager.showError(getString(R.string.po_title_too_long))
                return@setOnClickListener
            }
            if (desc.isEmpty()) {
                DynamicIslandManager.showError(getString(R.string.po_desc_empty))
                return@setOnClickListener
            }
            if (desc.length > 400) {
                DynamicIslandManager.showError(getString(R.string.po_desc_too_long))
                return@setOnClickListener
            }

            val selectedGenres = mutableListOf<String>()
            for (i in 0 until chipGroup.childCount) {
                val chip = chipGroup.getChildAt(i) as? Chip
                if (chip?.isChecked == true) {
                    selectedGenres.add(chip.tag as String)
                }
            }

            MotionKit.hapticThreshold(btnSubmit)
            dialog.dismiss()
            executePublicationStages(title, desc, selectedGenres)
        }

        dialog.show()
    }

    private fun showLoginRequiredCommunityDialog() {
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.community_publish_auth_required)
            .setMessage(R.string.community_publish_auth_desc)
            .setPositiveButton(R.string.login) { _, _ ->
                startActivity(Intent(requireContext(), CommunityLoginActivity::class.java))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun executePublicationStages(title: String, description: String, genres: List<String>) {
        val currentProject = project ?: return
        val appContext = requireContext().applicationContext
        val cancelLabel = appContext.getString(R.string.cancel)
        var tempZipFile: File? = null

        activePublishJob?.cancel()
        activePublishJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_COMMUNITY_PUBLISH,
                    title = appContext.getString(R.string.po_publishing_project),
                    subtitle = appContext.getString(R.string.community_stage_zipping),
                    accentColor = ACCENT_SYSTEM,
                    progress = -1,
                    badges = listOf(title),
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activePublishJob?.cancel()
                        tempZipFile?.delete()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                saveProject()

                val createdZip = withContext(Dispatchers.IO) {
                    val file = File(appContext.cacheDir, "publish_temp_${System.currentTimeMillis()}.zip")
                    ZipOutputStream(FileOutputStream(file)).use { zos ->
                        zipDirectory3(currentProject.directory, zos)
                    }
                    file
                }
                tempZipFile = createdZip

                Log.d("UploadCommunity", "Создан ZIP архив публикации. Путь: ${createdZip.absolutePath} | Размер: ${createdZip.length()} байт")

                if (createdZip.length() <= 0L) {
                    throw IOException(appContext.getString(R.string.po_zero_byte_archive))
                }

                ensureActive()
                DynamicIslandManager.updateTask(
                    TASK_COMMUNITY_PUBLISH,
                    progress = -1,
                    subtitle = appContext.getString(R.string.community_stage_captcha)
                )

                val siteKey = withContext(Dispatchers.IO) { fetchCaptchaSiteKey() }
                if (siteKey == null) {
                    DynamicIslandManager.failTask(
                        TASK_COMMUNITY_PUBLISH,
                        appContext.getString(R.string.community_error_config_failed)
                    )
                    createdZip.delete()
                    return@launch
                }

                if (!isAdded) {
                    createdZip.delete()
                    DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_PUBLISH)
                    return@launch
                }

                verifyCaptchaForUpload(siteKey) { captchaToken: String? ->
                    if (captchaToken != null) {
                        performChunkedUpload(createdZip, title, description, genres, captchaToken)
                    } else {
                        DynamicIslandManager.failTask(
                            TASK_COMMUNITY_PUBLISH,
                            appContext.getString(R.string.community_captcha_cancelled)
                        )
                        createdZip.delete()
                    }
                }
            } catch (_: CancellationException) {
                tempZipFile?.delete()
                DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_PUBLISH)
            } catch (e: Exception) {
                tempZipFile?.delete()
                DynamicIslandManager.failTask(
                    TASK_COMMUNITY_PUBLISH,
                    appContext.getString(R.string.po_packaging_error, e.message ?: "")
                )
            }
        }
    }

    private fun getProjectIconFile(projectDir: File): File? {
        val manualScreen = File(projectDir, "manual_screenshot.png")
        val autoScreen = File(projectDir, "automatic_screenshot.png")

        if (manualScreen.exists() && manualScreen.length() > 0L) return manualScreen
        if (autoScreen.exists() && autoScreen.length() > 0L) return autoScreen
        return null
    }

    private fun getProjectIconBase64(iconFile: File): String {
        return try {
            val bytes = iconFile.readBytes()
            val base64String = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/png;base64,$base64String"
        } catch (e: Exception) {
            ""
        }
    }

    private fun performChunkedUpload(
        zipFile: File,
        title: String,
        description: String,
        genres: List<String>,
        captchaToken: String
    ) {
        val currentProject = project ?: run {
            zipFile.delete()
            DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_PUBLISH)
            return
        }
        val appContext = requireContext().applicationContext

        val iconFile = getProjectIconFile(currentProject.directory)
        if (iconFile == null) {
            zipFile.delete()
            DynamicIslandManager.failTask(
                TASK_COMMUNITY_PUBLISH,
                appContext.getString(R.string.community_publish_error_no_cover)
            )
            return
        }

        val token = CommunityTokenManager.getToken(appContext) ?: run {
            zipFile.delete()
            DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_PUBLISH)
            return
        }

        val imageBase64 = getProjectIconBase64(iconFile)
        val projectFileName = "${currentProject.name}.newtrobat"
        val stageFinishing = appContext.getString(R.string.community_stage_finishing)
        val stageSuccess = appContext.getString(R.string.community_stage_success)
        val stageSuccessDesc = appContext.getString(R.string.community_stage_success_desc)
        val cancelLabel = appContext.getString(R.string.cancel)

        activePublishJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            try {
                val fileSize = zipFile.length()
                val jsonGenres = JSONArray()
                genres.forEach { jsonGenres.put(it) }

                val initPayload = JSONObject().apply {
                    put("title", title)
                    put("description", description)
                    put("genres", jsonGenres)
                    put("file_size", fileSize)
                    put("file_name", projectFileName)
                    put("image_b64", imageBase64)
                    put("h-captcha-response", captchaToken)
                    put("size", fileSize)
                    put("quest_size_bytes", fileSize)
                    put("total_size", fileSize)
                }

                val initUrl = "https://backend.mindpy.dev/games/upload/init"
                val initRequest = Request.Builder()
                    .url(initUrl)
                    .header("Authorization", "Bearer $token")
                    .post(initPayload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(initRequest).execute().use { response ->
                    val responseBody = response.body?.string()
                    Log.d("UploadCommunity", "Init Response: $responseBody")

                    if (!response.isSuccessful) {
                        throw IOException(parseServerError(responseBody))
                    }

                    val initResponse = JSONObject(responseBody!!)
                    val uploadId = initResponse.getString("upload_id")
                    val chunkSize = initResponse.getInt("chunk_size")
                    Log.d("UploadCommunity", "Инициализация успешна. ID сессии: $uploadId | Размер чанка: $chunkSize байт")

                    uploadChunks(zipFile, uploadId, chunkSize, token) { progress ->
                        DynamicIslandManager.updateTask(
                            TASK_COMMUNITY_PUBLISH,
                            progress = progress,
                            subtitle = appContext.getString(R.string.community_stage_uploading, progress)
                        )
                    }

                    currentCoroutineContext().ensureActive()
                    DynamicIslandManager.updateTask(
                        TASK_COMMUNITY_PUBLISH,
                        progress = 100,
                        subtitle = stageFinishing
                    )

                    val finishUrl = "https://backend.mindpy.dev/games/upload/finish"
                    val finishRequestBody = MultipartBody.Builder()
                        .setType(MultipartBody.FORM)
                        .addFormDataPart("upload_id", uploadId)
                        .addFormDataPart("image", iconFile.name, iconFile.asRequestBody("image/png".toMediaType()))
                        .build()

                    val finishRequest = Request.Builder()
                        .url(finishUrl)
                        .header("Authorization", "Bearer $token")
                        .post(finishRequestBody)
                        .build()

                    httpClient.newCall(finishRequest).execute().use { finishResponse ->
                        val finishResponseBody = finishResponse.body?.string()
                        if (finishResponse.isSuccessful) {
                            DynamicIslandManager.completeTask(
                                id = TASK_COMMUNITY_PUBLISH,
                                title = stageSuccess,
                                subtitle = stageSuccessDesc
                            )
                        } else {
                            throw IOException(parseServerError(finishResponseBody))
                        }
                    }
                }
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_COMMUNITY_PUBLISH)
                DynamicIslandManager.showInfo(cancelLabel)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(
                    TASK_COMMUNITY_PUBLISH,
                    appContext.getString(R.string.common_error_with_message, e.message ?: "")
                )
            } finally {
                zipFile.delete()
            }
        }
    }

    private suspend fun uploadChunks(
        file: File,
        uploadId: String,
        chunkSize: Int,
        token: String,
        onProgress: (Int) -> Unit
    ) {
        val fileLength = file.length()
        val totalChunks = Math.ceil(fileLength.toDouble() / chunkSize).toInt()
        var lastReportedProgress = -1

        for (chunkIndex in 0 until totalChunks) {
            currentCoroutineContext().ensureActive()

            val offset = chunkIndex.toLong() * chunkSize
            val remaining = fileLength - offset
            val currentChunkSize = if (remaining < chunkSize) remaining else chunkSize.toLong()

            val progressRequestBody = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength() = currentChunkSize

                override fun writeTo(sink: okio.BufferedSink) {
                    file.inputStream().use { inputStream ->
                        inputStream.skip(offset)
                        val buffer = ByteArray(8192)
                        var bytesToWrite = currentChunkSize
                        var chunkBytesWritten = 0L

                        while (bytesToWrite > 0) {
                            val toRead = if (bytesToWrite > buffer.size) buffer.size else bytesToWrite.toInt()
                            val read = inputStream.read(buffer, 0, toRead)
                            if (read == -1) break

                            sink.write(buffer, 0, read)

                            bytesToWrite -= read
                            chunkBytesWritten += read

                            val overallProgress = (((offset + chunkBytesWritten).toFloat() / fileLength) * 100).toInt()

                            if (overallProgress != lastReportedProgress) {
                                lastReportedProgress = overallProgress
                                onProgress(overallProgress.coerceIn(0, 100))
                            }
                        }
                    }
                }
            }

            val chunkRequest = Request.Builder()
                .url("https://backend.mindpy.dev/games/upload/chunk")
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Id", uploadId)
                .header("X-Chunk-Index", chunkIndex.toString())
                .post(progressRequestBody)
                .build()

            httpClient.newCall(chunkRequest).execute().use { response ->
                val responseBody = response.body?.string()
                if (!response.isSuccessful) {
                    val serverMessage = parseServerError(responseBody)
                    throw IOException(
                        CatroidApplication.getAppContext().getString(R.string.po_chunk_error, chunkIndex, serverMessage)
                    )
                }
            }
        }
    }

    private suspend fun fetchCaptchaSiteKey(): String? {
        val request = Request.Builder().url("https://backend.mindpy.dev/config").get().build()
        return withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: return@use null
                        JSONObject(body).getString("hcaptcha_site_key")
                    } else null
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    private fun verifyCaptchaForUpload(siteKey: String, onResult: (String?) -> Unit) {
        val config = HCaptchaConfig.builder()
            .siteKey(siteKey)
            .build()
        HCaptcha.getClient(requireActivity()).verifyWithHCaptcha(config)
            .addOnSuccessListener { response -> onResult(response.tokenResult) }
            .addOnFailureListener { onResult(null) }
    }

    private fun setupBakeOption() {
        binding.projectOptionsBake.setOnClickListener {
            exportBakedProject()
        }
    }

    private fun exportBakedProject() {
        saveProject()
        val currentProject = project ?: return
        val appContext = requireContext().applicationContext
        val cancelLabel = appContext.getString(R.string.cancel)
        val shareLabel = resolveShareLabel(appContext)
        val saveBakedTitle = appContext.getString(R.string.po_save_baked)

        activeBakeJob?.cancel()
        activeBakeJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_BAKE_PROJECT,
                    title = appContext.getString(R.string.po_baking_project),
                    subtitle = currentProject.name,
                    accentColor = ACCENT_COMPILE,
                    progress = -1,
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activeBakeJob?.cancel()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                val tempDir = File(appContext.cacheDir, "bake_temp")
                tempDir.deleteRecursively()
                tempDir.mkdirs()

                val baker = ProjectBaker(appContext)
                val lunoCode = baker.bake(currentProject)

                ensureActive()

                val initFile = File(tempDir, "init.bin")
                initFile.writeText(lunoCode)

                val imagesDir = File(tempDir, "images")
                val soundsDir = File(tempDir, "sounds")
                imagesDir.mkdirs()
                soundsDir.mkdirs()
                val sourceDir = currentProject.directory

                val srcFiles = File(sourceDir, "files")
                val destFiles = File(tempDir, "files")
                if (srcFiles.exists()) {
                    srcFiles.copyRecursively(destFiles, overwrite = true)
                } else {
                    destFiles.mkdirs()
                }

                currentProject.sceneList.forEach { scene ->
                    scene.spriteList.forEach { sprite ->
                        sprite.lookList.forEach { look ->
                            val src = look.file
                            if (src != null && src.exists()) {
                                src.copyTo(File(imagesDir, src.name), overwrite = true)
                            }
                        }
                        sprite.soundList.forEach { sound ->
                            val src = sound.file
                            if (src != null && src.exists()) {
                                src.copyTo(File(soundsDir, src.name), overwrite = true)
                            }
                        }
                    }
                }

                ensureActive()

                val zipFile = File(appContext.cacheDir, "${currentProject.name}_baked.zip")
                ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                    zipDirectory3(tempDir, zos)
                }

                tempDir.deleteRecursively()

                val shareAction = {
                    val chooser = createShareChooserIntent(
                        appContext = appContext,
                        file = zipFile,
                        mimeType = "application/zip",
                        chooserTitle = saveBakedTitle
                    )
                    appContext.startActivity(chooser)
                }

                DynamicIslandManager.completeTask(
                    id = TASK_BAKE_PROJECT,
                    title = saveBakedTitle,
                    subtitle = zipFile.name,
                    durationMs = 5000L,
                    actionLabel = shareLabel,
                    onAction = shareAction
                )
                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        shareFile(zipFile)
                    }
                }
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_BAKE_PROJECT)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(
                    TASK_BAKE_PROJECT,
                    appContext.getString(R.string.common_error_with_message, e.message ?: "")
                )
                e.printStackTrace()
            }
        }
    }

    private fun shareFile(file: File) {
        val chooser = createShareChooserIntent(
            appContext = requireContext().applicationContext,
            file = file,
            mimeType = "application/zip",
            chooserTitle = getString(R.string.po_save_baked)
        )
        startActivity(chooser)
    }

    private fun setupRebuildCache() {
        binding.projectOptionsRebuildCache.setOnClickListener {
            showRebuildConfirmationDialog()
        }
    }

    private fun showRebuildConfirmationDialog() {
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_rebuild_physics_title)
            .setMessage(R.string.po_rebuild_physics_msg)
            .setPositiveButton(R.string.yes) { _, _ ->
                startCacheRebuilding()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startCacheRebuilding() {
        val currentProject = project ?: return
        val appContext = requireContext().applicationContext

        val allLooks = mutableListOf<LookData>()
        currentProject.sceneList.forEach { scene ->
            scene.spriteList.forEach { sprite ->
                allLooks.addAll(sprite.lookList)
            }
        }

        if (allLooks.isEmpty()) {
            DynamicIslandManager.showInfo(getString(R.string.po_no_looks_to_process), durationMs = 3000L)
            return
        }

        val total = allLooks.size
        val cancelLabel = appContext.getString(R.string.cancel)

        activeCacheJob?.cancel()
        activeCacheJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_REBUILD_CACHE,
                    title = appContext.getString(R.string.po_cache_update_title),
                    subtitle = appContext.getString(R.string.po_processing_images),
                    accentColor = ACCENT_COMPILE,
                    progress = 0,
                    badges = listOf("0 / $total"),
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activeCacheJob?.cancel()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                var successCount = 0
                allLooks.forEachIndexed { index, lookData ->
                    ensureActive()

                    val percent = (((index + 1) * 100f) / total).toInt().coerceIn(0, 100)
                    val lookStatus = appContext.getString(R.string.po_processing_look, lookData.name)
                    DynamicIslandManager.updateTask(TASK_REBUILD_CACHE) { task ->
                        task.copy(
                            progress = percent,
                            subtitle = lookStatus,
                            badges = listOf("${index + 1} / $total")
                        )
                    }

                    val success = lookData.collisionInformation.forceRecalculateAndSave()
                    if (success) {
                        successCount++
                    }
                }

                DynamicIslandManager.completeTask(
                    id = TASK_REBUILD_CACHE,
                    title = appContext.getString(R.string.po_processing_done, successCount, total)
                )
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_REBUILD_CACHE)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(
                    TASK_REBUILD_CACHE,
                    appContext.getString(R.string.common_error_with_message, e.message ?: "")
                )
            }
        }
    }

    private fun setupGitButtons() {
        updateGitButtonsVisibility()

        binding.gitConnectButton.setOnClickListener { handleGitConnect() }
        binding.gitPublishButton.setOnClickListener { showCommitMessageDialog() }
    }

    private fun updateGitButtonsVisibility() {
        val remoteUrl = project?.xmlHeader?.gitRemoteUrl
        val isConnected = !remoteUrl.isNullOrEmpty()

        binding.gitConnectButton.visibility = if (isConnected) View.GONE else View.VISIBLE
        binding.gitPublishButton.visibility = if (isConnected) View.VISIBLE else View.GONE
        MotionKit.applyExpressiveGroup(binding.groupGit)
    }

    private fun handleGitConnect() {
        if (TokenManager.getToken(requireContext()) == null) {
            showLoginRequiredDialog()
            return
        }
        showGitConnectDialog()
    }

    private fun showLoginRequiredDialog() {
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_login_required)
            .setMessage(R.string.po_login_required_msg)
            .setPositiveButton(R.string.po_go_to_settings) { _, _ ->
                startActivity(Intent(requireContext(), SettingsActivity::class.java))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showGitConnectDialog() {
        val options = arrayOf(getString(R.string.po_create_new_repo), getString(R.string.po_connect_existing_repo))
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_connect_git_title)
            .setItems(options) { _, which ->
                if (which == 0) {
                    showCreateRepoDialog()
                } else {
                    showCloneRepoDialog()
                }
            }
            .show()
    }

    private fun showCreateRepoDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_create_repo, null)
        val repoNameEditText = dialogView.findViewById<TextInputEditText>(R.id.repo_name_edit_text)
        val privateSwitch = dialogView.findViewById<SwitchMaterial>(R.id.repo_private_switch)

        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_create_repo_title)
            .setView(dialogView)
            .setPositiveButton(R.string.common_create) { _, _ ->
                val repoName = repoNameEditText.text.toString().trim()
                if (repoName.isEmpty()) {
                    DynamicIslandManager.showError(getString(R.string.po_repo_name_empty))
                    return@setPositiveButton
                }
                val isPrivate = privateSwitch.isChecked
                val token = TokenManager.getToken(requireContext()) ?: return@setPositiveButton
                val appContext = requireContext().applicationContext

                activeGitJob?.cancel()
                activeGitJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
                    DynamicIslandManager.startTask(
                        IslandTask(
                            id = TASK_GIT,
                            title = appContext.getString(R.string.po_creating_repo),
                            subtitle = repoName,
                            accentColor = ACCENT_SYSTEM,
                            progress = -1
                        )
                    )
                    when (val result = gitController.initializeAndPushNewRepository(token, repoName, isPrivate)) {
                        is GitResult.Success -> {
                            withContext(Dispatchers.Main) {
                                project?.xmlHeader?.gitRemoteUrl = result.data
                                if (isAdded) {
                                    saveProject()
                                    updateGitButtonsVisibility()
                                } else {
                                    project?.let { XstreamSerializer.getInstance().saveProject(it) }
                                }
                            }
                            DynamicIslandManager.completeTask(
                                id = TASK_GIT,
                                title = appContext.getString(R.string.po_project_published),
                                subtitle = repoName
                            )
                        }
                        is GitResult.Error -> {
                            DynamicIslandManager.failTask(
                                id = TASK_GIT,
                                title = appContext.getString(R.string.common_error_with_message, result.message)
                            )
                        }
                        else -> DynamicIslandManager.removeTaskSilently(TASK_GIT)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCloneRepoDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_clone_repo, null)
        val repoUrlEditText = dialogView.findViewById<TextInputEditText>(R.id.repo_url_edit_text)

        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_connect_repo_title)
            .setView(dialogView)
            .setMessage(R.string.po_connect_repo_warning)
            .setPositiveButton(R.string.po_connect) { _, _ ->
                val repoUrl = repoUrlEditText.text.toString().trim()
                if (!repoUrl.startsWith("https://") || !repoUrl.endsWith(".git")) {
                    DynamicIslandManager.showError(getString(R.string.po_invalid_repo_url))
                    return@setPositiveButton
                }
                val token = TokenManager.getToken(requireContext()) ?: return@setPositiveButton
                val originalProjectDir = project?.directory ?: return@setPositiveButton
                val appContext = requireContext().applicationContext

                val tempDir = File(appContext.cacheDir, "git_clone_temp_${System.currentTimeMillis()}")
                tempDir.mkdirs()

                activeGitJob?.cancel()
                activeGitJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
                    DynamicIslandManager.startTask(
                        IslandTask(
                            id = TASK_GIT,
                            title = appContext.getString(R.string.po_cloning_project),
                            subtitle = repoUrl.substringAfterLast("/"),
                            accentColor = ACCENT_SYSTEM,
                            progress = -1
                        )
                    )

                    val result = gitController.cloneRepository(repoUrl, token, tempDir)
                    var finalResult: GitResult<Unit> = GitResult.Error("Operation failed before replacement.")

                    if (result is GitResult.Success) {
                        try {
                            originalProjectDir.deleteRecursively()
                            if (!tempDir.renameTo(originalProjectDir)) {
                                throw IOException("Failed to replace project directory.")
                            }

                            val clonedProject = XstreamSerializer.getInstance().loadProject(originalProjectDir, appContext)
                                ?: throw IOException("Failed to load cloned project from disk.")

                            clonedProject.xmlHeader.gitRemoteUrl = repoUrl
                            XstreamSerializer.getInstance().saveProject(clonedProject)

                            projectManager.currentProject = clonedProject
                            project = clonedProject

                            finalResult = GitResult.Success(Unit)
                        } catch (e: Exception) {
                            e.printStackTrace()
                            tempDir.deleteRecursively()
                            finalResult = GitResult.Error("Failed to replace or load project: ${e.message}")
                        }
                    } else {
                        finalResult = result
                    }

                    when (finalResult) {
                        is GitResult.Success -> {
                            DynamicIslandManager.completeTask(
                                id = TASK_GIT,
                                title = appContext.getString(R.string.po_project_cloned)
                            )
                            withContext(Dispatchers.Main) {
                                projectManager.loadProject(originalProjectDir)
                                projectManager.currentProject.xmlHeader.gitRemoteUrl = repoUrl
                                project = projectManager.currentProject
                                shouldSaveOnPause = true
                                if (isAdded) {
                                    showProjectReloadDialog()
                                }
                            }
                        }
                        is GitResult.Error -> {
                            tempDir.deleteRecursively()
                            DynamicIslandManager.failTask(
                                id = TASK_GIT,
                                title = appContext.getString(R.string.common_error_with_message, finalResult.message)
                            )
                        }
                        else -> DynamicIslandManager.removeTaskSilently(TASK_GIT)
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCommitMessageDialog() {
        val ctx = requireContext()
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padTop = (8 * density).toInt()
        val corner4 = 4 * density

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padTop, padH, 0)
        }

        val inputLayout = TextInputLayout(ctx).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_FILLED
            setBoxCornerRadii(corner4, corner4, 0f, 0f)
            boxStrokeColor = ContextCompat.getColor(ctx, R.color.nc_accent)
            hint = getString(R.string.po_commit_msg_hint)
            setHintTextColor(ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.nc_text_secondary)))
        }

        val editText = TextInputEditText(inputLayout.context).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                defaultFocusHighlightEnabled = false
            }
            setTextColor(ContextCompat.getColor(ctx, R.color.nc_text_primary))
        }

        inputLayout.addView(editText)
        container.addView(inputLayout)

        AlertDialog.Builder(ctx, R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_sync_title)
            .setView(container)
            .setPositiveButton(R.string.common_start) { _, _ ->
                val commitMessage = editText.text.toString().trim().ifEmpty { "Update project" }
                handleGitPublish(commitMessage)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun handleGitPublish(commitMessage: String) {
        val token = TokenManager.getToken(requireContext()) ?: return
        val appContext = requireContext().applicationContext
        saveProject()

        activeGitJob?.cancel()
        activeGitJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_GIT,
                    title = appContext.getString(R.string.po_sync_and_publish),
                    subtitle = commitMessage,
                    accentColor = ACCENT_SYSTEM,
                    progress = -1
                )
            )
            when (val result = gitController.commitAndPush(commitMessage, "NewCatroid_user", "nc_user@email.com", token)) {
                is GitResult.Success -> {
                    DynamicIslandManager.completeTask(
                        id = TASK_GIT,
                        title = appContext.getString(R.string.po_sync_done),
                        subtitle = commitMessage
                    )
                }
                is GitResult.Error -> {
                    DynamicIslandManager.failTask(
                        id = TASK_GIT,
                        title = appContext.getString(R.string.common_error_with_message, result.message)
                    )
                }
                else -> DynamicIslandManager.removeTaskSilently(TASK_GIT)
            }
        }
    }

    private fun handleGitUpdate() {
        val token = TokenManager.getToken(requireContext()) ?: return
        val appContext = requireContext().applicationContext

        activeGitJob?.cancel()
        activeGitJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_GIT,
                    title = appContext.getString(R.string.po_updating_project),
                    accentColor = ACCENT_SYSTEM,
                    progress = -1
                )
            )
            when (val result = gitController.pullAndMerge(token)) {
                is GitResult.Success -> {
                    DynamicIslandManager.completeTask(
                        id = TASK_GIT,
                        title = appContext.getString(R.string.po_project_updated)
                    )
                    withContext(Dispatchers.Main) {
                        shouldSaveOnPause = false
                        val mergedProject = result.data.mergedProject
                        project = mergedProject
                        projectManager.currentProject = mergedProject

                        if (!isAdded) return@withContext

                        if (result.data.conflicts.isNotEmpty()) {
                            val conflictsString = result.data.conflicts.joinToString("\n") { "- ${it.path}" }
                            AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
                                .setTitle(R.string.po_conflicts_detected_title)
                                .setMessage(getString(R.string.po_conflicts_detected_msg, conflictsString))
                                .setPositiveButton("OK") { _, _ -> showProjectReloadDialog() }
                                .show()
                        } else {
                            showProjectReloadDialog()
                        }
                    }
                }
                is GitResult.Error -> {
                    DynamicIslandManager.failTask(
                        id = TASK_GIT,
                        title = appContext.getString(R.string.common_error_with_message, result.message)
                    )
                }
                is GitResult.MergeConflict -> {
                    DynamicIslandManager.removeTaskSilently(TASK_GIT)
                    withContext(Dispatchers.Main) {
                        if (!isAdded) return@withContext
                        val conflictsString = result.conflicts.joinToString("\n") { "- ${it.fieldName}" }
                        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
                            .setTitle(R.string.po_merge_conflicts_title)
                            .setMessage(getString(R.string.po_merge_conflicts_msg, conflictsString))
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun showProjectReloadDialog() {
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_restart_required_title)
            .setMessage(R.string.po_restart_required_msg)
            .setPositiveButton(R.string.button_restart) { _, _ ->
                requireActivity().finish()
            }
            .setCancelable(false)
            .show()
    }

    private fun setupMishkFrede() {
    }

    private fun setupNameInputLayout() {
        binding.projectOptionsNameLayout.editText?.apply {
            setText(project?.name)
            addTextChangedListener(object : NewProjectNameTextWatcher<Nameable>() {
                override fun afterTextChanged(s: Editable?) {
                    val error = if (s.toString() != project?.name) {
                        validateInput(s.toString(), getContext())
                    } else {
                        null
                    }
                    binding.projectOptionsNameLayout.error = error
                }
            })
        }
    }

    private fun setupPhysicsInputLayout() {
        val xml: XmlHeader? = project?.xmlHeader
        binding.projectOptionsPhysicsWidthLayout.editText?.apply {
            setText(xml?.getPhysicsWidthArea().toString())
            addTextChangedListener(object : NewProjectNameTextWatcher<Nameable>() {
                override fun afterTextChanged(s: Editable?) {
                    val error = if (s.toString() != project?.name) {
                        validatePhysicsInput(s.toString(), getContext())
                    } else {
                        null
                    }
                    binding.projectOptionsPhysicsWidthLayout.error = error
                }
            })
        }
        binding.projectOptionsPhysicsHeightLayout.editText?.apply {
            setText(xml?.getPhysicsHeightArea().toString())
            addTextChangedListener(object : NewProjectNameTextWatcher<Nameable>() {
                override fun afterTextChanged(s: Editable?) {
                    val error = if (s.toString() != project?.name) {
                        validatePhysicsInput(s.toString(), getContext())
                    } else {
                        null
                    }
                    binding.projectOptionsPhysicsHeightLayout.error = error
                }
            })
        }
    }

    private fun setupDescriptionInputLayout() {
        binding.projectOptionsDescriptionLayout.editText?.setText(project?.description)

        binding.projectOptionsDescriptionLayout.setEndIconOnClickListener {
            showImagePickerDialog()
        }
    }

    private fun showImagePickerDialog() {
        val projectDir = project?.filesDir ?: return
        val imageFiles = projectDir.listFiles { file ->
            file.isFile && file.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp", "gif")
        }

        if (imageFiles.isNullOrEmpty()) {
            DynamicIslandManager.showInfo(getString(R.string.po_no_images_in_project), durationMs = 3000L)
            return
        }

        val imageFileNames = imageFiles.map { it.name }.toTypedArray()

        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.po_insert_image)
            .setItems(imageFileNames) { _, which ->
                val selectedFileName = imageFileNames[which]
                insertImageMarkdown(selectedFileName)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun insertImageMarkdown(fileName: String) {
        val editText = binding.projectOptionsDescriptionLayout.editText ?: return
        val markdownToInsert = "\n![${fileName}]($fileName)\n"

        val cursorPosition = editText.selectionStart.coerceAtLeast(0)
        editText.text?.insert(cursorPosition, markdownToInsert)
    }

    private fun setupNotesAndCreditsInputLayout() {
        binding.projectOptionsNotesAndCreditsLayout.editText?.setText(project?.notesAndCredits)
    }

    private fun addTags() {
        binding.chipGroupTags.removeAllViews()
        val tags = project?.tags ?: return

        if (tags.isEmpty() || (tags.size == 1 && tags[0].isEmpty())) {
            binding.tags.visibility = View.GONE
            return
        }
        val ctx = requireContext()
        binding.tags.visibility = View.VISIBLE
        for (tag in tags) {
            val chip = Chip(ctx).apply {
                text = tag
                isClickable = false
                isCheckable = false
                setChipBackgroundColorResource(R.color.nc_surface_elevated)
                setChipStrokeColorResource(R.color.nc_outline)
                chipStrokeWidth = resources.displayMetrics.density * 1f
                setTextColor(ContextCompat.getColor(ctx, R.color.nc_text_primary))
            }
            binding.chipGroupTags.addView(chip)
        }
    }

    private fun setupProjectAspectRatio() {
        binding.projectOptionsAspectRatio.apply {
            isChecked = project?.screenMode == ScreenModes.MAXIMIZE
            setOnCheckedChangeListener { _, isChecked ->
                handleAspectRatioChecked(isChecked)
            }
        }
    }

    private fun setupCustomResolution() {
        binding.projectOptionsCustomResolution.apply {
            isChecked = project?.xmlHeader?.customResolution == true
            setOnCheckedChangeListener { _, isChecked ->
                handleCustomResolutionChecked(isChecked)
            }
        }
    }

    private fun setupProjectUpload() {
        binding.projectOptionsUpload.setOnClickListener {
            exportMatryoshkaForServer()
        }
    }

    private fun exportMatryoshkaForServer() {
        saveProject()
        val currentProject = project ?: return
        val appContext = requireContext().applicationContext
        val cancelLabel = appContext.getString(R.string.cancel)
        val shareLabel = resolveShareLabel(appContext)
        val matryoshkaDone = appContext.getString(R.string.po_matryoshka_done)
        val saveTitle = appContext.getString(R.string.po_save_baked)

        activeMatryoshkaJob?.cancel()
        activeMatryoshkaJob = DynamicIslandManager.backgroundScope.launch(Dispatchers.IO) {
            DynamicIslandManager.startTask(
                IslandTask(
                    id = TASK_MATRYOSHKA,
                    title = appContext.getString(R.string.po_build_matryoshka),
                    subtitle = currentProject.name,
                    accentColor = ACCENT_SYSTEM,
                    progress = -1,
                    cancellable = true,
                    cancelLabel = cancelLabel,
                    onCancel = {
                        activeMatryoshkaJob?.cancel()
                        DynamicIslandManager.showInfo(cancelLabel)
                    }
                )
            )
            try {
                val readyToUploadZip = MatryoshkaManager.packForUpload(appContext, currentProject)

                ensureActive()

                val shareAction = {
                    val chooser = createShareChooserIntent(
                        appContext = appContext,
                        file = readyToUploadZip,
                        mimeType = "application/zip",
                        chooserTitle = saveTitle
                    )
                    appContext.startActivity(chooser)
                }

                DynamicIslandManager.completeTask(
                    id = TASK_MATRYOSHKA,
                    title = matryoshkaDone,
                    subtitle = readyToUploadZip.name,
                    durationMs = 5000L,
                    actionLabel = shareLabel,
                    onAction = shareAction
                )
                withContext(Dispatchers.Main) {
                    if (isAdded) {
                        shareFile(readyToUploadZip)
                    }
                }
            } catch (_: CancellationException) {
                DynamicIslandManager.removeTaskSilently(TASK_MATRYOSHKA)
            } catch (e: Exception) {
                DynamicIslandManager.failTask(
                    TASK_MATRYOSHKA,
                    appContext.getString(R.string.common_error_with_message, e.message ?: "")
                )
                e.printStackTrace()
            }
        }
    }

    private fun setupProjectSaveExternal() {
        binding.projectOptionsSaveExternal.setOnClickListener {
            exportProject()
        }
    }

    private fun setupClearVars() {
        binding.projectOptionsClearVars.setOnClickListener {
            clearVars()
        }
    }

    private fun setupChangeIcon() {
        binding.projectOptionsChangeIcon.setOnClickListener {
            changeIcon()
        }
    }

    private fun setupChangeOrientation() {
        binding.projectOptionsChangeOrientation.setOnClickListener {
            changeOrientation()
        }
    }

    private fun setupProjectMoreDetails() {
        binding.projectOptionsMoreDetails.setOnClickListener {
            moreDetails()
        }
    }

    private fun setupProjectOptionDelete() {
        binding.projectOptionsDelete.setOnClickListener {
            handleDeleteButtonPressed()
        }
    }

    private fun handleAspectRatioChecked(checked: Boolean) {
        project?.screenMode = if (checked) {
            ScreenModes.MAXIMIZE
        } else {
            ScreenModes.STRETCH
        }
    }

    private fun handleCustomResolutionChecked(checked: Boolean) {
        project?.xmlHeader?.setCustomResolution(checked)
    }

    private fun handleDeleteButtonPressed() {
        val currentProject = project ?: return

        ProjectTrashManager.showDeleteProjectDialog(
            requireContext(),
            currentProject.directory
        ) {
            project = null
            projectManager.currentProject = null
            requireActivity().onBackPressed()
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        for (index in 0 until menu.size()) {
            menu.getItem(index).isVisible = false
        }
        super.onPrepareOptionsMenu(menu)
    }

    override fun onPause() {
        if (shouldSaveOnPause) {
            saveProjectAsyncOnPause()
        }
        super.onPause()
    }

    private fun saveProjectAsyncOnPause() {
        val currentProject = project ?: return
        setProjectName()
        val latestProject = project ?: return
        setPhysicsArea()
        applyDescriptionToProject(latestProject)
        applyNotesToProject(latestProject)
        ProjectSaver(latestProject, requireContext().applicationContext).saveProjectAsync()
    }

    private fun saveProject() {
        val currentProject = project ?: return
        setProjectName()
        val latestProject = project ?: return
        setPhysicsArea()
        applyDescriptionToProject(latestProject)
        applyNotesToProject(latestProject)
        saveProjectSerial(latestProject, requireContext())
    }

    private fun applyDescriptionToProject(targetProject: Project) {
        val description = binding.projectOptionsDescriptionLayout.editText?.text.toString().trim()
        if (targetProject.description == null || targetProject.description != description) {
            targetProject.description = description
        }
    }

    private fun applyNotesToProject(targetProject: Project) {
        val notesAndCredits = binding.projectOptionsNotesAndCreditsLayout.editText
            ?.text.toString().trim()
        if (targetProject.notesAndCredits == null || targetProject.notesAndCredits != notesAndCredits) {
            targetProject.notesAndCredits = notesAndCredits
        }
    }

    fun saveDescription() {
        val currentProject = project ?: return
        val description = binding.projectOptionsDescriptionLayout.editText?.text.toString().trim()
        if (currentProject.description == null || currentProject.description != description) {
            currentProject.description = description
            if (!XstreamSerializer.getInstance().saveProject(currentProject)) {
                DynamicIslandManager.showError(getString(R.string.error_set_description))
            }
        }
    }

    fun saveCreditsAndNotes() {
        val currentProject = project ?: return
        val notesAndCredits = binding.projectOptionsNotesAndCreditsLayout.editText
            ?.text.toString().trim()
        if (currentProject.notesAndCredits == null || currentProject.notesAndCredits != notesAndCredits) {
            currentProject.notesAndCredits = notesAndCredits
            if (!XstreamSerializer.getInstance().saveProject(currentProject)) {
                DynamicIslandManager.showError(getString(R.string.error_set_notes_and_credits))
            }
        }
    }

    override fun onResume() {
        super.onResume()

        projectManager.currentProject = project
        binding.projectOptionsNameLayout.editText?.setText(project?.name)
        setupDescriptionInputLayout()
        setupNotesAndCreditsInputLayout()

        addTags()
        hideBottomBar(requireActivity())
    }

    private fun setProjectName() {
        val name = binding.projectOptionsNameLayout.editText?.text.toString().trim()
        val currentProject = project ?: return

        if (currentProject.name != name && name.isNotEmpty()) {
            XstreamSerializer.getInstance().saveProject(currentProject)
            val renamedDirectory = renameProject(currentProject.directory, name)
            if (renamedDirectory == null) {
                Log.e(TAG, "Creating renamed directory failed!")
                return
            }
            loadProject(renamedDirectory, requireContext().applicationContext)
            project = projectManager.currentProject
            projectManager.currentlyEditedScene = project!!.getSceneByName(sceneName)
        }
    }

    private fun setPhysicsArea() {
        val xml = project?.xmlHeader ?: return
        binding.projectOptionsPhysicsWidthLayout.editText?.text?.toString()?.trim()?.toFloatOrNull()?.let {
            xml.setPhysicsWidthArea(it)
        }
        binding.projectOptionsPhysicsHeightLayout.editText?.text?.toString()?.trim()?.toFloatOrNull()?.let {
            xml.setPhysicsHeightArea(it)
        }
    }

    fun saveCreditsAndNotes() {
        val notesAndCredits = binding.projectOptionsNotesAndCreditsLayout.editText
            ?.text.toString().trim()
        if (project?.notesAndCredits == null || project?.notesAndCredits != notesAndCredits) {
            project?.notesAndCredits = notesAndCredits
            if (!XstreamSerializer.getInstance().saveProject(project)) {
                DynamicIslandManager.showError(getString(R.string.error_set_notes_and_credits))
            }
        }
    }

    fun projectUpload() {
        val currentProject = projectManager.currentProject
        ProjectSaver(currentProject, requireContext())
            .saveProjectAsync({ onSaveProjectComplete() })
        Utils.setLastUsedProjectName(requireContext(), currentProject.name)
    }

    private fun onSaveProjectComplete() {
        val currentProject = projectManager.currentProject

        if (Utils.isDefaultProject(currentProject, activity)) {
            DynamicIslandManager.showError(getString(R.string.error_upload_default_project))
            return
        }

        val intent = Intent(requireContext(), ProjectUploadActivity::class.java)
        intent.putExtra(PROJECT_DIR, currentProject.directory)

        startActivity(intent)
    }

    fun copyInputStreamToFile(context: Context, inputStream: InputStream, outputFile: File) {
        val outputStream = FileOutputStream(outputFile)
        inputStream.use { input ->
            outputStream.use { output ->
                input.copyTo(output)
            }
        }
    }

    fun createApkFromTemplate(context: Context, projectZipFile: File): File {
        val assetFile = "apk_template.zip"
        val tempDir = File(context.cacheDir, "apk_temp")
        tempDir.mkdirs()

        unzip(context.assets.open(assetFile), tempDir)

        val projectFile = File(tempDir, "assets/project.zip")
        projectZipFile.copyTo(projectFile, overwrite = true)

        val unsignedApkFile = File(context.cacheDir, "unsigned_project_build.apk")
        ZipOutputStream(FileOutputStream(unsignedApkFile)).use { zos ->
            zipDirectory3(tempDir, zos)
        }

        tempDir.deleteRecursively()

        val signedApkFile = File(context.cacheDir, "signed_project_build.apk")
        val keystoreInputStream = CatroidApplication.getAppContext().assets.open("debug.jks")
        val outputFile = File(context.filesDir, "debug.jks")

        copyInputStreamToFile(CatroidApplication.getAppContext(), keystoreInputStream, outputFile)
        signApkWithApksig(context, unsignedApkFile, signedApkFile, "debug.p12", "keystore", "dbg", "keystore")

        unsignedApkFile.delete()
        return signedApkFile
    }

    fun copyKeystoreFromAssets(context: Context, keystoreFileName: String, destFile: File) {
        context.assets.open(keystoreFileName).use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    }

    fun signApkWithApksig(
        context: Context,
        unsignedApk: File,
        signedApk: File,
        keystoreAssetName: String,
        keystorePassword: String,
        keyAlias: String,
        keyPassword: String
    ) {
        try {
            val keystoreFile = File(context.filesDir, keystoreAssetName)
            if (!keystoreFile.exists()) {
                copyKeystoreFromAssets(context, keystoreAssetName, keystoreFile)
            }

            val keyStore = KeyStore.getInstance("PKCS12").apply {
                load(FileInputStream(keystoreFile), keystorePassword.toCharArray())
            }

            val privateKey = keyStore.getKey(keyAlias, keyPassword.toCharArray()) as PrivateKey

            val certificates = keyStore.getCertificateChain(keyAlias)
                .map { it as X509Certificate }
                .toList()

            val signerConfig = ApkSigner.SignerConfig.Builder(
                keyAlias,
                privateKey,
                certificates
            ).build()

            ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(signedApk)
                .build()
                .sign()
        } catch (e: Exception) {
            throw RuntimeException(CatroidApplication.getAppContext().getString(R.string.po_apk_signing_error, e.message), e)
        }
    }

    fun unzip(inputStream: InputStream, outDir: File) {
        ZipInputStream(inputStream).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val file = File(outDir, entry!!.name)
                if (entry!!.isDirectory) {
                    file.mkdirs()
                } else {
                    file.parentFile?.mkdirs()
                    FileOutputStream(file).use { fos ->
                        zis.copyTo(fos)
                    }
                }
                zis.closeEntry()
            }
        }
    }

    fun zipDirectory3(dir: File, zos: ZipOutputStream, basePath: String = "") {
        dir.listFiles()?.forEach { file ->
            val filePath = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"

            if (file.isDirectory) {
                val dirEntry = ZipEntry("$filePath/")
                zos.putNextEntry(dirEntry)
                zos.closeEntry()

                zipDirectory3(file, zos, filePath)
            } else {
                FileInputStream(file).use { fis ->
                    zos.putNextEntry(ZipEntry(filePath))
                    fis.copyTo(zos)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun exportProject() {
        saveProject()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exportUsingSystemFilePicker()
        } else {
            exportToExternalMemory()
        }
    }

    fun showToast(toast: String) {
        DynamicIslandManager.showInfo(toast)
    }

    fun getRandomMessage(): String {
        val messages = CatroidApplication.getAppContext().resources.getStringArray(R.array.po_success_messages)
        val randomIndex = Random.nextInt(messages.size)
        return messages[randomIndex]
    }

    fun getRandomError(): String {
        val errorMessages = CatroidApplication.getAppContext().resources.getStringArray(R.array.po_error_messages)
        val randomIndex = Random.nextInt(errorMessages.size)
        return errorMessages[randomIndex]
    }

    private fun changeOrientation() {
        saveProject()
        val width = project?.xmlHeader?.getVirtualScreenWidth() ?: 800
        val height = project?.xmlHeader?.getVirtualScreenHeight() ?: 1080
        project?.xmlHeader?.setVirtualScreenWidth(height)
        project?.xmlHeader?.setVirtualScreenHeight(width)
        MotionKit.hapticTick(binding.projectOptionsChangeOrientation)
        DynamicIslandManager.showSuccess(getRandomMessage(), "${height} × ${width}")
    }

    private fun changeIcon() {
        saveProject()
        project?.let { proj ->
            val oldIconFile = File(proj.directory, "automatic_screenshot.png")
            if (oldIconFile.exists()) {
                oldIconFile.delete()
            }

            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.type = "image/*"
            startActivityForResult(intent, REQUEST_SELECT_IMAGE)
        } ?: run {
            DynamicIslandManager.showError(getRandomError())
        }
    }

    private fun clearVars() {
        saveProject()
        project?.let {
            val directory: File = it.directory
            val deviceVariablesFile = File(directory, "DeviceVariables.json")
            val deviceListsFile = File(directory, "DeviceLists.json")

            deviceVariablesFile.delete()
            deviceListsFile.delete()

            MotionKit.hapticTick(binding.projectOptionsClearVars)
            DynamicIslandManager.showSuccess(getRandomMessage())
        } ?: run {
            DynamicIslandManager.showError(getRandomError())
        }
    }

    private fun buildApk() {
        saveProject()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            buildUsingSystemFilePicker()
        } else {
            buildToExternalMemory()
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private fun exportUsingSystemFilePicker() {
        val fileName = project?.name + Constants.CATROBAT_EXTENSION
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
        intent.addCategory(Intent.CATEGORY_OPENABLE)
        intent.putExtra(Intent.EXTRA_TITLE, fileName)
        intent.type = "*/*"
        intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Environment.DIRECTORY_DOWNLOADS)
        val title = requireContext().getString(R.string.export_project)
        startActivityForResult(Intent.createChooser(intent, title), REQUEST_EXPORT_PROJECT)
    }

    fun zipDirectory(sourceDir: File, zipFile: File): File {
        ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
            sourceDir.walk().forEach { file ->
                if (file.name != "undo_code.xml") {
                    val zipEntry = ZipEntry(file.relativeTo(sourceDir).path)
                    zipOut.putNextEntry(zipEntry)
                    if (file.isFile) {
                        FileInputStream(file).use { fis ->
                            fis.copyTo(zipOut)
                        }
                    }
                    zipOut.closeEntry()
                }
            }
        }
        return zipFile
    }

    @RequiresApi(api = Build.VERSION_CODES.O)
    private fun buildUsingSystemFilePicker() {
        try {
            val projectDirectory = project?.directory ?: return
            val tempDir = File(CatroidApplication.getAppContext().cacheDir, "for_build")
            tempDir.mkdirs()
            zipTempDir = tempDir

            val zipFile = File(tempDir, "project.zip")
            projectInZip = zipDirectory(projectDirectory, zipFile)

            val fileName = project?.name + Constants.APK_EXTENSION
            buildFilename = fileName
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.putExtra(Intent.EXTRA_TITLE, fileName)
            intent.type = "*/*"
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Environment.DIRECTORY_DOWNLOADS)
            val title = requireContext().getString(R.string.build_apk)
            startActivityForResult(Intent.createChooser(intent, title), REQUEST_BUILD_PROJECT)
        } catch (e: IOException) {
            Log.e("BUILD", "Can't start build: ", e)
        }
    }

    private fun buildToExternalMemory() {
        object : RequiresPermissionTask(
            PERMISSIONS_REQUEST_EXPORT_TO_EXTERNAL_STORAGE,
            listOf(permission.WRITE_EXTERNAL_STORAGE, permission.READ_EXTERNAL_STORAGE),
            R.string.runtime_permission_general
        ) {
            override fun task() {
                val projectDirectory = project?.directory ?: return
                val tempDir = File(CatroidApplication.getAppContext().cacheDir, "for_build")
                tempDir.mkdirs()
                zipTempDir = tempDir

                val zipFile = File(tempDir, "project.zip")
                projectInZip = zipDirectory(projectDirectory, zipFile)

                val fileName = project?.name + Constants.APK_EXTENSION
                buildFilename = fileName
                val projectZip = File(Constants.DOWNLOAD_DIRECTORY, fileName)
                Constants.DOWNLOAD_DIRECTORY.mkdirs()
                if (!Constants.DOWNLOAD_DIRECTORY.isDirectory) return
                if (projectZip.exists()) projectZip.delete()
                startAsyncProjectBuild(Uri.fromFile(projectZip))
            }
        }.execute(requireActivity())
    }

    private fun exportToExternalMemory() {
        object : RequiresPermissionTask(
            PERMISSIONS_REQUEST_EXPORT_TO_EXTERNAL_STORAGE,
            listOf(permission.WRITE_EXTERNAL_STORAGE, permission.READ_EXTERNAL_STORAGE),
            R.string.runtime_permission_general
        ) {
            override fun task() {
                val fileName = project?.name + Constants.CATROBAT_EXTENSION
                val projectZip = File(Constants.DOWNLOAD_DIRECTORY, fileName)
                Constants.DOWNLOAD_DIRECTORY.mkdirs()
                if (!Constants.DOWNLOAD_DIRECTORY.isDirectory) return
                if (projectZip.exists()) projectZip.delete()
                startAsyncProjectExport(Uri.fromFile(projectZip))
            }
        }.execute(requireActivity())
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        data ?: return
        if (requestCode == REQUEST_EXPORT_PROJECT && resultCode == Activity.RESULT_OK) {
            val projectDestination = data.data ?: return
            startAsyncProjectExport(projectDestination)
        }
        if (requestCode == REQUEST_BUILD_PROJECT && resultCode == Activity.RESULT_OK) {
            val projectDestination = data.data ?: return
            startAsyncProjectBuild(projectDestination)
        }
        if (requestCode == REQUEST_SELECT_IMAGE && resultCode == Activity.RESULT_OK) {
            data.data?.let { uri ->
                try {
                    val contentResolver: ContentResolver = CatroidApplication.getAppContext().contentResolver
                    val inputStream = contentResolver.openInputStream(uri)
                    val outputStream = FileOutputStream(File(project?.directory, "manual_screenshot.png"))
                    inputStream?.use { input ->
                        outputStream.use { output ->
                            input.copyTo(output)
                        }
                    }
                    DynamicIslandManager.showSuccess(getRandomMessage())
                } catch (e: Exception) {
                    DynamicIslandManager.showError(
                        CatroidApplication.getAppContext().getString(R.string.po_image_save_error, e.message)
                    )
                }
            } ?: DynamicIslandManager.showError(getRandomError())
        }
        if (requestCode == REQUEST_CODE_SELECT_KEYSTORE && resultCode == Activity.RESULT_OK) {
            data.data?.let { uri ->
                try {
                    val tempKeystore = File(requireContext().cacheDir, "custom_user_signing.jks")
                    tempKeystore.parentFile?.mkdirs()

                    requireContext().contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempKeystore).use { output ->
                            input.copyTo(output)
                        }
                    }

                    selectedCustomKeystoreFile = tempKeystore
                    tvSelectedKeystorePathTag?.text = getString(R.string.keystore_loaded)
                    DynamicIslandManager.showSuccess(getString(R.string.keystore_loaded))
                } catch (e: Exception) {
                    tvSelectedKeystorePathTag?.text = getString(R.string.error_loading_key)
                    DynamicIslandManager.showError(getString(R.string.error_load_keystore, e.message))
                }
            }
        }

        if (requestCode == REQUEST_CODE_GENERATE_KEYSTORE && resultCode == Activity.RESULT_OK) {
            val destinationUri = data.data ?: return
            val alias = tempGenAlias ?: "debug"
            val pass = tempGenPass ?: "android"
            val ownerName = tempGenOwner ?: "NewCatroid Owner"

            try {
                val tempGeneratedKeystore = File(requireContext().cacheDir, "user_generated_keystore.p12")
                if (tempGeneratedKeystore.exists()) tempGeneratedKeystore.delete()

                val generateSuccess = ApkToolboxManager.generateKeyStore(
                    tempGeneratedKeystore.absolutePath, alias, pass, ownerName
                )

                if (generateSuccess && tempGeneratedKeystore.exists()) {
                    requireContext().contentResolver.openOutputStream(destinationUri)?.use { outputStream ->
                        FileInputStream(tempGeneratedKeystore).use { inputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }

                    selectedCustomKeystoreFile = tempGeneratedKeystore

                    activeDialogView?.let { view ->
                        val rgKeystore = view.findViewById<RadioGroup>(R.id.rgKeystore)
                        val tvSelectedKeystorePath = view.findViewById<TextView>(R.id.tvSelectedKeystorePath)
                        val etKeystoreAlias = view.findViewById<TextInputEditText>(R.id.etKeystoreAlias)
                        val etKeystorePass = view.findViewById<TextInputEditText>(R.id.etKeystorePass)

                        view.findViewById<TextInputEditText>(R.id.etGenAlias)?.setText("")
                        view.findViewById<TextInputEditText>(R.id.etGenPass)?.setText("")
                        view.findViewById<TextInputEditText>(R.id.etGenOwner)?.setText("")

                        etKeystoreAlias?.setText(alias)
                        etKeystorePass?.setText(pass)
                        tvSelectedKeystorePath?.text = getString(R.string.generated_path_label)

                        rgKeystore?.check(R.id.rbCustomKeystore)
                    }

                    DynamicIslandManager.showSuccess(getString(R.string.success_key_generated))
                } else {
                    DynamicIslandManager.showError(getString(R.string.error_key_failed))
                }
            } catch (e: Exception) {
                DynamicIslandManager.showError(getString(R.string.common_error_with_message, e.message))
            } finally {
                tempGenAlias = null
                tempGenPass = null
                tempGenOwner = null
            }
        }
    }

    fun copyFileToUri(context: Context, sourceFile: File, directoryUri: Uri, fileName: String) {
        val resolver: ContentResolver = context.contentResolver
        val fileUri = Uri.withAppendedPath(directoryUri, fileName)

        resolver.openOutputStream(fileUri)?.use { outputStream: OutputStream ->
            FileInputStream(sourceFile).use { inputStream ->
                inputStream.copyTo(outputStream)
            }
        } ?: run {
            println("Ошибка: Не удалось создать файл в указанной директории.")
        }
    }

    private fun copyFileToUri2(context: Context, sourceFile: File, destinationUri: Uri, fileName: String) {
        context.contentResolver.openOutputStream(destinationUri).use { outputStream ->
            FileInputStream(sourceFile).use { inputStream ->
                outputStream?.let {
                    inputStream.copyTo(it)
                } ?: Log.e("BUILD", "Ошибка открытия OutputStream для $destinationUri")
            }
        }
    }

    private fun startAsyncProjectExport(projectDestination: Uri) {
        project?.let {
            DynamicIslandManager.showInfo(
                getString(R.string.export_project),
                "${it.name}${Constants.CATROBAT_EXTENSION}"
            )
            val notificationData = StatusBarNotificationManager(requireContext())
                .createSaveProjectToExternalMemoryNotification(
                    requireContext(),
                    projectDestination,
                    it.name
                )
            ProjectExportTask(it.directory, projectDestination, notificationData, requireContext())
                .execute()
        }
    }

    private fun startAsyncProjectBuild(projectDestination: Uri) {
        buildFilename?.let { fileName ->
            projectInZip?.let { zip ->
                project?.let {
                    val notificationData = StatusBarNotificationManager(requireContext())
                        .createBuildProjectToExternalMemoryNotification(
                            requireContext(),
                            projectDestination,
                            it.name
                        )
                    if (zip.exists()) {
                        Log.d("BUILD", "Project directory: ${zip.absolutePath}")
                        val buildedApk = createApkFromTemplate(CatroidApplication.getAppContext(), zip)
                        requireContext().grantUriPermission(
                            requireActivity().packageName,
                            projectDestination,
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        copyFileToUri2(CatroidApplication.getAppContext(), buildedApk, projectDestination, fileName)
                        buildedApk.delete()
                        zipTempDir?.deleteRecursively()
                        StatusBarNotificationManager(context).showOrUpdateNotification(
                            context, notificationData, 100, null
                        )
                    } else {
                        Log.e("BUILD", "Файл project.zip не существует по состоянию на момент копирования!")
                    }
                }
            }
        }
    }

    private fun moreDetails() {
        val fragment = ProjectDetailsFragment()
        val args = Bundle()
        project?.let {
            val projectData = ProjectData(
                it.name,
                it.directory,
                it.catrobatLanguageVersion,
                it.hasScene()
            )
            args.putSerializable(ProjectDetailsFragment.SELECTED_PROJECT_KEY, projectData)
        }
        fragment.arguments = args
        NcTransitions.pushFragment(
            requireActivity().supportFragmentManager,
            R.id.fragment_container,
            fragment,
            ProjectDetailsFragment.TAG
        )
    }

    private fun deleteProject(selectedProject: ProjectData) {
        try {
            StorageOperations.deleteDir(selectedProject.directory)
        } catch (exception: IOException) {
            Log.e(TAG, Log.getStackTraceString(exception))
        }
        DynamicIslandManager.showSuccess(
            resources.getQuantityString(R.plurals.deleted_projects, 1, 1)
        )
        project = null
        projectManager.currentProject = project
        requireActivity().onBackPressed()
    }

    companion object {
        val TAG: String = ProjectOptionsFragment::class.java.simpleName

        private const val PERMISSIONS_REQUEST_EXPORT_TO_EXTERNAL_STORAGE = 802
        private const val REQUEST_EXPORT_PROJECT = 10
        private const val REQUEST_BUILD_PROJECT = 11
        private const val REQUEST_SELECT_IMAGE = 12
        private const val REQUEST_CODE_SELECT_KEYSTORE = 1002
        private const val REQUEST_CODE_GENERATE_KEYSTORE = 1003

        private const val TASK_APK_BUILD = "apk_build"
        private const val TASK_FETCH_TEMPLATES = "fetch_templates"
        private const val TASK_COMMUNITY_PUBLISH = "community_publish"
        private const val TASK_REBUILD_CACHE = "rebuild_cache"
        private const val TASK_BAKE_PROJECT = "bake_project"
        private const val TASK_MATRYOSHKA = "export_matryoshka"
        private const val TASK_GIT = "git_operation"

        private const val ACCENT_SYSTEM = 0xFF7CC4FF.toInt()
        private const val ACCENT_COMPILE = 0xFF7AD9A2.toInt()
    }
}