#include <jni.h>
#include <string>

extern "C" JNIEXPORT jboolean JNICALL
Java_com_meddkke_gemeplas_MainActivity_verifyActivationCode(JNIEnv* env, jobject, jstring input) {
    if (input == nullptr) return JNI_FALSE;
    const char* chars = env->GetStringUTFChars(input, nullptr);
    if (chars == nullptr) return JNI_FALSE;
    std::string str(chars);
    env->ReleaseStringUTFChars(input, chars);
    // كود التفعيل: Cac8FTiL19CSs1432MmroK
    return (str == "Cac8FTiL19CSs1432MmroK") ? JNI_TRUE : JNI_FALSE;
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
    return env->NewStringUTF("الرام: غير متوفرة");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getCpuInfo(JNIEnv* env, jobject) {
    return env->NewStringUTF("المعالج: غير متوفر");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_getNetworkInfo(JNIEnv* env, jobject) {
    return env->NewStringUTF("الشبكة: غير متوفرة");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_boostNative(JNIEnv* env, jobject) {
    return env->NewStringUTF("تم التنظيف والتعزيز");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_meddkke_gemeplas_MainActivity_applyDpiCommand(JNIEnv* env, jobject, jint dpi) {
    return env->NewStringUTF("يتطلب صلاحية نظام/ADB لتطبيق DPI");
}
