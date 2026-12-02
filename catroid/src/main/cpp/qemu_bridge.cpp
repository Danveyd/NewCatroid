#include "catroid_common.h"
#include <map>
#include <mutex>
#include <vector>
#include <thread>
#include <unistd.h>
#include <sys/wait.h>
#include <sys/socket.h>
#include <signal.h>
#include <cstring>
#include <android/log.h>

static jclass g_VmManagerClass = nullptr;
static jmethodID g_OnVmOutputMethodID = nullptr;

static std::map<std::string, pid_t> g_RunningVMs;
static std::mutex g_VmMutex;

static std::map<std::string, int> g_VmInputFds;
static std::mutex g_VmInputMutex;

void init_qemu_jni(JNIEnv* env) {
    jclass localVmManagerClass = env->FindClass("org/catrobat/catroid/virtualmachine/VirtualMachineManager");
    if (localVmManagerClass != nullptr) {
        g_VmManagerClass = (jclass)env->NewGlobalRef(localVmManagerClass);
        g_OnVmOutputMethodID = env->GetStaticMethodID(g_VmManagerClass, "onVmOutput", "(Ljava/lang/String;Ljava/lang/String;)V");
    }
}

void vm_output_thread(int read_fd, std::string vmName) {
    JNIEnv* env;
    g_JavaVM->AttachCurrentThread(&env, nullptr);

    char buffer[1024];
    ssize_t len;
    std::string line_buffer;

    while ((len = read(read_fd, buffer, sizeof(buffer))) > 0) {
        line_buffer.append(buffer, len);
        size_t newline_pos;
        while ((newline_pos = line_buffer.find('\n')) != std::string::npos) {
            std::string line_to_send = line_buffer.substr(0, newline_pos + 1);
            if (g_VmManagerClass != nullptr && g_OnVmOutputMethodID != nullptr) {
                jstring output_j = env->NewStringUTF(line_to_send.c_str());
                jstring vmName_j = env->NewStringUTF(vmName.c_str());
                env->CallStaticVoidMethod(g_VmManagerClass, g_OnVmOutputMethodID, vmName_j, output_j);
                env->DeleteLocalRef(output_j);
                env->DeleteLocalRef(vmName_j);
            }
            line_buffer.erase(0, newline_pos + 1);
        }
    }
    close(read_fd);
    g_JavaVM->DetachCurrentThread();
}

#define JNI_VM_FUNCTION(name) Java_org_catrobat_catroid_virtualmachine_VirtualMachineManager_##name

extern "C" {

void log_pipe_thread(int read_fd) {
    char buffer[256];
    ssize_t len;
    while ((len = read(read_fd, buffer, sizeof(buffer) - 1)) > 0) {
        buffer[len] = '\0';
        __android_log_print(ANDROID_LOG_INFO, "QEMU_LOG", "%s", buffer);
    }
    close(read_fd);
}

JNIEXPORT jint JNICALL
JNI_VM_FUNCTION(nativeCreateAndRunVM)(JNIEnv *env, jclass, jstring vmName_j, jobjectArray command_j, jstring dataPath_j) {
    const char* vmName_c = env->GetStringUTFChars(vmName_j, nullptr);
    std::string vmName(vmName_c);
    env->ReleaseStringUTFChars(vmName_j, vmName_c);

    const char* dataPath_c = env->GetStringUTFChars(dataPath_j, nullptr);
    const std::string libPath = std::string(dataPath_c) + "/lib";
    const std::string romPath = std::string(dataPath_c) + "/share/qemu";
    const char* linkerPath = "/system/bin/linker64";

    int sv[2];
    if (socketpair(AF_UNIX, SOCK_STREAM, 0, sv) == -1) {
        env->ReleaseStringUTFChars(dataPath_j, dataPath_c);
        return -1;
    }

    std::vector<std::string> commandVec;
    commandVec.push_back(linkerPath);

    int original_argc = env->GetArrayLength(command_j);
    jstring exe_j = (jstring) env->GetObjectArrayElement(command_j, 0);
    const char* exe_c = env->GetStringUTFChars(exe_j, nullptr);
    commandVec.push_back(exe_c);
    env->ReleaseStringUTFChars(exe_j, exe_c);
    env->DeleteLocalRef(exe_j);

    commandVec.push_back("-L");
    commandVec.push_back(romPath);
    commandVec.push_back("-netdev");
    commandVec.push_back("user,id=net0");
    commandVec.push_back("-device");
    commandVec.push_back("e1000,netdev=net0");
    commandVec.push_back("-chardev");
    commandVec.push_back("socket,id=char0,fd=" + std::to_string(sv[1]));
    commandVec.push_back("-serial");
    commandVec.push_back("chardev:char0");

    for (int i = 1; i < original_argc; i++) {
        jstring string_j = (jstring) env->GetObjectArrayElement(command_j, i);
        const char* string_c = env->GetStringUTFChars(string_j, nullptr);
        commandVec.push_back(string_c);
        env->ReleaseStringUTFChars(string_j, string_c);
        env->DeleteLocalRef(string_j);
    }

    char** argv = new char*[commandVec.size() + 1];
    for (size_t i = 0; i < commandVec.size(); ++i) argv[i] = strdup(commandVec[i].c_str());
    argv[commandVec.size()] = NULL;

    int log_pipe_fds[2];
    if (pipe(log_pipe_fds) == -1) { return -1; }

    pid_t pid = fork();
    if (pid == -1) {
        return -1;
    } else if (pid == 0) {
        close(log_pipe_fds[0]);
        close(sv[0]);
        dup2(log_pipe_fds[1], STDOUT_FILENO);
        dup2(log_pipe_fds[1], STDERR_FILENO);
        setenv("LD_LIBRARY_PATH", libPath.c_str(), 1);
        execv(linkerPath, argv);
        _exit(127);
    } else {
        close(log_pipe_fds[1]);
        close(sv[1]);

        {
            std::lock_guard<std::mutex> lock(g_VmMutex);
            g_RunningVMs[vmName] = pid;
        }
        {
            std::lock_guard<std::mutex> input_lock(g_VmInputMutex);
            g_VmInputFds[vmName] = sv[0];
        }

        std::thread(log_pipe_thread, log_pipe_fds[0]).detach();
        std::thread(vm_output_thread, sv[0], vmName).detach();

        for (size_t i = 0; i < commandVec.size(); ++i) free(argv[i]);
        delete[] argv;
        env->ReleaseStringUTFChars(dataPath_j, dataPath_c);
        return pid;
    }
}

JNIEXPORT void JNICALL
JNI_VM_FUNCTION(nativeSendInputToVM)(JNIEnv *env, jclass, jstring vmName_j, jstring input_j) {
    const char* vmName_c = env->GetStringUTFChars(vmName_j, nullptr);
    std::string vmName(vmName_c);
    int write_fd = -1;
    {
        std::lock_guard<std::mutex> lock(g_VmInputMutex);
        auto it = g_VmInputFds.find(vmName);
        if (it != g_VmInputFds.end()) write_fd = it->second;
    }
    if (write_fd != -1) {
        const char* input_c = env->GetStringUTFChars(input_j, nullptr);
        write(write_fd, input_c, strlen(input_c));
        env->ReleaseStringUTFChars(input_j, input_c);
    }
    env->ReleaseStringUTFChars(vmName_j, vmName_c);
}

JNIEXPORT jint JNICALL
JNI_VM_FUNCTION(nativeStopVM)(JNIEnv *env, jclass, jstring vmName_j) {
    const char* vmName_c = env->GetStringUTFChars(vmName_j, nullptr);
    std::string vmName(vmName_c);

    {
        std::lock_guard<std::mutex> lock(g_VmInputMutex);
        auto it = g_VmInputFds.find(vmName);
        if (it != g_VmInputFds.end()) {
            close(it->second);
            g_VmInputFds.erase(it);
        }
    }

    std::lock_guard<std::mutex> lock(g_VmMutex);
    auto it = g_RunningVMs.find(vmName);
    if (it != g_RunningVMs.end()) {
        pid_t pid = it->second;
        g_RunningVMs.erase(it);
        env->ReleaseStringUTFChars(vmName_j, vmName_c);

        int result = kill(pid, SIGTERM);
        if (result != 0) return kill(pid, SIGKILL);
        return result;
    } else {
        env->ReleaseStringUTFChars(vmName_j, vmName_c);
        return -1;
    }
}

} // extern "C"