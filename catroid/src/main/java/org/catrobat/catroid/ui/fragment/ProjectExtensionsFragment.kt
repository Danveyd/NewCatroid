package org.catrobat.catroid.ui.fragment

import android.app.Activity
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.R
import org.catrobat.catroid.extensions.BrickMeta
import org.catrobat.catroid.extensions.ExtensionCompiler
import org.catrobat.catroid.extensions.ExtensionManager
import org.catrobat.catroid.extensions.ExtensionManifest
import org.catrobat.catroid.extensions.ExtensionPacker
import org.catrobat.catroid.extensions.FormulaMeta
import org.catrobat.catroid.extensions.ParamMeta
import org.catrobat.catroid.extensions.ParamType
import org.catrobat.catroid.extensions.ai.ExtensionAiDialog
import org.catrobat.catroid.utils.ToastUtil
import org.koin.android.ext.android.inject
import java.io.File

class ProjectExtensionsFragment : Fragment() {

    companion object {
        val TAG: String = ProjectExtensionsFragment::class.java.simpleName
        private const val REQUEST_CODE_IMPORT_EXT = 4001
        private const val REQUEST_CODE_PICK_ICON = 4002
    }

    private val projectManager: ProjectManager by inject()
    private lateinit var rvExtensions: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var adapter: ExtensionsAdapter

    private var pendingIconExtensionId: String? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_project_extensions, container, false)
        rvExtensions = view.findViewById(R.id.rvExtensions)
        tvEmpty = view.findViewById(R.id.tvEmpty)

        rvExtensions.layoutManager = LinearLayoutManager(context)
        rvExtensions.layoutAnimation = android.view.animation.AnimationUtils.loadLayoutAnimation(
            context, R.anim.layout_animation_fall_down
        )

        adapter = ExtensionsAdapter(
            onCompile = { manifest -> compileExtension(manifest) },
            onEdit = { manifest -> showCodeEditorDialog(manifest) },
            onExport = { manifest -> exportExtension(manifest) },
            onDelete = { manifest -> showDeleteDialog(manifest) },
            onAi = { manifest -> openAiDialog(manifest) },
            onPickIcon = { manifest -> pickIconForExtension(manifest) }
        )
        rvExtensions.adapter = adapter

        view.findViewById<View>(R.id.fabAddExtension).setOnClickListener {
            showCreateExtensionDialog()
        }

        view.findViewById<View>(R.id.btnImportExtension).setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(intent, REQUEST_CODE_IMPORT_EXT)
        }

        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (requireActivity() as? AppCompatActivity)?.supportActionBar?.setTitle(R.string.extensions_title)
        refreshList()
    }

    private fun refreshList() {
        val project = projectManager.currentProject ?: return
        ExtensionManager.loadAllExtensions(requireContext(), project.directory.absolutePath)
        val list = ExtensionManager.getExtensions()

        tvEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        adapter.setItems(list, project.directory)
        rvExtensions.scheduleLayoutAnimation()
    }

    private fun openAiDialog(manifest: ExtensionManifest) {
        val project = projectManager.currentProject ?: return
        ExtensionAiDialog.show(
            context = requireContext(),
            scope = lifecycleScope,
            projectDir = project.directory,
            manifest = manifest,
            onSuccess = { refreshList() }
        )
    }

    private fun pickIconForExtension(manifest: ExtensionManifest) {
        pendingIconExtensionId = manifest.id
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_CODE_PICK_ICON)
    }

    private fun compileExtension(manifest: ExtensionManifest) {
        val project = projectManager.currentProject ?: return
        val progress = ProgressDialog(requireContext()).apply {
            setMessage(getString(R.string.extensions_compiling))
            setCancelable(false)
            show()
        }

        lifecycleScope.launch(Dispatchers.IO) {
            for (dep in manifest.mavenDependencies) {
                withContext(Dispatchers.Main) { progress.setMessage("Скачивание $dep...") }
                org.catrobat.catroid.ide.DependencyManager.downloadLibraryRecursive(
                    context = requireContext(),
                    projectPath = project.directory.absolutePath,
                    libString = dep,
                    recursive = manifest.recursiveDependencies
                ) { _, _ -> }
            }

            withContext(Dispatchers.Main) { progress.setMessage(getString(R.string.extensions_compiling)) }

            val result = ExtensionCompiler.compile(
                context = requireContext(),
                projectPath = project.directory.absolutePath,
                extensionId = manifest.id,
                onSdkProgress = { message ->
                    lifecycleScope.launch(Dispatchers.Main) {
                        if (progress.isShowing) progress.setMessage(message)
                    }
                }
            )

            withContext(Dispatchers.Main) {
                progress.dismiss()
                when (result) {
                    is ExtensionCompiler.CompilationResult.Success -> {
                        ToastUtil.showSuccess(requireContext(), getString(R.string.extensions_compile_success))
                        refreshList()
                    }
                    is ExtensionCompiler.CompilationResult.Error -> {
                        val errorLog = result.message
                        val scrollView = ScrollView(requireContext()).apply { setPadding(32, 20, 32, 20) }
                        val tvError = TextView(requireContext()).apply {
                            text = errorLog
                            setTextIsSelectable(true)
                            typeface = Typeface.MONOSPACE
                            textSize = 12f
                            setTextColor(Color.parseColor("#FF5252"))
                        }
                        scrollView.addView(tvError)

                        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
                            .setTitle("Ошибка компиляции (${manifest.id})")
                            .setView(scrollView)
                            .setPositiveButton("OK", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun exportExtension(manifest: ExtensionManifest) {
        val project = projectManager.currentProject ?: return
        val exportFile = File(requireContext().cacheDir, "${manifest.id}.catroid-ext")

        val success = ExtensionPacker.exportExtension(project.directory, manifest.id, exportFile)
        if (success) {
            val uri = FileProvider.getUriForFile(
                requireContext(),
                requireContext().packageName + ".fileProvider",
                exportFile
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.extensions_export_title, manifest.name)))
        } else {
            ToastUtil.showError(requireContext(), "Не удалось экспортировать расширение")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val project = projectManager.currentProject ?: return

        if (requestCode == REQUEST_CODE_IMPORT_EXT && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            val project = projectManager.currentProject ?: return

            val (manifest, hasPrecompiledDex) = ExtensionPacker.importExtension(requireContext(), project.directory, uri)
            if (manifest != null) {
                ToastUtil.showSuccess(requireContext(), getString(R.string.extensions_import_success, manifest.name))
                refreshList()
                if (!hasPrecompiledDex) {
                    compileExtension(manifest)
                }
            } else {
                ToastUtil.showError(requireContext(), getString(R.string.extensions_import_error, "Неверный формат архива"))
            }
        }

        if (requestCode == REQUEST_CODE_PICK_ICON && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            val extId = pendingIconExtensionId ?: return

            val destIconFile = File(project.directory, "extensions/$extId/icon.png")
            try {
                requireContext().contentResolver.openInputStream(uri)?.use { input ->
                    destIconFile.outputStream().use { output -> input.copyTo(output) }
                }
                ToastUtil.showSuccess(requireContext(), getString(R.string.extensions_icon_updated))
                refreshList()
            } catch (e: Exception) {
                ToastUtil.showError(requireContext(), "Ошибка сохранения иконки: ${e.message}")
            }
        }
    }

    private fun showCodeEditorDialog(manifest: ExtensionManifest) {
        val context = requireContext()
        val project = projectManager.currentProject ?: return
        val extDir = File(project.directory, "extensions/${manifest.id}")
        val manifestFile = File(extDir, "manifest.json")
        val bridgeFile = ExtensionCompiler.getBridgeSourceFile(extDir, manifest.id)

        var manifestText = if (manifestFile.exists()) manifestFile.readText() else ""
        var bridgeText = if (bridgeFile.exists()) bridgeFile.readText() else ""
        var currentTab = 0

        val dialogView = layoutInflater.inflate(R.layout.dialog_code_editor, null)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvEditorTitle)
        val toggleTabs = dialogView.findViewById<MaterialButtonToggleGroup>(R.id.toggleEditorTabs)
        val btnTabManifest = dialogView.findViewById<MaterialButton>(R.id.btnTabManifest)
        val btnTabBridge = dialogView.findViewById<MaterialButton>(R.id.btnTabBridge)
        val switchRecursive = dialogView.findViewById<SwitchMaterial>(R.id.switchRecursiveDeps)
        val etSourceCode = dialogView.findViewById<EditText>(R.id.etSourceCode)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelEditor)
        val btnSave = dialogView.findViewById<MaterialButton>(R.id.btnSaveAndCompile)

        tvTitle.text = getString(R.string.extensions_editor_title, manifest.name)
        switchRecursive.isChecked = manifest.recursiveDependencies
        etSourceCode.setText(manifestText)
        toggleTabs.check(btnTabManifest.id)

        toggleTabs.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                if (checkedId == btnTabManifest.id && currentTab == 1) {
                    bridgeText = etSourceCode.text.toString()
                    etSourceCode.setText(manifestText)
                    currentTab = 0
                } else if (checkedId == btnTabBridge.id && currentTab == 0) {
                    manifestText = etSourceCode.text.toString()
                    etSourceCode.setText(bridgeText)
                    currentTab = 1
                }
            }
        }

        val dialog = AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
            .setView(dialogView)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnSave.setOnClickListener {
            if (currentTab == 0) manifestText = etSourceCode.text.toString()
            else bridgeText = etSourceCode.text.toString()

            manifestFile.writeText(manifestText)
            bridgeFile.writeText(bridgeText)

            val updatedManifest = ExtensionManifest.loadFromFile(manifestFile)
            if (updatedManifest != null) {
                updatedManifest.recursiveDependencies = switchRecursive.isChecked
                updatedManifest.saveToFile(manifestFile)
                dialog.dismiss()
                compileExtension(updatedManifest)
            } else {
                ToastUtil.showError(context, "Синтаксическая ошибка в manifest.json!")
            }
        }

        dialog.show()
    }

    private fun showDeleteDialog(manifest: ExtensionManifest) {
        AlertDialog.Builder(requireContext(), R.style.Theme_NewCatroid_Dialog)
            .setTitle(R.string.extensions_delete_title)
            .setMessage(getString(R.string.extensions_delete_message, manifest.name))
            .setPositiveButton(R.string.delete) { _, _ ->
                val project = projectManager.currentProject ?: return@setPositiveButton
                val folder = File(project.directory, "extensions/${manifest.id}")
                folder.deleteRecursively()
                refreshList()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showCreateExtensionDialog() {
        val context = requireContext()
        val dialogView = layoutInflater.inflate(R.layout.dialog_create_extension, null)

        val etId = dialogView.findViewById<EditText>(R.id.etCreateExtId)
        val etName = dialogView.findViewById<EditText>(R.id.etCreateExtName)
        val etColor = dialogView.findViewById<EditText>(R.id.etCreateExtColor)
        val etMaven = dialogView.findViewById<EditText>(R.id.etCreateExtMaven)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancelCreate)
        val btnConfirm = dialogView.findViewById<MaterialButton>(R.id.btnConfirmCreate)

        val dialog = AlertDialog.Builder(context, R.style.Theme_NewCatroid_Dialog)
            .setView(dialogView)
            .create()

        btnCancel.setOnClickListener { dialog.dismiss() }

        btnConfirm.setOnClickListener {
            val id = etId.text.toString().trim().lowercase().replace(Regex("[^a-z0-9_]"), "")
            val name = etName.text.toString().trim().ifEmpty { id }
            val color = etColor.text.toString().trim().ifEmpty { "#4CAF50" }
            val mavenDep = etMaven.text.toString().trim()

            if (id.isEmpty()) {
                ToastUtil.showError(context, "ID не может быть пустым")
                return@setOnClickListener
            }

            dialog.dismiss()
            createExtensionTemplate(id, name, color, mavenDep)
        }

        dialog.show()
    }

    private fun createExtensionTemplate(id: String, name: String, color: String, mavenDep: String) {
        val project = projectManager.currentProject ?: return
        val extDir = File(project.directory, "extensions/$id").apply { mkdirs() }

        val deps = if (mavenDep.isNotEmpty()) mutableListOf(mavenDep) else mutableListOf()
        val manifest = ExtensionManifest(
            id = id,
            name = name,
            color = color,
            icon = "icon.png",
            recursiveDependencies = true,
            mavenDependencies = deps,
            bricks = mutableListOf(
                BrickMeta(
                    id = "hello_brick",
                    text = "Вывести лог",
                    methodName = "printHello",
                    params = listOf(ParamMeta("Текст", ParamType.STRING, "Привет из $name!"))
                )
            ),
            formulas = mutableListOf(
                FormulaMeta(
                    id = "${id}_len",
                    name = "${id.uppercase()}_LEN",
                    displayText = "${id.uppercase()}_LEN('текст')",
                    methodName = "calcLength",
                    returnType = "number",
                    params = listOf(ParamMeta("Текст", ParamType.STRING, "NewCatroid"))
                )
            )
        )
        manifest.saveToFile(File(extDir, "manifest.json"))

        val bridgeCode = """
            package org.catrobat.catroid.generated.$id;

            public class Bridge {
                public static void printHello(String msg) {
                    android.util.Log.i("$name", "Сообщение: " + msg);
                }

                public static double calcLength(String str) {
                    return str != null ? (double) str.length() : 0.0;
                }
            }
        """.trimIndent()

        val bridgeFile = ExtensionCompiler.getBridgeSourceFile(extDir, id)
        bridgeFile.writeText(bridgeCode)
        compileExtension(manifest)
    }

    private class ExtensionsAdapter(
        private val onCompile: (ExtensionManifest) -> Unit,
        private val onEdit: (ExtensionManifest) -> Unit,
        private val onExport: (ExtensionManifest) -> Unit,
        private val onDelete: (ExtensionManifest) -> Unit,
        private val onAi: (ExtensionManifest) -> Unit,
        private val onPickIcon: (ExtensionManifest) -> Unit
    ) : RecyclerView.Adapter<ExtensionsAdapter.ViewHolder>() {

        private var items = listOf<ExtensionManifest>()
        private var projectDir: File? = null

        fun setItems(newItems: List<ExtensionManifest>, dir: File) {
            items = newItems
            projectDir = dir
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_project_extension, parent, false)
            return ViewHolder(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val context = holder.itemView.context

            holder.tvName.text = item.name
            holder.tvId.text = "ID: ${item.id}"
            holder.tvCounts.text = "${context.getString(R.string.extensions_bricks_count, item.bricks.size)}  •  ${context.getString(R.string.extensions_formulas_count, item.formulas.size)}"
            holder.tvDeps.text = context.getString(R.string.extensions_deps_count, item.mavenDependencies.size)

            val iconFile = File(projectDir, "extensions/${item.id}/${item.icon}")
            if (iconFile.exists()) {
                val bitmap = BitmapFactory.decodeFile(iconFile.absolutePath)
                holder.viewColor.setImageBitmap(bitmap)
                holder.viewColor.background?.mutate()?.clearColorFilter()
            } else {
                holder.viewColor.setImageResource(R.drawable.ic_your_brick_pos)
                try {
                    val color = Color.parseColor(item.color)
                    holder.viewColor.background?.mutate()?.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                } catch (ignored: Exception) {}
            }

            val dexExists = File(projectDir, "extensions/${item.id}/classes.dex").exists()
            if (dexExists) {
                holder.tvStatus.text = context.getString(R.string.extensions_status_ready)
                holder.tvStatus.setTextColor(Color.parseColor("#4CAF50"))
                holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_ready)
            } else {
                holder.tvStatus.text = context.getString(R.string.extensions_status_need_compile)
                holder.tvStatus.setTextColor(Color.parseColor("#FF9800"))
                holder.tvStatus.setBackgroundResource(R.drawable.bg_badge_pending)
            }

            holder.viewColor.setOnClickListener { onPickIcon(item) }
            holder.btnAi.setOnClickListener { onAi(item) }
            holder.btnEdit.setOnClickListener { onEdit(item) }
            holder.btnExport.setOnClickListener { onExport(item) }
            holder.btnCompile.setOnClickListener { onCompile(item) }
            holder.btnDelete.setOnClickListener { onDelete(item) }
        }

        class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val viewColor: ImageView = v.findViewById(R.id.viewColorBadge)
            val tvName: TextView = v.findViewById(R.id.tvExtName)
            val tvId: TextView = v.findViewById(R.id.tvExtId)
            val tvCounts: TextView = v.findViewById(R.id.tvCounts)
            val tvDeps: TextView = v.findViewById(R.id.tvDeps)
            val tvStatus: TextView = v.findViewById(R.id.tvStatus)
            val btnAi: MaterialButton = v.findViewById(R.id.btnAi)
            val btnEdit: MaterialButton = v.findViewById(R.id.btnEdit)
            val btnExport: ImageButton = v.findViewById(R.id.btnExport)
            val btnCompile: MaterialButton = v.findViewById(R.id.btnCompile)
            val btnDelete: ImageButton = v.findViewById(R.id.btnDelete)
        }
    }
}
