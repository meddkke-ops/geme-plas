#include <jni.h>
#include <string>
#include <sstream>
#include <iomanip>
#include <fstream>
#include <unistd.h>
#include <sys/sysinfo.h>
#include <cstdio>
#include <android/log.h>

#define LOG_TAG "GemePlasNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getRamInfo(JNIEnv* env, jobject) {
    struct sysinfo info;
    if (sysinfo(&info) != 0) {
        return env->NewStringUTF("تعذر قراءة الرام");
    }

    unsigned long totalMb = (info.totalram * info.mem_unit) / (1024 * 1024);
    unsigned long freeMb = (info.freeram * info.mem_unit) / (1024 * 1024);
    unsigned long usedMb = totalMb - freeMb;

    std::ostringstream oss;
    oss << "الرام: " << usedMb << " / " << totalMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getCpuInfo(JNIEnv* env, jobject) {
    long cores = sysconf(_SC_NPROCESSORS_ONLN);
    double load1 = 0.0;

    std::ifstream file("/proc/loadavg");
    if (file.is_open()) {
        file >> load1;
        file.close();
    }

    double usage = (load1 / (cores > 0 ? cores : 1)) * 100.0;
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
        if (lineCount <= 2) continue; // تخطي الترويسات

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
    // مزامنة وتفريغ مؤشرات القرص المؤقتة (بدون روت)
    sync();
    LOGI("Native boost executed (sync)");

    struct sysinfo info;
    sysinfo(&info);
    unsigned long freeMb = (info.freeram * info.mem_unit) / (1024 * 1024);

    std::ostringstream oss;
    oss << "تم التنظيف السريع | الرام الحرة: " << freeMb << " م.ب";
    return env->NewStringUTF(oss.str().c_str());
}
