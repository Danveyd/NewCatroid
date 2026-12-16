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

package org.catrobat.catroid.ui.recyclerview.fragment;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.common.Constants.LegoSensorType;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.devices.mindstorms.ev3.sensors.EV3Sensor;
import org.catrobat.catroid.devices.mindstorms.nxt.sensors.NXTSensor;
import org.catrobat.catroid.formulaeditor.SensorHandler;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.ui.SpriteActivity;
import org.catrobat.catroid.ui.dialogs.LegoSensorPortConfigDialog;
import org.catrobat.catroid.ui.dialogs.regexassistant.RegularExpressionAssistantDialog;
import org.catrobat.catroid.ui.fragment.FormulaEditorFragment;
import org.catrobat.catroid.ui.recyclerview.adapter.CategoryListRVAdapter;
import org.catrobat.catroid.ui.recyclerview.adapter.CategoryListRVAdapter.CategoryListItem;
import org.catrobat.catroid.ui.recyclerview.adapter.CategoryListRVAdapter.CategoryListItemType;
import org.catrobat.catroid.ui.recyclerview.dialog.TextInputDialog;
import org.catrobat.catroid.ui.settingsfragments.RaspberryPiSettingsFragment;
import org.catrobat.catroid.ui.settingsfragments.SettingsFragment;
import org.catrobat.catroid.utils.AddUserListDialog;
import org.catrobat.catroid.utils.MobileServiceAvailability;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;

import static org.catrobat.catroid.CatroidApplication.defaultSystemLanguage;
import static org.catrobat.catroid.common.SharedPreferenceKeys.DEVICE_LANGUAGE;
import static org.catrobat.catroid.common.SharedPreferenceKeys.LANGUAGE_TAGS;
import static org.catrobat.catroid.common.SharedPreferenceKeys.LANGUAGE_TAG_KEY;
import static org.catrobat.catroid.ui.fragment.FormulaEditorFragment.FORMULA_EDITOR_FRAGMENT_TAG;
import static org.koin.java.KoinJavaComponent.get;

import org.catrobat.catroid.formulaeditor.CustomFormula;
import org.catrobat.catroid.formulaeditor.CustomFormulaManager;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;

public class CategoryListFragment extends Fragment implements CategoryListRVAdapter.OnItemClickListener {

	public static final String OBJECT_TAG = "objectFragment";
	public static final String FUNCTION_TAG = "functionFragment";
	public static final String LOGIC_TAG = "logicFragment";
	public static final String SENSOR_TAG = "sensorFragment";
	public static final String ACTION_BAR_TITLE_BUNDLE_ARGUMENT = "actionBarTitle";
	public static final String FRAGMENT_TAG_BUNDLE_ARGUMENT = "fragmentTag";
	public static final String TAG = CategoryListFragment.class.getSimpleName();

	public static final int CUSTOM_FUNCTION_ITEM_TYPE_ID = -100;

	private static final List<Integer> OBJECT_GENERAL_PROPERTIES = asList(
            R.string.formula_get_object_name,
			R.string.formula_editor_object_rotation_look,
			R.string.formula_editor_object_transparency,
			R.string.formula_editor_object_brightness,
			R.string.formula_editor_object_color);
	private static final List<Integer> OBJECT_LOOK = asList(R.string.formula_editor_object_look_number,
			R.string.formula_editor_object_look_name, R.string.formula_editor_object_look_width, R.string.formula_editor_object_look_height,
			R.string.formula_editor_object_number_of_looks);
	private static final List<Integer> OBJECT_BACKGROUND = asList(R.string.formula_editor_object_background_number,
			R.string.formula_editor_object_background_name, R.string.formula_editor_object_number_of_backgrounds);
	private static final List<Integer> OBJECT_PHYSICAL_1 = asList(R.string.formula_editor_object_x,
			R.string.formula_editor_object_y, R.string.formula_editor_object_size,
			R.string.formula_editor_object_width, R.string.formula_editor_object_height,
			R.string.formula_editor_object_rotation, R.string.formula_editor_object_rotation_look,
			R.string.formula_editor_object_layer);
	private static final List<Integer> OBJECT_PHYSICAL_COLLISION = singletonList(R.string.formula_editor_function_collision);
	private static final List<Integer> OBJECT_PHYSICAL_2 = asList(R.string.formula_editor_function_collides_with_edge,
			R.string.formula_editor_function_touched, R.string.formula_editor_function_touches_object_by_name,
			R.string.formula_editor_object_x_velocity, R.string.formula_editor_object_y_velocity,
			R.string.formula_editor_object_angular_velocity);
	private static final List<Integer> MATH_FUNCTIONS = asList(R.string.formula_editor_function_sin,
			R.string.formula_editor_function_cos, R.string.formula_editor_function_tan,
			R.string.formula_editor_function_ln, R.string.formula_editor_function_log,
			R.string.formula_editor_function_pi, R.string.formula_editor_function_sqrt,
			R.string.formula_editor_function_rand, R.string.formula_editor_function_abs,
			R.string.formula_editor_function_round, R.string.formula_editor_function_roundto,
			R.string.formula_editor_function_mod,
			R.string.formula_editor_function_arcsin, R.string.formula_editor_function_arccos,
			R.string.formula_editor_function_arctan, R.string.formula_editor_function_arctan2,
			R.string.formula_editor_function_exp, R.string.formula_editor_function_power,
			R.string.formula_editor_function_floor, R.string.formula_editor_function_ceil,
			R.string.formula_editor_function_to_hex, R.string.formula_editor_function_to_dec,
			R.string.formula_editor_function_max, R.string.formula_editor_function_min, R.string.formula_editor_function_clamp,
			R.string.formula_editor_function_distan,
			R.string.formula_editor_function_if_then_else);
	private static final List<Integer> MATH_PARAMS = asList(R.string.formula_editor_function_sin_parameter,
			R.string.formula_editor_function_cos_parameter, R.string.formula_editor_function_tan_parameter,
			R.string.formula_editor_function_ln_parameter, R.string.formula_editor_function_log_parameter,
			R.string.formula_editor_function_pi_parameter, R.string.formula_editor_function_sqrt_parameter,
			R.string.formula_editor_function_rand_parameter, R.string.formula_editor_function_abs_parameter,
			R.string.formula_editor_function_round_parameter, R.string.formula_editor_function_roundto_parameter,
			R.string.formula_editor_function_mod_parameter,
			R.string.formula_editor_function_arcsin_parameter, R.string.formula_editor_function_arccos_parameter,
			R.string.formula_editor_function_arctan_parameter, R.string.formula_editor_function_arctan2_parameter,
			R.string.formula_editor_function_exp_parameter, R.string.formula_editor_function_power_parameter,
			R.string.formula_editor_function_floor_parameter, R.string.formula_editor_function_ceil_parameter,
			R.string.formula_editor_function_to_hex_parameter, R.string.formula_editor_function_to_dec_parameter,
			R.string.formula_editor_function_max_parameter, R.string.formula_editor_function_min_parameter, R.string.formula_editor_function_clamp_parameter, R.string.formula_editor_function_distan_parameter,
			R.string.formula_editor_function_if_then_else_parameter);
	private static final List<Integer> STRING_FUNCTIONS = asList(R.string.formula_editor_function_length,
			R.string.formula_editor_function_letter,
			R.string.formula_editor_function_subtext, R.string.formula_editor_function_upper, R.string.formula_editor_function_lower, R.string.formula_editor_function_reverse, R.string.formula_editor_function_join,
			R.string.formula_editor_function_join3, R.string.formula_editor_function_replace, R.string.formula_editor_function_contains_str, R.string.formula_editor_function_repeat, R.string.formula_editor_function_random_str, R.string.formula_editor_function_distance, R.string.formula_editor_function_joinnumber, R.string.formula_editor_function_regex,
			R.string.formula_editor_function_regex_assistant,
			R.string.formula_editor_function_flatten, R.string.formula_editor_function_connect,
			R.string.formula_editor_function_lua,
			R.string.formula_editor_function_json_get, R.string.formula_editor_function_json_set, R.string.formula_editor_function_json_is_valid,
            R.string.formula_md5, R.string.formula_sha256,
            R.string.formula_char_to_unicode,
            R.string.formula_unicode_to_char,
            R.string.formula_unescape_utf);
	private static final List<Integer> STRING_PARAMS = asList(R.string.formula_editor_function_length_parameter,
			R.string.formula_editor_function_letter_parameter,
			R.string.formula_editor_function_subtext_parameter,
			R.string.formula_editor_function_upper_parameter,
			R.string.formula_editor_function_lower_parameter,
			R.string.formula_editor_function_reverse_parametr,
			R.string.formula_editor_function_join_parameter,
			R.string.formula_editor_function_join3_parameter,
			R.string.formula_editor_function_replace_parameter,
			R.string.formula_editor_function_contains_str_parameter,
			R.string.formula_editor_function_repeat_parameter,
			R.string.formula_editor_function_random_str_parameter,
			R.string.formula_editor_function_distance_parameter,
			R.string.formula_editor_function_joinnumber_parameter,
			R.string.formula_editor_function_regex_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_flatten_parameter,
			R.string.formula_editor_function_connect_parameter,
			R.string.formula_editor_function_lua_parameter,
            R.string.formula_editor_function_json_get_parameter, R.string.formula_editor_function_json_set_parameter, R.string.formula_editor_function_json_is_valid_parameter,
            R.string.formula_md5_param, R.string.formula_sha256_param,
            R.string.formula_char_to_unicode_param,
            R.string.formula_unicode_to_char_param,
            R.string.formula_unescape_utf_param);
	private static final List<Integer> LIST_FUNCTIONS = asList(R.string.formula_editor_function_number_of_items,
			R.string.formula_editor_function_list_item, R.string.formula_editor_function_contains,
			R.string.formula_editor_function_index_of_item, R.string.formula_editor_function_flatten, R.string.formula_editor_function_connect, R.string.formula_editor_function_find);
	private static final List<Integer> LIST_PARAMS = asList(R.string.formula_editor_function_number_of_items_parameter,
			R.string.formula_editor_function_list_item_parameter,
			R.string.formula_editor_function_contains_parameter,
			R.string.formula_editor_function_index_of_item_parameter,
			R.string.formula_editor_function_flatten_parameter,
			R.string.formula_editor_function_connect_parameter,
			R.string.formula_editor_function_find_parameter);

    private static final List<Integer> PT_FUNCTIONS = asList(
            R.string.formula_pt_argmax, R.string.formula_pt_value, R.string.formula_pt_valuend,
            R.string.formula_pt_shape, R.string.formula_pt_dump, R.string.formula_pt_totalsize, R.string.formula_pt_sample
    );
    private static final List<Integer> PT_PARAMS = asList(
            R.string.formula_pt_argmax_param, R.string.formula_pt_value_param, R.string.formula_pt_valuennd_param,
            R.string.formula_pt_shape_param, R.string.formula_pt_dump_param, R.string.formula_pt_totalsize_param, R.string.formula_pt_sample_param
    );

    private static final List<Integer> F2D_FUNCTIONS = asList(
            R.string.formula_f2d_x, R.string.formula_f2d_y, R.string.formula_f2d_rotation,
            R.string.formula_f2d_scale_x, R.string.formula_f2d_scale_y,
            R.string.formula_f2d_r, R.string.formula_f2d_g, R.string.formula_f2d_b, R.string.formula_f2d_alpha,
            R.string.formula_f2d_texture,
            R.string.formula_f2d_cam_x, R.string.formula_f2d_cam_y, R.string.formula_f2d_cam_zoom,
            R.string.formula_f2d_is_touched, R.string.formula_f2d_is_touched_index
    );

    private static final List<Integer> F2D_PARAMS = asList(
            R.string.formula_f2d_id_param, R.string.formula_f2d_id_param, R.string.formula_f2d_id_param,
            R.string.formula_f2d_id_param, R.string.formula_f2d_id_param,
            R.string.formula_f2d_id_param, R.string.formula_f2d_id_param, R.string.formula_f2d_id_param, R.string.formula_f2d_id_param,
            R.string.formula_f2d_id_param,
            R.string.formula_f2d_no_param, R.string.formula_f2d_no_param, R.string.formula_f2d_no_param,
            R.string.formula_f2d_is_touched_param, R.string.formula_f2d_is_touched_index_param
    );

	private static final List<Integer> THREED_FUNCTIONS = asList(
            R.string.formula_delta,
			R.string.formula_3d_pos_x, R.string.formula_3d_pos_y, R.string.formula_3d_pos_z,
			R.string.formula_3d_rot_yaw, R.string.formula_3d_rot_pitch, R.string.formula_3d_rot_roll,
			R.string.formula_3d_scale_x, R.string.formula_3d_scale_y, R.string.formula_3d_scale_z,
			R.string.formula_3d_velo_x, R.string.formula_3d_velo_y, R.string.formula_3d_velo_z,
			R.string.formula_3d_distance, R.string.formula_3d_touches, R.string.formula_3d_intersects, R.string.formula_collision_list, R.string.formula_intersect_list,
			R.string.formula_cam_pos_x, R.string.formula_cam_pos_y, R.string.formula_cam_pos_z,
			R.string.formula_cam_dir_x, R.string.formula_cam_dir_y, R.string.formula_cam_dir_z,
			R.string.formula_cam_rot_pitch, R.string.formula_cam_rot_yaw, R.string.formula_cam_rot_roll,
			R.string.formula_vector_dir_x, R.string.formula_vector_dir_y, R.string.formula_vector_angle,
			R.string.formula_ray_did_hit, R.string.formula_ray_distance, R.string.formula_ray_hit_object, R.string.formula_ray_hit_x, R.string.formula_ray_hit_y, R.string.formula_ray_hit_z, R.string.formula_ray_normal_x,
			R.string.formula_ray_normal_y, R.string.formula_ray_normal_z, R.string.formula_voxel_get_id,
            R.string.formula_voxel_get_data
	);
	private static final List<Integer> THREED_PARAMS = asList(
            R.string.formula_no_param,
			R.string.formula_3d_single_param, R.string.formula_3d_single_param, R.string.formula_3d_single_param,
			R.string.formula_3d_single_param, R.string.formula_3d_single_param, R.string.formula_3d_single_param,
			R.string.formula_3d_single_param, R.string.formula_3d_single_param, R.string.formula_3d_single_param,
			R.string.formula_3d_single_param, R.string.formula_3d_single_param, R.string.formula_3d_single_param, R.string.formula_3d_double_param, R.string.formula_3d_touches_param, R.string.formula_3d_intersects_param, R.string.formula_3d_single_param, R.string.formula_3d_single_param,
			R.string.formula_no_param, R.string.formula_no_param, R.string.formula_no_param,
			R.string.formula_no_param, R.string.formula_no_param, R.string.formula_no_param, R.string.formula_no_param,
			R.string.formula_no_param, R.string.formula_no_param,
			R.string.formula_vector_dir_param, R.string.formula_vector_dir_param, R.string.formula_vector_angle_param,
			R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_ray_param,
			R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_ray_param, R.string.formula_voxel_get_id_param,
            R.string.formula_voxel_get_data_param
	);
    private static final List<Integer> HTTP_FUNCTIONS = asList(
            R.string.formula_http_response_text,
            R.string.formula_http_response_code,
            R.string.formula_http_response_header,
            R.string.formula_mqtt_message
    );
    private static final List<Integer> HTTP_PARAMS = asList(
            R.string.formula_http_response_text_param,
            R.string.formula_http_response_code_param,
            R.string.formula_http_response_header_param,
            R.string.formula_mqtt_message_param
    );
	private static final List<Integer> LOGIC_BOOL = asList(R.string.formula_editor_logic_and,
			R.string.formula_editor_logic_or, R.string.formula_editor_logic_not,
			R.string.formula_editor_function_true, R.string.formula_editor_function_false);
	private static final List<Integer> LOGIC_COMPARISION = asList(R.string.formula_editor_logic_equal,
			R.string.formula_editor_logic_notequal, R.string.formula_editor_logic_lesserthan,
			R.string.formula_editor_logic_leserequal, R.string.formula_editor_logic_greaterthan,
			R.string.formula_editor_logic_greaterequal);
	private static final List<Integer> SENSORS_DEFAULT = asList(R.string.formula_editor_sensor_loudness,
			R.string.formula_editor_function_touched, R.string.formula_editor_sensor_stage_width,
			R.string.formula_editor_sensor_stage_height, R.string.formula_editor_sensor_micro, R.string.formula_editor_sensor_micro_freq,
            R.string.formula_editor_sensor_ip, R.string.formula_editor_sensor_port, R.string.formula_editor_sensor_battary,
			R.string.formula_editor_sensor_internet, R.string.formula_editor_sensor_architecture, R.string.formula_editor_sensor_fps,
            R.string.formula_clipboard_text, R.string.formula_keyboard_height);
	private static final List<Integer> OBJECT_COLOR_COLLISION =
			asList(R.string.formula_editor_function_collides_with_color, R.string.formula_editor_function_color_touches_color);
	private static final List<Integer> OBJECT_COLOR_PARAMS =
			asList(R.string.formula_editor_function_collides_with_color_parameter, R.string.formula_editor_function_color_touches_color_parameter);

	private static final List<Integer> SENSORS_COLOR_AT_XY = asList(R.string.formula_editor_sensor_color_at_x_y);
	private static final List<Integer> SENSORS_COLOR_AT_XY_PARAMS = asList(R.string.formula_editor_sensor_color_at_x_y_parameter);

	private static final List<Integer> SENSORS_COLOR_EQUALS_COLOR =
			asList(R.string.formula_editor_sensor_color_equals_color);
	private static final List<Integer> SENSORS_COLOR_EQUALS_COLOR_PARAMS =
			asList(R.string.formula_editor_sensor_color_equals_color_parameter);

	private static final List<Integer> SENSORS_ACCELERATION = asList(R.string.formula_editor_sensor_x_acceleration,
			R.string.formula_editor_sensor_y_acceleration, R.string.formula_editor_sensor_z_acceleration);
	private static final List<Integer> SENSORS_INCLINATION = asList(R.string.formula_editor_sensor_x_inclination,
			R.string.formula_editor_sensor_y_inclination);
	private static final List<Integer> SENSORS_COMPASS = singletonList(R.string.formula_editor_sensor_compass_direction);
	private static final List<Integer> SENSORS_GPS = asList(R.string.formula_editor_sensor_latitude,
			R.string.formula_editor_sensor_longitude, R.string.formula_editor_sensor_location_accuracy,
			R.string.formula_editor_sensor_altitude);
	private static final List<Integer> SENSOR_USER_LANGUAGE =
			Collections.singletonList(R.string.formula_editor_sensor_user_language);
	private static final List<Integer> SENSORS_TOUCH = asList(R.string.formula_editor_function_finger_x,
			R.string.formula_editor_function_finger_y, R.string.formula_editor_function_is_finger_touching,
			R.string.formula_editor_function_multi_finger_x, R.string.formula_editor_function_multi_finger_y,
			R.string.formula_editor_function_is_multi_finger_touching,
			R.string.formula_editor_function_index_of_last_finger,
			R.string.formula_editor_function_number_of_current_touches,
			R.string.formula_editor_function_index_of_current_touch);
			//R.string.formula_editor_function_is_mouse_button_down,R.string.formula_editor_sensor_mouse_x, R.string.formula_editor_sensor_mouse_y, R.string.formula_editor_sensor_mouse_delta_x, R.string.formula_editor_sensor_mouse_delta_y, R.string.formula_editor_sensor_mouse_scroll);
	private static final List<Integer> SENSORS_TOUCH_PARAMS = asList(R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter, R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_touch_parameter, R.string.formula_editor_function_touch_parameter,
			R.string.formula_editor_function_touch_parameter, R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter, R.string.formula_editor_function_touch_parameter);/*, R.string.formula_editor_function_is_mouse_button_down_parameter, R.string.formula_editor_function_no_parameter, R.string.formula_editor_function_no_parameter, R.string.formula_editor_function_no_parameter, R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter);*/
	private static final List<Integer> SENSORS_FACE_DETECTION = asList(R.string.formula_editor_sensor_face_detected,
			R.string.formula_editor_sensor_face_size, R.string.formula_editor_sensor_face_x_position,
			R.string.formula_editor_sensor_face_y_position,
			R.string.formula_editor_sensor_second_face_detected,
			R.string.formula_editor_sensor_second_face_size,
			R.string.formula_editor_sensor_second_face_x_position,
			R.string.formula_editor_sensor_second_face_y_position);
	private static final List<Integer> SENSORS_FACE_DETECTION_PARAMS = asList(R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter);
	private static final List<Integer> SENSORS_POSE_DETECTION =
			asList(R.string.formula_editor_sensor_nose_x,
					R.string.formula_editor_sensor_nose_y,
					R.string.formula_editor_sensor_left_eye_inner_x,
					R.string.formula_editor_sensor_left_eye_inner_y,
					R.string.formula_editor_sensor_left_eye_center_x,
					R.string.formula_editor_sensor_left_eye_center_y,
					R.string.formula_editor_sensor_left_eye_outer_x,
					R.string.formula_editor_sensor_left_eye_outer_y,
					R.string.formula_editor_sensor_right_eye_inner_x,
					R.string.formula_editor_sensor_right_eye_inner_y,
					R.string.formula_editor_sensor_right_eye_center_x,
					R.string.formula_editor_sensor_right_eye_center_y,
					R.string.formula_editor_sensor_right_eye_outer_x,
					R.string.formula_editor_sensor_right_eye_outer_y,
					R.string.formula_editor_sensor_left_ear_x,
					R.string.formula_editor_sensor_left_ear_y,
					R.string.formula_editor_sensor_right_ear_x,
					R.string.formula_editor_sensor_right_ear_y,
					R.string.formula_editor_sensor_mouth_left_corner_x,
					R.string.formula_editor_sensor_mouth_left_corner_y,
					R.string.formula_editor_sensor_mouth_right_corner_x,
					R.string.formula_editor_sensor_mouth_right_corner_y,
					R.string.formula_editor_sensor_left_shoulder_x,
					R.string.formula_editor_sensor_left_shoulder_y,
					R.string.formula_editor_sensor_right_shoulder_x,
					R.string.formula_editor_sensor_right_shoulder_y,
					R.string.formula_editor_sensor_left_elbow_x,
					R.string.formula_editor_sensor_left_elbow_y,
					R.string.formula_editor_sensor_right_elbow_x,
					R.string.formula_editor_sensor_right_elbow_y,
					R.string.formula_editor_sensor_left_wrist_x,
					R.string.formula_editor_sensor_left_wrist_y,
					R.string.formula_editor_sensor_right_wrist_x,
					R.string.formula_editor_sensor_right_wrist_y,
					R.string.formula_editor_sensor_left_pinky_knuckle_x,
					R.string.formula_editor_sensor_left_pinky_knuckle_y,
					R.string.formula_editor_sensor_right_pinky_knuckle_x,
					R.string.formula_editor_sensor_right_pinky_knuckle_y,
					R.string.formula_editor_sensor_left_index_knuckle_x,
					R.string.formula_editor_sensor_left_index_knuckle_y,
					R.string.formula_editor_sensor_right_index_knuckle_x,
					R.string.formula_editor_sensor_right_index_knuckle_y,
					R.string.formula_editor_sensor_left_thumb_knuckle_x,
					R.string.formula_editor_sensor_left_thumb_knuckle_y,
					R.string.formula_editor_sensor_right_thumb_knuckle_x,
					R.string.formula_editor_sensor_right_thumb_knuckle_y,
					R.string.formula_editor_sensor_left_hip_x,
					R.string.formula_editor_sensor_left_hip_y,
					R.string.formula_editor_sensor_right_hip_x,
					R.string.formula_editor_sensor_right_hip_y,
					R.string.formula_editor_sensor_left_knee_x,
					R.string.formula_editor_sensor_left_knee_y,
					R.string.formula_editor_sensor_right_knee_x,
					R.string.formula_editor_sensor_right_knee_y,
					R.string.formula_editor_sensor_left_ankle_x,
					R.string.formula_editor_sensor_left_ankle_y,
					R.string.formula_editor_sensor_right_ankle_x,
					R.string.formula_editor_sensor_right_ankle_y,
					R.string.formula_editor_sensor_left_heel_x,
					R.string.formula_editor_sensor_left_heel_y,
					R.string.formula_editor_sensor_right_heel_x,
					R.string.formula_editor_sensor_right_heel_y,
					R.string.formula_editor_sensor_left_foot_index_x,
					R.string.formula_editor_sensor_left_foot_index_y,
					R.string.formula_editor_sensor_right_foot_index_x,
					R.string.formula_editor_sensor_right_foot_index_y);
	private static final List<Integer> SENSORS_POSE_DETECTION_PARAMS =
			asList(R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter);
	private static final List<Integer> SENSORS_POSE_DETECTION_HUAWEI =
			asList(R.string.formula_editor_sensor_head_top_x,
					R.string.formula_editor_sensor_head_top_y,
					R.string.formula_editor_sensor_neck_x,
					R.string.formula_editor_sensor_neck_y,
					R.string.formula_editor_sensor_left_shoulder_x,
					R.string.formula_editor_sensor_left_shoulder_y,
					R.string.formula_editor_sensor_right_shoulder_x,
					R.string.formula_editor_sensor_right_shoulder_y,
					R.string.formula_editor_sensor_left_elbow_x,
					R.string.formula_editor_sensor_left_elbow_y,
					R.string.formula_editor_sensor_right_elbow_x,
					R.string.formula_editor_sensor_right_elbow_y,
					R.string.formula_editor_sensor_left_wrist_x,
					R.string.formula_editor_sensor_left_wrist_y,
					R.string.formula_editor_sensor_right_wrist_x,
					R.string.formula_editor_sensor_right_wrist_y,
					R.string.formula_editor_sensor_left_hip_x,
					R.string.formula_editor_sensor_left_hip_y,
					R.string.formula_editor_sensor_right_hip_x,
					R.string.formula_editor_sensor_right_hip_y,
					R.string.formula_editor_sensor_left_knee_x,
					R.string.formula_editor_sensor_left_knee_y,
					R.string.formula_editor_sensor_right_knee_x,
					R.string.formula_editor_sensor_right_knee_y,
					R.string.formula_editor_sensor_left_ankle_x,
					R.string.formula_editor_sensor_left_ankle_y,
					R.string.formula_editor_sensor_right_ankle_x,
					R.string.formula_editor_sensor_right_ankle_y);
	private static final List<Integer> SENSORS_POSE_DETECTION_PARAMS_HUAWEI =
			asList(R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter,
					R.string.formula_editor_function_no_parameter);
	private static final List<Integer> SENSORS_TEXT_RECOGNITION = asList(R.string.formula_editor_sensor_text_from_camera,
			R.string.formula_editor_sensor_text_blocks_number,
			R.string.formula_editor_function_text_block_x,
			R.string.formula_editor_function_text_block_y,
			R.string.formula_editor_function_text_block_size,
			R.string.formula_editor_function_text_block_from_camera,
			R.string.formula_editor_function_text_block_language_from_camera);
	private static final List<Integer> SENSORS_TEXT_RECOGNITION_PARAMS = asList(R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_no_parameter,
			R.string.formula_editor_function_text_block_parameter,
			R.string.formula_editor_function_text_block_parameter,
			R.string.formula_editor_function_text_block_parameter,
			R.string.formula_editor_function_text_block_parameter,
			R.string.formula_editor_function_text_block_parameter);
	private static final List<Integer> SENSORS_OBJECT_DETECTION = asList(
			R.string.formula_editor_function_get_id_of_detected_object,
			R.string.formula_editor_function_object_with_id_visible
	);
	private static final List<Integer> SENSORS_DATE_TIME = asList(R.string.formula_editor_sensor_timer,
			R.string.formula_editor_sensor_date_year, R.string.formula_editor_sensor_date_month,
			R.string.formula_editor_sensor_date_day, R.string.formula_editor_sensor_date_weekday,
			R.string.formula_editor_sensor_time_hour, R.string.formula_editor_sensor_time_minute,
			R.string.formula_editor_sensor_time_second);
	private static final List<Integer> SENSORS_NXT = asList(R.string.formula_editor_sensor_lego_nxt_touch,
			R.string.formula_editor_sensor_lego_nxt_sound, R.string.formula_editor_sensor_lego_nxt_light,
			R.string.formula_editor_sensor_lego_nxt_light_active,
			R.string.formula_editor_sensor_lego_nxt_ultrasonic);
	private static final List<Integer> SENSORS_EV3 = asList(R.string.formula_editor_sensor_lego_ev3_sensor_touch,
			R.string.formula_editor_sensor_lego_ev3_sensor_infrared,
			R.string.formula_editor_sensor_lego_ev3_sensor_color,
			R.string.formula_editor_sensor_lego_ev3_sensor_color_ambient,
			R.string.formula_editor_sensor_lego_ev3_sensor_color_reflected,
			R.string.formula_editor_sensor_lego_ev3_sensor_hitechnic_color,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_temperature_c,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_temperature_f,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_light,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_light_active,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_sound,
			R.string.formula_editor_sensor_lego_ev3_sensor_nxt_ultrasonic);
	private static final List<Integer> SENSORS_PHIRO = asList(R.string.formula_editor_phiro_sensor_front_left,
			R.string.formula_editor_phiro_sensor_front_right,
			R.string.formula_editor_phiro_sensor_side_left,
			R.string.formula_editor_phiro_sensor_side_right,
			R.string.formula_editor_phiro_sensor_bottom_left,
			R.string.formula_editor_phiro_sensor_bottom_right);
	private static final List<Integer> SENSORS_ARDUINO = asList(R.string.formula_editor_function_arduino_read_pin_value_analog,
			R.string.formula_editor_function_arduino_read_pin_value_digital);
	private static final List<Integer> SENSORS_ARDUINO_PARAMS = asList(R.string.formula_editor_function_pin_default_parameter,
			R.string.formula_editor_function_pin_default_parameter);
	private static final List<Integer> SENSORS_DRONE = asList(R.string.formula_editor_sensor_drone_battery_status,
			R.string.formula_editor_sensor_drone_emergency_state, R.string.formula_editor_sensor_drone_flying,
			R.string.formula_editor_sensor_drone_initialized, R.string.formula_editor_sensor_drone_usb_active,
			R.string.formula_editor_sensor_drone_usb_remaining_time, R.string.formula_editor_sensor_drone_camera_ready,
			R.string.formula_editor_sensor_drone_record_ready, R.string.formula_editor_sensor_drone_recording,
			R.string.formula_editor_sensor_drone_num_frames);
	private static final List<Integer> SENSORS_RASPBERRY = singletonList(R.string.formula_editor_function_raspi_read_pin_value_digital);
	private static final List<Integer> SENSORS_RASPBERRY_PARAMS = singletonList(R.string.formula_editor_function_pin_default_parameter);
	private static final List<Integer> SENSORS_NFC = asList(R.string.formula_editor_nfc_tag_id, R.string.formula_editor_nfc_tag_message,
			R.string.formula_editor_sensor_nfc_techs,
			R.string.formula_editor_sensor_nfc_size, R.string.formula_editor_sensor_nfc_writable,
			R.string.formula_editor_sensor_nfc_type); //R.string.formula_editor_nfc_tag_id, R.string.formula_editor_nfc_tag_message
	private static final List<Integer> SENSORS_CAST_GAMEPAD = asList(R.string.formula_editor_sensor_gamepad_a_pressed,
			R.string.formula_editor_sensor_gamepad_b_pressed,
			R.string.formula_editor_sensor_gamepad_up_pressed,
			R.string.formula_editor_sensor_gamepad_down_pressed,
			R.string.formula_editor_sensor_gamepad_left_pressed,
			R.string.formula_editor_sensor_gamepad_right_pressed);

    private static final List<Integer> FILE_FUNCTIONS = asList(
            R.string.formula_editor_function_file,
            R.string.formula_editor_function_all_files,
            R.string.formula_editor_function_files_path,
            R.string.formula_editor_function_file_size,
            R.string.formula_read_file,
            R.string.formula_media_duration,
            R.string.formula_image_width,
            R.string.formula_image_height,
            R.string.formula_file_last_modified,
            R.string.formula_file_to_base64,
            R.string.formula_file_md5,
            R.string.formula_file_sha256
    );

    private static final List<Integer> FILE_PARAMS = asList(
            R.string.formula_editor_function_file_parameter,
            R.string.formula_no_param,
            R.string.formula_no_param,
            R.string.formula_editor_function_file_parameter,
            R.string.formula_read_file_param,
            R.string.formula_media_duration_param,
            R.string.formula_image_width_param,
            R.string.formula_image_height_param,
            R.string.formula_file_last_modified_param,
            R.string.formula_file_to_base64_param,
            R.string.formula_file_md5_param,
            R.string.formula_file_sha256_param
    );

    private static final List<Integer> TABLE_AND_VARS_FUNCTIONS = asList(
            R.string.formula_editor_function_var,
            R.string.formula_editor_function_var_name,
            R.string.formula_editor_function_var_value,
            R.string.formula_editor_function_table_x,
            R.string.formula_editor_function_table_y,
            R.string.formula_editor_function_table_element,
            R.string.formula_editor_function_table_join,
            R.string.formula_editor_function_floatarray
    );

    private static final List<Integer> TABLE_AND_VARS_PARAMS = asList(
            R.string.formula_editor_function_var_parameter,
            R.string.formula_editor_function_var_name_parameter,
            R.string.formula_editor_function_var_value_parameter,
            R.string.formula_editor_function_table_x_parameter,
            R.string.formula_editor_function_table_y_parameter,
            R.string.formula_editor_function_table_element_parameter,
            R.string.formula_editor_function_table_join_parameter,
            R.string.formula_editor_function_floatarray_parameter
    );

    private static final List<Integer> VIEW_FUNCTIONS = asList(
            R.string.view_x,
            R.string.view_y,
            R.string.view_width,
            R.string.view_height,
            R.string.is_video_playing,
            //R.string.video_time,
            R.string.formula_notification_reply
    );

    private static final List<Integer> VIEW_PARAMS = asList(
            R.string.view_params,
            R.string.view_params,
            R.string.view_params,
            R.string.view_params,
            R.string.videoplayer_params,
            //R.string.videoplayer_params,
            R.string.formula_notification_reply_param
    );

    private static final List<Integer> TWOD_FUNCTIONS = asList(
            R.string.formula_ray_did_hit2,
            R.string.formula_ray_hit_sprite_name,
            R.string.formula_ray_hit_x2,
            R.string.formula_ray_hit_y2,
            R.string.formula_ray_hit_distance,
            R.string.formula_camera_x,
            R.string.formula_camera_y,
            R.string.formula_camera_rotation,
            R.string.formula_camera_zoom
    );

    private static final List<Integer> TWOD_PARAMS = asList(
            R.string.formula_ray_did_hit_parameter,
            R.string.formula_ray_hit_sprite_name_parameter,
            R.string.formula_ray_hit_x_parameter,
            R.string.formula_ray_hit_y_parameter,
            R.string.formula_ray_hit_distance_parameter,
            R.string.formula_no_param,
            R.string.formula_no_param,
            R.string.formula_no_param,
            R.string.formula_no_param
    );

	private static final List<Integer> SENSORS_SPEECH_RECOGNITION = Collections.singletonList(R.string.formula_editor_listening_language_sensor);

	private RecyclerView recyclerView;

    private List<CategoryListItem> allItems = new ArrayList<>();
    private CategoryListRVAdapter adapter;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View parent = inflater.inflate(R.layout.fragment_list_view, container, false);
        recyclerView = parent.findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(getContext()));
        setHasOptionsMenu(true);

        float density = getResources().getDisplayMetrics().density;
        int bgColor = androidx.core.content.ContextCompat.getColor(getContext(), R.color.nc_bg);
        recyclerView.setBackgroundColor(bgColor);
        parent.setBackgroundColor(bgColor);

        android.widget.FrameLayout containerLayout = new android.widget.FrameLayout(getContext());
        containerLayout.setBackgroundColor(bgColor);
        containerLayout.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        int topPadding = (int) (74 * density);
        int bottomPadding = (int) (112 * density);
        recyclerView.setPadding(
                recyclerView.getPaddingLeft(),
                topPadding,
                recyclerView.getPaddingRight(),
                bottomPadding
        );
        recyclerView.setClipToPadding(false);
        org.catrobat.catroid.ui.design.MotionKit.bindResponsiveContentWidth(recyclerView, 16f);

        parent.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        com.google.android.material.card.MaterialCardView cardView = new com.google.android.material.card.MaterialCardView(getContext());
        cardView.setRadius(24 * density);
        cardView.setCardElevation(0f);
        cardView.setStrokeWidth(0);
        cardView.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(getContext(), R.color.nc_surface_elevated));

        android.widget.FrameLayout.LayoutParams cardParams = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
        int marginHorizontal = (int) (16 * density);
        int marginVertical = (int) (8 * density);
        cardParams.setMargins(marginHorizontal, marginVertical, marginHorizontal, marginVertical);
        cardView.setLayoutParams(cardParams);

        androidx.appcompat.widget.SearchView searchView = new androidx.appcompat.widget.SearchView(getContext());
        searchView.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        searchView.setQueryHint(getString(R.string.search) + "...");
        searchView.setIconifiedByDefault(false);

        View searchPlate = searchView.findViewById(androidx.appcompat.R.id.search_plate);
        if (searchPlate != null) {
            searchPlate.setBackground(null);
        }
        android.widget.TextView searchText = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (searchText != null) {
            searchText.setTextColor(androidx.core.content.ContextCompat.getColor(getContext(), R.color.nc_text_primary));
            searchText.setHintTextColor(androidx.core.content.ContextCompat.getColor(getContext(), R.color.nc_text_secondary));
        }
        android.widget.ImageView searchIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (searchIcon != null) {
            searchIcon.setColorFilter(androidx.core.content.ContextCompat.getColor(getContext(), R.color.nc_accent));
        }

        searchView.setOnQueryTextListener(new androidx.appcompat.widget.SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                filterList(query);
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                filterList(newText);
                return true;
            }
        });

        cardView.addView(searchView);

        containerLayout.addView(parent);
        containerLayout.addView(cardView);

        return containerLayout;
    }

    @Override
    public void onViewCreated(@androidx.annotation.NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        initializeAdapter();
    }

	@Override
	public void onResume() {
		super.onResume();
		Bundle arguments = getArguments();
		if (arguments == null) {
			return;
		}
		AppCompatActivity appCompatActivity = (AppCompatActivity) getActivity();
		if (appCompatActivity == null) {
			return;
		}
		ActionBar supportActionBar = appCompatActivity.getSupportActionBar();
		if (supportActionBar != null) {
			String title = arguments.getString(ACTION_BAR_TITLE_BUNDLE_ARGUMENT);
			supportActionBar.setTitle(title);
		}
	}

	@Override
	public void onPrepareOptionsMenu(Menu menu) {
		super.onPrepareOptionsMenu(menu);

        if (menu == null) {
            return;
        }

		for (int index = 0; index < menu.size(); index++) {
			menu.getItem(index).setVisible(false);
		}

		AppCompatActivity appCompatActivity = (AppCompatActivity) getActivity();
		if (appCompatActivity == null) {
			return;
		}
		appCompatActivity.getMenuInflater().inflate(R.menu.menu_formulareditor_category, menu);

		ActionBar supportActionBar = appCompatActivity.getSupportActionBar();
		if (supportActionBar != null) {
			supportActionBar.setDisplayHomeAsUpEnabled(true);
		}
	}

	public CategoryListItem chosenItem = null;

	@Override
	public void onItemClick(CategoryListItem item) {
		if (item.isCustomFunction && item.customFunctionName != null) {
			FormulaEditorFragment formulaEditorFragment =
					((FormulaEditorFragment) getFragmentManager().findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG));
			if (formulaEditorFragment != null) {
				formulaEditorFragment.addCustomFunctionToActiveFormula(item.customFunctionName);
			}
			getActivity().onBackPressed();
			return;
		}
		switch (item.type) {
			case CategoryListRVAdapter.NXT:
				showLegoSensorPortConfigDialog(item.nameResId, Constants.NXT);
				break;
			case CategoryListRVAdapter.EV3:
				showLegoSensorPortConfigDialog(item.nameResId, Constants.EV3);
				break;
			case CategoryListRVAdapter.COLLISION:
				showSelectSpriteDialog();
				break;
			case CategoryListRVAdapter.DEFAULT:
				if (LIST_FUNCTIONS.contains(item.nameResId)) {
					onUserListFunctionSelected(item);
				} else if (R.string.formula_editor_function_regex_assistant == item.nameResId) {
					regularExpressionAssistantActivityOnButtonClick();
				} else {
					FormulaEditorFragment formulaEditorFragment =
							((FormulaEditorFragment) getFragmentManager().findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG));
					if (formulaEditorFragment != null) {
						formulaEditorFragment.setChosenCategoryItem(item);
					}
					getActivity().onBackPressed();
				}
				break;
		}
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == R.id.wiki_help) {
			onOptionsMenuClick(getTag());
		}
		return true;
	}

	public void onOptionsMenuClick(String tag) {
		String language = getLanguage(getActivity());
		switch (tag) {
			case FUNCTION_TAG:
				startActivity(new Intent(Intent.ACTION_VIEW,
						Uri.parse(Constants.CATROBAT_FUNCTIONS_WIKI_URL + language)));
				break;
			case LOGIC_TAG:
				startActivity(new Intent(Intent.ACTION_VIEW,
						Uri.parse(Constants.CATROBAT_LOGIC_WIKI_URL + language)));
				break;
			case OBJECT_TAG:
				startActivity(new Intent(Intent.ACTION_VIEW,
						Uri.parse(Constants.CATROBAT_OBJECT_WIKI_URL + language)));
				break;
			case SENSOR_TAG:
				startActivity(new Intent(Intent.ACTION_VIEW,
						Uri.parse(Constants.CATROBAT_SENSORS_WIKI_URL + language)));
				break;
		}
	}

	public String getHelpUrl(String tag, SpriteActivity activity) {
		String language = getLanguage(activity);
		switch (tag) {
			case FUNCTION_TAG:
				return Constants.CATROBAT_FUNCTIONS_WIKI_URL + language;
			case LOGIC_TAG:
				return Constants.CATROBAT_LOGIC_WIKI_URL + language;
			case OBJECT_TAG:
				return Constants.CATROBAT_OBJECT_WIKI_URL + language;
			case SENSOR_TAG:
				return Constants.CATROBAT_SENSORS_WIKI_URL + language;
		}
		return null;
	}

	private static SharedPreferences getSharedPreferences(Context context) {
		return PreferenceManager.getDefaultSharedPreferences(context);
	}

	public String getLanguage(Activity activity) {
		String language = "?language=";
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
		language = language + mLocale.getLanguage();
		return language;
	}

	private FormulaEditorFragment addResourceToActiveFormulaInFormulaEditor(CategoryListItem categoryListItem) {
		FormulaEditorFragment formulaEditorFragment = null;
		if (getFragmentManager() != null) {
			formulaEditorFragment = ((FormulaEditorFragment) getFragmentManager()
					.findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG));
			if (formulaEditorFragment != null) {
				formulaEditorFragment.addResourceToActiveFormula(categoryListItem.nameResId);
			}
		}
		return formulaEditorFragment;
	}

	private void addResourceToActiveFormulaInFormulaEditor(CategoryListItem categoryListItem, UserList lastUserList) {
		addResourceToActiveFormulaInFormulaEditor(categoryListItem).addUserListToActiveFormula(lastUserList.getName());
		getActivity().onBackPressed();
	}

	private void onUserListFunctionSelected(CategoryListItem item) {
		FragmentActivity activity = getActivity();
		TextInputDialog.Builder builder = new TextInputDialog.Builder(activity);
		final List<UserList> projectUserList =
				ProjectManager.getInstance().getCurrentProject().getUserLists();
		final List<UserList> spriteUserList =
				ProjectManager.getInstance().getCurrentSprite().getUserLists();
		insertLastUserListToActiveFormula(item, projectUserList, spriteUserList,
				activity, builder);
	}

	@VisibleForTesting
	public void insertLastUserListToActiveFormula(CategoryListItem categoryListItem,
			List<UserList> projectUserList, List<UserList> spriteUserList,
			FragmentActivity activity,
			TextInputDialog.Builder builder) {

		if (spriteUserList.isEmpty() && projectUserList.isEmpty()) {
			showNewUserListDialog(categoryListItem, projectUserList, spriteUserList,
					activity, builder);
			return;
		}

		if (!spriteUserList.isEmpty()) {
			addResourceToActiveFormulaInFormulaEditor(categoryListItem, spriteUserList.get(spriteUserList.size() - 1));
			return;
		}
		addResourceToActiveFormulaInFormulaEditor(categoryListItem, projectUserList.get(projectUserList.size() - 1));
	}

	private CategoryListItem getRegularExpressionItem() {
		CategoryListItem regexItem = null;

		List<CategoryListItem> itemList = getFunctionItems();
		for (CategoryListItem item : itemList) {
			if (item.nameResId == R.string.formula_editor_function_regex) {
				regexItem = item;
			}
		}
		return regexItem;
	}

	private void regularExpressionAssistantActivityOnButtonClick() {
		int indexOfCorrespondingRegularExpression = 0;
		FormulaEditorFragment formulaEditorFragment = getFormulaEditorFragment();

		if (formulaEditorFragment != null) {
			indexOfCorrespondingRegularExpression =
					formulaEditorFragment.getIndexOfCorrespondingRegularExpression();

			if (indexOfCorrespondingRegularExpression >= 0) {
				formulaEditorFragment.setSelectionToFirstParamOfRegularExpressionAtInternalIndex(indexOfCorrespondingRegularExpression);
			} else {
				addResourceToActiveFormulaInFormulaEditor(getRegularExpressionItem());
			}

			getActivity().onBackPressed();
			openRegularExpressionAssistant();
		}
	}

	private FormulaEditorFragment getFormulaEditorFragment() {
		if (getFragmentManager() != null) {
			return ((FormulaEditorFragment) getFragmentManager()
					.findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG));
		}
		return null;
	}

	private void openRegularExpressionAssistant() {
		new RegularExpressionAssistantDialog(getContext(), getFragmentManager()).createAssistant();
	}

	private void showNewUserListDialog(CategoryListItem categoryListItem, List<UserList> projectUserList, List<UserList> spriteUserList,
			FragmentActivity activity, TextInputDialog.Builder builder) {

		AddUserListDialog userListDialog = new AddUserListDialog(builder);
		userListDialog.show(activity.getString(R.string.data_label), activity.getString(R.string.ok), new AddUserListDialog.Callback() {
			@Override
			public void onPositiveButton(DialogInterface dialog, String textInput) {
				UserList userList = new UserList(textInput);
				userListDialog.addUserList(dialog, userList, projectUserList, spriteUserList);
				addResourceToActiveFormulaInFormulaEditor(categoryListItem, userList);
			}

			@Override
			public void onNegativeButton() {
				activity.onBackPressed();
			}
		});
	}

	private void showLegoSensorPortConfigDialog(int itemNameResId, @LegoSensorType final int type) {

		new LegoSensorPortConfigDialog.Builder(getContext(), type, itemNameResId)
				.setPositiveButton(getString(R.string.ok), (dialog, selectedPort, selectedSensor) -> {
					if (type == Constants.NXT) {
						SettingsFragment.setLegoMindstormsNXTSensorMapping(getActivity(),
								(NXTSensor.Sensor) selectedSensor, SettingsFragment.NXT_SENSORS[selectedPort]);
					} else if (type == Constants.EV3) {
						SettingsFragment.setLegoMindstormsEV3SensorMapping(getActivity(),
								(EV3Sensor.Sensor) selectedSensor, SettingsFragment.EV3_SENSORS[selectedPort]);
					}

					FormulaEditorFragment formulaEditor = (FormulaEditorFragment) getFragmentManager()
							.findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG);

					int sensorPortsId = type == Constants.NXT
							? R.array.formula_editor_nxt_ports
							: R.array.formula_editor_ev3_ports;
					TypedArray sensorPorts = getResources().obtainTypedArray(sensorPortsId);
					try {
						int resourceId = sensorPorts.getResourceId(selectedPort, 0);
						if (resourceId != 0) {
							formulaEditor.addResourceToActiveFormula(resourceId);
							formulaEditor.updateButtonsOnKeyboardAndInvalidateOptionsMenu();
						}
					} finally {
						sensorPorts.recycle();
					}
					getActivity().onBackPressed();
				})
				.show();
	}

	private void showSelectSpriteDialog() {
		final Sprite currentSprite = ProjectManager.getInstance().getCurrentSprite();
		List<Sprite> sprites = ProjectManager.getInstance().getCurrentlyEditedScene().getSpriteList();
		final List<Sprite> selectableSprites = new ArrayList<>();

		for (Sprite sprite : sprites) {
			selectableSprites.add(sprite);
		}

		String[] selectableSpriteNames = new String[selectableSprites.size()];
		for (int i = 0; i < selectableSprites.size(); i++) {
			selectableSpriteNames[i] = selectableSprites.get(i).getName();
		}

		new AlertDialog.Builder(getContext())
				.setTitle(R.string.formula_editor_function_collision)
				.setItems(selectableSpriteNames, (dialog, which) -> {
					Sprite selectedSprite = selectableSprites.get(which);

					currentSprite.createCollisionPolygons();
					selectedSprite.createCollisionPolygons();

					((FormulaEditorFragment) getFragmentManager()
							.findFragmentByTag(FORMULA_EDITOR_FRAGMENT_TAG))
							.addCollideFormulaToActiveFormula(selectedSprite.getName());
					getActivity().onBackPressed();
				})
				.show();
	}

    private void initializeAdapter() {
        String argument = getArguments().getString(FRAGMENT_TAG_BUNDLE_ARGUMENT);

        android.util.Log.d("WorkspaceUI", "initializeAdapter called. Argument received: " + argument);

        if (OBJECT_TAG.equals(argument)) {
            allItems = getObjectItems();
        } else if (FUNCTION_TAG.equals(argument) || "functionFragment".equals(argument)) {
            allItems = getFunctionItems();
        } else if (LOGIC_TAG.equals(argument) || "logicFragment".equals(argument)) {
            allItems = getLogicItems();
        } else if (SENSOR_TAG.equals(argument) || "sensorFragment".equals(argument)) {
            allItems = getSensorItems();
        } else {
            android.util.Log.e("WorkspaceUI", "Unknown or null fragmentTag argument: " + argument);
            allItems = new ArrayList<>();
        }

        android.util.Log.d("WorkspaceUI", "Items loaded count: " + allItems.size());

        adapter = new CategoryListRVAdapter(new ArrayList<>(allItems), false);
        adapter.setOnItemClickListener(this);
        recyclerView.setAdapter(adapter);
    }

	private List<CategoryListItem> addHeader(List<CategoryListItem> subCategory, String header) {
		subCategory.get(0).header = header;
		return subCategory;
	}

	private List<CategoryListItem> toCategoryListItems(List<Integer> nameResIds) {
		return toCategoryListItems(nameResIds, null, CategoryListRVAdapter.DEFAULT);
	}

	private List<CategoryListItem> toCategoryListItems(List<Integer> nameResIds, List<Integer> paramResIds) {
		return toCategoryListItems(nameResIds, paramResIds, CategoryListRVAdapter.DEFAULT);
	}

	private List<CategoryListItem> toCategoryListItems(List<Integer> nameResIds, @CategoryListItemType int type) {
		return toCategoryListItems(nameResIds, null, type);
	}

	private List<CategoryListItem> toCategoryListItems(List<Integer> nameResIds, @Nullable List<Integer> paramResIds,
			@CategoryListItemType int type) {
		if (paramResIds != null && paramResIds.size() != nameResIds.size()) {
			throw new IllegalArgumentException("Sizes of paramResIds and nameResIds parameters do not fit");
		}

		List<CategoryListItem> result = new ArrayList<>();
		for (int i = 0; i < nameResIds.size(); i++) {
			String param = "";
			if (paramResIds != null) {
				param = getString(paramResIds.get(i));
			}
			result.add(new CategoryListItem(nameResIds.get(i), getString(nameResIds.get(i)) + param, type));
		}

		return result;
	}

	private List<CategoryListItem> getObjectItems() {
		List<CategoryListItem> result = new ArrayList<>();
		result.addAll(getObjectGeneralPropertiesItems());
		result.addAll(getObjectPhysicalPropertiesItems());

		return result;
	}

	private List<CategoryListItem> getFunctionItems() {
		List<CategoryListItem> result = new ArrayList<>();
		result.addAll(addHeader(toCategoryListItems(MATH_FUNCTIONS, MATH_PARAMS),
				getString(R.string.formula_editor_functions_maths)));
		result.addAll(addHeader(toCategoryListItems(STRING_FUNCTIONS, STRING_PARAMS),
				getString(R.string.formula_editor_functions_strings)));
		result.addAll(addHeader(toCategoryListItems(LIST_FUNCTIONS, LIST_PARAMS),
				getString(R.string.formula_editor_functions_lists)));
        result.addAll(addHeader(toCategoryListItems(TABLE_AND_VARS_FUNCTIONS, TABLE_AND_VARS_PARAMS),
                getString(R.string.tables_and_vars)));
        result.addAll(addHeader(toCategoryListItems(VIEW_FUNCTIONS, VIEW_PARAMS),
                getString(R.string.native_views)));
        result.addAll(addHeader(toCategoryListItems(FILE_FUNCTIONS, FILE_PARAMS),
                getString(R.string.category_file)));
        result.addAll(addHeader(toCategoryListItems(TWOD_FUNCTIONS, TWOD_PARAMS),
                "2D"));
        result.addAll(addHeader(toCategoryListItems(F2D_FUNCTIONS, F2D_PARAMS),
                "Fast 2D"));
		result.addAll(addHeader(toCategoryListItems(THREED_FUNCTIONS, THREED_PARAMS),
				"3D"));
        result.addAll(addHeader(toCategoryListItems(PT_FUNCTIONS, PT_PARAMS),
                "PockeTensor"));
        result.addAll(addHeader(toCategoryListItems(HTTP_FUNCTIONS, HTTP_PARAMS),
                getString(R.string.category_network)));

		List<CustomFormula> customFormulas = CustomFormulaManager.INSTANCE.getFormulas();
		if (!customFormulas.isEmpty()) {
			java.util.Map<String, List<CategoryListItem>> extensionGroups = new java.util.LinkedHashMap<>();

			for (CustomFormula cf : customFormulas) {
				String displayTitle = cf.getDisplayName();
				if (displayTitle == null || displayTitle.isEmpty() || displayTitle.equals(cf.getUniqueName())) {
					if (cf.getDefaultParamValues() != null && !cf.getDefaultParamValues().isEmpty()) {
						displayTitle = cf.getUniqueName() + "('" + String.join("', '", cf.getDefaultParamValues()) + "')";
					} else {
						displayTitle = cf.getUniqueName();
					}
				}

				CategoryListItem item = new CategoryListItem(
						0,
						displayTitle,
						CategoryListRVAdapter.DEFAULT
				);
				item.isCustomFunction = true;
				item.customFunctionName = cf.getUniqueName();

				String groupName = cf.getCategoryName();
				if (groupName == null || groupName.isEmpty()) {
					groupName = getString(R.string.formula_editor_custom_functions_header);
				}

				if (!extensionGroups.containsKey(groupName)) {
					extensionGroups.put(groupName, new ArrayList<>());
				}
				extensionGroups.get(groupName).add(item);
			}

			for (java.util.Map.Entry<String, List<CategoryListItem>> entry : extensionGroups.entrySet()) {
				result.addAll(addHeader(entry.getValue(), entry.getKey()));
			}
		}
		return result;
	}

	private List<CategoryListItem> getLogicItems() {
		List<CategoryListItem> result = new ArrayList<>();
		result.addAll(addHeader(toCategoryListItems(LOGIC_BOOL), getString(R.string.formula_editor_logic_boolean)));
		result.addAll(addHeader(toCategoryListItems(LOGIC_COMPARISION),
				getString(R.string.formula_editor_logic_comparison)));
		return result;
	}

	private List<CategoryListItem> getSensorItems() {
		List<CategoryListItem> result = new ArrayList<>();
		result.addAll(getNxtSensorItems());
		result.addAll(getEv3SensorItems());
		result.addAll(getPhiroSensorItems());
		result.addAll(getArduinoSensorItems());
		result.addAll(getDroneSensorItems());
		result.addAll(getRaspberrySensorItems());
		result.addAll(getNfcItems());
		result.addAll(getCastGamepadSensorItems());
		result.addAll(getSpeechRecognitionItems());
		result.addAll(getFaceSensorItems());
		result.addAll(getPoseSensorItems());
		result.addAll(getTextSensorItems());
		result.addAll(getObjectDetectionSensorItems());
		result.addAll(getDeviceSensorItems());
		result.addAll(getTouchDetectionSensorItems());
		result.addAll(getDateTimeSensorItems());
		return result;
	}

	private List<CategoryListItem> getObjectGeneralPropertiesItems() {
		List<Integer> resIds = new ArrayList<>(OBJECT_GENERAL_PROPERTIES);

		Scene currentScene = ProjectManager.getInstance().getCurrentlyEditedScene();
		Sprite currentSprite = ProjectManager.getInstance().getCurrentSprite();

		if (currentSprite.equals(currentScene.getBackgroundSprite())) {
			resIds.addAll(OBJECT_BACKGROUND);
		} else {
			resIds.addAll(OBJECT_LOOK);
		}
		List<CategoryListItem> result = toCategoryListItems(resIds);
		result.addAll(toCategoryListItems(OBJECT_COLOR_COLLISION.subList(1, 2), OBJECT_COLOR_PARAMS.subList(1, 2)));
		return addHeader(result, getString(R.string.formula_editor_object_look));
	}

	private List<CategoryListItem> getObjectPhysicalPropertiesItems() {
		List<CategoryListItem> result = toCategoryListItems(OBJECT_PHYSICAL_1);
		result.addAll(toCategoryListItems(OBJECT_PHYSICAL_COLLISION, CategoryListRVAdapter.COLLISION));
		result.addAll(toCategoryListItems(OBJECT_PHYSICAL_2));
		result.addAll(toCategoryListItems(OBJECT_COLOR_COLLISION, OBJECT_COLOR_PARAMS));
		return addHeader(result, getString(R.string.formula_editor_object_movement));
	}

	private List<CategoryListItem> getNxtSensorItems() {
		return SettingsFragment.isMindstormsNXTSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_NXT, CategoryListRVAdapter.NXT), getString(R.string.formula_editor_device_lego_nxt))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getEv3SensorItems() {
		return SettingsFragment.isMindstormsEV3SharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_EV3, CategoryListRVAdapter.EV3), getString(R.string.formula_editor_device_lego_ev3))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getPhiroSensorItems() {
		return SettingsFragment.isPhiroSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_PHIRO), getString(R.string.formula_editor_device_phiro))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getArduinoSensorItems() {
		return SettingsFragment.isArduinoSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_ARDUINO, SENSORS_ARDUINO_PARAMS), getString(R.string.formula_editor_device_arduino))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getDroneSensorItems() {
		return SettingsFragment.isDroneSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_DRONE), getString(R.string.formula_editor_device_drone))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getRaspberrySensorItems() {
		return RaspberryPiSettingsFragment.isRaspiSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_RASPBERRY, SENSORS_RASPBERRY_PARAMS), getString(R.string.formula_editor_device_raspberry))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getNfcItems() {
		return SettingsFragment.isNfcSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_NFC), getString(R.string.formula_editor_device_nfc))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getCastGamepadSensorItems() {
		return ProjectManager.getInstance().getCurrentProject().isCastProject()
				? addHeader(toCategoryListItems(SENSORS_CAST_GAMEPAD), getString(R.string.formula_editor_device_cast))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getDeviceSensorItems() {
		List<CategoryListItem> deviceSensorItems = new ArrayList<>(toCategoryListItems(SENSORS_DEFAULT));
		SensorHandler sensorHandler = SensorHandler.getInstance(getActivity());
		deviceSensorItems.addAll(toCategoryListItems(SENSORS_COLOR_AT_XY, SENSORS_COLOR_AT_XY_PARAMS));
		deviceSensorItems.addAll(toCategoryListItems(SENSORS_COLOR_EQUALS_COLOR,
				SENSORS_COLOR_EQUALS_COLOR_PARAMS));
		deviceSensorItems.addAll(sensorHandler.accelerationAvailable() ? toCategoryListItems(SENSORS_ACCELERATION)
				: Collections.emptyList());
		deviceSensorItems.addAll(sensorHandler.inclinationAvailable() ? toCategoryListItems(SENSORS_INCLINATION)
				: Collections.emptyList());
		deviceSensorItems.addAll(sensorHandler.compassAvailable() ? toCategoryListItems(SENSORS_COMPASS)
				: Collections.emptyList());
		deviceSensorItems.addAll(toCategoryListItems(SENSORS_GPS));
		deviceSensorItems.addAll(toCategoryListItems(SENSOR_USER_LANGUAGE));

		return addHeader(deviceSensorItems, getString(R.string.formula_editor_device_sensors));
	}

	private List<CategoryListItem> getTouchDetectionSensorItems() {
		return addHeader(toCategoryListItems(SENSORS_TOUCH, SENSORS_TOUCH_PARAMS), getString(R.string.formula_editor_device_touch_detection));
	}

	private List<CategoryListItem> getDateTimeSensorItems() {
		return addHeader(toCategoryListItems(SENSORS_DATE_TIME), getString(R.string.formula_editor_device_date_and_time));
	}

	private List<CategoryListItem> getSpeechRecognitionItems() {
		return SettingsFragment.isAISpeechRecognitionSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_SPEECH_RECOGNITION), getString(R.string.formula_editor_speech_recognition))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getFaceSensorItems() {
		return SettingsFragment.isAIFaceDetectionSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_FACE_DETECTION, SENSORS_FACE_DETECTION_PARAMS),
				getString(R.string.formula_editor_device_face_detection))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getPoseSensorItems() {
		MobileServiceAvailability mobileServiceAvailability = get(MobileServiceAvailability.class);
		boolean isHMSAvailable =
				mobileServiceAvailability.isHmsAvailable(getActivity().getApplicationContext());
		boolean isPoseDetectionEnabled =
				SettingsFragment.isAIPoseDetectionSharedPreferenceEnabled(getActivity().getApplicationContext());
		if (isPoseDetectionEnabled && isHMSAvailable) {
			return addHeader(toCategoryListItems(SENSORS_POSE_DETECTION_HUAWEI,
					SENSORS_POSE_DETECTION_PARAMS_HUAWEI),
					getString(R.string.formula_editor_device_pose_detection));
		} else if (isPoseDetectionEnabled) {
			return addHeader(toCategoryListItems(SENSORS_POSE_DETECTION,
					SENSORS_POSE_DETECTION_PARAMS),
					getString(R.string.formula_editor_device_pose_detection));
		} else {
			return Collections.emptyList();
		}
	}

	private List<CategoryListItem> getTextSensorItems() {
		return SettingsFragment.isAITextRecognitionSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_TEXT_RECOGNITION, SENSORS_TEXT_RECOGNITION_PARAMS),
				getString(R.string.formula_editor_device_text_recognition))
				: Collections.emptyList();
	}

	private List<CategoryListItem> getObjectDetectionSensorItems() {
		return SettingsFragment.isAIObjectDetectionSharedPreferenceEnabled(getActivity().getApplicationContext())
				? addHeader(toCategoryListItems(SENSORS_OBJECT_DETECTION),
				getString(R.string.formula_editor_device_object_recognition))
				: Collections.emptyList();
	}

    private int getLevenshteinDistance(String s1, String s2) {
        int len1 = s1.length();
        int len2 = s2.length();
        int[] dp0 = new int[len2 + 1];
        int[] dp1 = new int[len2 + 1];
        for (int j = 0; j <= len2; j++) dp0[j] = j;
        for (int i = 1; i <= len1; i++) {
            dp1[0] = i;
            for (int j = 1; j <= len2; j++) {
                int cost = (s1.charAt(i - 1) == s2.charAt(j - 1)) ? 0 : 1;
                dp1[j] = Math.min(Math.min(dp1[j - 1] + 1, dp0[j] + 1), dp0[j - 1] + cost);
            }
            System.arraycopy(dp1, 0, dp0, 0, dp0.length);
        }
        return dp0[len2];
    }

    private static class SearchResult implements Comparable<SearchResult> {
        CategoryListItem item;
        int score;

        SearchResult(CategoryListItem item, int score) {
            this.item = item;
            this.score = score;
        }

        @Override
        public int compareTo(SearchResult other) {
            return Integer.compare(this.score, other.score);
        }
    }

    private int calculateRelevanceScore(String text, String query) {
        if (text == null || query == null) {
            return Integer.MAX_VALUE;
        }

        String nText = text.toLowerCase(Locale.getDefault()).replace('_', ' ').replace('-', ' ').trim();
        String nQuery = query.toLowerCase(Locale.getDefault()).replace('_', ' ').replace('-', ' ').trim();

        if (nQuery.isEmpty()) {
            return Integer.MAX_VALUE;
        }

        if (nText.equals(nQuery)) {
            return 0;
        }

        if (nText.startsWith(nQuery)) {
            return 1;
        }

        if (nText.contains(nQuery)) {
            return 2;
        }

        String[] queryWords = nQuery.split("\\s+");
        String[] textWords = nText.split("\\s+");

        int matchedWords = 0;
        int totalLevenshtein = 0;
        boolean allWordsMatchPrefix = true;
        boolean allWordsMatchStem = true;

        for (String qWord : queryWords) {
            boolean wordMatched = false;
            boolean prefixMatched = false;
            boolean stemMatched = false;

            String stem = qWord;
            if (qWord.length() > 4) {
                stem = qWord.substring(0, 4);
            }

            for (String tWord : textWords) {
                if (tWord.equals(qWord) || tWord.startsWith(qWord)) {
                    wordMatched = true;
                    prefixMatched = true;
                    break;
                }

                if (tWord.contains(stem)) {
                    wordMatched = true;
                    stemMatched = true;
                    break;
                }

                if (qWord.length() >= 3) {
                    int maxDistance = qWord.length() >= 5 ? 2 : 1;
                    if (Math.abs(tWord.length() - qWord.length()) <= maxDistance) {
                        int distance = getLevenshteinDistance(qWord, tWord);
                        if (distance <= maxDistance) {
                            wordMatched = true;
                            totalLevenshtein += distance;
                            break;
                        }
                    }
                }
            }

            if (wordMatched) {
                matchedWords++;
                if (!prefixMatched) allWordsMatchPrefix = false;
                if (!stemMatched && !prefixMatched) allWordsMatchStem = false;
            } else {
                allWordsMatchPrefix = false;
                allWordsMatchStem = false;
            }
        }

        if (matchedWords == queryWords.length) {
            if (allWordsMatchPrefix) {
                return 3;
            }
            if (allWordsMatchStem) {
                return 4;
            }
            return 5 + totalLevenshtein;
        }

        return Integer.MAX_VALUE;
    }

    private void filterList(String query) {
        if (query == null || query.trim().isEmpty()) {
            adapter = new CategoryListRVAdapter(new ArrayList<>(allItems), false);
            adapter.setOnItemClickListener(this);
            recyclerView.setAdapter(adapter);
            return;
        }

        List<SearchResult> searchResults = new ArrayList<>();
        List<CategoryListItem> globalItems = getAllPossibleItems();

        for (CategoryListItem item : globalItems) {
            String itemText = item.text != null ? item.text : "";
            int score = calculateRelevanceScore(itemText, query);

            if (score != Integer.MAX_VALUE) {
                searchResults.add(new SearchResult(item, score));
            }
        }

        Collections.sort(searchResults);

        List<CategoryListItem> matchedItems = new ArrayList<>();
        for (SearchResult result : searchResults) {
            CategoryListItem item = result.item;
            CategoryListItem clonedItem = new CategoryListItem(item.nameResId, item.text, item.type);
            clonedItem.isCustomFunction = item.isCustomFunction;
            clonedItem.customFunctionName = item.customFunctionName;
            clonedItem.header = null;
            matchedItems.add(clonedItem);
        }

        java.util.Map<String, List<CategoryListItem>> grouped = new java.util.LinkedHashMap<>();
        for (CategoryListItem item : matchedItems) {
            String groupHeader = getItemHeaderString(item);
            if (!grouped.containsKey(groupHeader)) {
                grouped.put(groupHeader, new ArrayList<>());
            }
            grouped.get(groupHeader).add(item);
        }

        List<CategoryListItem> finalFilteredList = new ArrayList<>();
        for (java.util.Map.Entry<String, List<CategoryListItem>> entry : grouped.entrySet()) {
            List<CategoryListItem> groupItems = entry.getValue();
            if (!groupItems.isEmpty()) {
                groupItems.get(0).header = entry.getKey();
                finalFilteredList.addAll(groupItems);
            }
        }

        adapter = new CategoryListRVAdapter(finalFilteredList, true);
        adapter.setOnItemClickListener(this);
        recyclerView.setAdapter(adapter);
    }

    private List<CategoryListItem> getAllPossibleItems() {
        List<CategoryListItem> masterList = new ArrayList<>();
        masterList.addAll(getObjectItems());
        masterList.addAll(getFunctionItems());
        masterList.addAll(getLogicItems());
        masterList.addAll(getSensorItems());
        return masterList;
    }

    private String getItemHeaderString(CategoryListItem item) {
		if (item.isCustomFunction && item.customFunctionName != null) {
			CustomFormula cf = CustomFormulaManager.INSTANCE.getFormulaByUniqueName(item.customFunctionName);
			if (cf != null && cf.getCategoryName() != null && !cf.getCategoryName().isEmpty()) {
				return cf.getCategoryName();
			}
			return getString(R.string.formula_editor_custom_functions_header);
		}
        int id = item.nameResId;
        if (MATH_FUNCTIONS.contains(id)) return getString(R.string.formula_editor_functions_maths);
        if (STRING_FUNCTIONS.contains(id)) return getString(R.string.formula_editor_functions_strings);
        if (LIST_FUNCTIONS.contains(id)) return getString(R.string.formula_editor_functions_lists);
        if (F2D_FUNCTIONS.contains(id)) return "Fast 2D";
        if (THREED_FUNCTIONS.contains(id)) return "3D";
        if (PT_FUNCTIONS.contains(id)) return "PockeTensor";
        if (TWOD_FUNCTIONS.contains(id)) return "2D";
        if (FILE_FUNCTIONS.contains(id)) return getString(R.string.category_file);
        if (VIEW_FUNCTIONS.contains(id)) return getString(R.string.native_views);
        if (TABLE_AND_VARS_FUNCTIONS.contains(id)) return getString(R.string.tables_and_vars);
        if (HTTP_FUNCTIONS.contains(id)) return getString(R.string.category_network);
        if (LOGIC_BOOL.contains(id)) return getString(R.string.formula_editor_logic_boolean);
        if (LOGIC_COMPARISION.contains(id)) return getString(R.string.formula_editor_logic_comparison);

        if (OBJECT_GENERAL_PROPERTIES.contains(id) || OBJECT_BACKGROUND.contains(id) || OBJECT_LOOK.contains(id)) {
            return getString(R.string.formula_editor_object_look);
        }
        if (OBJECT_PHYSICAL_1.contains(id) || OBJECT_PHYSICAL_2.contains(id) || OBJECT_PHYSICAL_COLLISION.contains(id) || OBJECT_COLOR_COLLISION.contains(id)) {
            return getString(R.string.formula_editor_object_movement);
        }

        if (SENSORS_NXT.contains(id)) return getString(R.string.formula_editor_device_lego_nxt);
        if (SENSORS_EV3.contains(id)) return getString(R.string.formula_editor_device_lego_ev3);
        if (SENSORS_PHIRO.contains(id)) return getString(R.string.formula_editor_device_phiro);
        if (SENSORS_ARDUINO.contains(id)) return getString(R.string.formula_editor_device_arduino);
        if (SENSORS_DRONE.contains(id)) return getString(R.string.formula_editor_device_drone);
        if (SENSORS_RASPBERRY.contains(id)) return getString(R.string.formula_editor_device_raspberry);
        if (SENSORS_NFC.contains(id)) return getString(R.string.formula_editor_device_nfc);
        if (SENSORS_CAST_GAMEPAD.contains(id)) return getString(R.string.formula_editor_device_cast);
        if (SENSORS_TOUCH.contains(id)) return getString(R.string.formula_editor_device_touch_detection);
        if (SENSORS_DATE_TIME.contains(id)) return getString(R.string.formula_editor_device_date_and_time);
        if (SENSORS_SPEECH_RECOGNITION.contains(id)) return getString(R.string.formula_editor_speech_recognition);
        if (SENSORS_FACE_DETECTION.contains(id)) return getString(R.string.formula_editor_device_face_detection);

        if (SENSORS_POSE_DETECTION.contains(id) || SENSORS_POSE_DETECTION_HUAWEI.contains(id)) {
            return getString(R.string.formula_editor_device_pose_detection);
        }
        if (SENSORS_TEXT_RECOGNITION.contains(id)) return getString(R.string.formula_editor_device_text_recognition);
        if (SENSORS_OBJECT_DETECTION.contains(id)) return getString(R.string.formula_editor_device_object_recognition);

        if (SENSORS_DEFAULT.contains(id) || SENSORS_COLOR_AT_XY.contains(id) || SENSORS_COLOR_EQUALS_COLOR.contains(id) ||
                SENSORS_ACCELERATION.contains(id) || SENSORS_INCLINATION.contains(id) || SENSORS_COMPASS.contains(id) ||
                SENSORS_GPS.contains(id) || SENSOR_USER_LANGUAGE.contains(id)) {
            return getString(R.string.formula_editor_device_sensors);
        }
        return "Other";
    }
}
