package org.catrobat.catroid.ui.settingsfragments;

import android.app.Activity;
import android.app.Fragment;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.ai.KoveCallback;
import org.catrobat.catroid.ai.KoveManager;
import org.catrobat.catroid.common.DroneConfigPreference;
import org.catrobat.catroid.content.ProjectRecoveryManager;
import org.catrobat.catroid.devices.mindstorms.ev3.sensors.EV3Sensor;
import org.catrobat.catroid.devices.mindstorms.nxt.sensors.NXTSensor;
import org.catrobat.catroid.formulaeditor.SensorHandler;
import org.catrobat.catroid.sync.ProjectsCategoriesSync;
import org.catrobat.catroid.ui.CommunityLoginActivity;
import org.catrobat.catroid.ui.MainMenuActivity;
import org.catrobat.catroid.ui.PluginsActivity;
import org.catrobat.catroid.ui.design.DynamicIslandManager;
import org.catrobat.catroid.ui.design.MotionKit;
import org.catrobat.catroid.ui.design.NcSwitch;
import org.catrobat.catroid.utils.ModuleDialogHelper;
import org.catrobat.catroid.utils.SnackbarUtil;
import org.catrobat.catroid.utils.community.CommunityTokenManager;
import org.catrobat.catroid.utils.git.TokenManager;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.catrobat.catroid.CatroidApplication.defaultSystemLanguage;
import static org.catrobat.catroid.common.SharedPreferenceKeys.DEVICE_LANGUAGE;
import static org.catrobat.catroid.common.SharedPreferenceKeys.LANGUAGE_TAGS;
import static org.catrobat.catroid.common.SharedPreferenceKeys.LANGUAGE_TAG_KEY;
import static org.koin.java.KoinJavaComponent.inject;

public class SettingsFragment extends Fragment {

    public static final String SETTINGS_MINDSTORMS_NXT_BRICKS_PREFERENCE = "settings_mindstorms_nxt_bricks_preference";
    public static final String SETTINGS_MINDSTORMS_NXT_BRICKS_CHECKBOX_PREFERENCE = "settings_mindstorms_nxt_bricks_checkbox_preference";
    public static final String SETTINGS_MINDSTORMS_NXT_SHOW_SENSOR_INFO_BOX_DISABLED = "settings_mindstorms_nxt_show_sensor_info_box_disabled";
    public static final String SETTINGS_MINDSTORMS_EV3_BRICKS_PREFERENCE = "settings_mindstorms_ev3_bricks_preference";
    public static final String SETTINGS_MINDSTORMS_EV3_BRICKS_CHECKBOX_PREFERENCE = "settings_mindstorms_ev3_bricks_checkbox_preference";
    public static final String SETTINGS_MINDSTORMS_EV3_SHOW_SENSOR_INFO_BOX_DISABLED = "settings_mindstorms_ev3_show_sensor_info_box_disabled";
    public static final String SETTINGS_SHOW_PARROT_AR_DRONE_BRICKS = "setting_parrot_ar_drone_bricks";
    public static final String SETTINGS_SHOW_JUMPING_SUMO_BRICKS = "setting_parrot_jumping_sumo_bricks";
    public static final String SETTINGS_SHOW_EMBROIDERY_BRICKS_PREFERENCE = "setting_embroidery_bricks_preference";
    public static final String SETTINGS_SHOW_EMBROIDERY_BRICKS_CHECKBOX_PREFERENCE = "setting_embroidery_bricks_checkbox_preference";
    public static final String SETTINGS_SHOW_PHIRO_BRICKS_CHECKBOX_PREFERENCE = "setting_enable_phiro_bricks_checkbox_preference";
    public static final String SETTINGS_SHOW_PHIRO_BRICKS_PREFERENCE = "setting_enable_phiro_bricks_preference";
    public static final String SETTINGS_SHOW_ARDUINO_BRICKS = "setting_arduino_bricks";
    public static final String SETTINGS_SHOW_RASPI_BRICKS = "setting_raspi_bricks";
    public static final String SETTINGS_SHOW_PLOT_BRICKS = "setting_plot_bricks";
    public static final String SETTINGS_SHOW_NEURAL_BRICKS = "setting_neural_bricks";
    public static final String SETTINGS_SHOW_POCKETENSOR_BRICKS = "setting_pocketensor_bricks";
    public static final String SETTINGS_SHOW_FAST2D_BRICKS = "setting_fast2d_bricks";
    public static final String SETTINGS_OLD_DRAG = "setting_old_drag";
    public static final String SETTINGS_SHOW_THREED_BRICKS = "setting_threed_bricks";
    public static final String SETTINGS_SHOW_INTERNET_BRICKS = "setting_internet_bricks";

    public static final String SETTINGS_SHOW_NFC_BRICKS = "setting_nfc_bricks";
    public static final String SETTINGS_PARROT_AR_DRONE_CATROBAT_TERMS_OF_SERVICE_ACCEPTED_PERMANENTLY = "setting_parrot_ar_drone_catrobat_terms_of_service_accepted_permanently";
    public static final String SETTINGS_CAST_GLOBALLY_ENABLED = "setting_cast_globally_enabled";
    public static final String SETTINGS_SHOW_AI_SPEECH_RECOGNITION_SENSORS = "setting_ai_speech_recognition";
    public static final String SETTINGS_SHOW_AI_SPEECH_SYNTHETIZATION_SENSORS = "setting_ai_speech_synthetization";
    public static final String SETTINGS_SHOW_AI_FACE_DETECTION_SENSORS = "setting_ai_face_detection";
    public static final String SETTINGS_SHOW_AI_POSE_DETECTION_SENSORS = "setting_ai_pose_detection";
    public static final String SETTINGS_SHOW_AI_TEXT_RECOGNITION_SENSORS = "setting_ai_text_recognition";
    public static final String SETTINGS_SHOW_AI_OBJECT_DETECTION_SENSORS = "setting_ai_object_detection";

    public static final String SETTINGS_MULTIPLAYER_VARIABLES_ENABLED = "setting_multiplayer_variables_enabled";
    public static final String SETTINGS_SHOW_HINTS = "setting_enable_hints";
    public static final String SETTINGS_MULTILINGUAL = "setting_multilingual";
    public static final String SETTINGS_PARROT_JUMPING_SUMO_CATROBAT_TERMS_OF_SERVICE_ACCEPTED_PERMANENTLY =
            "setting_parrot_jumping_sumo_catrobat_terms_of_service_accepted_permanently";
    public static final String SETTINGS_TEST_BRICKS = "setting_test_bricks";
    public static final String SETTINGS_CODE_ANALIZE = "pref_code_analysis_enabled";

    public static final String AI_SENSORS_SCREEN_KEY = "setting_ai_screen";
    public static final String ACCESSIBILITY_SCREEN_KEY = "setting_accessibility_screen";
    public static final String NXT_SCREEN_KEY = "setting_nxt_screen";
    public static final String EV3_SCREEN_KEY = "setting_ev3_screen";
    public static final String DRONE_SCREEN_KEY = "settings_drone_screen";
    public static final String RASPBERRY_SCREEN_KEY = "settings_raspberry_screen";
    public static final String PLUGINS_SCREEN_KEY = "setting_plugins_screen";
    public static final String IDE_SCREEN_KEY = "setting_ide_screen";

    public static final String NXT_SETTINGS_CATEGORY = "setting_nxt_category";
    public static final String[] NXT_SENSORS = {"setting_mindstorms_nxt_sensor_1", "setting_mindstorms_nxt_sensor_2",
            "setting_mindstorms_nxt_sensor_3", "setting_mindstorms_nxt_sensor_4"};

    public static final String EV3_SETTINGS_CATEGORY = "setting_ev3_category";
    public static final String[] EV3_SENSORS = {"setting_mindstorms_ev3_sensor_1", "setting_mindstorms_ev3_sensor_2",
            "setting_mindstorms_ev3_sensor_3", "setting_mindstorms_ev3_sensor_4"};

    public static final String DRONE_SETTINGS_CATEGORY = "setting_drone_category";
    public static final String DRONE_CONFIGS = "setting_drone_basic_configs";
    public static final String DRONE_ALTITUDE_LIMIT = "setting_drone_altitude_limit";
    public static final String DRONE_VERTICAL_SPEED = "setting_drone_vertical_speed";
    public static final String DRONE_ROTATION_SPEED = "setting_drone_rotation_speed";
    public static final String DRONE_TILT_ANGLE = "setting_drone_tilt_angle";

    public static final String RASPI_CONNECTION_SETTINGS_CATEGORY = "setting_raspi_connection_settings_category";
    public static final String RASPI_HOST = "setting_raspi_host_preference";
    public static final String RASPI_PORT = "setting_raspi_port_preference";
    public static final String RASPI_VERSION_SPINNER = "setting_raspi_version_preference";

    public static final String SETTINGS_CRASH_REPORTS = "setting_enable_crash_reports";
    public static final String TAG = SettingsFragment.class.getSimpleName();
    public static final String SETTINGS_USE_CATBLOCKS = "settings_use_catblocks";

    private static final String GITHUB_CLIENT_ID = "Ov23liKoq3h0cTgAbVYA";
    private static final String GITHUB_REDIRECT_URI = "newcatroid://github-callback";
    public static final String SETTINGS_RECOVER_PROJECTS = "setting_recover_projects";
    public static final String LLM_SCREEN_KEY = "setting_llm_screen";

    private SharedPreferences prefs;
    private View rootView;
    private ScrollView scrollView;

    private TextView summaryLanguage;
    private TextView summaryCommunity;
    private TextView summaryGithub;

    private LinearLayout groupGeneral;
    private LinearLayout groupEditor;
    private LinearLayout groupAi;
    private LinearLayout groupExtensions;
    private LinearLayout groupHardware;
    private LinearLayout groupAccounts;
    private LinearLayout groupAdditions;
    private LinearLayout groupDev;

    private View rowKoveAi;
    private NcSwitch switchKoveAi;
    private NcSwitch switchDevMode;

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        setToChosenLanguage(getActivity());
        rootView = inflater.inflate(R.layout.fragment_settings, container, false);
        prefs = PreferenceManager.getDefaultSharedPreferences(getActivity());

        scrollView = rootView.findViewById(R.id.settings_scroll);
        summaryLanguage = rootView.findViewById(R.id.summary_language);
        summaryCommunity = rootView.findViewById(R.id.summary_community);
        summaryGithub = rootView.findViewById(R.id.summary_github);

        groupGeneral = rootView.findViewById(R.id.group_settings_general);
        groupEditor = rootView.findViewById(R.id.group_settings_editor);
        groupAi = rootView.findViewById(R.id.group_settings_ai);
        groupExtensions = rootView.findViewById(R.id.group_settings_extensions);
        groupHardware = rootView.findViewById(R.id.group_settings_hardware);
        groupAccounts = rootView.findViewById(R.id.group_settings_accounts);
        groupAdditions = rootView.findViewById(R.id.group_settings_additions);
        groupDev = rootView.findViewById(R.id.group_settings_dev);

        setupGeneralSection();
        setupEditorSection();
        setupAiSection();
        setupExtensionsSection();
        setupHardwareSection();
        setupAccountsSection();
        setupAdditionsSection();
        setupDeveloperSection();

        applyGroupStyling(groupGeneral);
        applyGroupStyling(groupEditor);
        applyGroupStyling(groupAi);
        applyGroupStyling(groupExtensions);
        applyGroupStyling(groupHardware);
        applyGroupStyling(groupAccounts);
        applyGroupStyling(groupAdditions);
        applyGroupStyling(groupDev);

        hideSectionIfEmpty(rootView.findViewById(R.id.header_settings_extensions), groupExtensions);
        hideSectionIfEmpty(rootView.findViewById(R.id.header_settings_hardware), groupHardware);

        MotionKit.bindActivityFloatingHeader(getActivity(), scrollView, true, false);
        return rootView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (getActivity() instanceof AppCompatActivity && ((AppCompatActivity) getActivity()).getSupportActionBar() != null) {
            ((AppCompatActivity) getActivity()).getSupportActionBar().setTitle(R.string.preference_title);
        }
        updateLanguageSummary();
        updateGitHubPreference();
        updateCommunityPreference();
        MotionKit.syncFloatingHeader(getActivity(), rootView);
    }

    private void setupGeneralSection() {
        rootView.findViewById(R.id.row_language).setOnClickListener(v -> showLanguagePickerDialog());
        rootView.findViewById(R.id.row_accessibility).setOnClickListener(v ->
                openSubFragment(new AccessibilitySettingsFragment(), AccessibilitySettingsFragment.TAG));
        bindSwitch(
                rootView.findViewById(R.id.row_pc_mode),
                rootView.findViewById(R.id.switch_pc_mode),
                "pref_pc_mode_enabled",
                false,
                null
        );
        rootView.findViewById(R.id.row_workspace).setOnClickListener(v -> showWorkspaceBottomSheet());
    }

    private void setupEditorSection() {
        bindSwitch(
                rootView.findViewById(R.id.row_old_drag),
                rootView.findViewById(R.id.switch_old_drag),
                SETTINGS_OLD_DRAG,
                false,
                null
        );
        rootView.findViewById(R.id.row_block_grouping).setOnClickListener(v -> showBlockGroupingBottomSheet());
        bindSwitch(
                rootView.findViewById(R.id.row_code_analysis),
                rootView.findViewById(R.id.switch_code_analysis),
                SETTINGS_CODE_ANALIZE,
                true,
                null
        );
        bindSwitch(
                rootView.findViewById(R.id.row_hints),
                rootView.findViewById(R.id.switch_hints),
                SETTINGS_SHOW_HINTS,
                getBoolStringRes(R.string.SNACKBAR_HINTS_ENABLED, false),
                checked -> prefs.edit().remove(SnackbarUtil.SHOWN_HINT_LIST).apply()
        );

        View rowMultiplayer = rootView.findViewById(R.id.row_multiplayer);
        if (!BuildConfig.FEATURE_MULTIPLAYER_VARIABLES_ENABLED) {
            rowMultiplayer.setVisibility(View.GONE);
        } else {
            bindSwitch(
                    rowMultiplayer,
                    rootView.findViewById(R.id.switch_multiplayer),
                    SETTINGS_MULTIPLAYER_VARIABLES_ENABLED,
                    false,
                    null
            );
        }
    }

    private void setupAiSection() {
        rootView.findViewById(R.id.row_ai_sensors).setOnClickListener(v ->
                openSubFragment(new AISettingsFragment(), AISettingsFragment.Companion.getTAG()));
        rootView.findViewById(R.id.row_llm).setOnClickListener(v ->
                openSubFragment(new LlmSettingsFragment(), LlmSettingsFragment.TAG));

        rowKoveAi = rootView.findViewById(R.id.row_kove_ai);
        switchKoveAi = rootView.findViewById(R.id.switch_kove_ai);
        boolean devEnabled = prefs.getBoolean("setting_developer_mode_enabled", false);
        rowKoveAi.setVisibility(devEnabled ? View.VISIBLE : View.GONE);

        switchKoveAi.setChecked(prefs.getBoolean("setting_kove_ai_autocomplete", false));
        rowKoveAi.setOnClickListener(v -> switchKoveAi.toggle());
        switchKoveAi.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && !KoveManager.isModelDownloaded(getActivity())) {
                switchKoveAi.setChecked(false);
                KoveManager.showDownloadDialog(getActivity(), new KoveCallback() {
                    @Override
                    public void onResult(boolean success) {
                        if (success && isAdded()) {
                            switchKoveAi.setChecked(true);
                            prefs.edit().putBoolean("setting_kove_ai_autocomplete", true).apply();
                        }
                    }
                });
                return;
            }
            prefs.edit().putBoolean("setting_kove_ai_autocomplete", isChecked).apply();
        });
    }

    private void setupExtensionsSection() {
        boolean defEmbroidery = getBoolStringRes(R.string.FEATURE_EMBROIDERY_PREFERENCES_ENABLED, false);
        setupFeatureSwitch(R.id.row_embroidery, R.id.switch_embroidery, SETTINGS_SHOW_EMBROIDERY_BRICKS_CHECKBOX_PREFERENCE, defEmbroidery, BuildConfig.FEATURE_EMBROIDERY_ENABLED);
        setupFeatureSwitch(R.id.row_plot, R.id.switch_plot, SETTINGS_SHOW_PLOT_BRICKS, defEmbroidery, BuildConfig.FEATURE_PLOT_ENABLED);
        setupFeatureSwitch(R.id.row_neural, R.id.switch_neural, SETTINGS_SHOW_NEURAL_BRICKS, defEmbroidery, BuildConfig.FEATURE_NEURAL_ENABLED);
        setupFeatureSwitch(R.id.row_pocketensor, R.id.switch_pocketensor, SETTINGS_SHOW_POCKETENSOR_BRICKS, defEmbroidery, true);
        setupFeatureSwitch(R.id.row_fast2d, R.id.switch_fast2d, SETTINGS_SHOW_FAST2D_BRICKS, defEmbroidery, true);
        setupFeatureSwitch(R.id.row_threed, R.id.switch_threed, SETTINGS_SHOW_THREED_BRICKS, defEmbroidery, BuildConfig.FEATURE_THREED_ENABLED);
        setupFeatureSwitch(R.id.row_internet, R.id.switch_internet, SETTINGS_SHOW_INTERNET_BRICKS, defEmbroidery, BuildConfig.FEATURE_INTERNET_ENABLED);
        setupFeatureSwitch(R.id.row_cast, R.id.switch_cast, SETTINGS_CAST_GLOBALLY_ENABLED, false, BuildConfig.FEATURE_CAST_ENABLED);
        setupFeatureSwitch(R.id.row_nfc, R.id.switch_nfc, SETTINGS_SHOW_NFC_BRICKS, false, BuildConfig.FEATURE_NFC_ENABLED);
    }

    private void setupHardwareSection() {
        rootView.findViewById(R.id.row_nxt).setOnClickListener(v ->
                openSubFragment(new NXTSensorsSettingsFragment(), NXTSensorsSettingsFragment.TAG));
        rootView.findViewById(R.id.row_ev3).setOnClickListener(v ->
                openSubFragment(new Ev3SensorsSettingsFragment(), Ev3SensorsSettingsFragment.TAG));
        rootView.findViewById(R.id.row_drone).setOnClickListener(v ->
                openSubFragment(new ParrotARDroneSettingsFragment(), ParrotARDroneSettingsFragment.TAG));

        setupFeatureSwitch(R.id.row_jumping_sumo, R.id.switch_jumping_sumo, SETTINGS_SHOW_JUMPING_SUMO_BRICKS, false, BuildConfig.FEATURE_PARROT_JUMPING_SUMO_ENABLED);
        setupFeatureSwitch(R.id.row_arduino, R.id.switch_arduino, SETTINGS_SHOW_ARDUINO_BRICKS, false, BuildConfig.FEATURE_ARDUINO_ENABLED);

        View rowRaspberry = rootView.findViewById(R.id.row_raspberry);
        if (!BuildConfig.FEATURE_RASPI_ENABLED) {
            rowRaspberry.setVisibility(View.GONE);
        } else {
            rowRaspberry.setOnClickListener(v ->
                    openSubFragment(new RaspberryPiSettingsFragment(), RaspberryPiSettingsFragment.TAG));
        }

        boolean defPhiro = getBoolStringRes(R.string.FEATURE_PHIRO_PREFERENCES_ENABLED, false);
        setupFeatureSwitch(R.id.row_phiro, R.id.switch_phiro, SETTINGS_SHOW_PHIRO_BRICKS_CHECKBOX_PREFERENCE, defPhiro, BuildConfig.FEATURE_PHIRO_ENABLED);
    }

    private void setupAccountsSection() {
        rootView.findViewById(R.id.row_community).setOnClickListener(v -> {
            if (CommunityTokenManager.isLoggedIn(getActivity())) {
                showCommunityLogoutDialog();
            } else {
                startActivity(new Intent(getActivity(), CommunityLoginActivity.class));
            }
        });

        rootView.findViewById(R.id.row_github).setOnClickListener(v -> {
            if (TokenManager.INSTANCE.getToken(getActivity()) != null) {
                showLogoutDialog();
            } else {
                startGitHubLogin();
            }
        });
    }

    private void setupAdditionsSection() {
        rootView.findViewById(R.id.row_plugins).setOnClickListener(v ->
                startActivity(new Intent(getActivity(), PluginsActivity.class)));
        rootView.findViewById(R.id.row_modules).setOnClickListener(v ->
                ModuleDialogHelper.showModulesSelectionDialog(getActivity(), false));
    }

    private void setupDeveloperSection() {
        bindSwitch(
                rootView.findViewById(R.id.row_crash_reports),
                rootView.findViewById(R.id.switch_crash_reports),
                SETTINGS_CRASH_REPORTS,
                true,
                null
        );

        boolean defTest = getBoolStringRes(R.string.DEBUG_MODE, BuildConfig.DEBUG);
        setupFeatureSwitch(R.id.row_test_bricks, R.id.switch_test_bricks, SETTINGS_TEST_BRICKS, defTest, BuildConfig.FEATURE_TESTBRICK_ENABLED);

        View rowDev = rootView.findViewById(R.id.row_developer_mode);
        switchDevMode = rootView.findViewById(R.id.switch_developer_mode);
        switchDevMode.setChecked(prefs.getBoolean("setting_developer_mode_enabled", false));
        rowDev.setOnClickListener(v -> switchDevMode.toggle());
        switchDevMode.setOnCheckedChangeListener((buttonView, isChecked) -> {
            boolean currentlySaved = prefs.getBoolean("setting_developer_mode_enabled", false);
            if (isChecked && !currentlySaved) {
                switchDevMode.setChecked(false);
                new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                        .setTitle(R.string.developer_mode_warning_title)
                        .setMessage(R.string.developer_mode_warning_message)
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                            prefs.edit().putBoolean("setting_developer_mode_enabled", true).apply();
                            switchDevMode.setChecked(true);
                            TransitionManager.beginDelayedTransition(groupAi, new AutoTransition().setDuration(220L));
                            rowKoveAi.setVisibility(View.VISIBLE);
                            applyGroupStyling(groupAi);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .setCancelable(false)
                        .show();
            } else if (!isChecked) {
                prefs.edit()
                        .putBoolean("setting_developer_mode_enabled", false)
                        .putBoolean("setting_kove_ai_autocomplete", false)
                        .apply();
                if (switchKoveAi != null) switchKoveAi.setChecked(false);
                TransitionManager.beginDelayedTransition(groupAi, new AutoTransition().setDuration(200L));
                rowKoveAi.setVisibility(View.GONE);
                applyGroupStyling(groupAi);
            }
        });

        bindSwitch(
                rootView.findViewById(R.id.row_april_fools),
                rootView.findViewById(R.id.switch_april_fools),
                "pref_1_april_enabled",
                false,
                null
        );

        rootView.findViewById(R.id.row_recover_projects).setOnClickListener(v -> showRecoveryDialog());
    }

    private interface OnBoolChanged {
        void onChanged(boolean checked);
    }

    private void setupFeatureSwitch(int rowId, int switchId, String prefKey, boolean defaultVal, boolean enabled) {
        View row = rootView.findViewById(rowId);
        if (!enabled) {
            row.setVisibility(View.GONE);
            return;
        }
        NcSwitch ncSwitch = rootView.findViewById(switchId);
        bindSwitch(row, ncSwitch, prefKey, defaultVal, null);
    }

    private void bindSwitch(View row, NcSwitch ncSwitch, String prefKey, boolean defaultVal, @Nullable OnBoolChanged callback) {
        ncSwitch.setChecked(prefs.getBoolean(prefKey, defaultVal));
        row.setOnClickListener(v -> ncSwitch.toggle());
        ncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(prefKey, isChecked).apply();
            if (callback != null) {
                callback.onChanged(isChecked);
            }
        });
    }

    private void applyGroupStyling(LinearLayout group) {
        if (group == null) return;
        int gapPx = getResources().getDimensionPixelSize(R.dimen.nc_group_gap);
        View lastVisible = null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() == View.VISIBLE) {
                lastVisible = child;
            }
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                mlp.bottomMargin = (child == lastVisible) ? 0 : gapPx;
                child.setLayoutParams(mlp);
            }
        }
        MotionKit.applyExpressiveGroup(group);
    }

    private void hideSectionIfEmpty(View header, LinearLayout group) {
        if (header == null || group == null) return;
        boolean anyVisible = false;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i).getVisibility() == View.VISIBLE) {
                anyVisible = true;
                break;
            }
        }
        header.setVisibility(anyVisible ? View.VISIBLE : View.GONE);
        group.setVisibility(anyVisible ? View.VISIBLE : View.GONE);
    }

    private void openSubFragment(Fragment fragment, String tag) {
        getFragmentManager().beginTransaction()
                .setCustomAnimations(
                        R.animator.nc_pref_enter,
                        R.animator.nc_pref_exit,
                        R.animator.nc_pref_pop_enter,
                        R.animator.nc_pref_pop_exit
                )
                .replace(R.id.content_frame, fragment, tag)
                .addToBackStack(tag)
                .commit();
    }

    private void showWorkspaceBottomSheet() {
        String[] keys = {"pref_free_window_mode", "pref_workspace_project_level", "pref_workspace_stage"};
        int[] titles = {R.string.free_window_base, R.string.free_window_mode_project, R.string.free_window_mode_stage};
        int[] summaries = {0, R.string.free_window_mode_project_sum, R.string.free_window_mode_stage_sum};
        boolean[] defaults = {false, false, false};
        showSwitchGroupBottomSheet(R.string.free_window_mode, keys, titles, summaries, defaults);
    }

    private void showBlockGroupingBottomSheet() {
        String[] keys = {
                "pref_grouping_event", "pref_grouping_control", "pref_grouping_motion",
                "pref_grouping_sound", "pref_grouping_looks", "pref_grouping_data",
                "pref_grouping_device", "pref_grouping_threed"
        };
        int[] titles = {
                R.string.preference_title_grouping_event, R.string.preference_title_grouping_control,
                R.string.preference_title_grouping_motion, R.string.preference_title_grouping_sound,
                R.string.preference_title_grouping_looks, R.string.preference_title_grouping_data,
                R.string.preference_title_grouping_device, R.string.preference_title_grouping_threed
        };
        int[] summaries = {
                R.string.preference_description_grouping_event, R.string.preference_description_grouping_control,
                R.string.preference_description_grouping_motion, R.string.preference_description_grouping_sound,
                R.string.preference_description_grouping_looks, R.string.preference_description_grouping_data,
                R.string.preference_description_grouping_device, R.string.preference_description_grouping_threed
        };
        boolean[] defaults = {false, false, false, false, false, false, false, true};
        showSwitchGroupBottomSheet(R.string.preference_title_block_grouping, keys, titles, summaries, defaults);
    }

    private void showSwitchGroupBottomSheet(int titleRes, String[] keys, int[] titles, int[] summaries, boolean[] defaults) {
        Activity activity = getActivity();
        if (activity == null) return;

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        float density = activity.getResources().getDisplayMetrics().density;
        float r28 = 28f * density;

        LinearLayout container = new LinearLayout(activity);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, (int) (10f * density), 0, (int) (20f * density));
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(ContextCompat.getColor(activity, R.color.nc_surface));
        sheetBg.setCornerRadii(new float[]{r28, r28, r28, r28, 0f, 0f, 0f, 0f});
        container.setBackground(sheetBg);

        View handle = new View(activity);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(ContextCompat.getColor(activity, R.color.nc_outline_field));
        handleBg.setCornerRadius(100f * density);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams((int) (38f * density), (int) (4f * density));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = (int) (14f * density);
        container.addView(handle, handleLp);

        TextView header = new TextView(activity);
        header.setText(titleRes);
        header.setTextColor(ContextCompat.getColor(activity, R.color.nc_text_primary));
        header.setTextSize(18f);
        header.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.setPadding((int) (20f * density), 0, (int) (20f * density), (int) (12f * density));
        container.addView(header);

        ScrollView sheetScroll = new ScrollView(activity);
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        int padH = (int) (16f * density);
        group.setPadding(padH, 0, padH, 0);
        int gapPx = getResources().getDimensionPixelSize(R.dimen.nc_group_gap);

        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClickable(true);
            row.setFocusable(true);
            row.setMinimumHeight((int) (56f * density));
            row.setPadding((int) (16f * density), (int) (12f * density), (int) (16f * density), (int) (12f * density));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < keys.length - 1) rowLp.bottomMargin = gapPx;

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textColLp.setMarginEnd((int) (12f * density));

            TextView tvTitle = new TextView(activity);
            tvTitle.setText(titles[i]);
            tvTitle.setTextColor(ContextCompat.getColor(activity, R.color.nc_text_primary));
            tvTitle.setTextSize(15.5f);
            tvTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            textCol.addView(tvTitle);

            if (summaries[i] != 0) {
                TextView tvSummary = new TextView(activity);
                tvSummary.setText(summaries[i]);
                tvSummary.setTextColor(ContextCompat.getColor(activity, R.color.nc_text_secondary));
                tvSummary.setTextSize(12.5f);
                LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sumLp.topMargin = (int) (2f * density);
                textCol.addView(tvSummary, sumLp);
            }

            NcSwitch ncSwitch = new NcSwitch(activity);
            ncSwitch.setChecked(prefs.getBoolean(key, defaults[i]));
            ncSwitch.setOnCheckedChangeListener((buttonView, isChecked) ->
                    prefs.edit().putBoolean(key, isChecked).apply());
            row.setOnClickListener(v -> ncSwitch.toggle());

            row.addView(textCol, textColLp);
            row.addView(ncSwitch);
            group.addView(row, rowLp);
        }

        MotionKit.applyExpressiveGroup(group, true, R.color.nc_surface_elevated);
        sheetScroll.addView(group);
        container.addView(sheetScroll);

        dialog.setContentView(container);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setSkipCollapsed(true);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        dialog.show();
    }

    private void showLanguagePickerDialog() {
        final List<String> languagesNames = new ArrayList<>();
        for (String languageTag : LANGUAGE_TAGS) {
            if (DEVICE_LANGUAGE.equals(languageTag)) {
                languagesNames.add(getResources().getString(R.string.device_language));
            } else {
                Locale mLocale = Locale.forLanguageTag(languageTag);
                languagesNames.add(mLocale.getDisplayName(mLocale));
            }
        }

        String[] languages = languagesNames.toArray(new String[0]);
        String currentTag = prefs.getString(LANGUAGE_TAG_KEY, DEVICE_LANGUAGE);
        int selectedIndex = Arrays.asList(LANGUAGE_TAGS).indexOf(currentTag);
        if (selectedIndex < 0) selectedIndex = 0;

        new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                .setTitle(R.string.preference_title_language)
                .setSingleChoiceItems(languages, selectedIndex, (dialog, which) -> {
                    String selectedLanguageTag = LANGUAGE_TAGS[which];
                    setLanguageSharedPreference(getActivity().getBaseContext(), selectedLanguageTag);
                    dialog.dismiss();
                    startActivity(new Intent(getActivity().getBaseContext(), MainMenuActivity.class));
                    getActivity().finishAffinity();
                    new Thread(() -> inject(ProjectsCategoriesSync.class).getValue().sync(true)).start();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateLanguageSummary() {
        if (summaryLanguage == null) return;
        String currentTag = prefs.getString(LANGUAGE_TAG_KEY, DEVICE_LANGUAGE);
        if (DEVICE_LANGUAGE.equals(currentTag) || currentTag.isEmpty()) {
            summaryLanguage.setText(R.string.device_language);
        } else {
            Locale mLocale = Locale.forLanguageTag(currentTag);
            summaryLanguage.setText(mLocale.getDisplayName(mLocale));
        }
    }

    private void updateCommunityPreference() {
        if (summaryCommunity == null || getActivity() == null) return;
        if (CommunityTokenManager.isLoggedIn(getActivity())) {
            String username = CommunityTokenManager.getUsername(getActivity());
            summaryCommunity.setText(getString(R.string.sf_logged_in_as, username));
        } else {
            summaryCommunity.setText(R.string.sf_log_in_or_register);
        }
    }

    private void showCommunityLogoutDialog() {
        new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                .setTitle(R.string.sf_logout_confirm_title)
                .setMessage(R.string.sf_logout_confirm_msg)
                .setPositiveButton(R.string.sf_logout, (dialog, which) -> {
                    CommunityTokenManager.clearSession(getActivity());
                    updateCommunityPreference();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void updateGitHubPreference() {
        if (summaryGithub == null || getActivity() == null) return;
        String token = TokenManager.INSTANCE.getToken(getActivity());
        if (token != null) {
            summaryGithub.setText(R.string.sf_loading_user_data);
            fetchGitHubUser(token);
        } else {
            summaryGithub.setText(R.string.github_not_logged_in);
        }
    }

    private void fetchGitHubUser(final String token) {
        new Thread(() -> {
            OkHttpClient client = new OkHttpClient();
            Request request = new Request.Builder()
                    .url("https://api.github.com/user")
                    .header("Authorization", "Bearer " + token)
                    .build();

            try (Response response = client.newCall(request).execute()) {
                if (response.isSuccessful() && response.body() != null) {
                    String responseBody = response.body().string();
                    JSONObject json = new JSONObject(responseBody);
                    String username = json.getString("login");

                    if (getActivity() != null && isAdded()) {
                        getActivity().runOnUiThread(() -> {
                            if (summaryGithub != null) {
                                summaryGithub.setText(getString(R.string.github_logged_in_as, username));
                            }
                        });
                    }
                } else {
                    handleFailedFetch();
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to fetch GitHub user", e);
                handleFailedFetch();
            }
        }).start();
    }

    private void handleFailedFetch() {
        if (getActivity() != null && isAdded()) {
            getActivity().runOnUiThread(() -> {
                if (summaryGithub != null) {
                    summaryGithub.setText(R.string.sf_failed_to_fetch_data);
                }
            });
        }
    }

    private void startGitHubLogin() {
        String authUrl = "https://github.com/login/oauth/authorize" +
                "?client_id=" + GITHUB_CLIENT_ID +
                "&redirect_uri=" + GITHUB_REDIRECT_URI +
                "&scope=repo";

        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(authUrl));
        startActivity(intent);
    }

    private void showRecoveryDialog() {
        List<ProjectRecoveryManager.LostProjectInfo> lostProjects =
                ProjectRecoveryManager.scanForLostProjects(getActivity());

        if (lostProjects.isEmpty()) {
            DynamicIslandManager.showInfo(getString(R.string.sf_no_lost_projects));
            return;
        }

        String[] displayNames = new String[lostProjects.size()];
        boolean[] checkedItems = new boolean[lostProjects.size()];

        for (int i = 0; i < lostProjects.size(); i++) {
            displayNames[i] = lostProjects.get(i).projectName + "\n(" + lostProjects.get(i).folderName + ")";
            checkedItems[i] = true;
        }

        new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                .setTitle(getString(R.string.sf_found_projects_title, lostProjects.size()))
                .setMultiChoiceItems(displayNames, checkedItems, (dialog, which, isChecked) ->
                        checkedItems[which] = isChecked)
                .setPositiveButton(R.string.sf_restore, (dialog, which) ->
                        performRecovery(lostProjects, checkedItems))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void performRecovery(List<ProjectRecoveryManager.LostProjectInfo> projects, boolean[] checked) {
        int count = 0;
        for (int i = 0; i < projects.size(); i++) {
            if (checked[i]) {
                File codeXml = new File(projects.get(i).path, "code.xml");
                if (codeXml.exists()) {
                    codeXml.setLastModified(System.currentTimeMillis());
                }
                count++;
            }
        }

        String message = getString(R.string.sf_projects_processed, count);

        new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                .setTitle(R.string.sf_done_title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton("OK", (d, w) -> restartApp())
                .show();
    }

    private void restartApp() {
        Context context = getActivity();
        if (context == null) return;

        Intent intent = context.getPackageManager()
                .getLaunchIntentForPackage(context.getPackageName());

        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            context.startActivity(intent);
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(0);
        }
    }

    private void showLogoutDialog() {
        new AlertDialog.Builder(getActivity(), R.style.Theme_NewCatroid_Dialog)
                .setTitle(R.string.github_logout_dialog_title)
                .setMessage(R.string.github_logout_dialog_message)
                .setPositiveButton(R.string.github_logout_button, (dialog, which) -> {
                    TokenManager.INSTANCE.clearToken(getActivity());
                    updateGitHubPreference();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private boolean getBoolStringRes(int resId, boolean fallback) {
        try {
            return Boolean.parseBoolean(getString(resId));
        } catch (Exception e) {
            return fallback;
        }
    }

    public static boolean isEmroiderySharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_EMBROIDERY_BRICKS_CHECKBOX_PREFERENCE, context);
    }

    public static boolean isPlotSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_PLOT_BRICKS, context);
    }

    public static boolean isNeuralSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_NEURAL_BRICKS, context);
    }

    public static boolean isPocketensorSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_POCKETENSOR_BRICKS, context);
    }

    public static boolean isFast2dSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_FAST2D_BRICKS, context);
    }

    public static boolean isOldDragEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_OLD_DRAG, context);
    }

    public static boolean isThreedSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_THREED_BRICKS, context);
    }

    public static boolean isInternetSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_INTERNET_BRICKS, context);
    }

    public static boolean isDroneSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_PARROT_AR_DRONE_BRICKS, context);
    }

    public static boolean isJSSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_JUMPING_SUMO_BRICKS, context);
    }

    public static boolean isMindstormsNXTSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_MINDSTORMS_NXT_BRICKS_CHECKBOX_PREFERENCE, context);
    }

    public static boolean isMindstormsEV3SharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_MINDSTORMS_EV3_BRICKS_CHECKBOX_PREFERENCE, context);
    }

    public static boolean isPhiroSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_PHIRO_BRICKS_CHECKBOX_PREFERENCE, context);
    }

    public static boolean isCastSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_CAST_GLOBALLY_ENABLED, context);
    }

    public static void setPhiroSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_PHIRO_BRICKS_CHECKBOX_PREFERENCE, value)
                .apply();
    }

    public static void setJumpingSumoSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_JUMPING_SUMO_BRICKS, value)
                .apply();
    }

    public static void setArduinoSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_ARDUINO_BRICKS, value)
                .apply();
    }

    public static void setRaspiSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_RASPI_BRICKS, value)
                .apply();
    }

    public static void setPlotSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_PLOT_BRICKS, value)
                .apply();
    }

    public static void setNeuralSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_NEURAL_BRICKS, value)
                .apply();
    }

    public static void setOldDragEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_OLD_DRAG, value)
                .apply();
    }

    public static void setThreedSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_THREED_BRICKS, value)
                .apply();
    }

    public static void setInternetSharedPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_INTERNET_BRICKS, value)
                .apply();
    }

    public static boolean isAISpeechRecognitionSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_SPEECH_RECOGNITION_SENSORS, context);
    }

    public static void setAISpeechReconitionPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_SPEECH_RECOGNITION_SENSORS, value)
                .apply();
    }

    public static boolean isAIFaceDetectionSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_FACE_DETECTION_SENSORS, context);
    }

    public static void setAIFaceDetectionPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_FACE_DETECTION_SENSORS, value)
                .apply();
    }

    public static boolean isAIPoseDetectionSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_POSE_DETECTION_SENSORS, context);
    }

    public static void setAIPoseDetectionPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_POSE_DETECTION_SENSORS, value)
                .apply();
    }

    public static boolean isAISpeechSynthetizationSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_SPEECH_SYNTHETIZATION_SENSORS, context);
    }

    public static void setAISpeechSynthetizationPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_SPEECH_SYNTHETIZATION_SENSORS, value)
                .apply();
    }

    public static boolean isAITextRecognitionSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_TEXT_RECOGNITION_SENSORS, context);
    }

    public static void setAITextRecognitionPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_TEXT_RECOGNITION_SENSORS, value)
                .apply();
    }

    public static boolean isAIObjectDetectionSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_AI_OBJECT_DETECTION_SENSORS, context);
    }

    public static void setAIObjectDetectionPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_SHOW_AI_OBJECT_DETECTION_SENSORS, value)
                .apply();
    }

    public static boolean isArduinoSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_ARDUINO_BRICKS, context);
    }

    public static boolean isRaspiSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_RASPI_BRICKS, context);
    }

    public static boolean isNfcSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_SHOW_NFC_BRICKS, context);
    }

    public static boolean isTestSharedPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(BuildConfig.DEBUG, SETTINGS_TEST_BRICKS, context);
    }

    private static boolean getBooleanSharedPreference(boolean defaultValue, String settingsString, Context context) {
        return getSharedPreferences(context).getBoolean(settingsString, defaultValue);
    }

    private static SharedPreferences getSharedPreferences(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    public static NXTSensor.Sensor[] getLegoNXTSensorMapping(Context context) {
        NXTSensor.Sensor[] sensorMapping = new NXTSensor.Sensor[4];
        for (int i = 0; i < 4; i++) {
            String sensor = getSharedPreferences(context).getString(NXT_SENSORS[i], null);
            sensorMapping[i] = NXTSensor.Sensor.getSensorFromSensorCode(sensor);
        }
        return sensorMapping;
    }

    public static EV3Sensor.Sensor[] getLegoEV3SensorMapping(Context context) {
        EV3Sensor.Sensor[] sensorMapping = new EV3Sensor.Sensor[4];
        for (int i = 0; i < 4; i++) {
            String sensor = getSharedPreferences(context).getString(EV3_SENSORS[i], null);
            sensorMapping[i] = EV3Sensor.Sensor.getSensorFromSensorCode(sensor);
        }
        return sensorMapping;
    }

    public static String getRaspiHost(Context context) {
        return getSharedPreferences(context).getString(RASPI_HOST, null);
    }

    public static int getRaspiPort(Context context) {
        return Integer.parseInt(getSharedPreferences(context).getString(RASPI_PORT, null));
    }

    public static String getRaspiRevision(Context context) {
        return getSharedPreferences(context).getString(RASPI_VERSION_SPINNER, null);
    }

    public static void setLegoMindstormsNXTSensorMapping(Context context, NXTSensor.Sensor[] sensorMapping) {
        SharedPreferences.Editor editor = getSharedPreferences(context).edit();
        for (int i = 0; i < NXT_SENSORS.length; i++) {
            editor.putString(NXT_SENSORS[i], sensorMapping[i].getSensorCode());
        }
        editor.apply();
    }

    public static void setLegoMindstormsEV3SensorMapping(Context context, EV3Sensor.Sensor[] sensorMapping) {
        SharedPreferences.Editor editor = getSharedPreferences(context).edit();
        for (int i = 0; i < EV3_SENSORS.length; i++) {
            editor.putString(EV3_SENSORS[i], sensorMapping[i].getSensorCode());
        }
        editor.apply();
    }

    public static void setLegoMindstormsNXTSensorMapping(Context context, NXTSensor.Sensor sensor, String sensorSetting) {
        getSharedPreferences(context).edit()
                .putString(sensorSetting, sensor.getSensorCode())
                .apply();
    }

    public static void setLegoMindstormsEV3SensorMapping(Context context, EV3Sensor.Sensor sensor, String sensorSetting) {
        getSharedPreferences(context).edit()
                .putString(sensorSetting, sensor.getSensorCode())
                .apply();
    }

    public static DroneConfigPreference.Preferences[] getDronePreferenceMapping(Context context) {
        final String[] dronePreferences = new String[]{
                DRONE_CONFIGS, DRONE_ALTITUDE_LIMIT, DRONE_VERTICAL_SPEED, DRONE_ROTATION_SPEED, DRONE_TILT_ANGLE
        };
        DroneConfigPreference.Preferences[] preferenceMapping = new DroneConfigPreference.Preferences[5];
        for (int i = 0; i < 5; i++) {
            String preference = getSharedPreferences(context).getString(dronePreferences[i], null);
            preferenceMapping[i] = DroneConfigPreference.Preferences.getPreferenceFromPreferenceCode(preference);
        }
        return preferenceMapping;
    }

    public static DroneConfigPreference.Preferences getDronePreferenceMapping(Context context, String preferenceSetting) {
        String preference = getSharedPreferences(context).getString(preferenceSetting, null);
        return DroneConfigPreference.Preferences.getPreferenceFromPreferenceCode(preference);
    }

    public static void enableLegoMindstormsNXTBricks(Context context) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_MINDSTORMS_NXT_BRICKS_CHECKBOX_PREFERENCE, true)
                .apply();
    }

    public static void enableLegoMindstormsEV3Bricks(Context context) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_MINDSTORMS_EV3_BRICKS_CHECKBOX_PREFERENCE, true)
                .apply();
    }

    @VisibleForTesting
    public static void setMultiplayerVariablesPreferenceEnabled(Context context, boolean value) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_MULTIPLAYER_VARIABLES_ENABLED, value)
                .apply();
    }

    public static boolean isMultiplayerVariablesPreferenceEnabled(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_MULTIPLAYER_VARIABLES_ENABLED, context)
                || ProjectManager.getInstance().getCurrentProject().hasMultiplayerVariables();
    }

    public static void setToChosenLanguage(Activity activity) {
        SharedPreferences sharedPreferences = getSharedPreferences(activity.getApplicationContext());
        String languageTag = sharedPreferences.getString(LANGUAGE_TAG_KEY, "");
        Locale mLocale;
        if (languageTag.equals(DEVICE_LANGUAGE)) {
            mLocale = Locale.forLanguageTag(defaultSystemLanguage);
        } else {
            mLocale = Arrays.asList(LANGUAGE_TAGS).contains(languageTag)
                    ? Locale.forLanguageTag(languageTag)
                    : Locale.forLanguageTag(defaultSystemLanguage);
        }

        Locale.setDefault(mLocale);
        updateLocale(activity, mLocale);
        updateLocale(activity.getApplicationContext(), mLocale);
        SensorHandler.setUserLocaleTag(mLocale.toLanguageTag());
    }

    public static void updateLocale(Context context, Locale locale) {
        Resources resources = context.getResources();
        DisplayMetrics displayMetrics = resources.getDisplayMetrics();
        Configuration conf = resources.getConfiguration();
        conf.setLocale(locale);
        resources.updateConfiguration(conf, displayMetrics);
    }

    public static void setLanguageSharedPreference(Context context, String value) {
        getSharedPreferences(context).edit()
                .putString(LANGUAGE_TAG_KEY, value)
                .apply();
    }

    public static void removeLanguageSharedPreference(Context context) {
        getSharedPreferences(context).edit()
                .remove(LANGUAGE_TAG_KEY)
                .apply();
    }

    public static boolean useCatBlocks(Context context) {
        return getBooleanSharedPreference(false, SETTINGS_USE_CATBLOCKS, context);
    }

    public static void setUseCatBlocks(Context context, boolean useCatBlocks) {
        getSharedPreferences(context).edit()
                .putBoolean(SETTINGS_USE_CATBLOCKS, useCatBlocks)
                .apply();
    }
}
