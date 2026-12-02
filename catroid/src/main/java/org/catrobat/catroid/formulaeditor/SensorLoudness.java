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
package org.catrobat.catroid.formulaeditor;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.soundrecorder.SoundRecorder;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import androidx.annotation.VisibleForTesting;

public class SensorLoudness {
	private static final int UPDATE_INTERVAL = 50;
	private static final double SCALE_RANGE = 100d;
	private static final double MAX_AMP_VALUE = 32767d;
	private static final String TAG = SensorLoudness.class.getSimpleName();
	private final List<SensorCustomEventListener> listenerList = new CopyOnWriteArrayList<>();

	private final String recorderPath;
	private SoundRecorder recorder;
	private final Handler handler;
	private Double lastValue = 0.0;

	public SensorLoudness() {
		handler = new Handler(Looper.getMainLooper());
		recorderPath = createRecorderPath();
		recorder = new SoundRecorder(recorderPath);
	}

	private static String createRecorderPath() {
		File cacheDir = Constants.SOUND_RECORDER_CACHE_DIRECTORY;
		if (!cacheDir.exists() && !cacheDir.mkdirs()) {
			Log.d(TAG, "Could not create recorder cache directory " + cacheDir.getAbsolutePath());
		}
		File[] staleFiles = cacheDir.listFiles((dir, name) -> name.startsWith("loudness_sensor_") && name.endsWith(".m4a"));
		if (staleFiles != null) {
			for (File stale : staleFiles) {
				if (!stale.delete()) {
					Log.d(TAG, "Could not delete stale recorder file " + stale.getAbsolutePath());
				}
			}
		}
		return new File(cacheDir, "loudness_sensor_" + System.nanoTime() + ".m4a").getAbsolutePath();
	}

	private void cleanupRecorderFile() {
		File file = new File(recorderPath);
		if (file.exists() && !file.delete()) {
			Log.d(TAG, "Could not delete recorder file " + recorderPath);
		}
	}

	Runnable statusChecker = new Runnable() {
		@Override
		public void run() {
			int maxAmplitude;
			synchronized (SensorLoudness.this) {
				if (!recorder.isRecording()) {
					return;
				}
				maxAmplitude = recorder.getMaxAmplitude();
			}
			Double loudness = ((SCALE_RANGE / MAX_AMP_VALUE) * maxAmplitude);
			if (!loudness.equals(lastValue) && !loudness.equals(0.0)) {
				lastValue = loudness;
				SensorCustomEvent event = new SensorCustomEvent(Sensors.LOUDNESS, loudness);

				for (SensorCustomEventListener listener : listenerList) {
					listener.onCustomSensorChanged(event);
				}
			}
			handler.postDelayed(statusChecker, UPDATE_INTERVAL);
		}
	};

	public synchronized boolean registerListener(SensorCustomEventListener listener) {
		if (listenerList.contains(listener)) {
			return true;
		}
		listenerList.add(listener);
		if (!recorder.isRecording()) {
			try {
				recorder.start();
				handler.post(statusChecker);
			} catch (IOException | RuntimeException e) {
				Log.d(TAG, "Could not start recorder", e);
				listenerList.remove(listener);
				cleanupRecorderFile();
				recorder = new SoundRecorder(recorderPath);
				return false;
			}
		}
		return true;
	}

	public synchronized void unregisterListener(SensorCustomEventListener listener) {
		if (listenerList.contains(listener)) {
			listenerList.remove(listener);
			if (listenerList.isEmpty()) {
				handler.removeCallbacks(statusChecker);
				if (recorder.isRecording()) {
					try {
						recorder.stop();
					} catch (IOException | RuntimeException e) {
						Log.d(TAG, "Could not stop recorder", e);
					}
					cleanupRecorderFile();
					recorder = new SoundRecorder(recorderPath);
				}
				lastValue = 0.0;
			}
		}
	}

	@VisibleForTesting
	public synchronized void setSoundRecorder(SoundRecorder soundRecorder) {
		recorder = soundRecorder;
	}

	@VisibleForTesting
	public synchronized SoundRecorder getSoundRecorder() {
		return recorder;
	}
}
