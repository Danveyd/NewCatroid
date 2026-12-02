#include <jni.h>
#include <string>
#include <atomic>
#include <android/log.h>

#define LOG_TAG "PythonBridge"
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define JNI_PYTHON_FUNCTION(name) Java_org_catrobat_catroid_python_PythonEngine_##name

#ifdef __aarch64__
#include "include/python3.12/Python.h"

static std::atomic<PyThreadState*> g_worker_thread_state(nullptr);
static std::atomic<unsigned long> g_worker_thread_id(0);

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeForceStopPythonScript)(JNIEnv* env, jobject /* this */) {
    if (!Py_IsInitialized()) {
        LOGD("Python is not initialized or is finalizing. Skipping force stop.");
        return;
    }

    unsigned long thread_id = g_worker_thread_id.load();
    if (thread_id != 0) {
        LOGD("Attempting to inject SystemExit exception into thread ID: %lu", thread_id);
        PyGILState_STATE gstate = PyGILState_Ensure();
        PyThreadState_SetAsyncExc(thread_id, PyExc_SystemExit);
        PyGILState_Release(gstate);
    } else {
        LOGD("No active Python script thread to stop.");
    }
}

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeInitPython)(JNIEnv* env, jobject /* this */, jobjectArray modulePaths) {
    PyConfig config;
    PyConfig_InitPythonConfig(&config);
    config.install_signal_handlers = 0;
    config.module_search_paths_set = 1;

    int numPaths = env->GetArrayLength(modulePaths);
    LOGD("Preparing Python with %d module paths...", numPaths);
    for (int i = 0; i < numPaths; i++) {
        auto path_jstr = (jstring) env->GetObjectArrayElement(modulePaths, i);
        const char* path_cstr = env->GetStringUTFChars(path_jstr, nullptr);
        wchar_t* path_wstr = Py_DecodeLocale(path_cstr, nullptr);

        PyWideStringList_Append(&config.module_search_paths, path_wstr);
        LOGD("Added path %d: %s", i + 1, path_cstr);

        PyMem_RawFree(path_wstr);
        env->ReleaseStringUTFChars(path_jstr, path_cstr);
        env->DeleteLocalRef(path_jstr);
    }

    PyStatus status = Py_InitializeFromConfig(&config);
    if (PyStatus_Exception(status)) {
        LOGD("FATAL: Py_InitializeFromConfig failed.");
        Py_ExitStatusException(status);
    } else {
        LOGD("!!! SUCCESS: Python has been initialized correctly !!!");
    }

    PyConfig_Clear(&config);
}

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeFinalizePython)(JNIEnv* env, jobject /* this */) {
    if (Py_IsInitialized()) {
        Py_FinalizeEx();
        LOGD("Python environment has been finalized.");
    } else {
        LOGD("Python was not initialized, skipping finalization.");
    }
}

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeInitPython2)(JNIEnv* env, jobject /* this */, jstring pythonHome, jstring projectLibsPath) {
    const char* pyHome_cstr = env->GetStringUTFChars(pythonHome, nullptr);
    const char* pyLibsPath_cstr = env->GetStringUTFChars(projectLibsPath, nullptr);
    wchar_t *pyHomeW = Py_DecodeLocale(pyHome_cstr, nullptr);
    wchar_t *pyLibsPathW = Py_DecodeLocale(pyLibsPath_cstr, nullptr);
    PyConfig config;
    PyConfig_InitPythonConfig(&config);
    bool success = false;

    if (pyHomeW && pyLibsPathW) {
        config.install_signal_handlers = 0;
        config.verbose = 0;
        config.module_search_paths_set = 1;

        std::wstring path_stdlib(pyHomeW);
        std::wstring path_pylibs(pyLibsPathW);
        std::wstring path_dynload = std::wstring(pyHomeW) + L"/lib-dynload";

        PyStatus status = PyWideStringList_Append(&config.module_search_paths, path_stdlib.c_str());
        if (!PyStatus_Exception(status)) {
            status = PyWideStringList_Append(&config.module_search_paths, path_pylibs.c_str());
        }
        if (!PyStatus_Exception(status)) {
            status = PyWideStringList_Append(&config.module_search_paths, path_dynload.c_str());
        }

        if (!PyStatus_Exception(status)) {
            status = Py_InitializeFromConfig(&config);
            if (PyStatus_Exception(status)) {
                Py_ExitStatusException(status);
            } else {
                success = true;
            }
        }
    }

    PyConfig_Clear(&config);
    if (pyHomeW) PyMem_RawFree(pyHomeW);
    if (pyLibsPathW) PyMem_RawFree(pyLibsPathW);
    env->ReleaseStringUTFChars(pythonHome, pyHome_cstr);
    env->ReleaseStringUTFChars(projectLibsPath, pyLibsPath_cstr);

    if (!success) {
        LOGD("Python initialization failed.");
    }
}

extern "C" JNIEXPORT jstring JNICALL
JNI_PYTHON_FUNCTION(nativeRunScript2)(JNIEnv* env, jobject /* this */, jstring script) {
    if (!Py_IsInitialized()) {
        return env->NewStringUTF("Python is not initialized.");
    }

    PyGILState_STATE gstate = PyGILState_Ensure();
    const char* scriptStr = env->GetStringUTFChars(script, nullptr);
    int result = PyRun_SimpleString(scriptStr);
    env->ReleaseStringUTFChars(script, scriptStr);

    jstring errorMessage = nullptr;

    if (result != 0 && PyErr_Occurred()) {
        PyObject *pType, *pValue, *pTraceback;
        PyErr_Fetch(&pType, &pValue, &pTraceback);
        PyErr_NormalizeException(&pType, &pValue, &pTraceback);
        PyErr_Restore(pType, pValue, pTraceback);

        PyObject* traceback_module = PyImport_ImportModule("traceback");
        if (traceback_module != nullptr) {
            PyObject* format_exc_func = PyObject_GetAttrString(traceback_module, "format_exc");
            if (format_exc_func != nullptr) {
                PyObject* formatted_exception = PyObject_CallObject(format_exc_func, nullptr);
                if (formatted_exception != nullptr) {
                    const char* err_str = PyUnicode_AsUTF8(formatted_exception);
                    if (err_str) {
                        errorMessage = env->NewStringUTF(err_str);
                    }
                    Py_DECREF(formatted_exception);
                }
                Py_DECREF(format_exc_func);
            }
            Py_DECREF(traceback_module);
        }
    }

    if (errorMessage == nullptr && result != 0) {
        errorMessage = env->NewStringUTF("Unknown Python error, and traceback module failed.");
    }

    PyGILState_Release(gstate);
    return errorMessage;
}

extern "C" JNIEXPORT jstring JNICALL
JNI_PYTHON_FUNCTION(nativeRunScript)(JNIEnv* env, jobject /* this */, jstring script) {
    if (!Py_IsInitialized()) {
        return env->NewStringUTF("Python is not initialized.");
    }

    PyGILState_STATE gstate = PyGILState_Ensure();
    g_worker_thread_id = PyThread_get_thread_ident();

    PyObject* main_module = PyImport_AddModule("__main__");
    PyObject* main_dict = PyModule_GetDict(main_module);

    const char* capture_script =
            "import sys, io, traceback\n"
            "def __run_and_capture(code_to_run):\n"
            "    buffer = io.StringIO()\n"
            "    sys.stdout = buffer\n"
            "    sys.stderr = buffer\n"
            "    try:\n"
            "        exec(code_to_run, globals())\n"
            "    except SystemExit:\n"
            "        print('\\nScipt stopped')\n"
            "    except Exception:\n"
            "        traceback.print_exc()\n"
            "    sys.stdout = sys.__stdout__\n"
            "    sys.stderr = sys.__stderr__\n"
            "    return buffer.getvalue()\n";

    PyRun_String(capture_script, Py_file_input, main_dict, main_dict);
    PyObject* capture_func = PyDict_GetItemString(main_dict, "__run_and_capture");
    jstring result_string = nullptr;

    if (capture_func && PyCallable_Check(capture_func)) {
        PyObject* pArgs = PyTuple_New(1);
        const char* script_cstr = env->GetStringUTFChars(script, nullptr);
        PyObject* pScript = PyUnicode_FromString(script_cstr);
        PyTuple_SetItem(pArgs, 0, pScript);
        env->ReleaseStringUTFChars(script, script_cstr);

        PyObject* pResult = PyObject_CallObject(capture_func, pArgs);
        Py_DECREF(pArgs);

        if (pResult != nullptr) {
            const char* result_cstr = PyUnicode_AsUTF8(pResult);
            if (result_cstr) {
                result_string = env->NewStringUTF(result_cstr);
            }
            Py_DECREF(pResult);
        } else {
            PyErr_Print();
            result_string = env->NewStringUTF("FATAL: The C++ capture function itself failed.");
        }
    } else {
        result_string = env->NewStringUTF("FATAL: Could not find the __run_and_capture helper function.");
    }

    g_worker_thread_id = 0;
    PyGILState_Release(gstate);
    return result_string;
}

#else

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeForceStopPythonScript)(JNIEnv*, jobject) {
    LOGD("Python is not supported on this device architecture.");
}

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeInitPython)(JNIEnv*, jobject, jobjectArray) {
    LOGD("nativeInitPython called on unsupported architecture.");
}

extern "C" JNIEXPORT jstring JNICALL
JNI_PYTHON_FUNCTION(nativeRunScript)(JNIEnv* env, jobject, jstring) {
    return env->NewStringUTF("Python is not supported on this device architecture.");
}

extern "C" JNIEXPORT void JNICALL
JNI_PYTHON_FUNCTION(nativeFinalizePython)(JNIEnv*, jobject) {
    LOGD("Python is not supported on this device architecture.");
}
#endif