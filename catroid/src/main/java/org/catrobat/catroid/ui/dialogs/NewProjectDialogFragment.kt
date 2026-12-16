package org.catrobat.catroid.ui.dialogs

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.preference.PreferenceManager
import android.text.Editable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.common.DefaultProjectHandler
import org.catrobat.catroid.common.FlavoredConstants
import org.catrobat.catroid.common.Nameable
import org.catrobat.catroid.databinding.DialogNewProjectBinding
import org.catrobat.catroid.merge.NewProjectNameTextWatcher
import org.catrobat.catroid.ui.ProjectActivity
import org.catrobat.catroid.ui.design.DynamicIslandManager
import org.catrobat.catroid.ui.design.IslandTask
import org.catrobat.catroid.ui.design.MotionKit
import org.catrobat.catroid.ui.recyclerview.dialog.ReplaceExistingProjectDialogFragment.projectExistsInDirectory
import org.catrobat.catroid.ui.recyclerview.util.UniqueNameProvider
import org.catrobat.catroid.utils.FileMetaDataExtractor
import org.catrobat.catroid.utils.git.GitController
import org.catrobat.catroid.utils.git.GitResult
import org.koin.android.ext.android.inject
import java.io.File
import java.io.IOException

class NewProjectDialogFragment : DialogFragment() {
    private val projectManager: ProjectManager by inject()
    private var _binding: DialogNewProjectBinding? = null
    private val binding get() = _binding!!

    private var isPcMode = false
    private var isCloningInProgress = false
    private val easeOut = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogNewProjectBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isPcMode = PreferenceManager.getDefaultSharedPreferences(requireContext())
            .getBoolean("pref_pc_mode_enabled", false)
        setStyle(STYLE_NO_TITLE, R.style.NewCatroid_Dialog_Pc)
    }

    override fun onStart() {
        super.onStart()
        val width = if (isPcMode) {
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 450f, resources.displayMetrics
            ).toInt()
        } else {
            val screenW = resources.displayMetrics.widthPixels
            val margin = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 20f, resources.displayMetrics
            ).toInt()
            val maxW = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 480f, resources.displayMetrics
            ).toInt()
            (screenW - margin).coerceAtMost(maxW)
        }
        dialog?.window?.apply {
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0.65f)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()

        binding.dialogCard.apply {
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(easeOut)
                .start()
        }

        val uniqueNameProvider: UniqueNameProvider = object : UniqueNameProvider() {
            override fun isUnique(newName: String) = !projectExistsInDirectory(newName)
        }

        binding.input.hint = getString(R.string.project_name_label)
        binding.inputEditText.apply {
            setText(uniqueNameProvider.getUniqueName(getString(R.string.default_project_name), null))
            addTextChangedListener(object : NewProjectNameTextWatcher<Nameable>() {
                override fun afterTextChanged(s: Editable?) {
                    binding.input.error = validateInput(s.toString(), getContext())
                    updateConfirmButtonState()
                }
            })
            requestFocus()
        }

        binding.orientationToggleGroup.setOptions(
            listOf(
                getString(R.string.new_project_dialog_portrait),
                getString(R.string.new_project_dialog_landscape)
            ),
            initialIndex = 0
        )

        styleSwitchTile(binding.exampleProjectSwitch)
        styleSwitchTile(binding.gitCloneSwitch)

        binding.gitCloneSwitch.setOnCheckedChangeListener { _, isChecked ->
            val transition = AutoTransition().apply {
                duration = 230L
                interpolator = easeOut
            }
            TransitionManager.beginDelayedTransition(binding.contentContainer, transition)
            binding.gitInputContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
            binding.standardSettingsContainer.visibility = if (isChecked) View.GONE else View.VISIBLE
            updateConfirmButtonState()
        }

        binding.gitUrlEditText.addTextChangedListener { updateConfirmButtonState() }

        updateConfirmButtonState()
    }

    private fun styleSwitchTile(view: View) {
        val radius = 16f * resources.displayMetrics.density
        view.background = GradientDrawable().apply {
            setColor(ContextCompat.getColor(requireContext(), R.color.nc_surface_elevated))
            cornerRadius = radius
        }
    }

    private fun setupToolbar() {
        binding.toolbar.toolbar.apply {
            setBackgroundColor(Color.TRANSPARENT)
            elevation = 0f
            setTitle(R.string.new_project_title)
            setTitleTextColor(ContextCompat.getColor(requireContext(), R.color.nc_text_primary))
            inflateMenu(R.menu.menu_confirm)
            setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.confirm) {
                    handleConfirmClick()
                    true
                } else false
            }
            setNavigationIcon(R.drawable.ic_close)
            setNavigationOnClickListener { dismiss() }
            MotionKit.attachToolbarSpring(this)
        }
    }

    private fun updateConfirmButtonState() {
        val confirm = binding.toolbar.toolbar.menu.findItem(R.id.confirm) ?: return

        var isOk = binding.input.error == null && !isCloningInProgress

        if (binding.gitCloneSwitch.isChecked) {
            val url = binding.gitUrlEditText.text.toString().trim()
            if (url.isEmpty()) isOk = false
        }

        if (isOk) {
            confirm.setIcon(R.drawable.ic_done)
            confirm.isEnabled = true
        } else {
            confirm.setIcon(R.drawable.ic_done_disabled)
            confirm.isEnabled = false
        }
    }

    private fun handleConfirmClick() {
        if (binding.gitCloneSwitch.isChecked) {
            cloneProjectFromGit()
        } else {
            createStandardProject()
            dismiss()
        }
    }

    private fun createStandardProject() {
        val projectName = binding.inputEditText.text.toString().trim()
        val landscapeMode = binding.orientationToggleGroup.selectedIndex == 1
        val projectCreatorType = DefaultProjectHandler.ProjectCreatorType.PROJECT_CREATOR_DEFAULT

        try {
            when (binding.exampleProjectSwitch.isChecked) {
                true -> projectManager.createNewExampleProject(projectName, projectCreatorType, landscapeMode)
                false -> projectManager.createNewEmptyProject(projectName, landscapeMode, false)
            }
            activity?.startActivity(Intent(activity, ProjectActivity::class.java))
        } catch (_: IOException) {
            DynamicIslandManager.showError(getString(R.string.error_new_project))
        }
    }

    private fun cloneProjectFromGit() {
        val projectName = binding.inputEditText.text.toString().trim()
        val gitUrl = binding.gitUrlEditText.text.toString().trim()
        val gitToken = binding.gitTokenEditText.text.toString().trim()
        val appContext = requireContext().applicationContext

        isCloningInProgress = true
        updateConfirmButtonState()
        binding.gitProgressBar.visibility = View.VISIBLE
        binding.contentContainer.alpha = 0.5f
        binding.inputEditText.isEnabled = false
        binding.gitUrlEditText.isEnabled = false
        binding.gitTokenEditText.isEnabled = false

        val targetDir = File(
            FlavoredConstants.DEFAULT_ROOT_DIRECTORY,
            FileMetaDataExtractor.encodeSpecialCharsForFileSystem(projectName)
        )

        DynamicIslandManager.startTask(
            IslandTask(
                id = "new_project_git_clone",
                title = getString(R.string.po_cloning_project),
                subtitle = projectName,
                accentColor = 0xFF7CC4FF.toInt(),
                progress = -1
            )
        )

        lifecycleScope.launch(Dispatchers.IO) {
            val gitController = GitController(targetDir)
            val result = gitController.cloneRepository(gitUrl, gitToken, targetDir)

            withContext(Dispatchers.Main) {
                isCloningInProgress = false

                when (result) {
                    is GitResult.Success -> {
                        try {
                            projectManager.loadProject(targetDir)
                            DynamicIslandManager.completeTask(
                                "new_project_git_clone",
                                CatroidApplication.getAppContext().getString(R.string.npd_clone_success),
                                projectName
                            )
                            activity?.startActivity(Intent(activity, ProjectActivity::class.java))
                            if (isAdded) dismiss()
                        } catch (e: Exception) {
                            val err = CatroidApplication.getAppContext().getString(R.string.npd_clone_not_readable, e.message ?: "")
                            DynamicIslandManager.failTask("new_project_git_clone", err)
                            if (_binding != null) resetUIState()
                        }
                    }
                    is GitResult.Error -> {
                        val err = CatroidApplication.getAppContext().getString(R.string.npd_clone_error, result.message)
                        DynamicIslandManager.failTask("new_project_git_clone", err)
                        if (_binding != null) resetUIState()
                    }
                    else -> {
                        val err = CatroidApplication.getAppContext().getString(R.string.npd_clone_error, result.toString())
                        DynamicIslandManager.failTask("new_project_git_clone", err)
                        if (_binding != null) resetUIState()
                    }
                }
            }
        }
    }

    private fun resetUIState() {
        binding.gitProgressBar.visibility = View.GONE
        binding.contentContainer.alpha = 1.0f
        binding.inputEditText.isEnabled = true
        binding.gitUrlEditText.isEnabled = true
        binding.gitTokenEditText.isEnabled = true
        updateConfirmButtonState()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        val TAG: String = NewProjectDialogFragment::class.java.simpleName
    }
}