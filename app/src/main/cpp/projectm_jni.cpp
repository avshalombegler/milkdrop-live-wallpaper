// Thin JNI bridge to libprojectM 4.x. Every call must be made on the thread
// that owns the current OpenGL ES 3 context (the wallpaper's GL thread).

#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <string>

#include <projectM-4/projectM.h>
#include <projectM-4/playlist.h>

#define TAG "projectm-jni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)

namespace {

struct Instance {
    projectm_handle pm = nullptr;
    projectm_playlist_handle playlist = nullptr;
    uint32_t presetCount = 0;
};

Instance* from(jlong ptr) { return reinterpret_cast<Instance*>(ptr); }

std::string toString(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_create(
        JNIEnv* env, jclass, jstring presetDir, jstring textureDir,
        jint width, jint height, jdouble presetSeconds, jdouble softCutSeconds) {
    projectm_handle pm = projectm_create();
    if (pm == nullptr) {
        LOGW("projectm_create() failed (OpenGL ES 3 context missing?)");
        return 0;
    }

    std::string textures = toString(env, textureDir);
    const char* paths[] = {textures.c_str()};
    projectm_set_texture_search_paths(pm, paths, 1);

    projectm_set_fps(pm, 30);
    projectm_set_preset_duration(pm, presetSeconds);
    projectm_set_soft_cut_duration(pm, softCutSeconds);
    projectm_set_hard_cut_enabled(pm, false);
    projectm_set_aspect_correction(pm, true);
    projectm_set_window_size(pm, static_cast<size_t>(width), static_cast<size_t>(height));

    auto* inst = new Instance();
    inst->pm = pm;
    inst->playlist = projectm_playlist_create(pm);
    if (inst->playlist != nullptr) {
        std::string presets = toString(env, presetDir);
        inst->presetCount = projectm_playlist_add_path(inst->playlist, presets.c_str(), true, false);
        projectm_playlist_set_shuffle(inst->playlist, true);
        projectm_playlist_set_retry_count(inst->playlist, 10);
        if (inst->presetCount > 0) {
            projectm_playlist_play_next(inst->playlist, true);
        }
    }
    LOGI("projectM created %dx%d, %u presets", width, height, inst->presetCount);
    return reinterpret_cast<jlong>(inst);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_destroy(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    if (inst->playlist != nullptr) projectm_playlist_destroy(inst->playlist);
    if (inst->pm != nullptr) projectm_destroy(inst->pm);
    delete inst;
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_resize(JNIEnv*, jclass, jlong ptr, jint width, jint height) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_set_window_size(inst->pm, static_cast<size_t>(width), static_cast<size_t>(height));
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_addPcmU8Mono(
        JNIEnv* env, jclass, jlong ptr, jbyteArray samples, jint count) {
    Instance* inst = from(ptr);
    if (inst == nullptr || samples == nullptr || count <= 0) return;
    jbyte* data = env->GetByteArrayElements(samples, nullptr);
    if (data == nullptr) return;
    projectm_pcm_add_uint8(inst->pm, reinterpret_cast<const uint8_t*>(data),
                           static_cast<unsigned int>(count), PROJECTM_MONO);
    env->ReleaseByteArrayElements(samples, data, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_renderFrame(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr) return;
    projectm_opengl_render_frame(inst->pm);
}

JNIEXPORT void JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_nextPreset(JNIEnv*, jclass, jlong ptr, jboolean hardCut) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return;
    projectm_playlist_play_next(inst->playlist, hardCut == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_presetCount(JNIEnv*, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    return inst == nullptr ? 0 : static_cast<jint>(inst->presetCount);
}

JNIEXPORT jstring JNICALL
Java_com_avshalom_milkdropwallpaper_ProjectMNative_currentPreset(JNIEnv* env, jclass, jlong ptr) {
    Instance* inst = from(ptr);
    if (inst == nullptr || inst->playlist == nullptr || inst->presetCount == 0) return env->NewStringUTF("");
    uint32_t pos = projectm_playlist_get_position(inst->playlist);
    char* item = projectm_playlist_item(inst->playlist, pos);
    if (item == nullptr) return env->NewStringUTF("");
    jstring result = env->NewStringUTF(item);
    projectm_playlist_free_string(item);
    return result;
}

}  // extern "C"
