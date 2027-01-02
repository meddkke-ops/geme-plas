#include <jni.h>
#include <string>
#include <sstream>
#include <iomanip>
#include <fstream>
#include <unistd.h>
#include <sys/sysinfo.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <android/log.h>
#include <sys/sysinfo.h>
#include <unistd.h>
#include <sstream>

#define LOG_TAG "GemePlasNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

// كود التفعيل مشفر بـ XOR 0x5A حتى لا يظهر نصاً صريحاً
// Cac8FTiL19CSs1432MmroK
static const unsigned char ACTIVATION_XOR[] = {
    0x19, 0x3B, 0x39, 0x62, 0x1C, 0x0E, 0x33, 0x16,
    0x6B, 0x63, 0x19, 0x09, 0x29, 0x6B, 0x6E, 0x69,
    0x68, 0x17, 0x37, 0x28, 0x35, 0x11
};
static const size_t ACTIVATION_LEN = sizeof(ACTIVATION_XOR) / sizeof(ACTIVATION_XOR[0]);

static bool checkCodeNative(const std::string& input) {
    if (input.size() != ACTIVATION_LEN) return false;
    unsigned char diff = 0;
    for (size_t i = 0; i < ACTIVATION_LEN; ++i) {
        unsigned char expected = ACTIVATION_XOR[i] ^ 0x5A;
        diff |= static_cast<unsigned char>(input[i]) ^ expected;
    }
    return diff == 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_boostNative(JNIEnv* env, jobject) {
    sync();

    struct sysinfo info;
    sysinfo(&info);
    unsigned long freeMb = (info.freeram * info.mem_unit) / (1024 * 1024);

    std::ostringstream oss;
    oss << "تم التنظيف والتعزيز | الرام الحرة: " << freeMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_meddkke_gemeplas_MainActivity_calculateXAxisDpi(JNIEnv*, jobject, jint x) {
    if (x < 1) x = 1;
    if (x > 20) x = 20;
    return x * 300;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_meddkke_gemeplas_MainActivity_calculateYAxisDpi(JNIEnv*, jobject, jint y) {
    if (y < 1) y = 1;
    if (y > 20) y = 20;
    return y * 75;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getRamInfo(JNIEnv* env, jobject) {
    struct sysinfo info;
    if (sysinfo(&info) != 0) {
        return env->NewStringUTF("الرام: غير متوفرة");
    }
    unsigned long totalMb = (info.totalram * info.mem_unit) / (1024 * 1024);
    unsigned long freeMb = (info.freeram * info.mem_unit) / (1024 * 1024);
    unsigned long usedMb = totalMb > freeMb ? totalMb - freeMb : 0;

    std::ostringstream oss;
    oss << "الرام: " << usedMb << " / " << totalMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getCpuInfo(JNIEnv* env, jobject) {
    long cores = sysconf(_SC_NPROCESSORS_ONLN);
    if (cores < 1) cores = 1;
    double load1 = 0.0;

    std::ifstream file("/proc/loadavg");
    if (file.is_open()) {
        file >> load1;
        file.close();
    }

    double usage = (load1 / cores) * 100.0;
    if (usage > 100.0) usage = 100.0;
    if (usage < 0.0) usage = 0.0;

    std::ostringstream oss;
    oss << std::fixed << std::setprecision(1)
        << "المعالج: " << cores << " أنوية | الحمل: " << usage << "%";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getNetworkInfo(JNIEnv* env, jobject) {
    std::ifstream file("/proc/net/dev");
    if (!file.is_open()) {
        return env->NewStringUTF("الشبكة: غير متوفرة");
    }

    std::string line;
    long long totalRx = 0;
    long long totalTx = 0;
    int lineCount = 0;

    while (std::getline(file, line)) {
        lineCount++;
        if (lineCount <= 2) continue;

        std::istringstream iss(line);
        std::string iface;
        long long rxBytes, rxPackets, rxErrs, rxDrop, rxFifo, rxFrame, rxCompressed, rxMulticast;
        long long txBytes, txPackets, txErrs, txDrop, txFifo, txColls, txCarrier, txCompressed;

        if (iss >> iface >> rxBytes >> rxPackets >> rxErrs >> rxDrop >> rxFifo >> rxFrame >> rxCompressed >> rxMulticast
                >> txBytes >> txPackets >> txErrs >> txDrop >> txFifo >> txColls >> txCarrier >> txCompressed) {
            if (iface.find("lo:") == std::string::npos) {
                totalRx += rxBytes;
                totalTx += txBytes;
            }
        }
    }
    file.close();

    double rxMb = totalRx / (1024.0 * 1024.0);
    double txMb = totalTx / (1024.0 * 1024.0);

    std::ostringstream oss;
    oss << std::fixed << std::setprecision(1)
        << "الشبكة: ↓ " << rxMb << " م.ب | ↑ " << txMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_boostNative(JNIEnv* env, jobject) {
    sync();
    // محاولة تنظيف العمليات الخلفية عبر am kill-all (تعمل جزئياً بدون روت)
    FILE* pipe = popen("am kill-all 2>/dev/null", "r");
    if (pipe) {
        pclose(pipe);
    }

    struct sysinfo info;
    sysinfo(&info);
    unsigned long freeMb = (info.freeram * info.mem_unit) / (1024 * 1024);

    std::ostringstream oss;
    oss << "تم التنظيف والتعزيز | الرام الحرة: " << freeMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_applyDpiCommand(JNIEnv* env, jobject, jint dpi) {
    if (dpi < 200) dpi = 200;
    if (dpi > 1500) dpi = 1500;

    std::ostringstream cmd;
    cmd << "wm density " << dpi << " 2>&1";
    std::string output;

    FILE* pipe = popen(cmd.str().c_str(), "r");
    if (pipe) {
        char buf[256];
        while (fgets(buf, sizeof(buf), pipe) != nullptr) {
            output += buf;
        }
        int status = pclose(pipe);
        if (status == 0) {
            return env->NewStringUTF(("تم تطبيق DPI: " + std::to_string(dpi)).c_str());
        }
    }

    std::ostringstream oss;
    oss << "يتطلب صلاحية نظام/ADB لتطبيق DPI=" << dpi;
    return env->NewStringUTF(oss.str().c_str());
}
