/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2024 The Catrobat Team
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
package org.catrobat.catroid.io;

import android.content.Context;
import android.util.Log;

import com.google.common.base.Charsets;
import com.google.common.io.Files;
import com.thoughtworks.xstream.XStream;
import com.thoughtworks.xstream.converters.reflection.FieldDictionary;
import com.thoughtworks.xstream.converters.reflection.PureJavaReflectionProvider;

import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.common.NfcTagData;
import org.catrobat.catroid.common.ProjectData;
import org.catrobat.catroid.common.SoundInfo;
import org.catrobat.catroid.content.BroadcastScript;
import org.catrobat.catroid.content.BroadcastWithParamsReceiverScript;
import org.catrobat.catroid.content.EmptyScript;
import org.catrobat.catroid.content.GroupItemSprite;
import org.catrobat.catroid.content.GroupSprite;
import org.catrobat.catroid.content.LegoEV3Setting;
import org.catrobat.catroid.content.LegoNXTSetting;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.RaspiInterruptScript;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Script;
import org.catrobat.catroid.content.Setting;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.UserDefinedScript;
import org.catrobat.catroid.content.WhenAppMinimizedScript;
import org.catrobat.catroid.content.WhenAppRestoredScript;
import org.catrobat.catroid.content.WhenBackgroundChangesScript;
import org.catrobat.catroid.content.WhenBounceOffScript;
import org.catrobat.catroid.content.WhenClonedScript;
import org.catrobat.catroid.content.WhenClonedWithNameScript;
import org.catrobat.catroid.content.WhenConditionScript;
import org.catrobat.catroid.content.WhenFingerMovedOnScreenScript;
import org.catrobat.catroid.content.WhenFingerMovedOverSpriteScript;
import org.catrobat.catroid.content.WhenGamepadButtonScript;
import org.catrobat.catroid.content.WhenMqttMessageScript;
import org.catrobat.catroid.content.WhenNfcScript;
import org.catrobat.catroid.content.WhenNotificationActionTriggeredScript;
import org.catrobat.catroid.content.WhenNotificationClickedScript;
import org.catrobat.catroid.content.WhenScript;
import org.catrobat.catroid.content.WhenSpriteReleasedScript;
import org.catrobat.catroid.content.WhenTouchDownScript;
import org.catrobat.catroid.content.WhenWindowResizedScript;
import org.catrobat.catroid.content.XmlHeader;
import org.catrobat.catroid.content.actions.AskGPTAction;
import org.catrobat.catroid.content.actions.ShowTextFontAction;
import org.catrobat.catroid.content.backwardcompatibility.LegacyDataContainer;
import org.catrobat.catroid.content.backwardcompatibility.LegacyProjectWithoutScenes;
import org.catrobat.catroid.content.backwardcompatibility.ProjectMetaDataParser;
import org.catrobat.catroid.content.backwardcompatibility.ProjectUntilLanguageVersion0999;
import org.catrobat.catroid.content.backwardcompatibility.SceneUntilLanguageVersion0999;
import org.catrobat.catroid.content.bricks.*;
import org.catrobat.catroid.exceptions.LoadingProjectException;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.formulaeditor.UserVariable;
import org.catrobat.catroid.userbrick.UserDefinedBrickData;
import org.catrobat.catroid.userbrick.UserDefinedBrickInput;
import org.catrobat.catroid.userbrick.UserDefinedBrickLabel;
import org.catrobat.catroid.utils.StringFinder;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Iterator;
import java.util.Objects;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.annotation.VisibleForTesting;

import static org.catrobat.catroid.common.Constants.CODE_XML_FILE_NAME;
import static org.catrobat.catroid.common.Constants.IMAGE_DIRECTORY_NAME;
import static org.catrobat.catroid.common.Constants.SOUND_DIRECTORY_NAME;
import static org.catrobat.catroid.common.Constants.TMP_CODE_XML_FILE_NAME;
import static org.catrobat.catroid.common.FlavoredConstants.DEFAULT_ROOT_DIRECTORY;

public final class XstreamSerializer {
    public interface XStreamSetupListener {
        void onSetup(com.thoughtworks.xstream.XStream xstream);
    }
    public static final java.util.List<XStreamSetupListener> pluginListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

	private static XstreamSerializer instance;
	private static final String TAG = XstreamSerializer.class.getSimpleName();
	private static final String XML_HEADER = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\" ?>\n";
	private static final String PROGRAM_NAME_START_TAG = "<programName>";
	private static final String PROGRAM_NAME_END_TAG = "</programName>";

	private BackwardCompatibleCatrobatLanguageXStream xstream;
	private Lock loadSaveLock = new ReentrantLock();

	private XstreamSerializer() {
		prepareXstream(Project.class, Scene.class);
	}

	public static XstreamSerializer getInstance() {
		if (instance == null) {
			instance = new XstreamSerializer();
		}
		return instance;
	}

	private void prepareXstream(Class projectClass, Class sceneClass) {
		xstream = new BackwardCompatibleCatrobatLanguageXStream(
				new PureJavaReflectionProvider(new FieldDictionary(new CatroidFieldKeySorter())));

        if (org.catrobat.catroid.CatroidApplication.globalPluginClassLoader != null) {
            xstream.setClassLoader(org.catrobat.catroid.CatroidApplication.globalPluginClassLoader);
        }

		//xstream.registerConverter(new FormulaListConverter());

		xstream.allowTypesByWildcard(new String[] {"org.catrobat.catroid.**"});

		xstream.processAnnotations(projectClass);
		xstream.processAnnotations(sceneClass);

		xstream.processAnnotations(Sprite.class);
		xstream.processAnnotations(XmlHeader.class);
		xstream.processAnnotations(Setting.class);
		xstream.processAnnotations(UserVariableBrickWithFormula.class);
		xstream.processAnnotations(UserListBrick.class);
		xstream.processAnnotations(CustomBrick.class);
		xstream.processAnnotations(UserDefinedBrickData.class);
		xstream.processAnnotations(UserDefinedBrickInput.class);
		xstream.processAnnotations(UserDefinedBrickLabel.class);

		xstream.registerConverter(new XStreamConcurrentFormulaHashMapConverter());
		xstream.registerConverter(new XStreamUserDataHashMapConverter());
		xstream.registerConverter(new XStreamUserVariableConverter(xstream.getMapper(), xstream.getReflectionProvider(),
				xstream.getClassLoaderReference()));
		xstream.registerConverter(new XStreamFormulaElementConverter(xstream.getMapper(), xstream.getReflectionProvider()));

		xstream.registerConverter(new XStreamBrickConverter(xstream.getMapper(), xstream.getReflectionProvider()));
		xstream.registerConverter(new XStreamScriptConverter(xstream.getMapper(), xstream.getReflectionProvider()));
		xstream.registerConverter(new XStreamSpriteConverter(xstream.getMapper(), xstream.getReflectionProvider()));
		xstream.registerConverter(new XStreamSettingConverter(xstream.getMapper(), xstream.getReflectionProvider()));

		xstream.omitField(sceneClass, "originalWidth");
		xstream.omitField(sceneClass, "originalHeight");

		xstream.omitField(Sprite.class, "userBricks");

		xstream.omitField(LegacyDataContainer.class, "userBrickVariableList");

		xstream.omitField(CameraBrick.class, "spinnerValues");
		xstream.omitField(ChooseCameraBrick.class, "spinnerValues");
		xstream.omitField(FlashBrick.class, "spinnerValues");

		xstream.omitField(SetNfcTagBrick.class, "nfcTagNdefDefaultType");

		xstream.omitField(SpeakAndWaitBrick.class, "speechFile");
		xstream.omitField(SpeakAndWaitBrick.class, "duration");

		xstream.omitField(StopScriptBrick.class, "spinnerValue");

		xstream.omitField(ShowTextBrick.class, "userVariableName");
		xstream.omitField(HideTextBrick.class, "userVariableName");
		xstream.omitField(HideTextBrick.class, "formulaList");
		xstream.omitField(HideTextBrick.class, "userDataList");

		xstream.omitField(SayBubbleBrick.class, "type");
		xstream.omitField(SayBubbleBrick.class, "type");

		xstream.omitField(ThinkBubbleBrick.class, "type");
		xstream.omitField(ThinkForBubbleBrick.class, "type");

		xstream.omitField(StartScript.class, "isUserScript");
		xstream.omitField(WhenScript.class, "action");

		xstream.omitField(RaspiInterruptScript.class, "receivedMessage");

		xstream.omitField(FadeParticleEffectBrick.class, "formulaList");
		xstream.omitField(ParticleEffectAdditivityBrick.class, "formulaList");
		xstream.omitField(SetParticleColorBrick.class, "formulaList");

		xstream.omitField(NoneBrick.class, "formulaList");

		xstream.alias("look", LookData.class);
		xstream.alias("sound", SoundInfo.class);
		xstream.alias("nfcTag", NfcTagData.class);
		xstream.alias("userVariable", UserVariable.class);
		xstream.alias("userList", UserList.class);

		xstream.alias("script", Script.class);
		xstream.alias("object", Sprite.class);
		xstream.alias("object", GroupSprite.class);
		xstream.alias("object", GroupItemSprite.class);

		xstream.alias("script", StartScript.class);
		xstream.alias("script", WhenClonedScript.class);
		xstream.alias("script", WhenScript.class);
		xstream.alias("script", WhenConditionScript.class);
		xstream.alias("script", WhenNfcScript.class);
		xstream.alias("script", BroadcastScript.class);
		xstream.alias("script", RaspiInterruptScript.class);
		xstream.alias("script", WhenTouchDownScript.class);
		xstream.alias("script", WhenBackgroundChangesScript.class);
		xstream.alias("script", UserDefinedScript.class);
		xstream.alias("script", EmptyScript.class);

		xstream.alias("brick", AddItemToUserListBrick.class);
		xstream.alias("brick", PostWebRequestBrick.class);
		xstream.alias("brick", SetGeminiKeyBrick.class);
		xstream.alias("brick", AskGeminiBrick.class);
		xstream.alias("brick", AskGemini2Brick.class);
		xstream.alias("brick", CustomBrick.class);
		xstream.alias("brick", SetPhysicsStateBrick.class);
        xstream.alias("brick", CameraTrackingBrick.class);
		xstream.alias("brick", SetActiveBrick.class);
		xstream.alias("brick", SetSpotLightBrick.class);
		xstream.alias("brick", RemovePbrLightBrick.class);
		xstream.alias("brick", SetDirectionalLight2Brick.class);
		xstream.alias("brick", EnablePbrRenderBrick.class);
		xstream.alias("brick", PlayAnimationBrick.class);
		xstream.alias("brick", StopAnimationBrick.class);
		xstream.alias("brick", SetAnisotropicFilterBrick.class);
		xstream.alias("brick", SetPointLightBrick.class);
		xstream.alias("brick", SetDnsBrick.class);
		xstream.alias("brick", SetDirectionalLightBrick.class);
		xstream.alias("brick", Set3dVelocityBrick.class);
		xstream.alias("brick", ChooseFileBrick.class);
		xstream.alias("brick", SaveToInternalStorageBrick.class);
		xstream.alias("brick", LoadFromInternalStorageBrick.class);
		xstream.alias("brick", NativeLayerBrick.class);
		xstream.alias("brick", SetWebBrick.class);
		xstream.alias("brick", EvalWebBrick.class);
		xstream.alias("brick", CreateSphereBrick.class);
        xstream.alias("brick", ZipProjectFilesBrick.class);
        xstream.alias("brick", UnzipProjectFilesBrick.class);
        xstream.alias("brick", HttpCreateBrick.class);
        xstream.alias("brick", HttpConfigBrick.class);
        xstream.alias("brick", HttpBodyBrick.class);
        xstream.alias("brick", HttpAttachFileBrick.class);
        xstream.alias("brick", HttpSendBrick.class);
        xstream.alias("brick", HttpSaveFileBrick.class);
        xstream.alias("brick", VoxelBuildBrick.class);
        xstream.alias("brick", VoxelDeleteBrick.class);
        xstream.alias("brick", VoxelLoadStringBrick.class);
        xstream.alias("brick", VoxelCreateWorldBrick.class);
        xstream.alias("brick", VoxelSetTransparentBrick.class);
        xstream.alias("brick", VoxelSetBlockBrick.class);
        xstream.alias("brick", VoxelConfigBrick.class);
		xstream.alias("brick", Set3dPositionBrick.class);
        xstream.alias("brick", ThreedCreateFixedConstraintBrick.class);
        xstream.alias("brick", ThreedAlignNormalBrick.class);
        xstream.alias("brick", ThreedCreateCylinderBrick.class);
        xstream.alias("brick", ThreedAttachObjectToBoneBrick.class);
        xstream.alias("brick", ThreedBindBoneToObjectBrick.class);
        xstream.alias("brick", GenerateKeyBrick.class);
        xstream.alias("brick", SignApkBrick.class);
        xstream.alias("brick", UpdateManifestBrick.class);
        xstream.alias("brick", ExtractFileBrick.class);
        xstream.alias("brick", AddFileToApkBrick.class);
        xstream.alias("brick", DeleteFromApkBrick.class);
        xstream.alias("brick", KeyframeAnimationBrick.class);
        xstream.alias("brick", SetSpawnInvisibleBrick.class);
        xstream.alias("brick", SetShadowsBrick.class);
        xstream.alias("brick", SetRotationLockBrick.class);
		xstream.alias("brick", SetCameraPosition2Brick.class);
		xstream.alias("brick", SetCameraRotation2Brick.class);
		xstream.alias("brick", SetCameraZoomBrick.class);
		xstream.alias("brick", PinToCameraBrick.class);
		xstream.alias("brick", UnpinFromCameraBrick.class);
		xstream.alias("brick", ReturnToPreviousProjectBrick.class);
		xstream.alias("brick", LaunchProjectBrick.class);
		xstream.alias("brick", AsyncRepeatBrick.class);
        xstream.alias("brick", InstantBrick.class);
        xstream.alias("brick", SpawnThreadBrick.class);
        xstream.alias("brick", WaitThreadBrick.class);
        xstream.alias("brick", StopThreadBrick.class);
		xstream.alias("brick", IntervalRepeatBrick.class);
        xstream.alias("brick", RunAsSpriteBrick.class);
		xstream.alias("brick", SetViewPositionBrick.class);
		xstream.alias("brick", TryCatchFinallyBrick.class);
		xstream.alias("brick", LoadSceneBrick.class);
		xstream.alias("brick", SetSkyboxBrick.class);
		xstream.alias("brick", SetCameraRangeBrick.class);
		xstream.alias("brick", SetBackgroundLightBrick.class);
		xstream.alias("brick", SetCCDBrick.class);
		xstream.alias("brick", CreateParticlesBrick.class);
		xstream.alias("brick", DeleteParticlesBrick.class);
		xstream.alias("brick", SetPostProcessingBrick.class);
        xstream.alias("brick", SetPostProcessingNewBrick.class);
        xstream.alias("brick", SetShadowQualityBrick.class);
		xstream.alias("brick", LoadSceneAdditiveBrick.class);
		xstream.alias("brick", Set3DSoundPositionBrick.class);
		xstream.alias("brick", PrepareMusicAs3DSoundBrick.class);
		xstream.alias("brick", StopSoundBrick2.class);
        xstream.alias("brick", Set3DSoundMaxDistanceBrick.class);
		xstream.alias("brick", PrepareSoundBrick2.class);
		xstream.alias("brick", SetGlobalSoundVolumeBrick.class);
		xstream.alias("brick", PlaySoundAtPositionBrick.class);
		xstream.alias("brick", SetMaterialBrick.class);
        xstream.alias("brick", SetFpsBrick.class);
        xstream.alias("brick", SetRenderResolutionBrick.class);
        xstream.alias("brick", ApplyShaderToImageBrick.class);
		xstream.alias("brick", CloneObjectBrick.class);
		xstream.alias("brick", RemoveParentBrick.class);
		xstream.alias("brick", SetParentBrick.class);
		xstream.alias("brick", CreatePointJointBrick.class);
		xstream.alias("brick", RemoveJointBrick.class);
		xstream.alias("brick", SetShaderUniformFloatBrick.class);
		xstream.alias("brick", SetShaderUniformVec3Brick.class);
		xstream.alias("brick", SetShaderCodeBrick.class);
        xstream.alias("brick", SetScreenShaderBrick.class);
        xstream.alias("brick", SetObjectShaderBrick.class);
        xstream.alias("brick", SetObjectShaderUniformBrick.class);
        xstream.alias("brick", RemoveObjectsByPrefixBrick.class);
		xstream.alias("brick", UploadFileBrick.class);
		xstream.alias("brick", SetFogBrick.class);
		xstream.alias("brick", CastRayBrick.class);
		xstream.alias("brick", SetSkyColorBrick.class);
		xstream.alias("brick", SetAmbientLightBrick.class);
		xstream.alias("brick", CreateFloatBrick.class);
		xstream.alias("brick", TableToFloatBrick.class);
		xstream.alias("brick", Create3dObjectBrick.class);
		xstream.alias("brick", CopyProjectFileBrick.class);
		xstream.alias("brick", SetSoundVolumeBrick.class);
		xstream.alias("brick", RunPythonScriptBrick.class);
		xstream.alias("brick", AttachSOBrick.class);
        xstream.alias("brick", RunChip8Brick.class);
        xstream.alias("brick", SetAIBrick.class);
        xstream.alias("brick", Fast2DSetRotationBrick.class);
        xstream.alias("brick", Fast2DSetScaleBrick.class);
        xstream.alias("brick", Fast2DSetTextureBrick.class);
        xstream.alias("brick", Fast2DSetZIndexBrick.class);
        xstream.alias("brick", Fast2DDeleteBrick.class);
        xstream.alias("brick", Fast2DCreateBrick.class);
        xstream.alias("Fast2DSetGravityBrick", Fast2DSetGravityBrick.class);
        xstream.alias("brick", Fast2DSetCollisionFilterBrick.class);
        xstream.alias("brick", Fast2DSetVelocityBrick.class);
        xstream.alias("brick", Fast2DMakePhysicsBrick.class);
        xstream.alias("brick", Fast2DSetAngularVelocityBrick.class);
        xstream.alias("brick", Fast2DApplyForceBrick.class);
        xstream.alias("brick", Fast2DApplyImpulseBrick.class);
        xstream.alias("brick", Fast2DSetPhysicsVelocityBrick.class);
        xstream.alias("brick", Fast2DSetPositionBrick.class);
        xstream.alias("brick", Fast2DSetColorBrick.class);
        xstream.alias("brick", Fast2DSetCameraBrick.class);
        xstream.alias("brick", CreateBufferBrick.class);
        xstream.alias("brick", AddTextToBufferBrick.class);
        xstream.alias("brick", SetBufferModeBrick.class);
        xstream.alias("brick", SetBufferShaderBrick.class);
        xstream.alias("brick", SetBufferShaderUniformBrick.class);
        xstream.alias("brick", SetBufferCamera3DBrick.class);
        xstream.alias("brick", SetMainRenderLoopsBrick.class);
        xstream.alias("brick", SetBufferEffectsBrick.class);
        xstream.alias("brick", SaveBufferBrick.class);
        xstream.alias("brick", SetBufferAutoUpdateBrick.class);
        xstream.alias("brick", RemoveFromBufferBrick.class);
        xstream.alias("brick", AddToBufferBrick.class);
        xstream.alias("brick", SetBufferCameraBrick.class);
        xstream.alias("brick", ApplyBufferLookBrick.class);
        xstream.alias("brick", SetBufferOnlyBrick.class);
        xstream.alias("brick", SetHingeMotorBrick.class);
        xstream.alias("brick", AddHingeBrick.class);
        xstream.alias("brick", BakeByPrefixBrick.class);
        xstream.alias("brick", AttachRaySensorBrick.class);
        xstream.alias("brick", AttachToCameraBrick.class);
        xstream.alias("brick", PromoteLightBrick.class);
        xstream.alias("brick", DetachFromCameraBrick.class);
        xstream.alias("brick", SetMaxPointLightsBrick.class);
        xstream.alias("brick", SetParticleEmissionBrick.class);
        xstream.alias("brick", SetAnimationSpeedBrick.class);
        xstream.alias("brick", SetTextureTilingBrick.class);
        xstream.alias("brick", SetSoundInstancePitchBrick.class);
        xstream.alias("brick", SetEmissiveBrick.class);
        xstream.alias("brick", SetSoundInstanceVolumeBrick.class);
        xstream.alias("brick", RotateCameraByBrick.class);
        xstream.alias("brick", CameraTouchControlBrick.class);
        xstream.alias("brick", CameraSettingsBrick.class);
		xstream.alias("brick", ToggleDisplayBrick.class);
		xstream.alias("brick", StopVMBrick.class);
		xstream.alias("brick", MouseEventBrick.class);
		xstream.alias("brick", VmRelativeMouseMoveBrick.class);
		xstream.alias("brick", VmSetMonitorSizeBrick.class);
		xstream.alias("brick", KeyEventBrick.class);
		xstream.alias("brick", BindVmOutputBrick.class);
		xstream.alias("brick", SendVmInputBrick.class);
		xstream.alias("brick", RunVMBrick.class);
		xstream.alias("brick", RunVm2Brick.class);
		xstream.alias("brick", CreateDiskBrick.class);
		xstream.alias("brick", CreateGLViewBrick.class);
		xstream.alias("brick", RunShellBrick.class);
		xstream.alias("brick", ExportProjectFileBrick.class);
		xstream.alias("brick", LoadNativeModuleBrick.class);
		xstream.alias("brick", LoadPythonLibraryBrick.class);
		xstream.alias("brick", LoadPythonLibraryBrick.class);
		xstream.alias("brick", ClearPythonEnvironmentBrick.class);
		xstream.alias("brick", Remove3dObjectBrick.class);
		xstream.alias("brick", SetCameraPositionBrick.class);
		xstream.alias("brick", CameraLookAtBrick.class);
		xstream.alias("brick", Set3dFrictionBrick.class);
		xstream.alias("brick", SetRestitutionBrick.class);
		xstream.alias("brick", PutFloatBrick.class);
		xstream.alias("brick", Set3dRotationBrick.class);
		xstream.alias("brick", ObjectLookAtBrick.class);
        xstream.alias("brick", ObjectLookAtCorrectBrick.class);
		xstream.alias("brick", Set3dScaleBrick.class);
		xstream.alias("brick", SetCameraRotationBrick.class);
		xstream.alias("brick", DeleteFloatBrick.class);
		xstream.alias("brick", SetObjectColorBrick.class);
		xstream.alias("brick", ResizeImgBrick.class);
		xstream.alias("brick", Set3dGravityBrick.class);
		xstream.alias("brick", Apply3dForceBrick.class);
        xstream.alias("brick", Apply3dTorqueBrick.class);
		xstream.alias("brick", GrayscaleImgBrick.class);
		xstream.alias("brick", NormalizeImgBrick.class);
		xstream.alias("brick", LoadNNBrick.class);
		xstream.alias("brick", UnloadNNBrick.class);
		xstream.alias("brick", PredictNNBrick.class);
		xstream.alias("brick", AskGPTBrick.class);
		xstream.alias("brick", HideStatusBarBrick.class);
		xstream.alias("brick", TestBrick.class);
		xstream.alias("brick", StringToTableBrick.class);
		xstream.alias("brick", CreateVarBrick.class);
		xstream.alias("brick", DeleteVarBrick.class);
		xstream.alias("brick", DeleteVarsBrick.class);
		xstream.alias("brick", ShowToastBlock.class);
		xstream.alias("brick", SplitBrick.class);
		xstream.alias("brick", CreateTableBrick.class);
		xstream.alias("brick", InsertTableBrick.class);
		xstream.alias("brick", DeleteTableBrick.class);
		xstream.alias("brick", DeleteAllTablesBrick.class);
		xstream.alias("brick", SoundFileBrick.class);
		xstream.alias("brick", SoundFilesBrick.class);
		xstream.alias("brick", LookFileBrick.class);
		xstream.alias("brick", ShaderBrick.class);
		xstream.alias("brick", CutLookBrick.class);
		xstream.alias("brick", PhotoBrick.class);
		xstream.alias("brick", SaveLookFilesBrick.class);
		xstream.alias("brick", SetLookFilesBrick.class);
		xstream.alias("brick", SaveLookBrick.class);
		xstream.alias("brick", SceneIdBrick.class);
		xstream.alias("brick", FileUrlBrick.class);
		xstream.alias("brick", FilesUrlBrick.class);
		xstream.alias("brick", StartServerBrick.class);
		xstream.alias("brick", SendServerBrick.class);
		xstream.alias("brick", StopServerBrick.class);
		xstream.alias("brick", ListenServerBrick.class);
		xstream.alias("brick", ConnectServerBrick.class);
		xstream.alias("brick", ScreenShotBrick.class);
		xstream.alias("brick", CreateWebUrlBrick.class);
		xstream.alias("brick", CreateWebFileBrick.class);
		xstream.alias("brick", CreateVideoBrick.class);
		xstream.alias("brick", PlayVideoBrick.class);
		xstream.alias("brick", PauseVideoBrick.class);
		xstream.alias("brick", SeekVideoBrick.class);
		xstream.alias("brick", CreateTextFieldBrick.class);
		xstream.alias("brick", DeleteWebBrick.class);
		xstream.alias("brick", ListenMicroBrick.class);
		xstream.alias("brick", CopyTextBrick.class);
		xstream.alias("brick", RunJSBrick.class);
		xstream.alias("brick", LunoScriptBrick.class);
		xstream.alias("brick", AskBrick.class);
		xstream.alias("brick", AskSpeechBrick.class);
		xstream.alias("brick", BroadcastBrick.class);
		xstream.alias("brick", BroadcastReceiverBrick.class);
		xstream.alias("brick", BroadcastWaitBrick.class);
		xstream.alias("brick", ChangeBrightnessByNBrick.class);
		xstream.alias("brick", ChangeColorByNBrick.class);
		xstream.alias("brick", ChangeTransparencyByNBrick.class);
		xstream.alias("brick", ChangeSizeByNBrick.class);
		xstream.alias("brick", ChangeVariableBrick.class);
		xstream.alias("brick", ChangeTempoByNBrick.class);
		xstream.alias("brick", ChangeVolumeByNBrick.class);
		xstream.alias("brick", ChangeXByNBrick.class);
		xstream.alias("brick", ChangeYByNBrick.class);
		xstream.alias("brick", ClearBackgroundBrick.class);
		xstream.alias("brick", ClearGraphicEffectBrick.class);
		xstream.alias("brick", ClearUserListBrick.class);
		xstream.alias("brick", CloneBrick.class);
		xstream.alias("brick", CloneAndNameBrick.class);
		xstream.alias("brick", ComeToFrontBrick.class);
		xstream.alias("brick", DeleteItemOfUserListBrick.class);
		xstream.alias("brick", DeleteThisCloneBrick.class);
		xstream.alias("brick", ForeverBrick.class);
		xstream.alias("brick", GlideToBrick.class);
		xstream.alias("brick", CreateRevoluteJointBrick.class);
		xstream.alias("brick", SetThirdPersonCameraBrick.class);
		xstream.alias("brick", SetFreeCameraBrick.class);
		xstream.alias("brick", CreateGearJointBrick.class);
		xstream.alias("brick", CreatePulleyJointBrick.class);
		xstream.alias("brick", CreatePrismaticJointBrick.class);
		xstream.alias("brick", ApplyForceBrick.class);
		xstream.alias("brick", ApplyImpulseBrick.class);
		xstream.alias("brick", ApplyTorqueBrick.class);
		xstream.alias("brick", ApplyAngularImpulseBrick.class);
		xstream.alias("brick", SetDampingBrick.class);
		xstream.alias("brick", PerformRayCastBrick.class);
		xstream.alias("brick", CreateDistanceJointBrick.class);
		xstream.alias("brick", CreateWeldJointBrick.class);
		xstream.alias("brick", DestroyJointBrick.class);
		xstream.alias("brick", GoNStepsBackBrick.class);
		xstream.alias("brick", HideBrick.class);
		xstream.alias("brick", HideTextBrick.class);

		xstream.alias("brick", IfLogicBeginBrick.class);
		xstream.alias("brick", IfLogicElseBrick.class);
		xstream.alias("brick", IfLogicEndBrick.class);
		xstream.alias("brick", IfThenLogicBeginBrick.class);
		xstream.alias("brick", IfThenLogicEndBrick.class);

		xstream.alias("brick", UserDefinedBrick.class);
		xstream.alias("brick", UserDefinedReceiverBrick.class);
		xstream.alias("brick", ReportBrick.class);
		xstream.alias("brick", IfOnEdgeBounceBrick.class);
		xstream.alias("brick", InsertItemIntoUserListBrick.class);
		xstream.alias("brick", FlashBrick.class);
		xstream.alias("brick", ChooseCameraBrick.class);
		xstream.alias("brick", CameraBrick.class);
		xstream.alias("brick", LegoNxtMotorMoveBrick.class);
		xstream.alias("brick", LegoNxtMotorStopBrick.class);
		xstream.alias("brick", LegoNxtMotorTurnAngleBrick.class);
		xstream.alias("brick", LegoNxtPlayToneBrick.class);
		xstream.alias("brick", LoopEndBrick.class);
		xstream.alias("brick", LoopEndlessBrick.class);
		xstream.alias("brick", LookRequestBrick.class);
		xstream.alias("brick", PaintNewLookBrick.class);
		xstream.alias("brick", EditLookBrick.class);
		xstream.alias("brick", DeleteLookBrick.class);
		xstream.alias("brick", CopyLookBrick.class);
		xstream.alias("brick", BackgroundRequestBrick.class);
		xstream.alias("brick", MoveNStepsBrick.class);
		xstream.alias("brick", NextLookBrick.class);
		xstream.alias("brick", NoteBrick.class);
		xstream.alias("brick", PenDownBrick.class);
		xstream.alias("brick", PenUpBrick.class);
        xstream.alias("brick", PenDrawCircleBrick.class);
        xstream.alias("brick", PenFlushBrick.class);
        xstream.alias("brick", PenDrawRectBrick.class);
		xstream.alias("brick", PlaceAtBrick.class);
		xstream.alias("brick", GoToBrick.class);
		xstream.alias("brick", PlaySoundBrick.class);
		xstream.alias("brick", PlaySoundAndWaitBrick.class);
		xstream.alias("brick", PlaySoundAtBrick.class);
		xstream.alias("brick", PauseForBeatsBrick.class);
		xstream.alias("brick", PlayNoteForBeatsBrick.class);
		xstream.alias("brick", PointInDirectionBrick.class);
		xstream.alias("brick", PointToBrick.class);
		xstream.alias("brick", PreviousLookBrick.class);
		xstream.alias("brick", RepeatBrick.class);
		xstream.alias("brick", RepeatUntilBrick.class);
		xstream.alias("brick", ForVariableFromToBrick.class);
		xstream.alias("brick", ForItemInUserListBrick.class);
		xstream.alias("brick", ReplaceItemInUserListBrick.class);
		xstream.alias("brick", SceneTransitionBrick.class);
		xstream.alias("brick", SceneStartBrick.class);
		xstream.alias("brick", SetBrightnessBrick.class);
		xstream.alias("brick", SetCameraFocusPointBrick.class);
		xstream.alias("brick", SetColorBrick.class);
		xstream.alias("brick", SetTransparencyBrick.class);
		xstream.alias("brick", SetLookBrick.class);
		xstream.alias("brick", SetHitboxBrick.class);
		xstream.alias("brick", SetLookByIndexBrick.class);
		xstream.alias("brick", SetBackgroundBrick.class);
		xstream.alias("brick", SetBackgroundByIndexBrick.class);
		xstream.alias("brick", SetBackgroundAndWaitBrick.class);
		xstream.alias("brick", SetBackgroundByIndexAndWaitBrick.class);
		xstream.alias("brick", SetInstrumentBrick.class);
		xstream.alias("brick", SetTempoBrick.class);
		xstream.alias("brick", PlayDrumForBeatsBrick.class);
		xstream.alias("brick", SetPenColorBrick.class);
		xstream.alias("brick", SetPenSizeBrick.class);
		xstream.alias("brick", SetRotationStyleBrick.class);
		xstream.alias("brick", SetSizeToBrick.class);
        xstream.alias("brick", SetVariableEasingBrick.class);
        xstream.alias("brick", EasePropertyBrick.class);
		xstream.alias("brick", SetWidthBrick.class);
		xstream.alias("brick", SetHeightBrick.class);
		xstream.alias("brick", ChangeWidthBrick.class);
		xstream.alias("brick", ChangeHeightBrick.class);
		xstream.alias("brick", SetVariableBrick.class);
		xstream.alias("brick", SetVolumeToBrick.class);
		xstream.alias("brick", SetXBrick.class);
		xstream.alias("brick", SetYBrick.class);
		xstream.alias("brick", ShowBrick.class);
		xstream.alias("brick", ShowTextBrick.class);
		xstream.alias("brick", SpeakBrick.class);
		xstream.alias("brick", SpeakAndWaitBrick.class);
		xstream.alias("brick", StartListeningBrick.class);
		xstream.alias("brick", StartRecordingBrick.class);
		xstream.alias("brick", StopRecordingBrick.class);
		xstream.alias("brick", StampBrick.class);
		xstream.alias("brick", StopSoundBrick.class);
		xstream.alias("brick", StopAllSoundsBrick.class);
		xstream.alias("brick", SetListeningLanguageBrick.class);
		xstream.alias("brick", ThinkBubbleBrick.class);
		xstream.alias("brick", SayBubbleBrick.class);
		xstream.alias("brick", ThinkForBubbleBrick.class);
		xstream.alias("brick", SayForBubbleBrick.class);
		xstream.alias("brick", TurnLeftBrick.class);
		xstream.alias("brick", TurnRightBrick.class);
		xstream.alias("brick", VibrationBrick.class);
		xstream.alias("brick", WaitBrick.class);
		xstream.alias("brick", WaitUntilBrick.class);
		xstream.alias("brick", WhenBrick.class);
		xstream.alias("brick", WhenConditionBrick.class);
		xstream.alias("brick", WhenBackgroundChangesBrick.class);
		xstream.alias("brick", WhenStartedBrick.class);
		xstream.alias("brick", WhenProjectExitsBrick.class);
        xstream.alias("brick", WhenBeforeUpdateBrick.class);
        xstream.alias("brick", WhenAfterUpdateBrick.class);
		xstream.alias("brick", WhenBackPressedBrick.class);
		xstream.alias("brick", WhenMouseButtonClickedBrick.class);
		xstream.alias("brick", LockMouseBrick.class);
		xstream.alias("brick", UnlockMouseBrick.class);
		xstream.alias("brick", WhenMouseWheelScrolledBrick.class);
		xstream.alias("brick", WhenClonedBrick.class);
        xstream.alias("WhenClonedWithNameScript", WhenClonedWithNameScript.class);
        xstream.alias("WhenClonedWithNameBrick", WhenClonedWithNameBrick.class);
		xstream.alias("brick", WriteVariableOnDeviceBrick.class);
		xstream.alias("brick", ReadVariableFromFileBrick.class);
		xstream.alias("brick", WriteListOnDeviceBrick.class);
		xstream.alias("brick", ReadVariableFromDeviceBrick.class);
		xstream.alias("brick", WriteVariableToFileBrick.class);
		xstream.alias("brick", ReadListFromDeviceBrick.class);
		xstream.alias("brick", StopScriptBrick.class);
		xstream.alias("brick", WebRequestBrick.class);
		xstream.alias("brick", StoreCSVIntoUserListBrick.class);
		xstream.alias("brick", ResetTimerBrick.class);
		xstream.alias("brick", EmptyEventBrick.class);

		xstream.alias("brick", WhenNfcBrick.class);
		xstream.alias("brick", SetNfcTagBrick.class);

		xstream.alias("brick", DronePlayLedAnimationBrick.class);
		xstream.alias("brick", DroneTakeOffLandBrick.class);
		xstream.alias("brick", DroneMoveForwardBrick.class);
		xstream.alias("brick", DroneMoveBackwardBrick.class);
		xstream.alias("brick", DroneMoveUpBrick.class);
		xstream.alias("brick", DroneMoveDownBrick.class);
		xstream.alias("brick", DroneMoveLeftBrick.class);
		xstream.alias("brick", DroneMoveRightBrick.class);
		xstream.alias("brick", DroneTurnLeftBrick.class);
		xstream.alias("brick", DroneTurnRightBrick.class);
		xstream.alias("brick", DroneSwitchCameraBrick.class);
		xstream.alias("brick", DroneEmergencyBrick.class);

		xstream.alias("brick", PhiroMotorMoveBackwardBrick.class);
		xstream.alias("brick", PhiroMotorMoveForwardBrick.class);
		xstream.alias("brick", PhiroMotorStopBrick.class);
		xstream.alias("brick", PhiroPlayToneBrick.class);
		xstream.alias("brick", PhiroRGBLightBrick.class);
		xstream.alias("brick", PhiroIfLogicBeginBrick.class);

		xstream.alias("brick", LegoEv3PlayToneBrick.class);
		xstream.alias("brick", LegoEv3MotorMoveBrick.class);
		xstream.alias("brick", LegoEv3MotorStopBrick.class);
		xstream.alias("brick", LegoEv3SetLedBrick.class);

		xstream.alias("brick", ArduinoSendPWMValueBrick.class);
		xstream.alias("brick", ArduinoSendDigitalValueBrick.class);

		xstream.alias("brick", RaspiSendDigitalValueBrick.class);
		xstream.alias("brick", RaspiIfLogicBeginBrick.class);
		xstream.alias("brick", RaspiPwmBrick.class);

		xstream.alias("script", WhenGamepadButtonScript.class);
		xstream.alias("brick", WhenGamepadButtonBrick.class);

		xstream.alias("brick", AssertEqualsBrick.class);
		xstream.alias("brick", FinishStageBrick.class);
		xstream.alias("brick", AssertUserListsBrick.class);
		xstream.alias("brick", ExitStageBrick.class);
		xstream.alias("brick", ParameterizedBrick.class);
		xstream.alias("brick", ParameterizedEndBrick.class);
        xstream.alias("brick", SetTextPropertyBrick.class);

		xstream.alias("brick", OpenUrlBrick.class);
		xstream.alias("brick", TapAtBrick.class);
		xstream.alias("brick", TapForBrick.class);
		xstream.alias("brick", TouchAndSlideBrick.class);
		xstream.alias("brick", DroneFlipBrick.class);
		xstream.alias("brick", JumpingSumoAnimationsBrick.class);
		xstream.alias("brick", JumpingSumoJumpHighBrick.class);
		xstream.alias("brick", JumpingSumoJumpLongBrick.class);
		xstream.alias("brick", JumpingSumoMoveBackwardBrick.class);
		xstream.alias("brick", JumpingSumoMoveForwardBrick.class);
		xstream.alias("brick", JumpingSumoNoSoundBrick.class);
		xstream.alias("brick", JumpingSumoRotateLeftBrick.class);
		xstream.alias("brick", JumpingSumoRotateRightBrick.class);
		xstream.alias("brick", JumpingSumoSoundBrick.class);
		xstream.alias("brick", JumpingSumoTakingPictureBrick.class);
		xstream.alias("brick", JumpingSumoTurnBrick.class);
		xstream.alias("brick", LegoEv3MotorTurnAngleBrick.class);
		xstream.alias("brick", SetTextBrick.class);
		xstream.alias("brick", ShowTextColorSizeAlignmentBrick.class);
		xstream.alias("brick", ShowTextFontBrick.class);
		xstream.alias("brick", SquareBrick.class);
		xstream.alias("brick", DelSquareBrick.class);
		xstream.alias("brick", ShowTextRotationBrick.class);
		xstream.alias("brick", OrientationBrick.class);
		xstream.alias("brick", CreateDialogBrick.class);
		xstream.alias("brick", SetPositiveBrick.class);
		xstream.alias("brick", SetNegativeBrick.class);
		xstream.alias("brick", SetNeutralBrick.class);
		xstream.alias("brick", AddEditBrick.class);
		xstream.alias("brick", AddRadioBrick.class);
		xstream.alias("brick", SetCallbackBrick.class);
		xstream.alias("brick", ShowDialogBrick.class);
		xstream.alias("brick", RegexBrick.class);
		xstream.alias("brick", RunLuaBrick.class);
		xstream.alias("brick", LookToTableBrick.class);
		xstream.alias("brick", LookFromTableBrick.class);
		xstream.alias("brick", WriteBaseBrick.class);
        xstream.alias("brick", PtCreateTensorBrick.class);
        xstream.alias("brick", PtLayerLinearBrick.class);
        xstream.alias("brick", MLStepAdamBrick.class);
        xstream.alias("brick", MLSaveBrick.class);
        xstream.alias("brick", MLLoadBrick.class);
        xstream.alias("brick", PtSetTrainingBrick.class);
        xstream.alias("brick", PtReshapeBrick.class);
        xstream.alias("brick", PtSetTensorBrick.class);
        xstream.alias("brick", PtSetByIndexBrick.class);
        xstream.alias("brick", PtBackwardBrick.class);
        xstream.alias("brick", PtStepBrick.class);
        xstream.alias("brick", PtOpBrick.class);
        xstream.alias("brick", PtGruCellBrick.class);
        xstream.alias("brick", PtLstmCellBrick.class);
        xstream.alias("brick", PtDropoutBrick.class);
        xstream.alias("brick", MLStepAdamWBrick.class);
        xstream.alias("brick", PtMaxPool2DBrick.class);
        xstream.alias("brick", PtConv2DBrick.class);
        xstream.alias("brick", PtClipGradBrick.class);
        xstream.alias("brick", PtAttentionBrick.class);
        xstream.alias("brick", PtEmbeddingBrick.class);
        xstream.alias("brick", PtSliceBrick.class);
        xstream.alias("brick", PtCreateNormalTensorBrick.class);
        xstream.alias("brick", PtZeroGradBrick.class);
		xstream.alias("brick", WriteToFilesBrick.class);
		xstream.alias("brick", ReadFromFilesBrick.class);
		xstream.alias("brick", DeleteFilesBrick.class);
		xstream.alias("brick", OpenFileBrick.class);
		xstream.alias("brick", MoveFilesBrick.class);
		xstream.alias("brick", MoveDownloadsBrick.class);
		xstream.alias("brick", OpenFilesBrick.class);
		xstream.alias("brick", ReadBaseBrick.class);
		xstream.alias("brick", DeleteBaseBrick.class);
		xstream.alias("brick", BigAskBrick.class);
		xstream.alias("brick", ZipBrick.class);
		xstream.alias("brick", UnzipBrick.class);
		xstream.alias("brick", GetZipFileNamesBrick.class);
		xstream.alias("brick", ShowText3Brick.class);
		xstream.alias("brick", ShowTextFontAction.class);
		xstream.alias("brick", HideText3Brick.class);
		xstream.alias("brick", StitchBrick.class);
		xstream.alias("brick", RunningStitchBrick.class);
		xstream.alias("brick", StopRunningStitchBrick.class);
		xstream.alias("brick", ZigZagStitchBrick.class);
		xstream.alias("brick", TripleStitchBrick.class);
		xstream.alias("brick", SetThreadColorBrick.class);
		xstream.alias("brick", SewUpBrick.class);
		xstream.alias("brick", WriteEmbroideryToFileBrick.class);
		xstream.alias("brick", WaitTillIdleBrick.class);
		xstream.alias("brick", WhenRaspiPinChangedBrick.class);
		xstream.alias("brick", WhenTouchDownBrick.class);

		xstream.alias("script", WhenBounceOffScript.class);
		xstream.alias("brick", WhenBounceOffBrick.class);

		xstream.alias("brick", SetBounceBrick.class);
		xstream.alias("brick", SetFrictionBrick.class);
		xstream.alias("brick", SetGravityBrick.class);
		xstream.alias("brick", SetMassBrick.class);
		xstream.alias("brick", SetPhysicsObjectTypeBrick.class);
		xstream.alias("brick", SetVelocityBrick.class);
		xstream.alias("brick", TurnLeftSpeedBrick.class);
		xstream.alias("brick", TurnRightSpeedBrick.class);

		xstream.alias("setting", LegoNXTSetting.class);
		xstream.alias("nxtPort", LegoNXTSetting.NXTPort.class);

		xstream.alias("setting", LegoEV3Setting.class);
		xstream.alias("ev3Port", LegoEV3Setting.EV3Port.class);

		xstream.alias("brick", FadeParticleEffectBrick.class);
		xstream.alias("brick", ParticleEffectAdditivityBrick.class);
		xstream.alias("brick", SetParticleColorBrick.class);
		xstream.alias("brick", NoneBrick.class);
        xstream.alias("brick", BufferMaskBrick.class);
        xstream.alias("brick", SetNativeParentBrick.class);
        xstream.alias("brick", CreateScrollViewBrick.class);
        xstream.alias("brick", CreateTextLabelBrick.class);
        xstream.alias("brick", NativeViewConfigBrick.class);
        xstream.alias("brick", NativeViewControlBrick.class);
        xstream.alias("brick", NativeViewListenerBrick.class);
        xstream.alias("brick", CreateButtonBrick.class);
        xstream.alias("brick", CreateSwitchBrick.class);
        xstream.alias("brick", CreateImageViewBrick.class);
        xstream.alias("brick", CreateSliderBrick.class);
        xstream.alias("brick", NativeViewAnimateBrick.class);
        xstream.alias("brick", NativeViewBindSpriteBrick.class);
        xstream.alias("brick", ShowNotificationBrick.class);
        xstream.alias("script", WhenSpriteReleasedScript.class);
        xstream.alias("script", WhenFingerMovedOverSpriteScript.class);
        xstream.alias("script", WhenFingerMovedOnScreenScript.class);
        xstream.alias("script", BroadcastWithParamsReceiverScript.class);
        xstream.alias("brick", BroadcastWithParamsBrick.class);
        xstream.alias("brick", BroadcastWithParamsReceiverBrick.class);
        xstream.alias("brick", WhenNotificationClickedBrick.class);
        xstream.alias("script", WhenNotificationClickedScript.class);
        xstream.alias("brick", NotificationCreateBrick.class);
        xstream.alias("brick", NotificationShowBrick.class);
        xstream.alias("brick", EnableBackgroundModeBrick.class);
        xstream.alias("brick", DisableBackgroundModeBrick.class);
        xstream.alias("brick", NotificationAddButtonBrick.class);
        xstream.alias("script", WhenNotificationActionTriggeredScript.class);
        xstream.alias("brick", NotificationCancelBrick.class);
        xstream.alias("script", WhenAppMinimizedScript.class);
        xstream.alias("script", WhenAppRestoredScript.class);
        xstream.alias("script", WhenWindowResizedScript.class);
        xstream.alias("brick", ConfigureLightBrick.class);
        xstream.alias("brick", ConfigureMaterialBrick.class);
        xstream.alias("brick", ConfigureParticlesBrick.class);
        xstream.alias("brick", SetTextBufferOnlyBrick.class);
        xstream.alias("brick", StartBufferRecordingBrick.class);
        xstream.alias("brick", StopBufferRecordingBrick.class);
        xstream.alias("brick", JavaCompileBrick.class);
        xstream.alias("brick", JavaLoadAndRunBrick.class);
        xstream.alias("brick", OpenAppBrick.class);
        xstream.alias("brick", SetPenPropertyBrick.class);
        xstream.alias("brick", PenDrawLineBrick.class);
        xstream.alias("brick", PenDrawTriangleBrick.class);
        xstream.alias("brick", PenClearColorBrick.class);
        xstream.alias("brick", JavaDownloadDepBrick.class);
        xstream.alias("brick", Export3dObjectToGlbBrick.class);
        xstream.alias("script", WhenMqttMessageScript.class);
        xstream.alias("brick", WhenMqttMessageBrick.class);
        xstream.alias("brick", MqttConnectBrick.class);
        xstream.alias("brick", MqttJoinRoomBrick.class);
        xstream.alias("brick", MqttPublishBrick.class);
        xstream.alias("brick", MqttDisconnectBrick.class);
        xstream.alias("brick", Ease3DPropertyBrick.class);
        xstream.alias("brick", Base64ToFileBrick.class);
        xstream.alias("brick", ShareBrick.class);
        xstream.alias("brick", SetCornerOffsetsBrick.class);
        xstream.alias("brick", PlayGifBrick.class);
        xstream.alias("brick", StopGifBrick.class);
        xstream.alias("brick", PlaySpritesheetBrick.class);
        xstream.alias("brick", StopSpritesheetBrick.class);
        xstream.alias("brick", Replace3DModelBrick.class);
        xstream.alias("brick", CreateParticleEffectBrick.class);
        xstream.alias("brick", SpawnParticleInstanceBrick.class);
        xstream.alias("brick", SetParticleBufferRenderBrick.class);
        xstream.alias("brick", SetParticleTransformBrick.class);
        xstream.alias("brick", SetParticlePropertyBrick.class);
        xstream.alias("brick", EmitParticleBurstBrick.class);
        xstream.alias("brick", StopParticleInstanceBrick.class);
        xstream.alias("brick", UpdateScreenBrick.class);
        xstream.alias("brick", ApplyShaderBrick.class);
		xstream.alias("brick", org.catrobat.catroid.content.bricks.DynamicExtensionBrick.class);


        xstream.alias("brick", org.catrobat.catroid.content.bricks.UnknownBrick.class);

        for (XStreamSetupListener listener : pluginListeners) {
            listener.onSetup(xstream);
        }
	}

	public Project loadProject(File projectDir, Context context) throws IOException, LoadingProjectException {
		cleanUpTmpCodeFile(projectDir);

		File xmlFile = new File(projectDir, CODE_XML_FILE_NAME);
		if (!xmlFile.exists()) {
			throw new FileNotFoundException(xmlFile.getAbsolutePath() + " does not exist.");
		}
		xmlFile.setLastModified(System.currentTimeMillis());

		try {
			loadSaveLock.lock();

			Project project;
			ProjectData projectMetaData = new ProjectMetaDataParser(xmlFile).getProjectMetaData();

			if (!projectMetaData.hasScenes()) {
				new File(projectDir, IMAGE_DIRECTORY_NAME).mkdir();
				new File(projectDir, SOUND_DIRECTORY_NAME).mkdir();

				prepareXstream(LegacyProjectWithoutScenes.class, Scene.class);
				LegacyProjectWithoutScenes projectWithoutScenes =
						(LegacyProjectWithoutScenes) xstream.getProjectFromXML(xmlFile);
				prepareXstream(Project.class, Scene.class);

				project = projectWithoutScenes.toProject(context);
			} else if (projectMetaData.getLanguageVersion() < 0.9991) {
				prepareXstream(ProjectUntilLanguageVersion0999.class, SceneUntilLanguageVersion0999.class);
				ProjectUntilLanguageVersion0999 legacyProject =
						(ProjectUntilLanguageVersion0999) xstream.getProjectFromXML(xmlFile);
				prepareXstream(Project.class, Scene.class);

				project = legacyProject.toProject();
			} else {
				prepareXstream(Project.class, Scene.class);
				project = (Project) xstream.getProjectFromXML(xmlFile);

				for (Scene scene : project.getSceneList()) {
					scene.setProject(project);
				}
			}
			project.checkForInvisibleSprites();
			project.setDirectory(projectDir);
			setFileReferences(project);
			return project;
		} catch (Exception e) {
			throw new LoadingProjectException("Cannot load project from " + projectDir.getAbsolutePath()
					+ "\nException: " + e.getLocalizedMessage());
		} finally {
			loadSaveLock.unlock();
		}
	}

	public static boolean renameProject(File xmlFile, String destinationName) throws IOException {
		if (!xmlFile.exists()) {
			throw new FileNotFoundException(xmlFile + " does not exist.");
		}

		String currentXml = Files.asCharSource(xmlFile, Charsets.UTF_8).read();
		StringFinder stringFinder = new StringFinder();

		String sourceName = stringFinder.findBetween(currentXml, PROGRAM_NAME_START_TAG,
				PROGRAM_NAME_END_TAG);

		if (sourceName == null) {
			return false;
		}

		destinationName = getXMLEncodedString(destinationName);

		if (sourceName.equals(destinationName)) {
			return true;
		}

		String sourceProjectNameTag = PROGRAM_NAME_START_TAG + sourceName + PROGRAM_NAME_END_TAG;
		String destinationProjectNameTag = PROGRAM_NAME_START_TAG + destinationName + PROGRAM_NAME_END_TAG;
		String newXml = currentXml.replace(sourceProjectNameTag, destinationProjectNameTag);

		if (currentXml.equals(newXml)) {
			Log.e(TAG, "Cannot find projectNameTag in code.xml");
			return false;
		}

		StorageOperations.writeToFile(xmlFile, newXml);
		return true;
	}

	private static String getXMLEncodedString(String sourceName) {
		sourceName = new XStream().toXML(sourceName);
		sourceName = sourceName.replace("<string>", "");
		sourceName = sourceName.replace("</string>", "");
		return sourceName;
	}

	private static void setFileReferences(Project project) {
		for (Scene scene : project.getSceneList()) {
			File imageDir = new File(scene.getDirectory(), IMAGE_DIRECTORY_NAME);
			File soundDir = new File(scene.getDirectory(), SOUND_DIRECTORY_NAME);

			for (Sprite sprite : scene.getSpriteList()) {
				for (Iterator<LookData> iterator = sprite.getLookList().iterator(); iterator.hasNext(); ) {
					LookData lookData = iterator.next();
					File lookFile = new File(imageDir, lookData.getXstreamFileName());

					if (lookFile.exists()) {
						lookData.setFile(lookFile);
					} else {
						iterator.remove();
					}
				}

				for (Iterator<SoundInfo> iterator = sprite.getSoundList().iterator(); iterator.hasNext(); ) {
					SoundInfo soundInfo = iterator.next();
					File soundFile = new File(soundDir, soundInfo.getXstreamFileName());

					if (soundFile.exists()) {
						soundInfo.setFile(soundFile);
					} else {
						iterator.remove();
					}
				}
			}
		}
	}
	private boolean unnecessaryChanges(String currentXml, String previousXml) {
		String formulaYRegex = "<formula category=\".*Y.*\">";
		String formulaXRegex = "<formula category=\".*X.*\">";
		Pattern formulaYPattern = Pattern.compile(formulaYRegex, Pattern.CASE_INSENSITIVE);
		Pattern formulaXPattern = Pattern.compile(formulaXRegex, Pattern.CASE_INSENSITIVE);
		Matcher currentFormulaYMatcher = formulaYPattern.matcher(currentXml);
		Matcher previousFormulaXMatcher = formulaXPattern.matcher(previousXml);
		currentFormulaYMatcher.find();
		previousFormulaXMatcher.find();
		if (previousFormulaXMatcher.matches() && currentFormulaYMatcher.matches() && (currentXml.indexOf(previousFormulaXMatcher.group(0)) == previousXml.indexOf(currentFormulaYMatcher.group(0)))) {
			return true;
		}
		return false;
	}

	public boolean saveProject(Project project) {
		if (project == null) {
			return false;
		}

		try {
			cleanUpTmpCodeFile(project.getDirectory());
		} catch (LoadingProjectException e) {
			return false;
		}

		loadSaveLock.lock();
		if (BuildConfig.FLAVOR.equals("pocketCodeBeta")) {
			project.getXmlHeader().setApplicationBuildType("debug");
		} else {
			project.getXmlHeader().setApplicationBuildType(BuildConfig.BUILD_TYPE);
		}

		try {
			String currentXml = XML_HEADER.concat(xstream.toXML(project));
			File tmpCodeFile = new File(project.getDirectory(), TMP_CODE_XML_FILE_NAME);
			File currentCodeFile = new File(project.getDirectory(), CODE_XML_FILE_NAME);

			if (currentCodeFile.exists()) {
				try {
					String previousXml = Files.asCharSource(currentCodeFile, Charsets.UTF_8).read();

					if (previousXml.equals(currentXml)) {
						Log.d(TAG, "Project version is the same. Do not update " + currentCodeFile.getName());
						return false;
					} else {
						String languageRegex = "<catrobatLanguageVersion>.*</catrobatLanguageVersion>";
						Pattern languagePattern = Pattern.compile(languageRegex, Pattern.CASE_INSENSITIVE);
						Matcher currentLanguageMatcher = languagePattern.matcher(currentXml);
						Matcher previousLanguageMatcher = languagePattern.matcher(previousXml);
						currentLanguageMatcher.find();
						previousLanguageMatcher.find();
						if (Objects.equals(currentLanguageMatcher.group(0),
								previousLanguageMatcher.group(0)) && (!unnecessaryChanges(currentXml, previousXml))) {
							ProjectManager.getInstance().changedProject(project.getName());
						}
					}
				} catch (Exception e) {
					Log.e(TAG, "Opening project at " + currentCodeFile.getAbsolutePath() + " failed.", e);
					return false;
				}
			}

			StorageOperations.createDir(DEFAULT_ROOT_DIRECTORY);
			StorageOperations.createDir(project.getDirectory());

			for (Scene scene : project.getSceneList()) {
				StorageOperations.createSceneDirectory(scene.getDirectory());
			}
			StorageOperations.writeToFile(tmpCodeFile, currentXml);

			if (currentCodeFile.exists() && !currentCodeFile.delete()) {
				Log.e(TAG, "Cannot delete " + currentCodeFile.getName());
			}

			if (!tmpCodeFile.renameTo(currentCodeFile)) {
				Log.e(TAG, "Cannot rename code.xml for " + project.getName());
			}

			return true;
		} catch (Exception exception) {
			Log.e(TAG, "Saving project " + project.getName() + " failed.", exception);
			return false;
		} finally {
			loadSaveLock.unlock();
		}
	}

	private void cleanUpTmpCodeFile(File projectDir) throws LoadingProjectException {
		loadSaveLock.lock();

		File tmpXmlFile = new File(projectDir, TMP_CODE_XML_FILE_NAME);
		File actualXmlFile = new File(projectDir, CODE_XML_FILE_NAME);

		try {
			if (tmpXmlFile.exists()) {
				if (actualXmlFile.exists()) {
					tmpXmlFile.delete();
				} else {
					if (!tmpXmlFile.renameTo(actualXmlFile)) {
						throw new LoadingProjectException(CODE_XML_FILE_NAME + " did not exist. But wait, renaming "
								+ tmpXmlFile.getAbsolutePath() + " failed too.");
					}
				}
			}
		} finally {
			loadSaveLock.unlock();
		}
	}

	public String getXmlAsStringFromProject(Project project) {
		loadSaveLock.lock();
		String xmlString;
		try {
			prepareXstream(project.getClass(), project.getSceneList().get(0).getClass());
			xmlString = xstream.toXML(project);
			prepareXstream(Project.class, Scene.class);
		} finally {
			loadSaveLock.unlock();
		}
		return xmlString;
	}

	public static String extractDefaultSceneNameFromXml(File projectDir) {
		File xmlFile = new File(projectDir, CODE_XML_FILE_NAME);

		StringFinder stringFinder = new StringFinder();

		try {
			String xml = Files.asCharSource(xmlFile, Charsets.UTF_8).read();
			return stringFinder.findBetween(xml, "<scenes>\\s*<scene>\\s*<name>", "</name>");
		} catch (IOException e) {
			Log.e(TAG, Log.getStackTraceString(e));
		}
		return null;
	}

	@VisibleForTesting
	public BackwardCompatibleCatrobatLanguageXStream getXstream() {
		return xstream;
	}
}
